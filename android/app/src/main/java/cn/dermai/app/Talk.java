package cn.dermai.app;

import android.Manifest;
import android.app.AlertDialog;
import android.app.Dialog;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaDataSource;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.SystemClock;
import android.view.WindowManager;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.Arrays;
import java.util.ArrayDeque;
import java.util.concurrent.Future;

/** Half-duplex speech. A fresh generation separates capture, decision, playback and mute. */
final class Talk {
    private final MainActivity a;
    private final Handler timers;
    private volatile int generation;
    private boolean live, waiting, destroyed, generating, reading;
    private Future<?> task, warmup;
    private final ArrayDeque<byte[]> queue = new ArrayDeque<>();
    private MediaPlayer speaker;
    private Dialog dialog;
    private TextView caption;

    Talk(MainActivity activity) {
        a = activity;
        timers = new Handler(a.main.getLooper());
    }

    void start(boolean continuous) {
        stop();
        if (!a.resumed || destroyed) return;
        final Object room = a.room;
        if (continuous && room == null) return;
        final int id = generation;
        Runnable request = () -> {
            if (id != generation || destroyed || !a.resumed) return;
            dialog = null;
            a.permit(new String[]{Manifest.permission.RECORD_AUDIO}, () -> {
                // Permission UI can pause the activity. Never start after the room has closed.
                if (destroyed || !a.resumed || a.room != room) return;
                live = continuous;
                if (!live) showListening();
                listen();
            });
        };
        if (!continuous) {
            request.run();
            return;
        }
        AlertDialog consent = new AlertDialog.Builder(a)
                .setTitle("开启语音对话")
                .setMessage("语音由知爪在本机离线识别，每段最长 12 秒。每次播报结束后会再次聆听，点击麦克风即可停止。")
                .setPositiveButton("开始聆听", (d, which) -> request.run())
                .setNegativeButton("取消", (d, which) -> cancel(id, continuous))
                .setOnCancelListener(d -> cancel(id, continuous)).create();
        dialog = consent;
        consent.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        consent.show();
    }

    private void cancel(int id, boolean continuous) {
        if (generation != id) return;
        stop();
        if (continuous) {
            a.voiceEnded();
            a.voiceStatus("麦克风已关闭");
        }
    }

    private void showListening() {
        Ui.Sheet sheet = a.new Sheet("语音输入");
        dialog = sheet.d;
        ProgressBar pulse = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        pulse.setIndeterminate(true);
        a.put(sheet.body, pulse, 6);
        caption = a.put(sheet.body, a.centered("正在准备麦克风…", 17, Ui.NAVY, true), 14);
        a.put(sheet.body, a.centered("手机离线识别，每段最长 12 秒。说完后停顿片刻，可在发送前修改文字。", 14, Ui.MUTED, false), 10);
        a.put(sheet.body, a.button("取消", false, this::stop), 22);
        sheet.d.setOnDismissListener(d -> { if (d == dialog) stop(); });
    }

    private boolean current(int id) {
        return id == generation && a.resumed && !destroyed;
    }

    private void status(String text) {
        if (live) a.voiceStatus(text);
        else if (caption != null) caption.setText(text);
    }

    private void end(boolean continuous, String message) {
        cancel(generation, continuous);
        a.toast(message);
    }

    private void listen() {
        final int id = ++generation;
        waiting = false;
        status("正在准备麦克风…");
        task = a.workers.submit(() -> record(id));
        warmup = a.workers.submit(() -> {
            if (generation != id) return;
            try { Speech.prepare(a.getApplicationContext()); }
            catch (Exception | LinkageError ignored) { /* A failed load is retried when decoding. */ }
        });
        timers.postDelayed(() -> {
            if (current(id)) end(live, "语音处理超时，请重试或打字");
        }, 37000);
    }

