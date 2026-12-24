package com.handcamera.ar.core;

import java.util.Random;

/** A posable hand seen by a camera at the eye, with the noise measured from the real model. */
final class FakeHand {
    /** Right hand, back towards the user, fingers up: x right, y up, z towards the user (metres). */
    private static final float[][] REST = {
        {0f, 0f, 0f},
        {-0.022f, 0.018f, -0.012f}, {-0.040f, 0.042f, -0.022f}, {-0.052f, 0.066f, -0.028f}, {-0.060f, 0.090f, -0.032f},
        {-0.024f, 0.088f, 0f}, {-0.028f, 0.128f, -0.004f}, {-0.030f, 0.152f, -0.007f}, {-0.031f, 0.173f, -0.010f},
        {0f, 0.091f, 0f}, {0f, 0.135f, -0.006f}, {0f, 0.162f, -0.012f}, {0f, 0.184f, -0.018f},
        {0.021f, 0.086f, 0f}, {0.023f, 0.126f, -0.008f}, {0.024f, 0.150f, -0.015f}, {0.025f, 0.170f, -0.022f},
        {0.039f, 0.078f, -0.002f}, {0.044f, 0.108f, -0.008f}, {0.047f, 0.126f, -0.014f}, {0.049f, 0.143f, -0.020f},
    };
    private static final float[] PINCH_POINT = {-0.048f, 0.115f, -0.042f};

    boolean right = true;
    /** Position of the wrist in eye axes. */
    float x;
    float y = -0.10f;
    float z = -0.40f;
    /** 0 fingers up, 90 fingers straight ahead (degrees). */
    float tilt = 50f;
    /** Turns the hand around the forearm; 180 shows the palm. */
    float roll;
    /** 0 open .. 1 fingertips together. */
    float pinch;
    /** Index finger folded at the knuckle, degrees. */
    float fold;
    /** All fingers closed. */
    boolean fist;
    /** The same, gradually: 0 open .. 1 closed. */
    float curl;
    float noise = 1f;
    /** Share of the time in which the model calls this hand by the wrong side, in bursts. */
    float mislabel;
    /** The model calls it by the wrong side all the time. */
    boolean mislabelled;

    private final Random random;
    private int burst;
    private final float[][] local = new float[HandSample.POINTS][3];
    private final float[][] eye = new float[HandSample.POINTS][3];

    FakeHand(long seed) {
        random = new Random(seed);
    }

    HandSample sample() {
        pose();
        HandSample s = new HandSample();
        s.score = 0.95f;
        s.right = right != mislabelled;
        if (mislabel > 0f) {
            // Real mistakes come a few frames in a row, not one by one.
            if (burst > 0) {
                burst--;
                s.right = !right;
            } else if (random.nextFloat() < mislabel / (6f * (1f - mislabel))) {
                burst = 3 + random.nextInt(7);
            }
        }
        // Whole-hand error is what the eye sees as jitter; per-point error is smaller.
        float shakeX = gauss(0.0007f);
        float shakeY = gauss(0.0007f);
        float mx = 0f;
        float my = 0f;
        float mz = 0f;
        for (int i = 0; i < HandSample.POINTS; i++) {
            float[] p = eye[i];
            s.x[i] = p[0] / -p[2] + shakeX + gauss(0.0011f);
            s.y[i] = p[1] / -p[2] + shakeY + gauss(0.0011f);
            mx += p[0] / HandSample.POINTS;
            my += p[1] / HandSample.POINTS;
            mz += p[2] / HandSample.POINTS;
        }
        float stretch = 1f + gauss(0.035f);
        for (int i = 0; i < HandSample.POINTS; i++) {
            s.wx[i] = (eye[i][0] - mx) * stretch + gauss(0.0012f);
            s.wy[i] = (eye[i][1] - my) * stretch + gauss(0.0012f);
            s.wz[i] = (eye[i][2] - mz) * stretch + gauss(0.004f);
        }
        return s;
    }

    /** Moves the wrist so that the ray (or the fingertip) of the resting hand lands on a point. */
    void aim(float tx, float ty) {
        float wantX = (tx + (right ? 0.03f : -0.03f)) / 1.10f;
        float wantY = (ty - 0.20f) / 1.30f;
        settle(wantX, wantY, false);
    }

