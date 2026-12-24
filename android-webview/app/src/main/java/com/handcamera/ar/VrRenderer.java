package com.handcamera.ar;

import android.graphics.SurfaceTexture;
import android.opengl.GLES11Ext;
import android.opengl.GLSurfaceView;
import android.os.Process;

import com.handcamera.ar.core.Boot;
import com.handcamera.ar.core.LensCompositor;
import com.handcamera.ar.core.SceneRenderer;
import com.handcamera.ar.core.View;
import com.handcamera.ar.core.World;

import java.util.Locale;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/** Runs one frame after another: sensors, camera, hands, interface, lenses. GL thread. */
final class VrRenderer implements GLSurfaceView.Renderer {
    interface Host {
        /** The camera has a texture to draw into. */
        void onCameraTexture(SurfaceTexture texture);

        /** The phone threw the graphics away; everything must be built again. */
        void onContextLost();
    }

    /** The centre of the lens shows the picture 1:1; a little more keeps the text sharp. */
    private static final float SUPERSAMPLE = 1.15f;
    private static final long REPORT_NS = 500_000_000L;

    private final World world;
    private final WebTextures webs;
    private final HeadTracker head;
    private final CameraFeed camera;
    private final HandEngine hands;
    private final PaintShop paint;
    private final Host host;
    private final View view = new View();
    private final Boot boot = new Boot();

    private GlesGpu gpu;
    private SceneRenderer scene;
    private LensCompositor lens;
    private SurfaceTexture cameraTexture;
    private long cameraStampNs;
    private int[] eye;
    private int screenWidth;
    private int screenHeight;
    private float eyeTanX;
    private float eyeTanY;
    private boolean created;

    volatile float pixelsPerMm = 15.5f;
    volatile int displayRotation = 90;
    /** Time between two screen refreshes. */
    volatile float periodNs = 16_666_667f;
    /** Average time between frames actually drawn, for the pacing. */
    volatile float frameNs = 16_666_667f;
    volatile String heat = "";

    private long lastFrameNs;
    private long reportNs;
    private int frames;
    private int cameraFrames;
    private int handsAtReport;

    VrRenderer(World world, WebTextures webs, HeadTracker head, CameraFeed camera, HandEngine hands,
        PaintShop paint, Host host) {
        this.world = world;
        this.webs = webs;
        this.head = head;
        this.camera = camera;
        this.hands = hands;
        this.paint = paint;
        this.host = host;
    }

    @Override
    public void onSurfaceCreated(GL10 unused, EGLConfig config) {
        if (created) {
            eye = null;
            host.onContextLost();
            return;
        }
        created = true;
        Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY);
        gpu = new GlesGpu();
        scene = new SceneRenderer(gpu);
        lens = new LensCompositor(gpu);
        hands.createGl(gpu);
        view.camera.external = true;
        view.camera.texture = GlesGpu.newTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES);
        cameraTexture = new SurfaceTexture(view.camera.texture);
        host.onCameraTexture(cameraTexture);
    }

    @Override
    public void onSurfaceChanged(GL10 unused, int width, int height) {
        // The first size may still be the upright one, before the phone turns.
        if (width == screenWidth && height == screenHeight || width < height) return;
        screenWidth = width;
        screenHeight = height;
        head.setScreen(width, height);
        if (eye != null) gpu.deleteTarget(eye);
        view.eyeWidth = Math.round(LensCompositor.eyeWidth(width) * SUPERSAMPLE);
        view.eyeHeight = Math.round(LensCompositor.eyeHeight(height) * SUPERSAMPLE);
        eye = gpu.target(view.eyeWidth, view.eyeHeight);
        eyeTanX = 0f;
    }

    @Override
    public void onDrawFrame(GL10 unused) {
        if (eye == null) return;
        long now = System.nanoTime();
        float dt = lastFrameNs == 0L ? 0.016f : Math.min((now - lastFrameNs) * 1e-9f, 0.1f);
        lastFrameNs = now;
        frameNs += 0.03f * (dt * 1e9f - frameNs);

        boolean tracking = head.record(world.poses);
        boolean newPicture = takeCameraPicture();
        webs.update();
        view.nowNs = now;
        boot.update(dt, tracking && view.camera.ready, hands.processed > 0, problem());
        world.covered = !boot.opening();
        if (tracking) {
            // The frame drawn now lights up two to three refreshes later.
            head.predict((long) Math.min(2.5f * periodNs + 5_000_000f, 45_000_000f), view.pose);
            if (view.camera.ready) world.poses.sample(view.shownNs, view.cameraPose);
            world.frame(now, dt, view.shownNs, view.pose);
        }
        hands.frame(scene, view, newPicture);

        gpu.into(eye[0], view.eyeWidth, view.eyeHeight);
        if (boot.seesRoom()) scene.draw(world, view, paint);
        if (!boot.done()) scene.drawBoot(boot, view, paint);
        lens.draw(eye[1], view.eyeWidth, view.eyeHeight, screenWidth, screenHeight,
            pixelsPerMm, world.settings.lensGap, world.settings.lensSize);
        report(now);
    }

    private boolean takeCameraPicture() {
        // Asking every frame, up to the newest picture, so a hiccup never leaves old ones queued.
        boolean fresh = false;
        for (int i = 0; i < 4; i++) {
            cameraTexture.updateTexImage();
            long stamp = cameraTexture.getTimestamp();
            if (stamp == cameraStampNs) break;
            cameraStampNs = stamp;
            fresh = true;
        }
        if (!fresh) return false;
        cameraTexture.getTransformMatrix(view.camera.matrix);
        view.shownNs = camera.captureTime(cameraTexture.getTimestamp());
        view.camera.ready = true;
        cameraFrames++;
        view.cameraTanX = camera.tanX;
        view.cameraTanY = camera.tanY;
        view.setDisplayRotation(displayRotation);
        if (eyeTanX != view.cameraTanX || eyeTanY != view.cameraTanY) {
            eyeTanX = view.cameraTanX;
            eyeTanY = view.cameraTanY;
            view.fitEye(view.eyeWidth, view.eyeHeight);
        }
        return true;
    }

    /** What keeps the app from working, or null. */
    private String problem() {
        String hand = hands.error;
        return hand != null ? hand : camera.error;
    }

    private void report(long now) {
        frames++;
        float seconds = (now - reportNs) * 1e-9f;
        if (now - reportNs < REPORT_NS) return;
        paint.sweep();
        if (boot.done() && problem() != null && !world.noticeVisible()) world.notice(problem());
        if (world.settings.stats == 1 && reportNs != 0L) {
            int done = hands.processed;
            paint.setStats(String.format(Locale.ROOT, "tela %.0f  câm %.0f  mãos %.0f  %.0f ms %s  atraso %.0f%s %s",
                frames / seconds, cameraFrames / seconds, (done - handsAtReport) / seconds, hands.inferenceMs,
                hands.isOnGpu() ? "GPU" : "CPU", world.handDelayMs(), world.describeHands(), heat));
            handsAtReport = done;
        } else {
            handsAtReport = hands.processed;
        }
        reportNs = now;
        frames = 0;
        cameraFrames = 0;
    }
}
