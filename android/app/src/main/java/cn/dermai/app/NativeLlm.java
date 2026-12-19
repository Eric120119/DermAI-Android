package cn.dermai.app;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Serial, offline CPU inference. Call on a worker thread. The caller owns the
 * chat template and must install only verified GGUF files in app-private storage.
 */
final class NativeLlm {
    private NativeLlm() {}
    private static boolean loaded;
    private static final String MEDIA = "<__media__>";

    private static void load() throws IOException {
        if (loaded) return;
        try {
            System.loadLibrary("dermai_llm");
            loaded = true;
        } catch (LinkageError e) {
            throw new IOException("手机不支持当前离线推理组件", e);
        }
    }
    private static byte[] path(String value) throws IOException {
        if (value == null || value.indexOf('\0') >= 0 || !new File(value).isAbsolute()
            || !new File(value).isFile()) throw new IOException("模型文件不可用");
        return value.getBytes(StandardCharsets.UTF_8);
    }
    private static byte[] prompt(String value, int maxNewTokens) {
        if (maxNewTokens < 1 || maxNewTokens > 256 || value == null || value.length() == 0
            || value.length() > 8192 || value.indexOf('\0') >= 0)
            throw new IllegalArgumentException("请缩短提问内容");
        return value.getBytes(StandardCharsets.UTF_8);
    }
    static synchronized String generate(String absoluteGgufPath, String fullPrompt, int maxNewTokens)
            throws Exception {
        byte[] input = prompt(fullPrompt, maxNewTokens), model = path(absoluteGgufPath);
        load();
        return new String(infer(model, null, input, null, 0, 0, maxNewTokens), StandardCharsets.UTF_8);
    }
    static synchronized String describe(String modelPath, String projectorPath, String fullPrompt,
                                        byte[] rgb, int width, int height, int maxNewTokens) throws Exception {
        byte[] input = prompt(fullPrompt, maxNewTokens);
        int image = fullPrompt.indexOf(MEDIA);
        if (image < 0 || image != fullPrompt.lastIndexOf(MEDIA) || width < 32 || height < 32
            || width > 512 || height > 512 || rgb == null || rgb.length != width * height * 3)
            throw new IllegalArgumentException("需要一张 RGB 图片和一个图像标记");
        byte[] model = path(modelPath), projector = path(projectorPath);
        load();
        return new String(infer(model, projector, input, rgb, width, height, maxNewTokens),
            StandardCharsets.UTF_8);
    }
    static synchronized void unload() { if (loaded) release(); }
    private static boolean interrupted() { return Thread.currentThread().isInterrupted(); }
    private static native byte[] infer(byte[] model, byte[] projector, byte[] prompt,
                                        byte[] rgb, int width, int height, int maxNewTokens) throws Exception;
    private static native void release();
}
