package com.handcamera.ar.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TypingTest {
    private static Rig typing() {
        Rig rig = new Rig();
        rig.world.launch("google");
        rig.run(1f);
        rig.world.onWebField("google", true, "", false);
        rig.hand.tilt = 62f;
        rig.run(0.8f);
        assertTrue(rig.world.stage.keyboardOpen);
        return rig;
    }

    private static void type(Rig rig, String text, float travel, float degrees, float tap) {
        for (int i = 0; i < text.length(); i++) {
            float[] key = rig.onKey(text.substring(i, i + 1));
            rig.point(key[0], key[1], travel);
            rig.run(0.06f);
            rig.tap(degrees, tap);
            rig.run(0.05f);
        }
        rig.run(0.3f);
    }

    @Test
    public void typesAWordWithAirTaps() {
        Rig rig = typing();
        type(rig, "ola mundo", 0.30f, 26f, 0.24f);
        assertEquals("ola mundo", rig.typed.toString());
    }

    @Test
    public void typesALongTextWithoutExtraOrMissingLetters() {
        Rig rig = typing();
        String text = "quero mandar uma mensagem para voce agora mesmo por favor";
        type(rig, text, 0.26f, 24f, 0.22f);
        assertEquals(text, rig.typed.toString());
    }

    @Test
    public void repeatedLettersCountOnceEach() {
        Rig rig = typing();
        type(rig, "aaabbb", 0.12f, 26f, 0.22f);
        assertEquals("aaabbb", rig.typed.toString());
    }

    @Test
    public void slidingOverTheKeysTypesNothing() {
        Rig rig = typing();
        for (int i = 0; i < 40; i++) {
            Keyboard.Key[] keys = rig.world.keyboard.keys();
            float[] key = rig.onKey(keys[(i * 7) % keys.length]);
            rig.point(key[0], key[1], 0.35f);
        }
        assertEquals("", rig.typed.toString());
    }

    @Test
    public void hoveringTypesNothing() {
        Rig rig = typing();
        float[] key = rig.onKey("g");
        rig.point(key[0], key[1], 0.4f);
        rig.typed.setLength(0);
        rig.run(20f);
        assertEquals("", rig.typed.toString());
    }

    @Test
    public void pinchingOnAKeyAlsoTypes() {
        Rig rig = typing();
        for (String s : new String[] {"o", "i"}) {
            float[] key = rig.onKey(s);
            rig.point(key[0], key[1], 0.4f);
            rig.run(0.15f);
            rig.click();
        }
        assertEquals("oi", rig.typed.toString());
    }

    @Test
    public void holdingAPinchOnBackspaceKeepsErasing() {
        Rig rig = typing();
        rig.typed.append("abcdefghijklmnopqrstuvwxyz");
        for (Keyboard.Key key : rig.world.keyboard.keys()) {
            if (key.kind != Keyboard.BACKSPACE) continue;
            float[] p = rig.onKey(key);
            rig.point(p[0], p[1], 0.4f);
        }
        rig.run(0.15f);
        rig.pinch(1f, 0.09f);
        rig.run(1.2f);
        rig.pinch(0f, 0.1f);
        // The camera shows the open fingers a moment later.
        rig.run(0.1f);
        assertTrue("left: " + rig.typed, rig.typed.length() < 19);
        int left = rig.typed.length();
        rig.run(0.5f);
        assertEquals(left, rig.typed.length());
    }

    @Test
    public void accentsReplaceTheLetterJustTyped() {
        Rig rig = typing();
        type(rig, "a", 0.3f, 26f, 0.24f);
        Keyboard.Key tilde = null;
        for (Keyboard.Key key : rig.world.keyboard.variants()) if (key != null && key.label.equals("ã")) tilde = key;
        float[] p = rig.onKey(tilde);
        rig.point(p[0], p[1], 0.35f);
        rig.run(0.1f);
        rig.tap(26f, 0.24f);
        rig.run(0.3f);
        assertEquals("ã", rig.typed.toString());
    }

    @Test
    public void aPageThatLosesFocusClosesTheKeyboard() {
        Rig rig = typing();
        rig.world.onWebField("google", false, "", false);
        assertFalse(rig.world.stage.keyboardOpen);
    }

    @Test
    public void keyboardOpenedByButtonStaysOpenWithoutAField() {
        Rig rig = typing();
        rig.world.hideKeyboard();
        rig.world.windowButton(rig.world.stage.find("google"), Win.KEYBOARD);
        rig.world.onWebField("google", false, "", false);
        assertTrue(rig.world.stage.keyboardOpen);
    }

    @Test
    public void passwordsAreMasked() {
        Rig rig = typing();
        rig.world.onWebField("google", true, "abc", true);
        assertEquals("•••", rig.world.echo());
    }

    @Test
    public void everyKeyCanBeReached() {
        Keyboard keyboard = new Keyboard();
        for (int page = 0; page < 3; page++) {
            for (Keyboard.Key key : keyboard.keys(page)) {
                assertTrue(key.label, key.left >= -0.001f && key.right <= 1.001f && key.bottom <= 1.001f);
            }
        }
        for (float v = 0.2f; v < 1f; v += 0.05f) {
            for (float u = 0f; u < 1f; u += 0.01f) {
                assertTrue("gap at " + u + "," + v, keyboard.keyAt(u, v, null) != null);
            }
        }
    }
}
