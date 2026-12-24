package com.handcamera.ar.core;

/** Pictograms made of a few thick shapes, so they survive the resolution of the headset. */
public final class Icons {
    private Icons() {}

    /** Draws an icon centred at (x, y); {@code s} is half its size. */
    public static void draw(Pen p, String name, float x, float y, float s, int color) {
        float w = s * 0.24f;
        switch (name) {
            case "youtube":
            case "play":
                p.polygon(new float[] {x - s * 0.55f, y - s * 0.75f, x + s * 0.80f, y, x - s * 0.55f, y + s * 0.75f}, color);
                break;
            case "pause":
                p.round(x - s * 0.62f, y - s * 0.75f, x - s * 0.16f, y + s * 0.75f, s * 0.12f, color);
                p.round(x + s * 0.16f, y - s * 0.75f, x + s * 0.62f, y + s * 0.75f, s * 0.12f, color);
                break;
            case "google":
                p.ring(x - s * 0.15f, y - s * 0.15f, s * 0.55f, w, color);
                p.line(x + s * 0.28f, y + s * 0.28f, x + s * 0.75f, y + s * 0.75f, w * 1.15f, color);
                break;
            case "spotify":
                p.ring(x, y, s * 0.78f, w * 0.8f, color);
                p.circle(x, y, s * 0.24f, color);
                break;
            case "meet":
                p.round(x - s * 0.85f, y - s * 0.55f, x + s * 0.30f, y + s * 0.55f, s * 0.2f, color);
                p.polygon(new float[] {x + s * 0.42f, y - s * 0.10f, x + s * 0.88f, y - s * 0.50f,
                    x + s * 0.88f, y + s * 0.50f, x + s * 0.42f, y + s * 0.10f}, color);
                break;
            case "tiktok":
                p.roundStroke(x - s * 0.48f, y - s * 0.85f, x + s * 0.48f, y + s * 0.85f, s * 0.2f, w * 0.8f, color);
                p.polygon(new float[] {x - s * 0.16f, y - s * 0.32f, x + s * 0.30f, y, x - s * 0.16f, y + s * 0.32f}, color);
                break;
            case "whatsapp":
                p.round(x - s * 0.82f, y - s * 0.70f, x + s * 0.82f, y + s * 0.42f, s * 0.38f, color);
                p.polygon(new float[] {x - s * 0.55f, y + s * 0.25f, x - s * 0.05f, y + s * 0.38f, x - s * 0.62f, y + s * 0.88f}, color);
                break;
            case "gallery":
                p.roundStroke(x - s * 0.85f, y - s * 0.68f, x + s * 0.85f, y + s * 0.68f, s * 0.2f, w * 0.8f, color);
                p.circle(x + s * 0.38f, y - s * 0.24f, s * 0.15f, color);
                p.polygon(new float[] {x - s * 0.66f, y + s * 0.50f, x - s * 0.18f, y - s * 0.20f, x + s * 0.12f, y + s * 0.18f,
                    x + s * 0.30f, y, x + s * 0.68f, y + s * 0.50f}, color);
                break;
            case "music":
                p.line(x - s * 0.32f, y + s * 0.55f, x - s * 0.32f, y - s * 0.62f, w * 0.8f, color);
                p.line(x + s * 0.52f, y + s * 0.35f, x + s * 0.52f, y - s * 0.80f, w * 0.8f, color);
                p.line(x - s * 0.32f, y - s * 0.62f, x + s * 0.52f, y - s * 0.80f, w * 1.2f, color);
                p.circle(x - s * 0.52f, y + s * 0.55f, s * 0.28f, color);
                p.circle(x + s * 0.32f, y + s * 0.36f, s * 0.28f, color);
                break;
            case "notes":
                p.line(x - s * 0.7f, y - s * 0.5f, x + s * 0.7f, y - s * 0.5f, w * 0.85f, color);
                p.line(x - s * 0.7f, y, x + s * 0.7f, y, w * 0.85f, color);
                p.line(x - s * 0.7f, y + s * 0.5f, x + s * 0.1f, y + s * 0.5f, w * 0.85f, color);
                break;
            case "help":
                hand(p, x, y, s, color);
                break;
            case "settings":
                slider(p, x, y - s * 0.52f, s, 0.35f, w, color);
                slider(p, x, y, s, -0.35f, w, color);
                slider(p, x, y + s * 0.52f, s, 0.10f, w, color);
                break;
            case "recenter":
                p.ring(x, y, s * 0.55f, w * 0.8f, color);
                p.circle(x, y, s * 0.16f, color);
                p.line(x, y - s * 0.9f, x, y - s * 0.6f, w * 0.8f, color);
                p.line(x, y + s * 0.9f, x, y + s * 0.6f, w * 0.8f, color);
                p.line(x - s * 0.9f, y, x - s * 0.6f, y, w * 0.8f, color);
                p.line(x + s * 0.9f, y, x + s * 0.6f, y, w * 0.8f, color);
                break;
            case "menu":
                for (int i = 0; i < 4; i++) {
                    float cx = x + (i % 2 == 0 ? -0.42f : 0.42f) * s;
                    float cy = y + (i < 2 ? -0.42f : 0.42f) * s;
                    p.round(cx - s * 0.28f, cy - s * 0.28f, cx + s * 0.28f, cy + s * 0.28f, s * 0.1f, color);
                }
                break;
            case "close":
                p.line(x - s * 0.5f, y - s * 0.5f, x + s * 0.5f, y + s * 0.5f, w, color);
                p.line(x - s * 0.5f, y + s * 0.5f, x + s * 0.5f, y - s * 0.5f, w, color);
                break;
            case "back":
                p.line(x + s * 0.28f, y - s * 0.6f, x - s * 0.34f, y, w, color);
                p.line(x - s * 0.34f, y, x + s * 0.28f, y + s * 0.6f, w, color);
                break;
            case "forward":
                p.line(x - s * 0.28f, y - s * 0.6f, x + s * 0.34f, y, w, color);
                p.line(x + s * 0.34f, y, x - s * 0.28f, y + s * 0.6f, w, color);
                break;
            case "reload":
                p.ring(x, y, s * 0.56f, w * 0.9f, color);
                p.polygon(new float[] {x + s * 0.16f, y - s * 0.16f, x + s * 0.98f, y - s * 0.16f, x + s * 0.57f, y + s * 0.38f}, color);
                break;
            case "keyboard":
                p.roundStroke(x - s * 0.92f, y - s * 0.58f, x + s * 0.92f, y + s * 0.58f, s * 0.18f, w * 0.7f, color);
                for (int i = -1; i <= 1; i++) p.circle(x + i * s * 0.45f, y - s * 0.16f, s * 0.12f, color);
                p.line(x - s * 0.40f, y + s * 0.24f, x + s * 0.40f, y + s * 0.24f, w * 0.7f, color);
                break;
            case "hide":
                p.line(x - s * 0.62f, y - s * 0.28f, x, y + s * 0.34f, w, color);
                p.line(x, y + s * 0.34f, x + s * 0.62f, y - s * 0.28f, w, color);
                break;
            case "shift":
                p.polygon(new float[] {x, y - s * 0.80f, x + s * 0.80f, y + s * 0.05f, x + s * 0.34f, y + s * 0.05f,
                    x + s * 0.34f, y + s * 0.70f, x - s * 0.34f, y + s * 0.70f, x - s * 0.34f, y + s * 0.05f,
                    x - s * 0.80f, y + s * 0.05f}, color);
                break;
            case "backspace":
                p.polygon(new float[] {x - s, y, x - s * 0.42f, y - s * 0.62f, x + s * 0.95f, y - s * 0.62f,
                    x + s * 0.95f, y + s * 0.62f, x - s * 0.42f, y + s * 0.62f}, color);
                p.line(x + s * 0.02f, y - s * 0.24f, x + s * 0.50f, y + s * 0.24f, w * 0.75f, Theme.SLATE);
                p.line(x + s * 0.02f, y + s * 0.24f, x + s * 0.50f, y - s * 0.24f, w * 0.75f, Theme.SLATE);
                break;
            case "enter":
                p.line(x + s * 0.72f, y - s * 0.55f, x + s * 0.72f, y + s * 0.20f, w, color);
                p.line(x + s * 0.72f, y + s * 0.20f, x - s * 0.55f, y + s * 0.20f, w, color);
                p.polygon(new float[] {x - s * 0.95f, y + s * 0.20f, x - s * 0.40f, y - s * 0.28f, x - s * 0.40f, y + s * 0.68f}, color);
                break;
            case "previous":
                p.round(x - s * 0.75f, y - s * 0.6f, x - s * 0.50f, y + s * 0.6f, s * 0.08f, color);
                p.polygon(new float[] {x + s * 0.65f, y - s * 0.62f, x - s * 0.42f, y, x + s * 0.65f, y + s * 0.62f}, color);
                break;
            case "next":
                p.round(x + s * 0.50f, y - s * 0.6f, x + s * 0.75f, y + s * 0.6f, s * 0.08f, color);
                p.polygon(new float[] {x - s * 0.65f, y - s * 0.62f, x + s * 0.42f, y, x - s * 0.65f, y + s * 0.62f}, color);
                break;
            case "shuffle":
                p.line(x - s * 0.8f, y - s * 0.45f, x + s * 0.45f, y + s * 0.45f, w * 0.8f, color);
                p.line(x - s * 0.8f, y + s * 0.45f, x + s * 0.45f, y - s * 0.45f, w * 0.8f, color);
                p.polygon(new float[] {x + s * 0.42f, y - s * 0.80f, x + s * 0.95f, y - s * 0.45f, x + s * 0.42f, y - s * 0.10f}, color);
                p.polygon(new float[] {x + s * 0.42f, y + s * 0.10f, x + s * 0.95f, y + s * 0.45f, x + s * 0.42f, y + s * 0.80f}, color);
                break;
            case "repeat":
                p.roundStroke(x - s * 0.80f, y - s * 0.45f, x + s * 0.80f, y + s * 0.45f, s * 0.4f, w * 0.8f, color);
                p.polygon(new float[] {x - s * 0.10f, y - s * 0.85f, x + s * 0.40f, y - s * 0.45f, x - s * 0.10f, y - s * 0.05f}, color);
                break;
            default:
                p.circle(x, y, s * 0.4f, color);
                break;
        }
    }

    private static void slider(Pen p, float x, float y, float s, float knob, float w, int color) {
        p.line(x - s * 0.8f, y, x + s * 0.8f, y, w * 0.6f, color);
        p.circle(x + knob * s, y, w * 0.95f, color);
    }

    /** Open hand: palm, four fingers and a thumb. */
    private static void hand(Pen p, float x, float y, float s, int color) {
        float w = s * 0.27f;
        p.round(x - s * 0.52f, y - s * 0.10f, x + s * 0.55f, y + s * 0.88f, s * 0.34f, color);
        p.line(x - s * 0.38f, y + s * 0.10f, x - s * 0.44f, y - s * 0.55f, w, color);
        p.line(x - s * 0.09f, y + s * 0.10f, x - s * 0.10f, y - s * 0.78f, w, color);
        p.line(x + s * 0.20f, y + s * 0.10f, x + s * 0.23f, y - s * 0.68f, w, color);
        p.line(x + s * 0.44f, y + s * 0.20f, x + s * 0.54f, y - s * 0.38f, w * 0.9f, color);
        p.line(x - s * 0.30f, y + s * 0.62f, x - s * 0.86f, y + s * 0.16f, w, color);
    }
}
