package com.handcamera.ar.core;

/** Short messages and the measurements line that float in front of the user. */
public final class NoticePainter {
    private NoticePainter() {}

    public static final int HEIGHT = 76;
    private static final float SIDE = 36f;

    public static float width(Pen pen, String text) {
        return pen.textWidth(text, Theme.BODY, Pen.MEDIUM) + 2f * SIDE;
    }

    /** The same line without the pill behind it. */
    public static void paintPlain(Pen pen, String text, int width) {
        pen.clear(0);
        pen.text(text, width / 2f, HEIGHT / 2f + 10f, Theme.BODY, Pen.MEDIUM, Pen.CENTER, Theme.FOAM);
    }

    public static void paint(Pen pen, String text, int width) {
        pen.clear(0);
        pen.round(0f, 0f, width, HEIGHT, HEIGHT / 2f, Theme.PETROL);
        pen.text(text, width / 2f, HEIGHT / 2f + 10f, Theme.BODY, Pen.MEDIUM, Pen.CENTER, Theme.FOAM);
    }
}
