package com.handcamera.ar.core;

import java.util.ArrayList;
import java.util.List;

/** The windows around the user: where they hang, which one is in front, how they make room. */
public final class Stage {
    /** Texture pixels per tan unit; matches what the lens can show, so text stays crisp. */
    public static final float PIXELS_PER_TAN = 1000f;
    public static final int MAX_WINDOWS = 7;
    public static final String HOME = "home";

    private static final float SIDE_GAP = 0.035f;
    private static final float EYE_LINE = -0.03f;

    /** Back to front. */
    public final List<Win> windows = new ArrayList<>();
    public final Win keyboardPlane =
        new Win("keyboard", "", null, Keyboard.HALF_WIDTH, Keyboard.HALF_HEIGHT);
    public boolean keyboardOpen;
    /** The window that receives what is typed. */
    public Win typing;

    private float beforeTypingPitch;
    private float beforeTypingHalfWidth;
    private float beforeTypingHalfHeight;

    /** Result of pointing at the scene. */
    public static final class Hit {
        public Win win;
        public int part;
        /** Position on the window plane, tan units from its centre. */
        public float x;
        public float y;
    }

    private final float[] point = new float[2];

    public Win find(String kind) {
        for (Win w : windows) if (!w.closing && w.kind.equals(kind)) return w;
        return null;
    }

    public Win front() {
        for (int i = windows.size() - 1; i >= 0; i--) {
            Win w = windows.get(i);
            if (!w.closing && !w.kind.equals(HOME)) return w;
        }
        return null;
    }

    public int openCount() {
        int n = 0;
        for (Win w : windows) if (!w.closing && !w.kind.equals(HOME)) n++;
        return n;
    }

    /** Straight ahead at eye level, unless the user is leaning back or looking well up or down. */
    static float comfortablePitch(float headPitch) {
        return headPitch - Geo.clamp(headPitch, -0.30f, 0.30f) + EYE_LINE;
    }

    public void open(Win w, HeadPose head) {
        if (!windows.contains(w)) {
            w.appear = 0f;
            windows.add(w);
        } else {
            focus(w);
        }
        w.closing = false;
        float yaw = head.yaw();
        float pitch = comfortablePitch(head.pitch());
        if (w.appear < 0.05f) {
            w.place(yaw, pitch);
        } else {
            w.toYaw = yaw;
            w.toPitch = pitch;
        }
        if (!w.kind.equals(HOME)) makeRoom(w);
    }

    public void focus(Win w) {
        if (windows.remove(w)) windows.add(w);
    }

    public void close(Win w) {
        if (keyboardOpen && typing == w) closeKeyboard();
        w.closing = true;
    }

    /** Slides the other windows sideways until none is behind {@code w}. */
    void makeRoom(Win w) {
        List<Win> onRight = new ArrayList<>();
        List<Win> onLeft = new ArrayList<>();
        for (Win other : windows) {
            if (other == w || other.closing || other.kind.equals(HOME)) continue;
            float gap = Math.abs(other.toPitch - w.toPitch)
                - (float) Math.atan(other.toHalfHeight) - (float) Math.atan(w.toHalfHeight);
            if (gap > 0f) continue;
            float relative = Geo.wrap(other.toYaw - w.toYaw);
            boolean toRight = Math.abs(relative) < 0.02f ? onRight.size() <= onLeft.size() : relative > 0f;
            (toRight ? onRight : onLeft).add(other);
        }
        push(w, onRight, 1f);
        push(w, onLeft, -1f);
    }

    private static void push(Win w, List<Win> others, float side) {
        others.sort((a, b) -> Float.compare(
            side * Geo.wrap(a.toYaw - w.toYaw), side * Geo.wrap(b.toYaw - w.toYaw)));
        float edge = w.halfAngle() + SIDE_GAP;
        for (Win other : others) {
            float relative = side * Geo.wrap(other.toYaw - w.toYaw);
            float half = other.halfAngle();
            if (relative - half < edge) {
                relative = edge + half;
                other.toYaw = Geo.wrap(w.toYaw + side * relative);
            }
            edge = relative + half + SIDE_GAP;
        }
    }

    /** Turns every window around the user, as if spinning the room. */
    public void rotate(float angle) {
        for (Win w : windows) {
            w.yaw = Geo.wrap(w.yaw + angle);
            w.toYaw = Geo.wrap(w.toYaw + angle);
        }
        keyboardPlane.yaw = Geo.wrap(keyboardPlane.yaw + angle);
        keyboardPlane.toYaw = Geo.wrap(keyboardPlane.toYaw + angle);
    }

    /** Brings the front window back before the user's eyes and the rest along with it. */
    public void recenter(HeadPose head) {
        Win w = keyboardOpen && typing != null ? typing : front();
        if (w == null) w = find(HOME);
        if (w == null) return;
        float turn = Geo.wrap(head.yaw() - w.toYaw);
        float lift = comfortablePitch(head.pitch()) - (keyboardOpen ? beforeTypingPitch : w.toPitch);
        for (Win other : windows) {
            other.toYaw = Geo.wrap(other.toYaw + turn);
            other.toPitch = Geo.clamp(other.toPitch + lift, -1.2f, 1.2f);
        }
        beforeTypingPitch += lift;
        keyboardPlane.toYaw = Geo.wrap(keyboardPlane.toYaw + turn);
        keyboardPlane.toPitch += lift;
    }

