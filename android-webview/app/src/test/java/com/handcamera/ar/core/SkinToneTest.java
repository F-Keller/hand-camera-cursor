package com.handcamera.ar.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.ByteBuffer;
import org.junit.Test;

/** The colour that tells the hand from what is behind it. */
public class SkinToneTest {
    private static final int W = 640;
    private static final int H = 480;
    private static final float TAN_X = 0.72f;
    private static final float TAN_Y = 0.54f;

    /** A blue table with a brown disc around the palm, and glare on a tenth of its pixels. */
    private static ByteBuffer picture(HandSample s) {
        float[] centre = new float[2];
        HandTrack.palmCentre(s, centre);
        ByteBuffer rgba = ByteBuffer.allocate(W * H * 4);
        for (int row = 0; row < H; row++) {
            for (int column = 0; column < W; column++) {
                float x = ((column + 0.5f) / W * 2f - 1f) * TAN_X;
                float y = (1f - (row + 0.5f) / H * 2f) * TAN_Y;
                boolean hand = Geo.hypot(x - centre[0], y - centre[1]) < 0.17f;
                boolean glare = hand && (row * 31 + column * 17) % 10 == 0;
                put(rgba, glare ? 250 : hand ? 150 : 40, glare ? 250 : hand ? 100 : 60, glare ? 250 : hand ? 80 : 140);
            }
        }
        return rgba;
    }

    private static void put(ByteBuffer to, int r, int g, int b) {
        to.put((byte) r).put((byte) g).put((byte) b).put((byte) 255);
    }

    @Test
    public void findsTheColourOfTheHandDespiteGlare() {
        FakeHand hand = new FakeHand(3);
        hand.aim(0.1f, 0f);
        HandSample s = hand.sample();
        SkinTone.measure(picture(s), W, H, TAN_X, TAN_Y, s);
        assertTrue(s.hasSkin);
        assertEquals(150f / 255f, s.skin[0], 0.02f);
        assertEquals(100f / 255f, s.skin[1], 0.02f);
        assertEquals(80f / 255f, s.skin[2], 0.02f);
    }

    @Test
    public void saysSoWhenTheHandIsOutOfThePicture() {
        HandSample s = new FakeHand(3).sample();
        for (int i = 0; i < HandSample.POINTS; i++) s.x[i] += 2f;
        SkinTone.measure(ByteBuffer.allocate(W * H * 4), W, H, TAN_X, TAN_Y, s);
        assertFalse(s.hasSkin);
    }
}
