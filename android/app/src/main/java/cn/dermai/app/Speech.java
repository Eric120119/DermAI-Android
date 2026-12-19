package cn.dermai.app;

import android.content.Context;
import ai.onnxruntime.*;

import java.io.*;
import java.nio.*;
import java.security.MessageDigest;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** CPU-only Mandarin speech. Call on a worker thread. Sessions and dictionaries are shared, audio isn't. */
final class Speech {
    private static OrtSession asr, tts;
    private static byte[][] tokens;
    private static Map<String,byte[]> words;
    private static final int RATE = 44100;

    private static void check() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
    }

    private static DataInputStream asset(Context c, String path) throws IOException {
        return new DataInputStream(new BufferedInputStream(c.getAssets().open("speech/" + path)));
    }

    private static OrtSession load(Context c, String name, long size, String hash) throws Exception {
        File model = new File(c.getNoBackupFilesDir(), name + "-" + hash.substring(0, 12) + ".onnx");
        if (model.length() != size) {
            File tmp = new File(model.getPath() + ".part");
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = asset(c, name + ".onnx"); OutputStream out = new FileOutputStream(tmp)) {
                byte[] buffer = new byte[65536];
                int n;
                while ((n = in.read(buffer)) != -1) {
                    check();
                    digest.update(buffer, 0, n);
                    out.write(buffer, 0, n);
                }
            }
            StringBuilder actual = new StringBuilder();
            for (byte b : digest.digest()) actual.append(String.format(Locale.ROOT, "%02x", b & 255));
            if (tmp.length() != size || !hash.contentEquals(actual) || !tmp.renameTo(model))
                throw new IOException("Speech asset error");
        }
        check();
        try (OrtSession.SessionOptions opts = new OrtSession.SessionOptions()) {
            opts.setInterOpNumThreads(1);
            opts.setIntraOpNumThreads(Math.min(4, Runtime.getRuntime().availableProcessors()));
            opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
            opts.setSessionLogLevel(OrtLoggingLevel.ORT_LOGGING_LEVEL_ERROR);
            opts.setMemoryPatternOptimization(false);
            opts.setCPUArenaAllocator(true);
            opts.addConfigEntry("session.intra_op.allow_spinning", "0");
            return OrtEnvironment.getEnvironment().createSession(model.getAbsolutePath(), opts);
        }
    }

    private static byte[] readBytes(DataInputStream in) throws IOException {
        byte[] v = new byte[in.readUnsignedByte()];
        in.readFully(v);
        return v;
    }

    static synchronized void prepare(Context c) throws Exception {
        if (asr != null) return;
        try (DataInputStream in = asset(c, "tokens.bin")) {
            tokens = new byte[1000][];
            for (int i = 0; i < tokens.length; i++) tokens[i] = readBytes(in);
        }
        asr = load(c, "zipformer", 62666860, "32e5f17cc9a77d480f8d94bda97b7cc7a40965b6651b35385813f561a74129c8");
    }

    /** Release the native models when Android signals memory pressure. Run off the UI thread. */
    static synchronized void release() {
        if (tts != null) try { tts.close(); } catch (OrtException ignored) {}
        if (asr != null) try { asr.close(); } catch (OrtException ignored) {}
        asr = tts = null;
        words = null;
        tokens = null;
    }

    /** Signed PCM16LE, mono, 16 kHz, at most 12 seconds. */
    static synchronized String hear(Context c, byte[] pcm) throws Exception {
        check();
        if (pcm == null || pcm.length < 6400 || pcm.length > 384000 || (pcm.length & 1) != 0)
            throw new IOException("Expected 0.2–12 seconds of PCM16");
        long energy = 0;
        for (int i = 0; i < pcm.length; i += 2) {
            int s = (pcm[i] & 255) | (pcm[i + 1] << 8);
            energy += s * s;
        }
        if (energy < 50L * 50 * (pcm.length / 2)) return "";
        prepare(c);
        // Give the encoder 180 ms of silence on either side, including abrupt microphone starts.
        byte[] padded = new byte[pcm.length + 11520];
        System.arraycopy(pcm, 0, padded, 5760, pcm.length);
        float[] features;
        try { features = FilterBank.compute(padded); }
        finally { Arrays.fill(padded, (byte)0); }
        int frames = features.length / 80;
        OrtEnvironment env = OrtEnvironment.getEnvironment();
        try (OnnxTensor x = OnnxTensor.createTensor(env, FloatBuffer.wrap(features), new long[]{1, frames, 80});
             OnnxTensor lens = OnnxTensor.createTensor(env, new long[]{frames})) {
            Map<String,OnnxTensor> input = new HashMap<>();
            input.put("x", x);
            input.put("x_lens", lens);
            check();
            try (OrtSession.Result result = asr.run(input)) {
                check();
                FloatBuffer scores = ((OnnxTensor)result.get(0)).getFloatBuffer();
                int n = (int)((OnnxTensor)result.get(1)).getLongBuffer().get(0);
                int last = 0;
                ByteArrayOutputStream decoded = new ByteArrayOutputStream();
                for (int t = 0; t < n; t++) {
                    int best = 0;
                    float max = scores.get();
                    for (int k = 1; k < tokens.length; k++) {
                        float value = scores.get();
                        if (value > max) { best = k; max = value; }
                    }
                    if (best != 0 && best != last) decoded.write(tokens[best]);
                    last = best;
                }
                String text = new String(decoded.toByteArray(), UTF_8).replace("\uFFFD", "").trim();
                if (text.length() > 160 || text.matches(".*(.{1,12})\\1{5}.*")) return "";
                return text;
            }
        } finally { Arrays.fill(features, 0f); }
    }

    /** Kaldi-style 80-bin log Mel energies, 25 ms Povey window and 10 ms hop. */
    private static final class FilterBank {
        static final double[] window = new double[400], cos = new double[256], sin = new double[256];
        static final int[] rev = new int[512], band = new int[256];
        static final double[] weight = new double[256];
        static {
            for (int i = 0; i < 400; i++)
                window[i] = Math.pow(.5 - .5 * Math.cos(2 * Math.PI * i / 399), .85);
            for (int i = 0; i < 512; i++) rev[i] = Integer.reverse(i) >>> 23;
            double lo = Math.log1p(20.0 / 700), hi = Math.log1p(7600.0 / 700);
            for (int i = 0; i < 256; i++) {
                cos[i] = Math.cos(2 * Math.PI * i / 512);
                sin[i] = -Math.sin(2 * Math.PI * i / 512);
                double bin = (Math.log1p(i * 31.25 / 700) - lo) * 81 / (hi - lo);
                band[i] = (int)Math.floor(bin);
                weight[i] = bin - band[i];
            }
        }

        static float[] compute(byte[] pcm) throws InterruptedIOException {
            int count = pcm.length / 2, frames = (count + 80) / 160;
            float[] features = new float[frames * 80];
            double[] samples = new double[400], re = new double[512], im = new double[512], power = new double[82];
            for (int t = 0; t < frames; t++) {
                check();
                double mean = 0;
                for (int k = 0; k < 400; k++) {
                    int p = t * 160 + k - 120;
                    if (p < 0) p = -1 - p;
                    if (p >= count) p = 2 * count - p - 1;
                    samples[k] = ((pcm[p*2] & 255) | (pcm[p*2 + 1] << 8)) / 32768.;
                    mean += samples[k];
                }
                mean /= 400;
                Arrays.fill(re, 0); Arrays.fill(im, 0); Arrays.fill(power, 0);
                double previous = samples[0] - mean;
                for (int k = 0; k < 400; k++) {
                    double sample = samples[k] - mean;
                    re[rev[k]] = (sample - .97 * previous) * window[k];
                    previous = sample;
                }
                for (int half = 1; half < 512; half *= 2) {
                    int stride = 256 / half;
                    for (int start = 0; start < 512; start += 2 * half) {
                        for (int i = 0; i < half; i++) {
                            int l = start + i, r = l + half, k = stride * i;
                            double x = re[r] * cos[k] - im[r] * sin[k];
                            double y = im[r] * cos[k] + re[r] * sin[k];
                            re[r] = re[l] - x; im[r] = im[l] - y;
                            re[l] += x; im[l] += y;
                        }
                    }
                }
                for (int k = 1; k < 256; k++) {
                    int b = band[k];
                    if (b < 0 || b >= 81) continue;
                    double energy = re[k] * re[k] + im[k] * im[k];
                    power[b] += energy * (1 - weight[k]);
                    power[b + 1] += energy * weight[k];
                }
                for (int k = 0; k < 80; k++)
                    features[t * 80 + k] = (float)Math.log(Math.max(1.1920929e-7, power[k + 1]));
            }
            return features;
        }
    }

    private static void lexicon(Context c) throws IOException {
        try (DataInputStream in = asset(c, "zh.bin")) {
            int count = in.readInt();
            Map<String,byte[]> dict = new HashMap<>(count * 4 / 3 + 1);
            for (int i = 0; i < count; i++) {
                check();
                char[] chars = new char[in.readUnsignedByte()];
                for (int j = 0; j < chars.length; j++) chars[j] = in.readChar();
                dict.put(new String(chars), readBytes(in));
            }
            dict.put("嗯", dict.get("恩"));
            words = dict;
        }
    }

    private static String normalize(String text) throws IOException {
        if (text == null || text.length() > 200) throw new IOException("Reply too long");
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c)) continue;
            if (c >= '0' && c <= '9') c = "零一二三四五六七八九".charAt(c - '0');
            if ("，、：；,;:".indexOf(c) >= 0) c = ',';
            else if ("。.".indexOf(c) >= 0) c = '.';
            else if ("！!".indexOf(c) >= 0) c = '!';
            else if ("？?".indexOf(c) >= 0) c = '?';
            else if ("“”‘’（）()《》「」·".indexOf(c) >= 0) continue;
            else if (c < '一' || c > '鿿') throw new IOException("Unsupported speech text");
            s.append(c);
        }
        return s.toString();
    }

    static synchronized byte[] speak(Context c, String text) throws Exception {
        check();
        String phrase = normalize(text);
        if (phrase.isEmpty()) throw new IOException("Empty speech");
        if (words == null) lexicon(c);
        if (tts == null) tts = load(c, "melo", 53517430, "f085f5079e05f039b800aeb542f5253c26a303211b0c6465d0d9387977855a63");
        ByteArrayOutputStream audio = new ByteArrayOutputStream();
        int start = 0;
        while (start < phrase.length()) {
            check();
            int end = start;
            while (end < phrase.length() && end - start < 24) {
                char ch = phrase.charAt(end++);
                if (".?!".indexOf(ch) >= 0 || (ch == ',' && end - start >= 10)) break;
            }
            if (end < phrase.length() && ".?!,".indexOf(phrase.charAt(end)) >= 0) end++;
            synthesize(phrase.substring(start, end), audio);
            start = end;
        }
        if (audio.size() < 1000) throw new IOException("No speech");
        ByteBuffer wav = ByteBuffer.allocate(44 + audio.size()).order(ByteOrder.LITTLE_ENDIAN);
        wav.putInt(0x46464952).putInt(36 + audio.size()).putInt(0x45564157).putInt(0x20746d66);
        wav.putInt(16).putShort((short)1).putShort((short)1).putInt(RATE).putInt(RATE*2);
        wav.putShort((short)2).putShort((short)16).putInt(0x61746164).putInt(audio.size());
        wav.put(audio.toByteArray());
        return wav.array();
    }

    private static void synthesize(String sentence, ByteArrayOutputStream audio) throws Exception {
        ByteArrayOutputStream phones = new ByteArrayOutputStream();
        boolean spoken = false;
        for (int i = 0; i < sentence.length();) {
            int punct = "!?…,.".indexOf(sentence.charAt(i));
            if (punct >= 0) { phones.write(103 + punct); phones.write(0); i++; continue; }
            byte[] entry = null;
            for (int j = Math.min(i + 10, sentence.length()); j > i; j--) {
                entry = words.get(sentence.substring(i, j));
                if (entry != null) { i = j; break; }
            }
            if (entry == null) throw new IOException("Unknown Han character");
            phones.write(entry);
            spoken = true;
        }
        if (!spoken) return;
        byte[] data = phones.toByteArray();
        long[][] ids = new long[1][data.length + 1], tones = new long[1][data.length + 1];
        for (int i = 0; i < data.length; i += 2) {
            ids[0][i+1] = data[i] & 255;
            tones[0][i+1] = data[i+1] & 255;
        }
        OrtEnvironment env = OrtEnvironment.getEnvironment();
        Map<String,OnnxTensor> args = new HashMap<>();
        try {
            args.put("x", OnnxTensor.createTensor(env, ids));
            args.put("x_lengths", OnnxTensor.createTensor(env, new long[]{ids[0].length}));
            args.put("tones", OnnxTensor.createTensor(env, tones));
            args.put("sid", OnnxTensor.createTensor(env, new long[]{1}));
            args.put("noise_scale", OnnxTensor.createTensor(env, new float[]{.52f}));
            args.put("length_scale", OnnxTensor.createTensor(env, new float[]{.96f}));
            args.put("noise_scale_w", OnnxTensor.createTensor(env, new float[]{.65f}));
            check();
            try (OrtSession.Result result = tts.run(args)) {
                check();
                FloatBuffer samples = ((OnnxTensor)result.get(0)).getFloatBuffer();
                if (samples.remaining() > 15 * RATE || audio.size() + 2 * samples.remaining() > 90 * RATE)
                    throw new IOException("Speech duration");
                while (samples.hasRemaining()) {
                    int v = Math.round(Math.min(1f, Math.max(-1f, samples.get())) * 32767);
                    audio.write(v & 255);
                    audio.write((v >> 8) & 255);
                }
                audio.write(new byte[2 * RATE / 10]);
            }
        } finally {
            for (OnnxTensor t : args.values()) t.close();
        }
    }

    /** Resample the canonical WAV returned by speak() for an offline loopback test. */
    static byte[] resample(byte[] wav) throws IOException {
        if (wav == null || wav.length < 44 || wav.length > 44 + 90 * RATE) throw new IOException("WAV length");
        ByteBuffer b = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
        if (b.getInt(0) != 0x46464952 || b.getInt(8) != 0x45564157 || b.getInt(24) != RATE
                || b.getShort(20) != 1 || b.getShort(22) != 1 || b.getShort(34) != 16
                || b.getInt(40) != wav.length - 44) throw new IOException("WAV format");
        int count = (wav.length - 44) / 2;
        int n = (int)Math.min(192000, (long)count * 16000 / RATE);
        ByteBuffer out = ByteBuffer.allocate(2 * n).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < n; i++) {
            double start = i * (RATE / 16000.), end = (i + 1) * (RATE / 16000.), sum = 0;
            for (int j = (int)start; j < end && j < count; j++)
                sum += b.getShort(44 + 2 * j) * (Math.min(j + 1, end) - Math.max(j, start));
            out.putShort((short)Math.round(sum * (16000. / RATE)));
        }
        return out.array();
    }
}
