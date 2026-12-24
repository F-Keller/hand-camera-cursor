package com.handcamera.ar.core;

/** What a web window shows while its page is still on the way: the app's own symbol and name. */
public final class CoverPainter {
    private CoverPainter() {}

    public static final int WIDTH = 360;
    public static final int HEIGHT = 260;
    /** Centre of the symbol, from the top. */
    static final float SYMBOL_Y = 100f;
    private static final float SYMBOL = 52f;

    public static void paint(Pen pen, String kind, String title) {
        pen.clear(0);
        Apps.Info app = Apps.find(kind);
        float x = WIDTH / 2f;
        pen.round(x - SYMBOL, SYMBOL_Y - SYMBOL, x + SYMBOL, SYMBOL_Y + SYMBOL, SYMBOL * 0.52f,
            app == null ? Theme.SLATE : app.color);
        Icons.draw(pen, kind, x, SYMBOL_Y, SYMBOL * 0.58f, Theme.FOAM);
        pen.text(title, x, HEIGHT - 26f, Theme.BODY, Pen.MEDIUM, Pen.CENTER, Theme.FOAM);
    }
}
