package com.handcamera.ar.core;

/** The few drawing operations the interface needs, so it can be painted on a phone or on a PC. */
public interface Pen {
    int LEFT = 0;
    int CENTER = 1;
    int RIGHT = 2;

    int REGULAR = 0;
    int MEDIUM = 1;
    int BOLD = 2;

    /** Replaces everything, including transparency. */
    void clear(int argb);

    void rect(float left, float top, float right, float bottom, int argb);

    void round(float left, float top, float right, float bottom, float radius, int argb);

    void roundStroke(float left, float top, float right, float bottom, float radius, float width, int argb);

    void circle(float cx, float cy, float radius, int argb);

    void ring(float cx, float cy, float radius, float width, int argb);

    /** Line with round ends. */
    void line(float x0, float y0, float x1, float y1, float width, int argb);

    /** Filled polygon, x and y interleaved. */
    void polygon(float[] points, int argb);

    /** {@code baseline} is where the letters sit. */
    void text(String text, float x, float baseline, float size, int weight, int align, int argb);

    float textWidth(String text, float size, int weight);

    /** Draws a platform image cropped to fill the box ({@code cover}) or fitted inside it. */
    void image(Object image, float left, float top, float right, float bottom, float radius, boolean cover);

    void clip(float left, float top, float right, float bottom, float radius);

    void unclip();
}
