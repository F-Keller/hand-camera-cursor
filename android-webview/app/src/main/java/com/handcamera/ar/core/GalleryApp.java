package com.handcamera.ar.core;

/** Grid with the newest photos and videos of the phone. */
final class GalleryApp extends ScrollApp {
    private static final float HEADER = 74f;
    private static final float GAP = 12f;
    private final World world;

    GalleryApp(World world) {
        this.world = world;
    }

    private int columns() {
        return Math.max(2, Math.round(width() / 250f));
    }

    private float cell() {
        return (width() - 2f * Theme.PAD - GAP * (columns() - 1)) / columns();
    }

    private float cellHeight() {
        return cell() * 0.78f;
    }

    @Override
    protected float contentHeight() {
        int n = world.library().photoNames.length;
        int rows = (n + columns() - 1) / columns();
        return HEADER + rows * (cellHeight() + GAP) + Theme.PAD;
    }

    @Override
    public void paint(Pen pen) {
        Library lib = world.library();
        pen.clear(Theme.PETROL);
        if (lib.photoState != Library.READY || lib.photoNames.length == 0) {
            paintEmpty(pen, lib);
            return;
        }
        pen.text("Galeria", Theme.PAD, 50f - offset, Theme.TITLE, Pen.BOLD, Pen.LEFT, Theme.FOAM);
        for (int i = 0; i < lib.photoNames.length; i++) {
            float left = Theme.PAD + (i % columns()) * (cell() + GAP);
            float top = HEADER + (i / columns()) * (cellHeight() + GAP) - offset;
            float bottom = top + cellHeight();
            if (bottom < 0f || top > height()) continue;
            Object image = lib.thumbnails[i];
            if (image != null) {
                pen.image(image, left, top, left + cell(), bottom, 14f, true);
            } else {
                pen.round(left, top, left + cell(), bottom, 14f, Theme.SLATE);
                Icons.draw(pen, "gallery", left + cell() / 2f, (top + bottom) / 2f, 26f, Theme.alpha(Theme.MIST, 0.6f));
            }
            if (lib.isVideo[i]) {
                pen.circle(left + 34f, bottom - 34f, 22f, Theme.alpha(Theme.INK, 0.75f));
                Icons.draw(pen, "play", left + 36f, bottom - 34f, 13f, Theme.FOAM);
            }
        }
        paintScrollMark(pen);
    }

    private void paintEmpty(Pen pen, Library lib) {
        String title;
        String hint;
        if (lib.photoState == Library.NO_PERMISSION) {
            title = "Sem acesso às fotos";
            hint = "Permita fotos e músicas nas configurações do Android.";
        } else if (lib.photoState == Library.READY) {
            title = "Nenhuma foto no celular";
            hint = "As fotos novas aparecem aqui sozinhas.";
        } else {
            title = "Procurando suas fotos";
            hint = "Isso leva alguns segundos.";
        }
        float y = height() / 2f;
        Icons.draw(pen, "gallery", width() / 2f, y - 78f, 46f, Theme.MIST);
        pen.text(title, width() / 2f, y + 14f, Theme.TITLE, Pen.BOLD, Pen.CENTER, Theme.FOAM);
        pen.text(Theme.fit(pen, hint, Theme.SMALL, Pen.REGULAR, width() - 2f * Theme.PAD),
            width() / 2f, y + 58f, Theme.SMALL, Pen.REGULAR, Pen.CENTER, Theme.MIST);
    }

    private int at(float x, float y) {
        float fx = x - Theme.PAD;
        float fy = y + offset - HEADER;
        if (fx < 0f || fy < 0f) return -1;
        int column = (int) (fx / (cell() + GAP));
        if (column >= columns()) return -1;
        int i = (int) (fy / (cellHeight() + GAP)) * columns() + column;
        return i < world.library().photoNames.length ? i : -1;
    }

    @Override
    public synchronized boolean target(float x, float y, float[] rect) {
        int i = at(x, y);
        if (i < 0) return false;
        rect[0] = Theme.PAD + (i % columns()) * (cell() + GAP);
        rect[1] = HEADER + (i / columns()) * (cellHeight() + GAP) - offset;
        rect[2] = rect[0] + cell();
        rect[3] = rect[1] + cellHeight();
        rect[4] = 14f;
        return true;
    }

    @Override
    public synchronized void tap(float x, float y) {
        int i = at(x, y);
        if (i >= 0) world.openPhoto(i);
    }
}
