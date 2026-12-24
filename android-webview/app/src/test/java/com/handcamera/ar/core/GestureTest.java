package com.handcamera.ar.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GestureTest {
    private static Rig browsing() {
        Rig rig = new Rig();
        rig.world.launch("google");
        rig.run(1f);
        rig.log.clear();
        return rig;
    }

    @Test
    public void startsWithTheMenuOpen() {
        Rig rig = new Rig();
        rig.run(0.5f);
        assertNotNull(rig.world.stage.find(Stage.HOME));
    }

    @Test
    public void pinchOnAMenuTileOpensTheApp() {
        Rig rig = new Rig();
        rig.run(0.5f);
        Win menu = rig.world.stage.find(Stage.HOME);
        float[] first = rig.onScreen(menu, -0.75f * menu.halfWidth, 0.67f * menu.halfHeight);
        rig.aim(first[0], first[1], 0.5f);
        rig.run(0.3f);
        rig.click();
        rig.run(0.5f);
        assertNotNull("YouTube should be open", rig.world.stage.find("youtube"));
        assertNull("the menu should close", rig.world.stage.find(Stage.HOME));
    }

    @Test
    public void pinchClicksOnceWhereTheRayWas() {
        Rig rig = browsing();
        Win w = rig.world.stage.front();
        float[] target = rig.onScreen(w, 0.15f, 0.10f);
        rig.aim(target[0], target[1], 0.6f);
        rig.run(0.4f);
        rig.click();
        assertEquals(rig.log.toString(), 1, rig.count("touch0"));
        assertEquals(1, rig.count("touch1"));
        assertEquals("a click must not scroll", 0, rig.count("touch2"));
        String[] down = null;
        for (String line : rig.log) if (line.startsWith("touch0")) down = line.split(" ");
        assertEquals(0.5f + 0.5f * 0.15f / w.halfWidth, Float.parseFloat(down[2]), 0.02f);
        assertEquals(0.5f - 0.5f * 0.10f / w.halfHeight, Float.parseFloat(down[3]), 0.02f);
    }

    @Test
    public void manyClicksAreNeverLostNorDoubled() {
        Rig rig = browsing();
        rig.aim(0.05f, 0f, 0.3f);
        for (int i = 0; i < 40; i++) {
            rig.aim(0.10f * (float) Math.cos(i), 0.10f * (float) Math.sin(i * 1.7), 0.35f);
            rig.run(0.1f);
            rig.click();
        }
        assertEquals(40, rig.count("touch0"));
        assertEquals(40, rig.count("touch1"));
        assertEquals(0, rig.count("touch2"));
    }

    @Test
    public void draggingScrollsThePage() {
        Rig rig = browsing();
        rig.aim(0f, -0.10f, 0.4f);
        rig.run(0.3f);
        rig.pinch(1f, 0.09f);
        rig.aim(0f, 0.15f, 0.5f);
        rig.pinch(0f, 0.1f);
        rig.run(0.3f);
        assertEquals(1, rig.count("touch0"));
        assertTrue("moves: " + rig.count("touch2"), rig.count("touch2") > 15);
        assertEquals(1, rig.count("touch1"));
    }

    @Test
    public void anOpenHandDoesNothing() {
        Rig rig = browsing();
        for (int i = 0; i < 60; i++) {
            rig.aim(0.3f * (float) Math.cos(i * 2.1), 0.2f * (float) Math.sin(i * 1.3), 0.4f);
        }
        rig.hand.fist = true;
        rig.run(2f);
        assertEquals(rig.log.toString(), 0, rig.log.size());
        assertNull(rig.world.stage.find(Stage.HOME));
    }

    @Test
    public void theBarMovesTheWindow() {
        Rig rig = browsing();
        Win w = rig.world.stage.front();
        float yaw = w.toYaw;
        float[] bar = rig.onScreen(w, w.buttonX(Win.BAR), w.chromeY());
        rig.aim(bar[0], bar[1], 0.5f);
        rig.run(0.3f);
        rig.pinch(1f, 0.09f);
        rig.aim(bar[0] + 0.25f, bar[1], 0.5f);
        rig.pinch(0f, 0.1f);
        rig.run(0.5f);
        assertEquals(yaw + 0.24f, w.toYaw, 0.05f);
        assertEquals(0, rig.count("touch"));
    }

    @Test
    public void aCornerResizesTheWindowAndItsPage() {
        Rig rig = browsing();
        Win w = rig.world.stage.front();
        float before = w.halfWidth;
        float[] corner = rig.onScreen(w, w.halfWidth + 0.01f, w.halfHeight + 0.01f);
        rig.aim(corner[0], corner[1], 0.5f);
        rig.run(0.3f);
        rig.pinch(1f, 0.09f);
        rig.aim(corner[0] + 0.12f, corner[1] + 0.05f, 0.5f);
        assertEquals("the page must not be laid out again while dragging", 0, rig.count("resize"));
        rig.pinch(0f, 0.1f);
        rig.run(0.5f);
        assertTrue(w.halfWidth > before + 0.08f);
        assertEquals(1, rig.count("resize"));
    }

    @Test
    public void theCloseButtonClosesThePage() {
        Rig rig = browsing();
        Win w = rig.world.stage.front();
        float[] close = rig.onScreen(w, w.buttonX(Win.CLOSE), w.chromeY());
        rig.aim(close[0], close[1], 0.5f);
        rig.run(0.3f);
        rig.click();
        rig.run(1f);
        assertNull(rig.world.stage.front());
        assertEquals(1, rig.count("close google"));
    }

    @Test
    public void palmAndPinchTogglesTheMenu() {
        Rig rig = browsing();
        rig.hand.tilt = 5f;
        rig.hand.roll = 180f;
        rig.hand.aim(0.1f, 0f);
        rig.run(0.8f);
        assertEquals(Interaction.MODE_PALM, rig.world.interaction.hands[active(rig)].mode);
        rig.click();
        assertNotNull(rig.world.stage.find(Stage.HOME));
        rig.click();
        assertNull(rig.world.stage.find(Stage.HOME));
    }

    @Test
    public void holdingThePalmPinchBringsWindowsBack() {
        Rig rig = browsing();
        Win w = rig.world.stage.front();
        rig.headYaw = 1.2f;
        rig.hand.tilt = 5f;
        rig.hand.roll = 180f;
        rig.hand.aim(0f, 0f);
        rig.run(1f);
        rig.pinch(1f, 0.1f);
        rig.run(1.7f);
        rig.pinch(0f, 0.1f);
        rig.run(0.5f);
        assertEquals(1.2f, w.yaw, 0.03f);
        assertNull("holding must not also open the menu", rig.world.stage.find(Stage.HOME));
    }

    @Test
    public void holdingAPinchOnEmptySpaceOpensTheMenu() {
        Rig rig = browsing();
        rig.headYaw = 1.5f;
        rig.run(0.5f);
        rig.pinch(1f, 0.1f);
        rig.run(1.7f);
        rig.pinch(0f, 0.1f);
        assertNotNull(rig.world.stage.find(Stage.HOME));
    }

    @Test
    public void draggingEmptySpaceTurnsTheRoom() {
        Rig rig = browsing();
        Win w = rig.world.stage.front();
        rig.headYaw = 1.0f;
        rig.aim(0f, 0f, 0.3f);
        rig.run(0.5f);
        rig.pinch(1f, 0.09f);
        rig.aim(0.4f, 0f, 0.5f);
        rig.pinch(0f, 0.1f);
        assertTrue("yaw " + w.yaw, w.yaw > 0.25f);
    }

    @Test
    public void aVanishingHandNeverClicks() {
        Rig rig = browsing();
        rig.aim(0f, 0f, 0.4f);
        rig.pinch(1f, 0.09f);
        rig.run(0.1f);
        rig.visible = false;
        rig.run(0.6f);
        assertEquals(1, rig.count("touch0"));
        assertEquals("cancelled", 1, rig.count("touch3"));
        assertEquals(0, rig.count("touch1"));
    }

    @Test
    public void aDragSurvivesAShortDropout() {
        Rig rig = browsing();
        rig.aim(0f, -0.1f, 0.4f);
        rig.pinch(1f, 0.09f);
        rig.aim(0f, 0f, 0.3f);
        rig.visible = false;
        rig.run(0.12f);
        rig.visible = true;
        rig.aim(0f, 0.1f, 0.3f);
        rig.pinch(0f, 0.1f);
        rig.run(0.3f);
        assertEquals(1, rig.count("touch0"));
        assertEquals(1, rig.count("touch1"));
    }

    @Test
    public void theRayStaysPutWhileTheHeadTurns() {
        Rig rig = browsing();
        rig.aim(0f, 0f, 0.3f);
        rig.run(0.6f);
        Interaction.HandUi ui = rig.world.interaction.hands[active(rig)];
        float before = ui.yaw;
        // Turn the head while the hand keeps its place in the room.
        for (int i = 0; i < 60; i++) {
            rig.headYaw += 0.004f;
            rig.hand.aim((float) Math.tan(before - rig.headYaw), 0f);
            rig.step();
        }
        rig.run(0.3f);
        assertEquals(before, ui.yaw, 0.02f);
    }

    @Test
    public void twoHandsKeepTheirIdentity() {
        Rig rig = browsing();
        rig.other = new FakeHand(11);
        rig.other.right = false;
        rig.other.aim(-0.30f, -0.05f);
        rig.aim(0.30f, -0.05f, 0.3f);
        rig.run(0.5f);
        HandTrack[] tracks = rig.world.tracker.tracks;
        assertTrue(tracks[0].live && tracks[1].live);
        int right = tracks[0].right ? 0 : 1;
        for (int i = 0; i < 30; i++) {
            rig.step();
            assertTrue(tracks[right].right);
            assertFalse(tracks[1 - right].right);
            assertTrue(tracks[right].aimYaw() > tracks[1 - right].aimYaw());
        }
    }

    @Test
    public void handsOutOfArmsReachAreIgnored() {
        Rig rig = browsing();
        rig.hand.z = -1.3f;
        rig.run(1f);
        rig.click();
        assertEquals(0, rig.log.size());
        assertFalse(rig.world.tracker.tracks[0].live || rig.world.tracker.tracks[1].live);
    }

    static int active(Rig rig) {
        return rig.world.tracker.tracks[0].live ? 0 : 1;
    }
}
