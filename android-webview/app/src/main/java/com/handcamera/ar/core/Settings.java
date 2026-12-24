package com.handcamera.ar.core;

/** User choices. Kept in memory here; the platform persists them by name. */
public final class Settings {
    public static final String TAP = "tap";
    public static final String PINCH = "pinch";
    public static final String CAMERA = "camera";
    public static final String LENS_GAP = "lens_gap";
    public static final String LENS_SIZE = "lens_size";
    public static final String DELEGATE = "delegate";
    public static final String STATS = "stats";

    /** 0 light, 1 medium, 2 firm. */
    public volatile int tap = 1;
    public volatile int pinch = 1;
    /** 0 main camera, 1 wide camera. */
    public volatile int camera;
    /** Steps of 0.5 mm added to the distance between the two pictures. */
    public volatile int lensGap;
    /** Steps of 2% on the size of each picture. */
    public volatile int lensSize;
    /** 0 CPU, 1 GPU. */
    public volatile int delegate;
    public volatile int stats;

    /** Scale on the movement a tap needs. */
    public float tapThreshold() {
        return tap == 0 ? 0.72f : (tap == 2 ? 1.35f : 1f);
    }

    /** Scale on the finger gap that counts as a pinch. */
    public float pinchEase() {
        return pinch == 0 ? 1.18f : (pinch == 2 ? 0.84f : 1f);
    }

    public int get(String name) {
        switch (name) {
            case TAP: return tap;
            case PINCH: return pinch;
            case CAMERA: return camera;
            case LENS_GAP: return lensGap;
            case LENS_SIZE: return lensSize;
            case DELEGATE: return delegate;
            case STATS: return stats;
            default: return 0;
        }
    }

    public void set(String name, int value) {
        switch (name) {
            case TAP: tap = limit(value, 0, 2); break;
            case PINCH: pinch = limit(value, 0, 2); break;
            case CAMERA: camera = limit(value, 0, 1); break;
            case LENS_GAP: lensGap = limit(value, -12, 12); break;
            case LENS_SIZE: lensSize = limit(value, -8, 6); break;
            case DELEGATE: delegate = limit(value, 0, 1); break;
            case STATS: stats = limit(value, 0, 1); break;
            default: break;
        }
    }

    public static String[] names() {
        return new String[] {TAP, PINCH, CAMERA, LENS_GAP, LENS_SIZE, DELEGATE, STATS};
    }

    private static int limit(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
