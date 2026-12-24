package com.handcamera.ar.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Plays a scripted hand through the whole interface at headset speed, as the phone would. */
final class Rig implements Platform {
    static final long FRAME_NS = 11_111_111L;
    /** Time between hand results: 33 ms when the phone keeps up with the camera. */
    static long cameraNs = 33_333_333L;
    static final long LATENCY_NS = 75_000_000L;

    final World world;
    FakeHand hand = new FakeHand(7);
    /** Second hand; ignored while null. */
    FakeHand other;
    boolean visible = true;
    /** Head yaw and pitch in radians. */
    float headYaw;
    float headPitch;
    final List<String> log = new ArrayList<>();
    final StringBuilder typed = new StringBuilder();
    /** Times the menu opened or closed. */
    int menus;
    /** Keys pressed, whatever they do. */
    int keys;
    long now = 5_000_000_000L;

    private long nextCameraNs = now;
    private final ArrayDeque<HandFrame> inFlight = new ArrayDeque<>();
    private final HeadPose pose = new HeadPose();
    private float handX;
    private float handY;

    Rig() {
        world = new World(this, new Settings(), "", false);
        run(0.7f);
        hand.aim(0f, 0f);
    }

    /** Same script, other noise. */
    void reseed(long seed) {
        hand = new FakeHand(seed);
        hand.aim(0f, 0f);
    }

    /** Lets time pass. */
    void run(float seconds) {
        for (long end = now + (long) (seconds * 1e9f); now < end; ) step();
    }

    void step() {
        now += FRAME_NS;
        float[] q = quaternion(headYaw, headPitch);
        world.poses.add(now, q);
        pose.setQuaternion(q[0], q[1], q[2], q[3]);
        if (now >= nextCameraNs) {
            nextCameraNs += cameraNs;
            List<HandSample> seen = new ArrayList<>();
            if (visible) seen.add(hand.sample());
            if (other != null) seen.add(other.sample());
            inFlight.add(new HandFrame(now, seen.toArray(new HandSample[0]), 25f));
        }
        while (!inFlight.isEmpty() && now - inFlight.peek().captureNs >= LATENCY_NS) world.submit(inFlight.poll());
        world.frame(now, FRAME_NS * 1e-9f, now - 40_000_000L, pose);
    }

    /** Head turned right by {@code yaw} and up by {@code pitch}. */
    static float[] quaternion(float yaw, float pitch) {
        float cy = (float) Math.cos(yaw / 2);
        float sy = (float) Math.sin(yaw / 2);
        float cp = (float) Math.cos(pitch / 2);
        float sp = (float) Math.sin(pitch / 2);
        // Cardboard reports the turn that takes the world to the eye, hence the inverse.
        return new float[] {-cy * sp, sy * cp, -sy * sp, cy * cp};
    }

    /** Glides the ray to a point, the way an arm does. */
    void aim(float tx, float ty, float seconds) {
        glide(tx, ty, seconds, false);
    }

    void point(float tx, float ty, float seconds) {
        glide(tx, ty, seconds, true);
    }

    private void glide(float tx, float ty, float seconds, boolean tip) {
        float fromX = handX;
        float fromY = handY;
        for (float t = 0f; t < seconds; t += FRAME_NS * 1e-9f) {
            float s = t / seconds;
            float ease = s * s * s * (10f - 15f * s + 6f * s * s);
            place(fromX + (tx - fromX) * ease, fromY + (ty - fromY) * ease, tip);
            step();
        }
        place(tx, ty, tip);
        step();
    }

    private void place(float x, float y, boolean tip) {
        handX = x;
        handY = y;
        if (tip) {
            hand.point(x, y);
        } else {
            hand.aim(x, y);
        }
    }

    void pinch(float to, float seconds) {
        float from = hand.pinch;
        for (float t = 0f; t < seconds; t += FRAME_NS * 1e-9f) {
            hand.pinch = from + (to - from) * t / seconds;
            step();
        }
        hand.pinch = to;
    }

    void click() {
        pinch(1f, 0.09f);
        run(0.07f);
        pinch(0f, 0.10f);
        run(0.25f);
    }

    /** Folds the index finger down and up again. */
    void tap(float degrees, float seconds) {
        for (float t = 0f; t < seconds; t += FRAME_NS * 1e-9f) {
            hand.fold = degrees * (float) Math.sin(Math.PI * t / seconds);
            step();
        }
        hand.fold = 0f;
    }

    /** Where a window is right now, in tan units of the current head pose. */
    float[] onScreen(Win w, float x, float y) {
        float[] d = new float[3];
        for (int i = 0; i < 3; i++) d[i] = w.dir[i] + x * w.right[i] + y * w.up[i];
        float[] out = new float[2];
        pose.toTan(d, out);
        return out;
    }

    float[] onKey(String label) {
        for (Keyboard.Key key : world.keyboard.keys()) {
            if (key.label.equals(label) || label.equals(" ") && key.kind == Keyboard.SPACE) return onKey(key);
        }
        throw new AssertionError("no key " + label);
    }

    float[] onKey(Keyboard.Key key) {
        Win plane = world.stage.keyboardPlane;
        return onScreen(plane, (2f * key.centreU() - 1f) * plane.halfWidth, (1f - 2f * key.centreV()) * plane.halfHeight);
    }

    int count(String prefix) {
        int n = 0;
        for (String line : log) if (line.startsWith(prefix)) n++;
        return n;
    }

    @Override public void openWeb(String kind, String url, int w, int h) { log.add("open " + kind + " " + w + "x" + h); }
    @Override public void closeWeb(String kind) { log.add("close " + kind); }
    @Override public void resizeWeb(String kind, int w, int h) { log.add("resize " + kind + " " + w + "x" + h); }
    @Override public void touchWeb(String kind, int action, float u, float v, long timeNs) {
        log.add("touch" + action + " " + kind + String.format(java.util.Locale.ROOT, " %.3f %.3f", u, v));
    }
    @Override public void backWeb(String kind) { log.add("back " + kind); }
    @Override public void reloadWeb(String kind) { log.add("reload " + kind); }
    @Override public void probeWebField(String kind, long delayMs) { log.add("probe " + kind); }
    @Override public void typeWeb(String kind, String text) { typed.append(text); }
    @Override public void replaceLastWeb(String kind, String text) { backspaceWeb(kind); typed.append(text); }
    @Override public void backspaceWeb(String kind) { if (typed.length() > 0) typed.setLength(typed.length() - 1); }
    @Override public void enterWeb(String kind) { typed.append('\n'); }
    @Override public void blurWeb(String kind) { log.add("blur " + kind); }
    @Override public void loadLibrary() { log.add("library"); }
    @Override public void loadPhoto(int index) { log.add("photo " + index); }
    @Override public void playSong(int index) { log.add("song " + index); }
    @Override public void setSongPlaying(boolean playing) { log.add("playing " + playing); }
    @Override public int songPosition() { return 0; }
    @Override public void sound(int sound) { 
        if (sound == Interaction.SOUND_MENU) menus++;
        if (sound == Interaction.SOUND_KEY || sound == Interaction.SOUND_DELETE) keys++;
    }
    @Override public void saveSetting(String name, int value) { log.add("save " + name + "=" + value); }
    @Override public void saveNotes(String text) { }
}
