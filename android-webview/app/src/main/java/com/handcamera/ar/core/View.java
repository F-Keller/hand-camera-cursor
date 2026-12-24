package com.handcamera.ar.core;

/** Everything about one displayed frame that is not the interface itself. */
public final class View {
    /** Where the head will be when this frame lights up. */
    public final HeadPose pose = new HeadPose();
    /** Where it was when the camera picture was taken. */
    public final HeadPose cameraPose = new HeadPose();
    /** Half size of what one eye sees, in tan units. */
    public float tanX = 0.48f;
    public float tanY = 0.49f;
    public int eyeWidth;
    public int eyeHeight;
    public long nowNs;
    /** When the camera picture was taken. */
    public long shownNs;

    public final Picture camera = new Picture();
    /** Half size of the camera picture held upright, in tan units. */
    public float cameraTanX = 0.68f;
    public float cameraTanY = 0.51f;
    /** Turns upright picture coordinates into those of the texture; column-major 2x2. */
    public final float[] cameraSpin = {1f, 0f, 0f, 1f};

    /**
     * The camera texture is upright when the phone is held in portrait. In the headset it is on its
     * side, so the picture must be turned back.
     */
    public void setDisplayRotation(int degrees) {
        switch (degrees) {
            case 90:
                spin(0f, -1f, 1f, 0f);
                break;
            case 180:
                spin(-1f, 0f, 0f, -1f);
                break;
            case 270:
                spin(0f, 1f, -1f, 0f);
                break;
            default:
                spin(1f, 0f, 0f, 1f);
                break;
        }
    }

    private void spin(float a, float b, float c, float d) {
        cameraSpin[0] = a;
        cameraSpin[1] = b;
        cameraSpin[2] = c;
        cameraSpin[3] = d;
    }

    /** Chooses how much of the world each eye shows: as much as the camera covers, up to the lens. */
    public void fitEye(int width, int height) {
        eyeWidth = width;
        eyeHeight = height;
        tanY = Math.min(LENS_TAN, cameraTanY * 0.96f);
        tanX = tanY * width / height;
        if (tanX > cameraTanX * 0.96f) {
            tanX = cameraTanX * 0.96f;
            tanY = tanX * height / width;
        }
    }

    /** About 31 degrees up and down, what a VRBox lens shows of its half of the screen. */
    private static final float LENS_TAN = 0.60f;
}
