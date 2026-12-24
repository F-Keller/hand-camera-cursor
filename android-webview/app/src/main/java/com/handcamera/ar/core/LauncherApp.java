package com.handcamera.ar.core;

/** The menu: one big tile per app. */
final class LauncherApp extends NativeApp {
    private static final int COLUMNS = 4;
    private final World world;

    LauncherApp(World world) {
        this.world = world;
    }

    private int rows() {
        return (Apps.menu().length + COLUMNS - 1) / COLUMNS;
    }

    @Override
    public void paint(Pen pen) {
        pen.clear(Theme.PETROL);
        Apps.Info[] apps = Apps.menu();
        float cellW = (width() - 32f) / COLUMNS;
        float cellH = (height() - 32f) / rows();
        float half = Math.min(cellW, cellH) * 0.29f;
        for (int i = 0; i < apps.length; i++) {
            float cx = 16f + cellW * (i % COLUMNS + 0.5f);
            float top = 16f + cellH * (i / COLUMNS);
            float cy = top + cellH * 0.41f;
            pen.round(cx - half, cy - half, cx + half, cy + half, half * 0.52f, apps[i].color);
            Icons.draw(pen, apps[i].kind, cx, cy, half * 0.58f, Theme.FOAM);
            if (world.isOpen(apps[i].kind)) {
                pen.round(cx - 16f, cy + half + 7f, cx + 16f, cy + half + 13f, 3f, Theme.FOAM);
            }
            pen.text(apps[i].title, cx, top + cellH * 0.90f, Theme.SMALL + 1f, Pen.MEDIUM, Pen.CENTER, Theme.FOAM);
        }
    }

    private int at(float x, float y) {
        int column = (int) Math.floor((x - 16f) / ((width() - 32f) / COLUMNS));
        int row = (int) Math.floor((y - 16f) / ((height() - 32f) / rows()));
        if (column < 0 || column >= COLUMNS || row < 0) return -1;
        int i = row * COLUMNS + column;
        return i < Apps.menu().length ? i : -1;
    }

    @Override
    public synchronized boolean target(float x, float y, float[] rect) {
        int i = at(x, y);
        if (i < 0) return false;
        float cellW = (width() - 32f) / COLUMNS;
        float cellH = (height() - 32f) / rows();
        rect[0] = 16f + cellW * (i % COLUMNS) + 5f;
        rect[1] = 16f + cellH * (i / COLUMNS) + 5f;
        rect[2] = rect[0] + cellW - 10f;
        rect[3] = rect[1] + cellH - 10f;
        rect[4] = 26f;
        return true;
    }

    @Override
    public synchronized void tap(float x, float y) {
        int i = at(x, y);
        if (i >= 0) world.launch(Apps.menu()[i].kind);
    }
}
