package com.handcamera.ar.core;

/**
 * Colours and sizes of the interface.
 *
 * <p>Surfaces are a cool petrol blue because everything here is touched by real, warm-coloured
 * hands: they stand out in front of the windows. Sunflower yellow belongs to the pinch alone, so it
 * always means "you are holding this". Sizes assume about 13 pixels per degree through the lens,
 * where anything under 22 texture pixels stops being readable.
 */
public final class Theme {
    private Theme() {}

    public static final int PETROL = 0xFF12303A;
    public static final int SLATE = 0xFF1F4653;
    public static final int SLATE_LIGHT = 0xFF2E5E6D;
    public static final int FOAM = 0xFFEAF5F2;
    public static final int MIST = 0xFFA5C4C7;
    public static final int SUNFLOWER = 0xFFFFC940;
    public static final int CORAL = 0xFFFF7A66;
    public static final int INK = 0xFF0B2027;

    public static final float TITLE = 32f;
    public static final float BODY = 27f;
    public static final float SMALL = 23f;
    public static final float PAD = 28f;
    public static final float WINDOW_RADIUS = 0.022f;

    public static int alpha(int argb, float alpha) {
        int a = Math.round(((argb >>> 24) & 0xFF) * Geo.clamp(alpha, 0f, 1f));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    /** Cuts text to fit, adding an ellipsis. */
    static String fit(Pen pen, String text, float size, int weight, float room) {
        if (text == null) return "";
        if (pen.textWidth(text, size, weight) <= room) return text;
        int lo = 0;
        int hi = text.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (pen.textWidth(text.substring(0, mid) + "…", size, weight) <= room) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        return text.substring(0, lo).trim() + "…";
    }
}
