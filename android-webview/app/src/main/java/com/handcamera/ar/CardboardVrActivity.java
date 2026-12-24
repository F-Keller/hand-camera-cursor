package com.handcamera.ar;

import android.Manifest;
import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.SurfaceTexture;
import android.opengl.GLSurfaceView;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.Display;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;

import androidx.annotation.NonNull;

import com.handcamera.ar.core.Settings;
import com.handcamera.ar.core.World;

import java.util.ArrayList;
import java.util.List;

/**
 * The headset app: the room through the camera, windows hanging in it and the user's hands as the
 * only control. This class wires the parts together and follows the Android life cycle; the
 * interface itself lives in the {@code core} package.
 */
public class CardboardVrActivity extends Activity
    implements VrRenderer.Host, AndroidPlatform.MainThread, AndroidPlatform.SettingListener {
    private static final int PERMISSIONS = 41;
    private static final String ASKED_FOR_MEDIA = "asked_for_media";
    private static final long PACE_CHECK_MS = 3000L;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private AndroidPlatform platform;
    private World world;
    private HeadTracker head;
    private CameraFeed camera;
    private HandEngine hands;
    private PaintShop paint;
    private VrRenderer renderer;
    private GLSurfaceView glView;
    private volatile SurfaceTexture cameraTexture;
    private volatile boolean resumed;
    private float refreshRate;
    private boolean slowed;
    private int lateChecks;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams window = getWindow().getAttributes();
        window.screenBrightness = 1f;
        if (Build.VERSION.SDK_INT >= 28) {
            window.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        getWindow().setAttributes(window);

        SharedPreferences memory = getSharedPreferences("hand_camera", MODE_PRIVATE);
        Settings settings = AndroidPlatform.loadSettings(memory);
        WebTextures webs = new WebTextures();
        platform = new AndroidPlatform(this, memory, webs, this);
        world = platform.createWorld(settings, this);
        head = new HeadTracker(this);
        camera = new CameraFeed(this);
        hands = new HandEngine(this, world, memory);
        paint = new PaintShop(world, webs);
        renderer = new VrRenderer(world, webs, head, camera, hands, paint, this);
        renderer.pixelsPerMm = getResources().getDisplayMetrics().xdpi / 25.4f;

        glView = new GLSurfaceView(this);
        glView.setEGLContextClientVersion(3);
        glView.setEGLConfigChooser(8, 8, 8, 0, 0, 0);
        glView.setPreserveEGLContextOnPause(true);
        glView.setRenderer(renderer);
        glView.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
        setContentView(glView);
        askPermissions(memory);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        setImmersiveSticky();
        renderer.displayRotation = rotationDegrees();
        head.resume();
        glView.onResume();
        platform.resume();
        startCamera();
        setRefreshRate(slowed ? 60f : 120f);
        ui.postDelayed(checkPace, PACE_CHECK_MS);
    }

    @Override
    protected void onPause() {
        resumed = false;
        ui.removeCallbacks(checkPace);
        camera.stop();
        platform.pause();
        glView.onPause();
        head.pause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        hands.close();
        camera.quit();
        paint.stop();
        platform.close();
        head.close();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration configuration) {
        super.onConfigurationChanged(configuration);
        renderer.displayRotation = rotationDegrees();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) setImmersiveSticky();
    }

    // ---- permissions ---------------------------------------------------------------------------

    /**
     * Everything at once and before the phone goes into the headset. Photos and songs are asked for
     * only once; the camera, without which nothing works, every time it is missing.
     */
    private void askPermissions(SharedPreferences memory) {
        List<String> wanted = new ArrayList<>();
        wanted.add(Manifest.permission.CAMERA);
        boolean askedForMedia = memory.getBoolean(ASKED_FOR_MEDIA, false);
        memory.edit().putBoolean(ASKED_FOR_MEDIA, true).apply();
        if (!askedForMedia && Build.VERSION.SDK_INT >= 33) {
            wanted.add(Manifest.permission.READ_MEDIA_IMAGES);
            wanted.add(Manifest.permission.READ_MEDIA_VIDEO);
            wanted.add(Manifest.permission.READ_MEDIA_AUDIO);
            if (Build.VERSION.SDK_INT >= 34) wanted.add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED);
        } else if (!askedForMedia) {
            wanted.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        }
        List<String> missing = new ArrayList<>();
        for (String permission : wanted) {
            if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) missing.add(permission);
        }
        if (!missing.isEmpty()) requestPermissions(missing.toArray(new String[0]), PERMISSIONS);
    }

    @Override
    public void onRequestPermissionsResult(int code, @NonNull String[] permissions, @NonNull int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        startCamera();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            camera.error = "Permita a câmera nas configurações do Android";
        }
    }

    // ---- camera and settings -------------------------------------------------------------------

    private void startCamera() {
        SurfaceTexture texture = cameraTexture;
        if (resumed && texture != null) camera.start(texture, world.settings.camera);
    }

    @Override
    public void onCameraTexture(SurfaceTexture texture) {
        cameraTexture = texture;
        ui.post(this::startCamera);
    }

    @Override
    public void onContextLost() {
        ui.post(this::recreate);
    }

    @Override
    public WebHost createWebHost(WebHost.Listener listener) {
        return new WebHost(this, listener);
    }

    @Override
    public void onSetting(String name, int value) {
        if (Settings.CAMERA.equals(name)) {
            ui.post(this::startCamera);
        } else if (Settings.DELEGATE.equals(name)) {
            hands.useGpu(value == 1);
        }
    }

    // ---- screen --------------------------------------------------------------------------------

    /** 120 pictures a second while the phone keeps up and stays cool, 60 otherwise. */
    private final Runnable checkPace = new Runnable() {
        @Override
        public void run() {
            int heat = 0;
            if (Build.VERSION.SDK_INT >= 29) {
                heat = getSystemService(PowerManager.class).getCurrentThermalStatus();
            }
            boolean hot = heat >= 2;
            camera.setCool(!hot);
            renderer.displayRotation = rotationDegrees();
            renderer.heat = heat == 0 ? "" : "calor " + heat;
            Display display = getWindowManager().getDefaultDisplay();
            float rate = display.getRefreshRate();
            renderer.periodNs = 1e9f / Math.max(30f, rate);
            boolean late = rate > 100f && renderer.frameNs > 1.3f * 1e9f / rate;
            // One late moment is a page loading; two in a row mean the phone cannot keep up.
            lateChecks = late ? lateChecks + 1 : 0;
            if (!slowed && (hot || lateChecks >= 2)) {
                slowed = true;
                setRefreshRate(60f);
            }
            ui.postDelayed(this, PACE_CHECK_MS);
        }
    };

    private void setRefreshRate(float wanted) {
        if (refreshRate == wanted) return;
        refreshRate = wanted;
        Display display = getWindowManager().getDefaultDisplay();
        Display.Mode now = display.getMode();
        Display.Mode best = now;
        for (Display.Mode mode : display.getSupportedModes()) {
            boolean sameSize = mode.getPhysicalWidth() == now.getPhysicalWidth()
                && mode.getPhysicalHeight() == now.getPhysicalHeight();
            if (sameSize && Math.abs(mode.getRefreshRate() - wanted) < Math.abs(best.getRefreshRate() - wanted)) {
                best = mode;
            }
        }
        WindowManager.LayoutParams window = getWindow().getAttributes();
        window.preferredDisplayModeId = best.getModeId();
        getWindow().setAttributes(window);
        renderer.periodNs = 1e9f / Math.max(30f, best.getRefreshRate());
        renderer.frameNs = renderer.periodNs;
        if (Build.VERSION.SDK_INT >= 30 && glView.getHolder().getSurface().isValid()) {
            glView.getHolder().getSurface().setFrameRate(best.getRefreshRate(), Surface.FRAME_RATE_COMPATIBILITY_DEFAULT);
        }
    }

    private int rotationDegrees() {
        switch (getWindowManager().getDefaultDisplay().getRotation()) {
            case Surface.ROTATION_90:
                return 90;
            case Surface.ROTATION_180:
                return 180;
            case Surface.ROTATION_270:
                return 270;
            default:
                return 0;
        }
    }

    private void setImmersiveSticky() {
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }
}
