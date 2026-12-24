package com.handcamera.ar.core;

/**
 * Content drawn by the app itself instead of a web page.
 *
 * <p>Input arrives on the GL thread and painting happens on a worker, so both lock the instance.
 */
public abstract class NativeApp {
    private int width = 720;
    private int height = 600;
    private volatile int version = 1;

    public final int width() {
        return width;
    }

    public final int height() {
        return height;
    }

    /** Grows when the picture is out of date. */
    public final int version() {
        return version;
    }

    public final void invalidate() {
        version++;
    }

    public final synchronized void resize(int newWidth, int newHeight) {
        if (newWidth == width && newHeight == height) return;
        width = newWidth;
        height = newHeight;
        onResized();
        invalidate();
    }

    protected void onResized() {}

    /** Called with the lock held. */
    public abstract void paint(Pen pen);

    /** Fills {@code rect} (l, t, r, b, corner radius) with what a click at the point would hit. */
    public synchronized boolean target(float x, float y, float[] rect) {
        return false;
    }

    public synchronized void tap(float x, float y) {}

    /** Content follows the fingers: positive moves it down. */
    public synchronized void scroll(float dy) {}

    /** Called every frame while visible; for momentum and time-driven changes. */
    public synchronized void tick(float dt, boolean held) {}

    /** True when the on-screen keyboard can type into it. */
    public boolean acceptsText() {
        return false;
    }

    public synchronized void insert(String text) {}

    public synchronized void backspace() {}

    /** Last part of what was typed, for the strip above the keys. */
    public synchronized String typedText() {
        return "";
    }
}
