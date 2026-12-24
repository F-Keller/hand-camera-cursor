package com.handcamera.ar.core;

/** One hand as the landmark model saw it in one camera frame, converted to eye axes. */
public final class HandSample {
    public static final int POINTS = 21;
    public static final int WRIST = 0;
    public static final int THUMB_TIP = 4;
    public static final int INDEX_MCP = 5;
    public static final int INDEX_PIP = 6;
    public static final int INDEX_TIP = 8;
    public static final int MIDDLE_MCP = 9;
    public static final int RING_MCP = 13;
    public static final int PINKY_MCP = 17;

    /** Position in the image, in tan units of the pose the frame was taken from. */
    public final float[] x = new float[POINTS];
    public final float[] y = new float[POINTS];
    /** Model estimate in metres around the hand centre. Depth (z) is rough: errors of 1-7 cm. */
    public final float[] wx = new float[POINTS];
    public final float[] wy = new float[POINTS];
    public final float[] wz = new float[POINTS];
    public float score;
    public boolean right;
    /** Typical colour of the hand in the picture, 0..1 each; see {@link SkinTone}. */
    public final float[] skin = new float[3];
    public boolean hasSkin;

    /**
     * Distance from the eye to the centre of the hand, in metres.
     *
     * <p>Finds the depth at which the hand, with its real size and tilt, projects onto the points
     * seen in the image. Comparing sizes alone reads 25% short when the fingers point away.
     */
    float distance() {
        float mx = 0f;
        float my = 0f;
        float ma = 0f;
        float mb = 0f;
        for (int i = 0; i < POINTS; i++) {
            mx += x[i];
            my += y[i];
            ma += wx[i] + x[i] * wz[i];
            mb += wy[i] + y[i] * wz[i];
        }
        mx /= POINTS;
        my /= POINTS;
        ma /= POINTS;
        mb /= POINTS;
        float match = 0f;
        float spread = 0f;
        for (int i = 0; i < POINTS; i++) {
            float dx = x[i] - mx;
            float dy = y[i] - my;
            match += dx * (wx[i] + x[i] * wz[i] - ma) + dy * (wy[i] + y[i] * wz[i] - mb);
            spread += dx * dx + dy * dy;
        }
        return match / Math.max(spread, 1e-9f);
    }

    private static final int[] PALM = {WRIST, INDEX_MCP, MIDDLE_MCP, RING_MCP, PINKY_MCP};

    /**
     * Spread of the rigid palm in the image. Its noise is about 1% per frame against 3-5% for
     * {@link #distance()}, so this is what tells a quick push away from the face.
     */
    float palmSpread() {
        float mx = 0f;
        float my = 0f;
        for (int i : PALM) {
            mx += x[i];
            my += y[i];
        }
        mx /= PALM.length;
        my /= PALM.length;
        float sum = 0f;
        for (int i : PALM) sum += (x[i] - mx) * (x[i] - mx) + (y[i] - my) * (y[i] - my);
        return (float) Math.sqrt(sum);
    }

    /** 1 when the palm faces the user, -1 when the back of the hand does. */
    float palmFacing() {
        float ax = wx[INDEX_MCP] - wx[WRIST];
        float ay = wy[INDEX_MCP] - wy[WRIST];
        float az = wz[INDEX_MCP] - wz[WRIST];
        float bx = wx[PINKY_MCP] - wx[WRIST];
        float by = wy[PINKY_MCP] - wy[WRIST];
        float bz = wz[PINKY_MCP] - wz[WRIST];
        float nx = ay * bz - az * by;
        float ny = az * bx - ax * bz;
        float nz = ax * by - ay * bx;
        float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (length < 1e-9f) return 0f;
        float vx = -x[MIDDLE_MCP];
        float vy = -y[MIDDLE_MCP];
        float view = (float) Math.sqrt(vx * vx + vy * vy + 1f);
        float facing = (nx * vx + ny * vy + nz) / (length * view);
        return right ? facing : -facing;
    }

    /** Above ~0.9 the index finger is not folded into the palm, so a fist is not a pinch. */
    float indexReach() {
        return worldDistance(INDEX_TIP, WRIST) / Math.max(worldDistance(INDEX_PIP, WRIST), 1e-4f);
    }

    /** 1 when the index finger is seen from the side, 0 when it points straight away from the eye. */
    float indexAcross(float distance) {
        float seen = Geo.hypot(x[INDEX_TIP] - x[INDEX_MCP], y[INDEX_TIP] - y[INDEX_MCP]) * distance;
        return seen / Math.max(worldDistance(INDEX_TIP, INDEX_MCP), 1e-3f);
    }

    float worldDistance(int a, int b) {
        float dx = wx[a] - wx[b];
        float dy = wy[a] - wy[b];
        float dz = wz[a] - wz[b];
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
