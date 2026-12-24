package com.handcamera.ar.core;

import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Colour of the user's hand in the camera picture, read where the model found its bones. It tells
 * the hand from the table behind it at the edges, which bones alone cannot do.
 */
public final class SkinTone {
    private SkinTone() {}

    /** Pairs of joints and how far to go from the first to the second: all well inside the hand. */
    private static final int[][] SPOTS = {
        {0, 5}, {0, 9}, {0, 13}, {0, 17}, {0, 5}, {0, 9}, {0, 13}, {0, 17}, {5, 6}, {9, 10}, {13, 14}, {1, 2}, {5, 17},
    };
    private static final float[] ALONG = {
        0.45f, 0.45f, 0.45f, 0.45f, 0.8f, 0.8f, 0.8f, 0.8f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f,
    };

    /**
     * Fills in the colour of a hand.
     *
     * @param rgba upright picture, top row first, 4 bytes a pixel
     */
    public static void measure(ByteBuffer rgba, int width, int height, float tanX, float tanY, HandSample s) {
        float[][] seen = new float[3][SPOTS.length];
        int n = 0;
        for (int i = 0; i < SPOTS.length; i++) {
            int a = SPOTS[i][0];
            int b = SPOTS[i][1];
            float x = s.x[a] + ALONG[i] * (s.x[b] - s.x[a]);
            float y = s.y[a] + ALONG[i] * (s.y[b] - s.y[a]);
            int column = (int) ((0.5f + 0.5f * x / tanX) * width);
            int row = (int) ((0.5f - 0.5f * y / tanY) * height);
            if (column < 0 || row < 0 || column >= width || row >= height) continue;
            int at = (row * width + column) * 4;
            for (int c = 0; c < 3; c++) seen[c][n] = (rgba.get(at + c) & 0xFF) / 255f;
            n++;
        }
        s.hasSkin = n >= 6;
        if (!s.hasSkin) return;
        for (int c = 0; c < 3; c++) {
            Arrays.sort(seen[c], 0, n);
            s.skin[c] = seen[c][n / 2];
        }
    }
}
