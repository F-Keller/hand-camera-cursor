package com.handcamera.ar.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The opening screen: it must follow the real start-up and never lock the user out. */
public class BootTest {
    private static final float DT = 1f / 90f;

    private static void run(Boot boot, float seconds, boolean camera, boolean hands, String problem) {
        for (float t = 0f; t < seconds; t += DT) boot.update(DT, camera, hands, problem);
    }

    @Test
    public void waitsForTheCameraAndTheHandModel() {
        Boot boot = new Boot();
        run(boot, 4f, false, false, null);
        assertFalse(boot.seesRoom());
        assertEquals("Ligando a câmera", boot.caption());
        float waiting = boot.drawn();
        run(boot, 4f, true, false, null);
        assertFalse(boot.seesRoom());
        assertTrue(boot.drawn() > waiting);
        assertEquals("Preparando suas mãos", boot.caption());
        run(boot, 2.5f, true, true, null);
        assertTrue(boot.done());
        assertEquals("", boot.caption());
    }

    @Test
    public void neverTakesLongOnceEverythingIsReady() {
        Boot boot = new Boot();
        run(boot, 2.2f, true, true, null);
        assertTrue(boot.done());
    }

    @Test
    public void saysWhatIsWrongAndRecovers() {
        Boot boot = new Boot();
        run(boot, 1f, false, false, "Permita a câmera nas configurações do Android");
        assertEquals("Permita a câmera nas configurações do Android", boot.caption());
        run(boot, 9f, false, false, null);
        assertEquals("Feche outros apps que usam a câmera", boot.caption());
        run(boot, 2.5f, true, true, null);
        assertTrue(boot.done());
    }

    @Test
    public void theWholeHandIsLitBeforeItPinches() {
        Boot boot = new Boot();
        while (boot.pinch() == 0f) boot.update(DT, true, true, null);
        for (int i = 0; i < HandSample.POINTS; i++) assertEquals("joint " + i, 1f, boot.pop(i), 0.01f);
        for (int i = 0; i < Boot.BONES.length; i++) assertEquals("bone " + i, 1f, boot.lit(i), 0.01f);
    }

    @Test
    public void nothingOpensBehindTheOpening() {
        Rig rig = new Rig();
        World world = new World(rig, new Settings(), "", false);
        world.covered = true;
        HeadPose pose = new HeadPose();
        long now = 1_000_000_000L;
        for (int i = 0; i < 200; i++) world.frame(now += 11_000_000L, 0.011f, now, pose);
        assertNull(world.stage.find(Stage.HOME));
        world.covered = false;
        world.frame(now + 11_000_000L, 0.011f, now, pose);
        assertTrue(world.stage.find(Stage.HOME) != null);
    }

    @Test
    public void aWebWindowKeepsItsCoverUntilThePageShows() {
        Rig rig = new Rig();
        rig.world.launch("youtube");
        Win w = rig.world.stage.find("youtube");
        rig.run(1f);
        assertEquals(1f, w.cover, 0f);
        rig.world.onWebLoading("youtube", false);
        rig.run(0.5f);
        assertEquals(0f, w.cover, 0f);
        // Following a link only shows the thin bar.
        rig.world.onWebLoading("youtube", true);
        rig.run(0.5f);
        assertEquals(0f, w.cover, 0f);
    }

    @Test
    public void aPageThatNeverAnswersIsUncoveredAnyway() {
        Rig rig = new Rig();
        rig.world.launch("google");
        rig.run(13f);
        assertEquals(0f, rig.world.stage.find("google").cover, 0f);
    }
}
