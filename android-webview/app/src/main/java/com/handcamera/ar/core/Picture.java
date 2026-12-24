package com.handcamera.ar.core;

/** A texture ready to be drawn. */
public final class Picture {
    /** Bitmaps are uploaded top row first, OpenGL counts from the bottom. */
    private static final float[] FLIP = {1f, 0f, 0f, 0f, 0f, -1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 1f};

    public int texture;
    /** True for textures fed by a Surface (camera, web pages). */
    public boolean external;
    public final float[] matrix = FLIP.clone();
    public int width;
    public int height;
    public boolean ready;
}
