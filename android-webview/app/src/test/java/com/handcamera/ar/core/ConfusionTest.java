package com.handcamera.ar.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** One gesture must never be taken for another, even when it is done the sloppy way people do it. */
public class ConfusionTest {
    private static final int SEEDS = 12;

    private static Rig browsing(int seed) {
        Rig rig = new Rig();
        rig.reseed(seed);
        rig.world.launch("google");
        rig.run(1f);
        rig.aim(0.05f, 0.02f, 0.4f);
        rig.run(0.3f);
        clear(rig);
        return rig;
    }

    private static void clear(Rig rig) {
        rig.log.clear();
        rig.typed.setLength(0);
        rig.menus = 0;
    }

    private static Rig typing(int seed) {
        Rig rig = browsing(seed);
        rig.world.onWebField("google", true, "", false);
        rig.run(0.8f);
        rig.hand.tilt = 62f;
        clear(rig);
        return rig;
    }

    private static void expect(Rig rig, String what, int clicks, int moves, int menus) {
        String told = what + " " + rig.log + " menus " + rig.menus + " typed '" + rig.typed + "'";
        assertEquals(told, clicks, rig.count("touch0") - rig.count("touch3"));
        if (moves == 0) assertEquals(told, 0, rig.count("touch2"));
        if (moves > 0) assertTrue(told, rig.count("touch2") >= moves);
        assertEquals(told, menus, rig.menus);
    }

    /** Closes the fingers, holds and opens them while the hand slides by (dx, dy) metres. */
    private static void slippingClick(Rig rig, float dx, float dy, float hold) {
        float x = rig.hand.x;
        float y = rig.hand.y;
        float total = 0.12f + hold;
        for (float t = 0f; t < total + 0.12f; t += Rig.FRAME_NS * 1e-9f) {
            float part = Geo.smoothstep(0f, total, t);
            rig.hand.x = x + dx * part;
            rig.hand.y = y + dy * part;
            rig.hand.pinch = t < 0.12f ? t / 0.12f : t < total ? 1f : Math.max(0f, 1f - (t - total) / 0.12f);
            rig.step();
        }
        rig.hand.pinch = 0f;
        rig.run(0.4f);
    }

    private static void roll(Rig rig, float to, float seconds) {
        float from = rig.hand.roll;
        for (float t = 0f; t < seconds; t += Rig.FRAME_NS * 1e-9f) {
            rig.hand.roll = from + (to - from) * t / seconds;
            rig.step();
        }
        rig.hand.roll = to;
    }

    private static void curl(Rig rig, float to, float seconds) {
        float from = rig.hand.curl;
        for (float t = 0f; t < seconds; t += Rig.FRAME_NS * 1e-9f) {
            rig.hand.curl = from + (to - from) * t / seconds;
            rig.step();
        }
        rig.hand.curl = to;
    }

    @Test
    public void aClickWithASlippingHandIsNotAScroll() {
        for (int seed = 1; seed <= SEEDS; seed++) {
            Rig rig = browsing(seed);
            double a = seed * 0.9;
            slippingClick(rig, 0.011f * (float) Math.cos(a), 0.011f * (float) Math.sin(a), 0.15f);
            expect(rig, "seed " + seed, 1, 0, 0);
        }
    }

    @Test
    public void aShortDragStillScrolls() {
        for (int seed = 1; seed <= SEEDS; seed++) {
            Rig rig = browsing(seed);
            slippingClick(rig, 0f, 0.035f, 0.5f);
            expect(rig, "seed " + seed, 1, 5, 0);
        }
    }

    @Test
    public void mixingUpLeftAndRightDoesNotDragTheClick() {
        for (int seed = 1; seed <= SEEDS; seed++) {
            Rig rig = browsing(seed);
            rig.pinch(1f, 0.1f);
            rig.hand.mislabelled = true;
            rig.run(0.35f);
            rig.hand.mislabelled = false;
            rig.pinch(0f, 0.1f);
            rig.run(0.4f);
            expect(rig, "seed " + seed, 1, 0, 0);
        }
    }

    @Test
    public void mixingUpLeftAndRightDoesNotOpenTheMenu() {
        for (int seed = 1; seed <= SEEDS; seed++) {
            Rig rig = browsing(seed);
            rig.hand.mislabelled = true;
            rig.run(0.5f);
            rig.click();
            expect(rig, "seed " + seed, 1, 0, 0);
        }
    }