    /**
     * Gives the window the shape its page needs: 16:9 for a video, upright for Shorts and TikTok.
     * Returns true when the size changed.
     */
    public boolean setWebMode(Win w, String mode) {
        if (mode.equals(w.mode)) return false;
        boolean typingHere = keyboardOpen && typing == w;
        if (typingHere) closeKeyboard();
        if (w.mode.equals("home")) {
            w.homeHalfWidth = w.toHalfWidth;
            w.homeHalfHeight = w.toHalfHeight;
        }
        w.mode = mode;
        if (mode.equals("video")) {
            w.aspect = 9f / 16f;
            w.toHalfWidth = Math.max(w.homeHalfWidth, 0.44f);
            w.toHalfHeight = w.toHalfWidth * w.aspect;
        } else if (mode.equals("shorts")) {
            w.aspect = 0f;
            w.toHalfHeight = Math.max(w.homeHalfHeight, 0.42f);
            w.toHalfWidth = 0.24f;
        } else {
            w.aspect = 0f;
            w.toHalfWidth = w.homeHalfWidth;
            w.toHalfHeight = w.homeHalfHeight;
        }
        makeRoom(w);
        return true;
    }

    /** Shows the keyboard and fits the window above it, like a phone does. */
    public void openKeyboard(Win w, HeadPose head) {
        if (keyboardOpen && typing == w) return;
        if (keyboardOpen) closeKeyboard();
        keyboardOpen = true;
        typing = w;
        beforeTypingPitch = w.toPitch;
        beforeTypingHalfWidth = w.toHalfWidth;
        beforeTypingHalfHeight = w.toHalfHeight;
        float base = comfortablePitch(head.pitch());
        float yaw = head.yaw();
        w.toHalfHeight = Math.min(w.toHalfHeight, 0.205f);
        float keyboardPitch = base - 0.222f;
        float keyboardTop = keyboardPitch + (float) Math.atan(Keyboard.HALF_HEIGHT);
        w.toYaw = yaw;
        w.toPitch = keyboardTop + 0.018f
            + (float) Math.atan(w.toHalfHeight + Win.CHROME_GAP + Win.CHROME_HEIGHT);
        if (keyboardPlane.appear < 0.05f) {
            keyboardPlane.place(yaw, keyboardPitch);
        } else {
            keyboardPlane.toYaw = yaw;
            keyboardPlane.toPitch = keyboardPitch;
        }
        focus(w);
        makeRoom(w);
    }

    public void closeKeyboard() {
        if (!keyboardOpen) return;
        keyboardOpen = false;
        if (typing != null) {
            typing.toHalfWidth = beforeTypingHalfWidth;
            typing.toHalfHeight = beforeTypingHalfHeight;
            typing.toPitch = beforeTypingPitch;
        }
        typing = null;
    }

    /** Moves a window by hand; the keyboard goes along with the window it types into. */
    void moveTo(Win w, float yaw, float pitch) {
        pitch = Geo.clamp(pitch, -1.2f, 1.2f);
        if (keyboardOpen && typing == w) {
            keyboardPlane.toYaw = Geo.wrap(keyboardPlane.toYaw + Geo.wrap(yaw - w.toYaw));
            keyboardPlane.toPitch += pitch - w.toPitch;
            beforeTypingPitch += pitch - w.toPitch;
        }
        w.toYaw = Geo.wrap(yaw);
        w.toPitch = pitch;
        w.placedByUser = true;
    }

    /** Advances animations. Returns a window whose closing animation just ended, or null. */
    public Win update(float dt) {
        Win gone = null;
        for (int i = windows.size() - 1; i >= 0; i--) {
            Win w = windows.get(i);
            w.animate(dt);
            if (w.closing && w.appear < 0.04f && gone == null) {
                windows.remove(i);
                gone = w;
            }
        }
        keyboardPlane.closing = !keyboardOpen;
        keyboardPlane.animate(dt);
        return gone;
    }

    /** Topmost thing under a ray from the head. */
    public boolean pick(float[] ray, Hit out) {
        for (int i = windows.size() - 1; i >= 0; i--) {
            Win w = windows.get(i);
            if (w.closing || w.appear < 0.5f || !w.project(ray, point)) continue;
            int part = w.partAt(point[0], point[1]);
            if (part == Win.NONE) continue;
            out.win = w;
            out.part = part;
            out.x = point[0];
            out.y = point[1];
            return true;
        }
        out.win = null;
        out.part = Win.NONE;
        return false;
    }

    /** Keyboard coordinates (0..1 from top left) under a ray; false when it is out of reach. */
    public boolean onKeyboard(float[] ray, float[] uv) {
        if (!keyboardOpen || keyboardPlane.appear < 0.6f || !keyboardPlane.project(ray, point)) return false;
        uv[0] = 0.5f + 0.5f * point[0] / keyboardPlane.halfWidth;
        uv[1] = 0.5f - 0.5f * point[1] / keyboardPlane.halfHeight;
        return uv[0] > -0.05f && uv[0] < 1.05f && uv[1] > -0.08f && uv[1] < 1.12f;
    }
}
