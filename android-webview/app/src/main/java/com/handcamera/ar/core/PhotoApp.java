package com.handcamera.ar.core;

/** One photo, as large as its window. Clicking the sides goes to the previous or next one. */
final class PhotoApp extends NativeApp {
    private final World world;
    private int index;
    private Object image;

    PhotoApp(World world) {
        this.world = world;
    }

    synchronized void show(int newIndex, Object preview) {
        index = newIndex;
        image = preview;
        invalidate();
    }

    synchronized void sharper(int forIndex, Object full) {
        if (forIndex != index || full == null) return;
        image = full;
        invalidate();
    }

    @Override
    public void paint(Pen pen) {
        pen.clear(Theme.INK);
        if (image != null) {
            pen.image(image, 0f, 0f, width(), height(), 0f, false);
        } else {
            pen.text("Abrindo a foto", width() / 2f, height() / 2f, Theme.BODY, Pen.MEDIUM, Pen.CENTER, Theme.MIST);
        }
        int count = world.library().photoNames.length;
        if (index > 0) side(pen, 44f, "back");
        if (index < count - 1) side(pen, width() - 44f, "forward");
        Library lib = world.library();
        if (index < lib.isVideo.length && lib.isVideo[index]) {
            pen.round(width() / 2f - 190f, height() - 62f, width() / 2f + 190f, height() - 16f, 23f, Theme.alpha(Theme.INK, 0.8f));
            pen.text("Prévia do vídeo", width() / 2f, height() - 30f, Theme.SMALL, Pen.MEDIUM, Pen.CENTER, Theme.FOAM);
        }
    }

    private void side(Pen pen, float x, String icon) {
        pen.circle(x, height() / 2f, 32f, Theme.alpha(Theme.INK, 0.6f));
        Icons.draw(pen, icon, x, height() / 2f, 24f, Theme.FOAM);
    }

    private int step(float x) {
        if (x < width() * 0.3f && index > 0) return -1;
        if (x > width() * 0.7f && index < world.library().photoNames.length - 1) return 1;
        return 0;
    }

    @Override
    public synchronized boolean target(float x, float y, float[] rect) {
        int step = step(x);
        if (step == 0) return false;
        float cx = step < 0 ? 44f : width() - 44f;
        rect[0] = cx - 34f;
        rect[1] = height() / 2f - 34f;
        rect[2] = cx + 34f;
        rect[3] = height() / 2f + 34f;
        rect[4] = 34f;
        return true;
    }

    @Override
    public synchronized void tap(float x, float y) {
        int step = step(x);
        if (step != 0) world.openPhoto(index + step);
    }
}