    @Test
    public void relaxedFingersPointingAheadAreNotAPinch() {
        for (int seed = 1; seed <= SEEDS; seed++) {
            Rig rig = browsing(seed);
            for (int i = 0; i < 4; i++) {
                rig.hand.pinch = 0.35f + 0.07f * i;
                rig.hand.tilt = 50f + 10f * i;
                rig.aim(0.2f * (float) Math.cos(i * 2 + seed), 0.12f * (float) Math.sin(i * 3 + seed), 0.35f);
            }
            expect(rig, "seed " + seed, 0, 0, 0);
        }
    }

    @Test
    public void aRealPinchPointingAheadStillClicks() {
        for (int seed = 1; seed <= SEEDS; seed++) {
            Rig rig = browsing(seed);
            rig.hand.tilt = 78f;
            rig.aim(0.05f, 0.02f, 0.3f);
            rig.run(0.2f);
            rig.click();
            expect(rig, "seed " + seed, 1, 0, 0);
        }
    }

    @Test
    public void closingTheHandIsNotAClick() {
        for (int seed = 1; seed <= SEEDS; seed++) {
            Rig rig = browsing(seed);
            curl(rig, 1f, 0.12f + 0.02f * seed);
            rig.run(0.4f);
            curl(rig, 0f, 0.12f + 0.02f * seed);
            rig.run(0.4f);
            expect(rig, "seed " + seed, 0, 0, 0);
        }
    }

    @Test
    public void aHandThatArrivesClosedDoesNothingUntilItOpens() {
        for (int seed = 1; seed <= SEEDS; seed++) {
            Rig rig = browsing(seed);
            rig.visible = false;
            rig.run(0.5f);
            rig.hand.pinch = 1f;
            rig.visible = true;
            rig.run(0.5f);
            rig.pinch(0f, 0.12f);
            rig.run(0.3f);
            expect(rig, "arriving, seed " + seed, 0, 0, 0);
            rig.click();
            expect(rig, "then a click, seed " + seed, 1, 0, 0);
        }
    }

    @Test
    public void aSlowPinchOnThePalmStillOpensTheMenu() {
        for (int seed = 1; seed <= SEEDS; seed++) {
            Rig rig = browsing(seed);
            rig.hand.tilt = 15f;
            roll(rig, 180f, 0.4f);
            rig.run(0.4f);
            rig.pinch(1f, 0.12f);
            rig.run(0.8f);
            rig.pinch(0f, 0.12f);
            rig.run(0.4f);
            expect(rig, "seed " + seed, 0, 0, 1);
            assertNotNull(rig.world.stage.find(Stage.HOME));
        }
    }

    @Test
    public void waitingBeforeSpinningTheRoomDoesNotOpenTheMenu() {
        for (int seed = 1; seed <= SEEDS; seed++) {
            Rig rig = browsing(seed);
            float yaw = rig.world.stage.front().toYaw;
            rig.aim(0f, 0.46f, 0.4f);
            rig.run(0.3f);
            rig.pinch(1f, 0.1f);
            rig.run(0.7f);
            rig.aim(0.25f, 0.46f, 0.5f);
            rig.pinch(0f, 0.1f);
            rig.run(0.3f);
            expect(rig, "seed " + seed, 0, 0, 0);
            assertNull(rig.world.stage.find(Stage.HOME));
            assertTrue(rig.world.stage.front().toYaw > yaw + 0.12f);
        }
    }

    @Test
    public void aThumbNearTheFingerDoesNotStopTyping() {
        for (int seed = 1; seed <= SEEDS; seed++) {
            Rig rig = typing(seed);
            float[] key = rig.onKey("g");
            rig.point(key[0], key[1], 0.4f);
            rig.hand.pinch = 0.5f;
            rig.run(0.3f);
            rig.tap(28f, 0.24f);
            rig.run(0.4f);
            assertEquals("seed " + seed, "g", rig.typed.toString());
        }
    }

    @Test
    public void openingAFistOverTheKeyboardTypesNothing() {
        for (int seed = 1; seed <= SEEDS; seed++) {
            Rig rig = typing(seed);
            float[] key = rig.onKey("g");
            rig.point(key[0], key[1], 0.4f);
            curl(rig, 1f, 0.2f);
            rig.run(0.4f);
            clear(rig);
            curl(rig, 0f, 0.12f + 0.02f * seed);
            rig.run(0.4f);
            assertEquals("seed " + seed, "", rig.typed.toString());
        }
    }
}