    void point(float tx, float ty) {
        settle(tx, ty, true);
    }

    private void settle(float wantX, float wantY, boolean tip) {
        float keepFold = fold;
        float keepPinch = pinch;
        fold = 0f;
        pinch = 0f;
        for (int i = 0; i < 12; i++) {
            pose();
            float px;
            float py;
            if (tip) {
                px = eye[8][0] / -eye[8][2];
                py = eye[8][1] / -eye[8][2];
            } else {
                px = 0.6f * eye[5][0] / -eye[5][2] + 0.4f * eye[9][0] / -eye[9][2];
                py = 0.6f * eye[5][1] / -eye[5][2] + 0.4f * eye[9][1] / -eye[9][2];
            }
            x += (wantX - px) * -z;
            y += (wantY - py) * -z;
        }
        fold = keepFold;
        pinch = keepPinch;
    }

    private void pose() {
        for (int i = 0; i < HandSample.POINTS; i++) System.arraycopy(REST[i], 0, local[i], 0, 3);
        if (fist || curl > 0f) {
            for (int finger = 5; finger <= 17; finger += 4) {
                float[] base = REST[finger];
                for (int j = 1; j <= 3; j++) {
                    local[finger + j][0] = base[0];
                    local[finger + j][1] = base[1] - (j == 1 ? -0.018f : 0.012f * j);
                    local[finger + j][2] = -0.035f - 0.004f * j;
                }
            }
            set(local[4], -0.012f, 0.070f, -0.052f);
            set(local[3], -0.034f, 0.062f, -0.044f);
            float part = fist ? 1f : curl;
            for (int i = 0; i < HandSample.POINTS; i++) {
                for (int axis = 0; axis < 3; axis++) local[i][axis] = REST[i][axis] + part * (local[i][axis] - REST[i][axis]);
            }
        }
        if (fold != 0f) {
            double a = Math.toRadians(fold);
            for (int i = 6; i <= 8; i++) {
                float dy = local[i][1] - local[5][1];
                float dz = local[i][2] - local[5][2];
                local[i][1] = local[5][1] + (float) (dy * Math.cos(a) + dz * Math.sin(a));
                local[i][2] = local[5][2] + (float) (dz * Math.cos(a) - dy * Math.sin(a));
            }
        }
        if (pinch > 0f) {
            // Real fingertips still read about 14 mm apart when they touch.
            float half = 0.007f;
            blend(local[4], PINCH_POINT[0] - half, PINCH_POINT[1], PINCH_POINT[2]);
            blend(local[8], PINCH_POINT[0] + half, PINCH_POINT[1], PINCH_POINT[2]);
            blend(local[3], -0.054f, 0.086f, -0.036f);
            blend(local[7], -0.036f, 0.132f, -0.036f);
            blend(local[6], -0.030f, 0.128f, -0.020f);
        }
        double t = Math.toRadians(tilt);
        double r = Math.toRadians(roll);
        for (int i = 0; i < HandSample.POINTS; i++) {
            float lx = right ? local[i][0] : -local[i][0];
            float ly = local[i][1];
            float lz = local[i][2];
            float rx = (float) (lx * Math.cos(r) + lz * Math.sin(r));
            float rz = (float) (lz * Math.cos(r) - lx * Math.sin(r));
            eye[i][0] = x + rx;
            eye[i][1] = y + (float) (ly * Math.cos(t) + rz * Math.sin(t));
            eye[i][2] = z + (float) (rz * Math.cos(t) - ly * Math.sin(t));
        }
    }

    private void blend(float[] p, float tx, float ty, float tz) {
        p[0] += pinch * (tx - p[0]);
        p[1] += pinch * (ty - p[1]);
        p[2] += pinch * (tz - p[2]);
    }

    private static void set(float[] p, float x, float y, float z) {
        p[0] = x;
        p[1] = y;
        p[2] = z;
    }

    private float gauss(float sigma) {
        return (float) random.nextGaussian() * sigma * noise;
    }
}
