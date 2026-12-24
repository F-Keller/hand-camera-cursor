package com.handcamera.ar;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.TotalCaptureResult;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;
import android.util.Range;
import android.util.Size;
import android.util.SizeF;
import android.view.Surface;

import androidx.annotation.NonNull;

import java.util.Collections;

/**
 * Streams the back camera into a texture and says exactly when each picture was taken and how much
 * of the world it covers. That is what lets the room stay still when the head turns.
 */
final class CameraFeed {
    private static final String TAG = "HandCameraFeed";
    /** Above this sensitivity 60 pictures a second are too dark: 30 let twice the light in. */
    private static final int DARK_ISO = 1600;
    private static final int BRIGHT_ISO = 640;
    private static final long RETRY_MS = 1200L;

    private final Context context;
    private final HandlerThread thread = new HandlerThread("camera", Process.THREAD_PRIORITY_DISPLAY);
    private final Handler handler;

    // Camera thread.
    private SurfaceTexture texture;
    private boolean wanted;
    private boolean opening;
    private int choice;
    private CameraDevice device;
    private CameraCaptureSession session;
    private CaptureRequest.Builder request;
    private Surface surface;
    private Range<Integer> fast;
    private Range<Integer> steady;
    private boolean runningFast;
    private int darkFrames;
    private int brightFrames;

    private volatile boolean cool = true;
    /** Half size of the picture in the headset, in tan units. */
    volatile float tanX = 0.68f;
    volatile float tanY = 0.51f;
    /** From the start of the exposure to the middle of the picture. */
    volatile long middleNs = 15_000_000L;
    volatile int fps = 30;
    volatile String error;

    CameraFeed(Context context) {
        this.context = context;
        thread.start();
        handler = new Handler(thread.getLooper());
    }

    /** Starts streaming, now or as soon as there is a texture. */
    void start(SurfaceTexture target, int cameraChoice) {
        handler.post(() -> {
            boolean changed = target != texture || cameraChoice != choice;
            if (changed) closeNow();
            texture = target;
            choice = cameraChoice;
            wanted = true;
            openNow();
        });
    }

    void stop() {
        handler.post(() -> {
            wanted = false;
            closeNow();
        });
    }

    void quit() {
        stop();
        thread.quitSafely();
    }

    /** False when the phone is hot: 30 pictures a second are enough then. */
    void setCool(boolean value) {
        cool = value;
    }

    /**
     * When a picture was taken, on the System.nanoTime() clock.
     *
     * <p>Depending on the phone the texture time comes from the clock that stops in deep sleep or
     * from the one that does not; the right one is the one that makes the picture a bit old.
     */
    long captureTime(long textureNs) {
        long mono = System.nanoTime();
        long ageMono = mono - textureNs;
        long ageBoot = SystemClock.elapsedRealtimeNanos() - textureNs;
        long age;
        if (plausible(ageMono)) {
            age = ageMono;
        } else if (plausible(ageBoot)) {
            age = ageBoot;
        } else {
            age = 60_000_000L;
        }
        return mono - age + middleNs;
    }

    private static boolean plausible(long ageNs) {
        return ageNs > -5_000_000L && ageNs < 400_000_000L;
    }

    @SuppressLint("MissingPermission")
    private void openNow() {
        if (!wanted || opening || device != null || texture == null) return;
        if (context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        CameraManager manager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
        try {
            String id = chooseCamera(manager, choice == 1);
            if (id == null) {
                error = "Câmera traseira não encontrada";
                return;
            }
            opening = true;
            int openedChoice = choice;
            CameraCharacteristics info = manager.getCameraCharacteristics(id);
            manager.openCamera(id, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(@NonNull CameraDevice camera) {
                    opening = false;
                    if (!wanted || choice != openedChoice) {
                        camera.close();
                        openNow();
                        return;
                    }
                    device = camera;
                    configure(camera, info);
                }

                @Override
                public void onDisconnected(@NonNull CameraDevice camera) {
                    lost(camera);
                }

                @Override
                public void onError(@NonNull CameraDevice camera, int code) {
                    Log.w(TAG, "camera error " + code);
                    lost(camera);
                }
            }, handler);
        } catch (CameraAccessException | IllegalArgumentException | SecurityException e) {
            opening = false;
            Log.w(TAG, "cannot open camera", e);
            retry();
        }
    }

