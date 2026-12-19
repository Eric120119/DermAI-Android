package cn.dermai.voiceprobe;

import android.Manifest;
import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.TextureView;
import android.widget.TextView;
import java.lang.reflect.*;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Test APK only. No call to AudioRecord, Talk.start(), microphone permissions, or shell. */
public final class VoiceProbe extends Instrumentation {
    private static final Class<?>[] NONE = new Class<?>[0];
    private Activity a;
    private Object room, talk;
    private TextView status;
    private long initial, atStart, atEnd;
    private int checked;
    private boolean playing, completed;
    private String transcript, response, hint, phase = "launch", finalStatus = "";
    private final CountDownLatch done = new CountDownLatch(1);

    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }

    static Object get(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }
    static void set(Object o, String name, Object value) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(o, value);
    }
    static Object call(Object o, String name, Class<?>[] types, Object... args) throws Exception {
        Class<?> c = o instanceof Class ? (Class<?>)o : o.getClass();
        Method m = c.getDeclaredMethod(name,types);
        m.setAccessible(true);
        return m.invoke(o instanceof Class ? null : o, args);
    }
    interface UiAction { void run() throws Exception; }
    private void ui(UiAction task) throws Exception {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        runOnMainSync(() -> {
            try { task.run(); } catch (Throwable error) { failure.set(error); }
        });
        if (failure.get()!=null) throw new Exception("UI operation", failure.get());
    }
    private static void require(boolean ok, String why) {
        if(!ok) throw new AssertionError(why);
    }
    private void step(String event) {
        phase = event;
        Bundle data = new Bundle();
        data.putString("stream", "\n[VoiceProbe] " + event + "\n");
        sendStatus(0,data);
    }
    private long frame() throws Exception { return ((Number)get(room,"lastStamp")).longValue(); }
    private void waitForPreview() throws Exception {
        long deadline = SystemClock.uptimeMillis() + 60000;
        while (SystemClock.uptimeMillis() < deadline) {
            ui(() -> {
                require(get(a,"room") == room,"camera room closed");
                if (((TextureView)get(room,"texture")).isAvailable() && (Boolean)get(room,"ready")) {
                    initial = frame();
                    checked = (Integer)get(room,"checked");
                    hint = (String)get(room,"latestHint");
                }
            });
            if (initial >= 2 && checked >= 1 && hint != null && !hint.isEmpty()) return;
            SystemClock.sleep(150);
        }
        throw new AssertionError("camera sample timeout frames=" + initial + " checked=" + checked);
    }
    private void generate() throws Exception {
        Context context = getTargetContext();
        Class<?> speech = context.getClassLoader().loadClass("cn.dermai.app.Speech");
        byte[] wav = (byte[])call(speech,"speak",new Class<?>[]{Context.class,String.class},
                context,"我的小狗皮肤发红，一直在抓。");
        require(wav.length > 12000, "TTS returned no audio");
        byte[] pcm = (byte[])call(speech,"resample",new Class<?>[]{byte[].class},wav);
        transcript = (String)call(speech,"hear",new Class<?>[]{Context.class,byte[].class}, context,pcm);
        Arrays.fill(pcm,(byte)0); Arrays.fill(wav,(byte)0);
        require(transcript.contains("皮肤") && (transcript.contains("发红") || transcript.contains("抓")),
                "unexpected ASR text " + transcript);
    }
    private void deliver() throws Exception {
        require(get(a,"room")==room && (Boolean)get(a,"resumed"),"inactive room");
        require(frame() > initial,"no new preview frames during ASR");
        status = (TextView)get(room,"status");
        status.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int i,int n,int after) {}
            public void afterTextChanged(Editable s) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) {
                String value = s.toString();
                if (value.startsWith("正在播报")) playing = true;
                if (value.equals("播报结束") || value.contains("无法播报")) {
                    finalStatus = value;
                    completed = value.equals("播报结束");
                    try {
                        // Synchronous main-thread cancellation invalidates the delayed auto-listen ticket.
                        set(talk,"live",false);
                        call(talk,"stop",NONE);
                        atEnd = frame();
                    } catch (Exception e) { finalStatus = e.toString(); completed=false; }
                    done.countDown();
                }
            }
        });
        set(a,"species","dog");
        Object r = call(a.getClass().getClassLoader().loadClass("cn.dermai.app.Triage"),"assess",
                new Class<?>[]{String.class,String.class},"dog",transcript);
        String question = (String)get(r,"question");
        String expected = ((Integer)get(r,"level") >= 2 || question.isEmpty()) ? (String)get(r,"summary") : question;
        atStart = frame();
        set(talk,"live",true);
        call(talk,"result",new Class<?>[]{int.class,String.class},get(talk,"generation"),transcript);
        response = ((TextView)get(room,"response")).getText().toString();
        boolean appended = ((String)get(room,"words")).contains(transcript);
        // Verify that closing the room moves speech into the existing draft without submitting it.
        require(appended && response.contains(transcript),"spoken text missing from UI");
        require(!expected.isEmpty() && response.endsWith(expected),"triage and UI disagree " + response);
    }
    private void test() throws Exception {
        require(Build.HARDWARE.equals("ranchu") && Build.VERSION.SDK_INT == 35,
            "restricted to the Android 15 test emulator");
        require(getTargetContext().getPackageName().equals("cn.dermai.app"),"wrong target");
        Intent intent = new Intent(Intent.ACTION_MAIN)
                .setClassName("cn.dermai.app","cn.dermai.app.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        a = startActivitySync(intent);
        waitForIdleSync();
        step("camera");
        ui(() -> {
            require(a.checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED,
                    "grant CAMERA to cn.dermai.app on DermAITest first");
            call(a,"camera",new Class<?>[]{int.class},1);
            room = get(a,"room"); talk = get(a,"talk");
            require(room != null,"no camera room");
        });
        waitForPreview();
        step("preview frames=" + initial + " checked=" + checked + " | synthetic TTS and ASR");
        generate();
        step("transcript=" + transcript + " | deliver to Talk.result");
        ui(this::deliver);
        step("UI assertion passed | waiting for MediaPlayer completion");
        require(done.await(92,TimeUnit.SECONDS),"playback timeout");
        ui(() -> {
            checked = (Integer)get(room,"checked");
            require(playing && completed, "playback failed " + finalStatus);
            require(!(Boolean)get(talk,"live") && get(talk,"speaker")==null, "speaker or live capture still active");
            require(atEnd>atStart && atStart>initial,"preview did not progress during playback");
            String draft=new String(new char[800]).replace('\0','犬');
            android.graphics.Bitmap photo=android.graphics.Bitmap.createBitmap(20,20,android.graphics.Bitmap.Config.ARGB_8888);
            set(a,"draft",draft);
            set(a,"attached",photo);
            call(room,"end",NONE);
            require(get(a,"room")==null && get(a,"attached")==photo,"pending photograph was lost");
            require((Boolean)call(a,"empty",NONE),"speech was submitted without review");
            require((draft+"，"+transcript).equals(((TextView)get(a,"editor")).getText().toString()),"draft was overwritten or truncated");
            step("draft and photo preserved with 800 characters plus speech, no automatic submission");
        });
    }
    @Override public void onStart() {
        Bundle report = new Bundle();
        int result = Activity.RESULT_CANCELED;
        String message;
        try {
            test();
            result = Activity.RESULT_OK;
            message = "PASS VoiceProbe synthetic input only; MediaPlayer completed; frames=" +
                    initial+"->"+atStart+"->"+atEnd+"; checked="+checked+"\n"+response;
        } catch (Throwable t) {
            while(t.getCause()!=null) t=t.getCause();
            message = "FAIL VoiceProbe phase=" + phase + " " + t;
        } finally {
            try {
                ui(() -> {
                    if (talk != null) call(talk,"stop",NONE);
                    if (room != null) { set(room,"words",""); call(room,"end",NONE); }
                    if (a != null) a.finish();
                });
            } catch (Throwable ignored) {}
        }
        report.putString("stream","\n"+message+"\n");
        finish(result, report);
    }
}
