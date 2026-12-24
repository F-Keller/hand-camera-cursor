package com.handcamera.ar.core;

/** Symbols that the renderer draws by itself, side by side in one texture. White, tinted later. */
public final class IconSheet {
    private IconSheet() {}

    public static final int CELL = 96;
    public static final String[] NAMES = {"close", "back", "reload", "keyboard", "menu", "recenter"};
    public static final int WIDTH = CELL * NAMES.length;

    public static final int CLOSE = 0;
    public static final int BACK = 1;
    public static final int RELOAD = 2;
    public static final int KEYBOARD = 3;
    public static final int MENU = 4;
    public static final int RECENTER = 5;

    public static void paint(Pen pen) {
        pen.clear(0);
        for (int i = 0; i < NAMES.length; i++) {
            Icons.draw(pen, NAMES[i], CELL * (i + 0.5f), CELL * 0.5f, CELL * 0.40f, 0xFFFFFFFF);
        }
    }
}