    /** Another app took the camera or the service restarted: try again while we are on screen. */
    private void lost(CameraDevice camera) {
        opening = false;
        camera.close();
        if (camera == device || device == null) {
            device = null;
            session = null;
            releaseSurface();
        }
        retry();
    }

    private void retry() {
        if (wanted) handler.postDelayed(this::openNow, RETRY_MS);
    }

    private void closeNow() {
        if (session != null) session.close();
        session = null;
        if (device != null) device.close();
        device = null;
        request = null;
        releaseSurface();
    }

    private void releaseSurface() {
        if (surface != null) surface.release();
        surface = null;
    }

    /** The main camera, or the one that sees the most when the wide one is asked for. */
    private static String chooseCamera(CameraManager manager, boolean wide) throws CameraAccessException {
        String main = null;
        String widest = null;
        double widestTan = 0;
        for (String id : manager.getCameraIdList()) {
            CameraCharacteristics info = manager.getCameraCharacteristics(id);
            Integer facing = info.get(CameraCharacteristics.LENS_FACING);
            if (facing == null || facing != CameraMetadata.LENS_FACING_BACK) continue;
            if (info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) == null) continue;
            if (main == null) main = id;
            SizeF sensor = info.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
            float[] focal = info.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
            if (sensor == null || focal == null || focal.length == 0) continue;
            double tan = sensor.getWidth() / 2.0 / focal[0];
            if (tan > widestTan) {
                widestTan = tan;
                widest = id;
            }
        }
        return wide && widest != null ? widest : main;
    }

    private void configure(CameraDevice camera, CameraCharacteristics info) {
        StreamConfigurationMap map = info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        Size size = chooseSize(map);
        measureView(info, size);
        chooseRates(info, map, size);
        texture.setDefaultBufferSize(size.getWidth(), size.getHeight());
        surface = new Surface(texture);
        try {
            request = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
            request.addTarget(surface);
            applySettings(info);
            camera.createCaptureSession(Collections.singletonList(surface), new CameraCaptureSession.StateCallback() {
                @Override
                public void onConfigured(@NonNull CameraCaptureSession configured) {
                    if (device != camera || !wanted) return;
                    session = configured;
                    error = null;
                    repeat(fast != null && cool);
                }

                @Override
                public void onConfigureFailed(@NonNull CameraCaptureSession failed) {
                    Log.w(TAG, "camera session failed");
                    closeNow();
                    retry();
                }
            }, handler);
            Log.i(TAG, "camera " + camera.getId() + " " + size + " tan " + tanX + "x" + tanY + " fast " + fast);
        } catch (CameraAccessException | IllegalStateException | IllegalArgumentException e) {
            Log.w(TAG, "cannot configure camera", e);
            closeNow();
            retry();
        }
    }

    /** 4:3 uses the whole sensor, so it sees the most; about 1080 lines match what the lens shows. */
    private static Size chooseSize(StreamConfigurationMap map) {
        Size best = null;
        double bestCost = Double.MAX_VALUE;
        for (Size s : map.getOutputSizes(SurfaceTexture.class)) {
            double ratio = (double) s.getWidth() / s.getHeight();
            double cost = Math.abs(ratio - 4.0 / 3.0) * 6.0 + Math.abs(Math.log(s.getHeight() / 1080.0)) * 2.0;
            if (s.getHeight() < 700) cost += 2.0;
            if (cost < bestCost) {
                bestCost = cost;
                best = s;
            }
        }
        return best;
    }

    private void measureView(CameraCharacteristics info, Size size) {
        SizeF physical = info.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
        Size pixels = info.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE);
        Rect active = info.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
        float[] focal = info.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
        if (physical == null || pixels == null || active == null || focal == null || focal.length == 0) return;
        float width = physical.getWidth() * active.width() / pixels.getWidth();
        float height = physical.getHeight() * active.height() / pixels.getHeight();
        float shape = (float) size.getWidth() / size.getHeight();
        // The picture is the largest centred cut of the sensor with that shape.
        if (width / height > shape) {
            width = height * shape;
        } else {
            height = width / shape;
        }
        float longTan = width / 2f / focal[0];
        float shortTan = height / 2f / focal[0];
        if (longTan < 0.35f || longTan > 1.8f) return;
        Integer turn = info.get(CameraCharacteristics.SENSOR_ORIENTATION);
        boolean longSideAcross = turn == null || turn % 180 == 90;
        tanX = longSideAcross ? longTan : shortTan;
        tanY = longSideAcross ? shortTan : longTan;
    }

    private void chooseRates(CameraCharacteristics info, StreamConfigurationMap map, Size size) {
        fast = null;
        steady = null;
        Range<Integer>[] ranges = info.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
        if (ranges == null) return;
        long shortest = map.getOutputMinFrameDuration(SurfaceTexture.class, size);
        boolean canRunFast = shortest > 0 && shortest <= 17_000_000L;
        for (Range<Integer> r : ranges) {
            if (r.getUpper() == 30 && (steady == null || r.getLower() > steady.getLower())) steady = r;
            if (canRunFast && r.getUpper() == 60 && (fast == null || r.getLower() > fast.getLower())) fast = r;
        }
    }

    private void applySettings(CameraCharacteristics info) {
        request.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO);
        request.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON);
        // Stabilisation shifts the picture behind our back and adds delay.
        request.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
            CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF);
        if (has(info.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION),
            CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_OFF)) {
            request.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_OFF);
        }
        if (has(info.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES),
            CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO)) {
            request.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
        }
        if (has(info.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES),
            CameraMetadata.NOISE_REDUCTION_MODE_FAST)) {
            request.set(CaptureRequest.NOISE_REDUCTION_MODE, CameraMetadata.NOISE_REDUCTION_MODE_FAST);
        }
        if (has(info.get(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES), CameraMetadata.EDGE_MODE_FAST)) {
            request.set(CaptureRequest.EDGE_MODE, CameraMetadata.EDGE_MODE_FAST);
        }
    }

    private static boolean has(int[] modes, int wanted) {
        if (modes == null) return false;
        for (int mode : modes) if (mode == wanted) return true;
        return false;
    }

    private void repeat(boolean runFast) {
        if (session == null || request == null) return;
        Range<Integer> rate = runFast ? fast : steady;
        if (rate != null) request.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, rate);
        runningFast = runFast;
        darkFrames = 0;
        brightFrames = 0;
        fps = runFast ? 60 : 30;
        try {
            session.setRepeatingRequest(request.build(), watch, handler);
        } catch (CameraAccessException | IllegalStateException e) {
            Log.w(TAG, "cannot stream", e);
        }
    }

    /** Learns the exposure of each picture and picks the rate that the light allows. */
    private final CameraCaptureSession.CaptureCallback watch = new CameraCaptureSession.CaptureCallback() {
        @Override
        public void onCaptureCompleted(@NonNull CameraCaptureSession from, @NonNull CaptureRequest done,
            @NonNull TotalCaptureResult result) {
            Long exposure = result.get(CaptureResult.SENSOR_EXPOSURE_TIME);
            Long skew = result.get(CaptureResult.SENSOR_ROLLING_SHUTTER_SKEW);
            if (exposure != null) {
                long total = exposure + (skew == null ? 16_000_000L : skew);
                middleNs = Math.min(total / 2, 30_000_000L);
            }
            if (fast == null || from != session) return;
            Integer iso = result.get(CaptureResult.SENSOR_SENSITIVITY);
            if (iso == null) return;
            if (runningFast) {
                darkFrames = iso > DARK_ISO ? darkFrames + 1 : 0;
                if (darkFrames > 90 || !cool) repeat(false);
            } else {
                brightFrames = iso < BRIGHT_ISO ? brightFrames + 1 : 0;
                if (brightFrames > 90 && cool) repeat(true);
            }
        }
    };
}
