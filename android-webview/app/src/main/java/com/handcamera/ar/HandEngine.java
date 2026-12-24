package com.handcamera.ar;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.opengl.GLES30;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.util.Log;

import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.tasks.components.containers.Category;
import com.google.mediapipe.tasks.components.containers.Landmark;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.core.Delegate;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult;
import com.handcamera.ar.core.Gpu;
import com.handcamera.ar.core.HandFrame;
import com.handcamera.ar.core.HandSample;
import com.handcamera.ar.core.SceneRenderer;
import com.handcamera.ar.core.Settings;
import com.handcamera.ar.core.SkinTone;
import com.handcamera.ar.core.View;
import com.handcamera.ar.core.World;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

/**
 * Finds the hands in the camera picture.
 *
 * <p>The GPU shrinks the picture and copies it out without making anyone wait: the copy is started
 * in one frame and collected in a later one. The model runs on its own thread and always takes the
 * newest picture, so a slow moment never piles up into delay.
 */
final class HandEngine {
    private static final String TAG = "HandCameraHands";
    private static final String MODEL = "hand_landmarker.task";
    private static final String GPU_TRYING = "gpu_trying";
    private static final long TOO_OLD_NS = 400_000_000L;
    static final int WIDTH = 640;
    static final int HEIGHT = 480;

    private final Context context;
    private final World world;
    private final SharedPreferences memory;
    private final HandlerThread thread = new HandlerThread("hands", Process.THREAD_PRIORITY_DISPLAY);
    private final Handler worker;

    // GL thread.
    private Gpu gpu;
    private int[] small;
    private int pixelBuffer;
    private long fence;
    private boolean unseen;
    private long copyingNs;
    private float copyingTanX;
    private float copyingTanY;
    private final ByteBuffer pixels = ByteBuffer.allocateDirect(WIDTH * HEIGHT * 4).order(ByteOrder.nativeOrder());

    // Hands thread.
    private HandLandmarker landmarker;
    private Bitmap bitmap;
    private long lastStampMs;
    private int failures;
    private int goodFrames;
    private boolean onGpu;
    private boolean provingGpu;

    private volatile boolean busy;
    private volatile boolean stopped;
    volatile float inferenceMs;
    volatile int processed;
    volatile String error;

    HandEngine(Context context, World world, SharedPreferences memory) {
        this.context = context.getApplicationContext();
        this.world = world;
        this.memory = memory;
        thread.start();
        worker = new Handler(thread.getLooper());
        useGpu(world.settings.delegate == 1);
    }

    /** Loads the model, on the graphics chip when asked to and when that did not crash before. */
    void useGpu(boolean wanted) {
        worker.post(() -> {
            boolean gpuNow = wanted;
            if (wanted && memory.getBoolean(GPU_TRYING, false)) {
                gpuNow = false;
                backToCpu();
            }
            load(gpuNow);
        });
    }

    private void backToCpu() {
        memory.edit().remove(GPU_TRYING).putInt(Settings.DELEGATE, 0).apply();
        world.settings.set(Settings.DELEGATE, 0);
        world.post(() -> world.notice("A GPU falhou neste celular; usando a CPU"));
    }