    /** 20 ms chunks, 16 kHz signed PCM, mono. Release the microphone before running ASR. */
    private void record(int id) {
        byte[] raw = new byte[384000];
        byte[] clip = null;
        try {
            if (generation != id) return;
            int min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            if (min <= 0) throw new IllegalStateException();
            AudioRecord mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(8192, min * 2));
            int used = 0, voiced = 0, last = 0;
            try {
                if (generation != id) return;
                mic.startRecording();
                if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IllegalStateException();
                a.main.post(() -> { if (current(id)) status("正在聆听 · 本机离线"); });
                long start = SystemClock.elapsedRealtime();
                while (id == generation && used < raw.length &&
                        SystemClock.elapsedRealtime() - start < 12000) {
                    int n = mic.read(raw, used, 640 - used % 640, AudioRecord.READ_NON_BLOCKING);
                    if (n < 0) throw new IllegalStateException();
                    if (n == 0) { Thread.sleep(10); continue; }
                    used += n;
                    if (used % 640 != 0) continue;
                    long power = 0;
                    for (int k = used - 640; k < used; k += 2) {
                        int s = (raw[k] & 255) | (raw[k + 1] << 8);
                        power += s * s;
                    }
                    if (power > 320L * 180 * 180) { voiced++; last = used; }
                    if (voiced >= 5 && used - last >= 32000) break;
                }
            } finally {
                try { mic.stop(); } catch (RuntimeException ignored) {}
                mic.release();
            }
            if (id != generation) return;
            if (voiced < 5 || used < 6400) {
                a.main.post(() -> result(id, ""));
                return;
            }
            clip = Arrays.copyOf(raw, used - used % 2);
            a.main.post(() -> { if (current(id)) status("正在离线识别…"); });
            if (id != generation) return;
            String text = Speech.hear(a.getApplicationContext(), clip);
            a.main.post(() -> result(id, text));
        } catch (Exception | LinkageError ex) {
            a.main.post(() -> {
                if (current(id)) end(live, "录音或识别失败，请检查麦克风和可用空间");
            });
        } finally {
            Arrays.fill(raw, (byte) 0);
            if (clip != null) Arrays.fill(clip, (byte) 0);
        }
    }

    private void result(int id, String words) {
        if (!current(id)) return;
        String text = words == null ? "" : words.trim();
        if (text.isEmpty()) { end(live, "没有听清，请靠近麦克风重试"); return; }
        if (!live) {
            stop();
            a.voiceResult(text, false);
            return;
        }
        ++generation;
        timers.removeCallbacksAndMessages(null);
        waiting = true;
        status("正在整理症状…");
        a.voiceResult(text, true);
    }

    /** Play a vetted response on demand without starting the microphone. */
    void readAloud(String text) {
        stop();
        if (!a.resumed || destroyed) return;
        Ui.Sheet sheet = a.new Sheet("朗读初筛建议");
        dialog=sheet.d;
        caption=a.put(sheet.body,a.label("准备播报…",15,Ui.BLUE,true),6);
        a.put(sheet.body,a.note(text),12);
        a.put(sheet.body,a.button("停止朗读",false,this::stop),16);
        dialog.setOnDismissListener(d->{if(d==dialog)stop();});
        reading=waiting=true;
        reply(text);
    }

    void reply(String text) {
        if ((!live && !reading) || !waiting || !a.resumed || destroyed) return;
        waiting = false;
        final int id = ++generation;
        String sentence = text == null ? "" : text.trim();
        if (sentence.isEmpty()) { finishSpeech(id, false); return; }
        status("准备播报…");
        generating = true;
        task = a.workers.submit(() -> {
            try {
                // Start the first short clause immediately while the rest is synthesized.
                int first = 0;
                while (first < sentence.length()) {
                    if (id != generation) return;
                    int end = first;
                    while (end < sentence.length() && end - first < 18) {
                        char ch = sentence.charAt(end++);
                        if ("。！？；".indexOf(ch) >= 0 || (ch == '，' && end - first >= 6)) break;
                    }
                    if (end < sentence.length() && "，。！？；".indexOf(sentence.charAt(end)) >= 0) end++;
                    byte[] audio = Speech.speak(a.getApplicationContext(), sentence.substring(first, end));
                    first = end;
                    final boolean last = end == sentence.length();
                    a.main.post(() -> {
                        if (!current(id)) { Arrays.fill(audio, (byte)0); return; }
                        generating = !last;
                        queue.add(audio);
                        if (speaker == null) playNext(id);
                    });
                }
            } catch (Exception | LinkageError ex) {
                a.main.post(() -> finishSpeech(id, false));
            }
        });
        timers.postDelayed(() -> {
            if (current(id)) end(true, "播报超时，请查看文字回复");
        }, 85000);
    }

    private void playNext(int id) {
        if (!current(id)) return;
        if (speaker != null) { speaker.release(); speaker = null; }
        if (!queue.isEmpty()) play(id, queue.remove());
        else if (generating) status("正在合成下一句…");
        else finishSpeech(id, true);
    }

    /** Memory-only WAV playback, even when the application exits halfway through a reply. */
    private void play(int id, byte[] audio) {
        try {
            speaker = new MediaPlayer();
            speaker.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            speaker.setDataSource(new MediaDataSource() {
                public int readAt(long pos, byte[] out, int offset, int size) {
                    if (pos < 0 || pos >= audio.length) return -1;
                    int count = Math.min(audio.length - (int) pos, size);
                    System.arraycopy(audio, (int) pos, out, offset, count);
                    return count;
                }
                public long getSize() { return audio.length; }
                public void close() { Arrays.fill(audio, (byte) 0); }
            });
            speaker.setOnPreparedListener(mp -> {
                if (!current(id)) return;
                status("正在播报…");
                try { mp.start(); } catch (RuntimeException ex) { finishSpeech(id, false); }
            });
            speaker.setOnCompletionListener(mp -> playNext(id));
            speaker.setOnErrorListener((mp, what, extra) -> { finishSpeech(id, false); return true; });
            speaker.prepareAsync();
        } catch (Exception ex) { finishSpeech(id, false); }
    }

    private void finishSpeech(int id, boolean spoken) {
        if (!current(id)) return;
        final int next = ++generation;
        timers.removeCallbacksAndMessages(null);
        releaseSpeaker();
        if(reading){
            if(!spoken)a.toast("播报失败，请查看文字建议");
            stop();return;
        }
        status(spoken ? "播报结束" : "无法播报，请看文字");
        // Do not feed the last syllables from the loudspeaker into the next recognition turn.
        timers.postDelayed(() -> { if (current(next) && live) listen(); }, spoken ? 520 : 2400);
    }

    private void releaseSpeaker() {
        if (warmup != null) { warmup.cancel(true); warmup = null; }
        if (task != null) { task.cancel(true); task = null; }
        generating = false;
        while (!queue.isEmpty()) Arrays.fill(queue.remove(), (byte)0);
        if (speaker != null) {
            try { speaker.release(); } catch (RuntimeException ignored) {}
            speaker = null;
        }
    }

    void stop() {
        ++generation;
        live = waiting = reading = false;
        timers.removeCallbacksAndMessages(null);
        releaseSpeaker();
        Dialog d = dialog;
        dialog = null;
        caption = null;
        if (d != null && d.isShowing()) d.dismiss();
    }

    void destroy() {
        destroyed = true;
        stop();
    }
}
