package com.handcamera.ar.core;

/** Paints the keyboard. Highlights are drawn live over it, so this only runs when labels change. */
public final class KeyboardPainter {
    private KeyboardPainter() {}

    public static final int WIDTH = 1068;
    public static final int HEIGHT = 512;

    public static void paint(Pen pen, Keyboard.Key[] keys, Keyboard.Key[] variants, Keyboard.Key hide,
        int page, boolean capsLock, String echo) {
        pen.clear(0);
        pen.round(0f, 0f, WIDTH, HEIGHT, 26f, Theme.PETROL);
        paintEcho(pen, echo);
        for (Keyboard.Key key : variants) {
            if (key == null) continue;
            box(pen, key, Theme.SLATE, 5f);
            pen.text(key.label, key.centreU() * WIDTH, key.centreV() * HEIGHT + 12f,
                key.label.length() > 1 ? 27f : 36f, Pen.MEDIUM, Pen.CENTER, Theme.FOAM);
        }
        Icons.draw(pen, "hide", hide.centreU() * WIDTH, hide.centreV() * HEIGHT, 24f, Theme.MIST);
        for (Keyboard.Key key : keys) paintKey(pen, key, page, capsLock);
    }

    private static void paintEcho(Pen pen, String echo) {
        float top = Keyboard.STRIP * HEIGHT * 0.14f;
        float bottom = Keyboard.STRIP * HEIGHT * 0.86f;
        float right = WIDTH * 0.505f;
        pen.round(16f, top, right, bottom, 18f, Theme.INK);
        float size = 34f;
        float baseline = (top + bottom) / 2f + 12f;
        String text = echo == null ? "" : echo.replace('\n', ' ');
        float room = right - 16f - 44f;
        int from = 0;
        while (from < text.length() && pen.textWidth(text.substring(from), size, Pen.REGULAR) > room) {
            from = text.offsetByCodePoints(from, 1);
        }
        String shown = text.substring(from);
        pen.text(shown, 34f, baseline, size, Pen.REGULAR, Pen.LEFT, Theme.FOAM);
        float caret = 34f + pen.textWidth(shown, size, Pen.REGULAR) + 4f;
        pen.round(caret, baseline - 31f, caret + 5f, baseline + 8f, 2.5f, Theme.FOAM);
    }

    private static void paintKey(Pen pen, Keyboard.Key key, int page, boolean capsLock) {
        float x = key.centreU() * WIDTH;
        float y = key.centreV() * HEIGHT;
        boolean letter = key.kind == Keyboard.TEXT || key.kind == Keyboard.SPACE;
        box(pen, key, letter ? Theme.SLATE : Theme.SLATE_LIGHT, 5f);
        switch (key.kind) {
            case Keyboard.SHIFT: {
                boolean on = page == Keyboard.PAGE_UPPER;
                Icons.draw(pen, "shift", x, y - (capsLock ? 6f : 0f), 25f, on ? Theme.FOAM : Theme.MIST);
                if (capsLock) pen.round(x - 18f, y + 22f, x + 18f, y + 28f, 3f, Theme.FOAM);
                break;
            }
            case Keyboard.BACKSPACE:
                Icons.draw(pen, "backspace", x, y, 27f, Theme.FOAM);
                break;
            case Keyboard.ENTER:
                Icons.draw(pen, "enter", x, y, 28f, Theme.FOAM);
                break;
            case Keyboard.SPACE:
                pen.text(key.label, x, y + 10f, 28f, Pen.REGULAR, Pen.CENTER, Theme.MIST);
                break;
            case Keyboard.PAGE:
                pen.text(key.label, x, y + 11f, 32f, Pen.MEDIUM, Pen.CENTER, Theme.FOAM);
                break;
            default:
                pen.text(key.label, x, y + 16f, 46f, Pen.MEDIUM, Pen.CENTER, Theme.FOAM);
                break;
        }
    }

    private static void box(Pen pen, Keyboard.Key key, int color, float inset) {
        pen.round(key.left * WIDTH + inset, key.top * HEIGHT + inset, key.right * WIDTH - inset,
            key.bottom * HEIGHT - inset, 14f, color);
    }
}