    private void load(boolean gpuNow) {
        if (landmarker != null) landmarker.close();
        landmarker = null;
        lastStampMs = 0L;
        failures = 0;
        goodFrames = 0;
        // Written to disk before the risky call: if the driver kills the app, the next start knows.
        provingGpu = gpuNow;
        if (gpuNow) memory.edit().putBoolean(GPU_TRYING, true).commit();
        try {
            landmarker = HandLandmarker.createFromOptions(context, HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(BaseOptions.builder()
                    .setModelAssetPath(MODEL)
                    .setDelegate(gpuNow ? Delegate.GPU : Delegate.CPU)
                    .build())
                .setRunningMode(RunningMode.VIDEO)
                .setNumHands(2)
                .setMinHandDetectionConfidence(0.5f)
                .setMinHandPresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f)
                .build());
            onGpu = gpuNow;
            error = null;
        } catch (RuntimeException e) {
            Log.w(TAG, "cannot load the hand model, gpu " + gpuNow, e);
            if (gpuNow) {
                backToCpu();
                load(false);
            } else {
                error = "O reconhecimento das mãos não abriu";
            }
        }
    }

    /** GL thread, once the context exists. */
    void createGl(Gpu gpu) {
        this.gpu = gpu;
        small = gpu.target(WIDTH, HEIGHT);
        int[] id = new int[1];
        GLES30.glGenBuffers(1, id, 0);
        pixelBuffer = id[0];
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, pixelBuffer);
        GLES30.glBufferData(GLES30.GL_PIXEL_PACK_BUFFER, WIDTH * HEIGHT * 4, null, GLES30.GL_STREAM_READ);
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0);
    }

    /** GL thread, every frame: hands over a finished copy, then starts the next one. */
    void frame(SceneRenderer scene, View view, boolean newPicture) {
        collect();
        unseen |= newPicture;
        // A picture that arrived while the model was busy is taken as soon as it is free.
        if (!unseen || busy || fence != 0L || stopped) return;
        unseen = false;
        gpu.into(small[0], WIDTH, HEIGHT);
        scene.drawForAnalysis(view);
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, pixelBuffer);
        GLES30.glReadPixels(0, 0, WIDTH, HEIGHT, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, 0);
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0);
        fence = GLES30.glFenceSync(GLES30.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        copyingNs = view.shownNs;
        copyingTanX = view.cameraTanX;
        copyingTanY = view.cameraTanY;
    }

    private void collect() {
        if (fence == 0L) return;
        int state = GLES30.glClientWaitSync(fence, GLES30.GL_SYNC_FLUSH_COMMANDS_BIT, 0);
        if (state == GLES30.GL_TIMEOUT_EXPIRED) return;
        GLES30.glDeleteSync(fence);
        fence = 0L;
        if (state == GLES30.GL_WAIT_FAILED) return;
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, pixelBuffer);
        ByteBuffer mapped = (ByteBuffer) GLES30.glMapBufferRange(GLES30.GL_PIXEL_PACK_BUFFER, 0,
            WIDTH * HEIGHT * 4, GLES30.GL_MAP_READ_BIT);
        boolean copied = mapped != null;
        if (copied) {
            pixels.clear();
            pixels.put(mapped);
            pixels.flip();
            copied = GLES30.glUnmapBuffer(GLES30.GL_PIXEL_PACK_BUFFER);
        }
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0);
        if (!copied) return;
        busy = true;
        long captureNs = copyingNs;
        float tanX = copyingTanX;
        float tanY = copyingTanY;
        if (!worker.post(() -> detect(captureNs, tanX, tanY))) busy = false;
    }

    private void detect(long captureNs, float tanX, float tanY) {
        try {
            // The first picture may have waited for the model to load.
            if (landmarker == null || System.nanoTime() - captureNs > TOO_OLD_NS) return;
            if (bitmap == null) bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
            pixels.rewind();
            bitmap.copyPixelsFromBuffer(pixels);
            long stampMs = Math.max(lastStampMs + 1L, captureNs / 1_000_000L);
            lastStampMs = stampMs;
            long start = System.nanoTime();
            HandLandmarkerResult result = landmarker.detectForVideo(new BitmapImageBuilder(bitmap).build(), stampMs);
            float took = (System.nanoTime() - start) * 1e-6f;
            inferenceMs = inferenceMs == 0f ? took : inferenceMs + 0.1f * (took - inferenceMs);
            HandSample[] hands = convert(result, tanX, tanY);
            for (HandSample hand : hands) SkinTone.measure(pixels, WIDTH, HEIGHT, tanX, tanY, hand);
            world.submit(new HandFrame(captureNs, hands, took));
            processed++;
            failures = 0;
            if (provingGpu && ++goodFrames > 90) {
                provingGpu = false;
                memory.edit().remove(GPU_TRYING).apply();
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "hand detection failed", e);
            if (++failures == 5) {
                if (onGpu) backToCpu();
                load(false);
            }
        } finally {
            busy = false;
        }
    }

    private static HandSample[] convert(HandLandmarkerResult result, float tanX, float tanY) {
        List<List<NormalizedLandmark>> points = result.landmarks();
        List<List<Landmark>> metres = result.worldLandmarks();
        List<List<Category>> sides = result.handedness();
        HandSample[] hands = new HandSample[points.size()];
        for (int h = 0; h < hands.length; h++) {
            HandSample s = new HandSample();
            for (int i = 0; i < HandSample.POINTS; i++) {
                NormalizedLandmark p = points.get(h).get(i);
                s.x[i] = (2f * p.x() - 1f) * tanX;
                s.y[i] = (1f - 2f * p.y()) * tanY;
                Landmark m = metres.get(h).get(i);
                s.wx[i] = m.x();
                s.wy[i] = -m.y();
                s.wz[i] = -m.z();
            }
            Category side = sides.get(h).get(0);
            s.score = side.score();
            // The picture is not mirrored, so the label is the user's real hand.
            s.right = "Right".equalsIgnoreCase(side.categoryName());
            hands[h] = s;
        }
        return hands;
    }

    boolean isOnGpu() {
        return onGpu;
    }

    /** Leaving on purpose is not a crash. */
    void close() {
        stopped = true;
        worker.post(() -> {
            if (landmarker != null) landmarker.close();
            landmarker = null;
            if (provingGpu) memory.edit().remove(GPU_TRYING).apply();
        });
        thread.quitSafely();
    }
}
