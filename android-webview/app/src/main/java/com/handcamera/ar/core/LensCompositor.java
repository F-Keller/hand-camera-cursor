package com.handcamera.ar.core;

/** Puts the picture of one eye on both halves of the screen, bent to undo the lenses. */
public final class LensCompositor {
    // Tuned by eye in the VRBox. Keep them unless checked in the headset again.
    private static final float SOFT_STEREO_BARREL_K1 = 0.58f;
    private static final float VRBOX_EYE_WIDTH_RATIO = 0.70f;
    private static final float VRBOX_EYE_HEIGHT_RATIO = 0.78f;
    private static final float VRBOX_LEFT_EYE_X_RATIO = 0.28f;
    private static final float VRBOX_RIGHT_EYE_X_RATIO = 0.105f;
    private static final float VRBOX_EYE_BOTTOM_RATIO = 0.08f;

    private final Gpu gpu;
    private final int lens;
    private final int uPicture;
    private final int uBarrel;
    private final int uTexel;

    public LensCompositor(Gpu gpu) {
        this.gpu = gpu;
        lens = gpu.program(Shaders.LENS_VERTEX, Shaders.LENS_FRAGMENT);
        uPicture = gpu.uniform(lens, "uPicture");
        uBarrel = gpu.uniform(lens, "uBarrelK1");
        uTexel = gpu.uniform(lens, "uTexel");
    }

    public static int eyeWidth(int screenWidth) {
        return Math.max(2, Math.round(screenWidth / 2 * VRBOX_EYE_WIDTH_RATIO));
    }

    public static int eyeHeight(int screenHeight) {
        return Math.max(2, Math.round(screenHeight * VRBOX_EYE_HEIGHT_RATIO));
    }

    /**
     * @param pixelsPerMm of the screen
     * @param gapSteps extra distance between the two pictures, in half millimetres
     * @param sizeSteps change of size, in steps of 2%
     */
    public void draw(int texture, int eyeWidth, int eyeHeight, int screenWidth, int screenHeight,
        float pixelsPerMm, int gapSteps, int sizeSteps) {
        gpu.blend(false);
        gpu.into(0, screenWidth, screenHeight);
        gpu.clear(0f, 0f, 0f, 1f);
        gpu.use(lens);
        gpu.texture(uPicture, 0, texture, false);
        gpu.set(uBarrel, SOFT_STEREO_BARREL_K1);
        gpu.set(uTexel, 1f / eyeWidth, 1f / eyeHeight);
        int half = screenWidth / 2;
        int width = eyeWidth(screenWidth);
        int height = eyeHeight(screenHeight);
        int bottom = Math.round(screenHeight * VRBOX_EYE_BOTTOM_RATIO);
        int left = Math.round(half * VRBOX_LEFT_EYE_X_RATIO);
        int right = half + Math.round(half * VRBOX_RIGHT_EYE_X_RATIO);
        float scale = 1f + 0.02f * sizeSteps;
        int shift = Math.round(gapSteps * 0.5f * pixelsPerMm / 2f);
        int w = Math.round(width * scale);
        int h = Math.round(height * scale);
        gpu.viewport(left - shift - (w - width) / 2, bottom - (h - height) / 2, w, h);
        gpu.quad();
        gpu.viewport(right + shift - (w - width) / 2, bottom - (h - height) / 2, w, h);
        gpu.quad();
    }
}
