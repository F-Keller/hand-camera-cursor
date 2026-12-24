package com.handcamera.ar.core;

/**
 * The opening: a hand made of light draws itself while the camera and the hand model get ready.
 * When both are, it pinches, and the room opens from between its fingers. It shows real progress
 * and, on the way, the one gesture everything else is built on.
 */
public final class Boot {
    private static final float DRAW_S = 0.85f;
    private static final float PINCH_S = 0.42f;
    private static final float OPEN_S = 0.75f;
    private static final float SLOW_CAMERA_S = 8f;

    /** The user's right hand seen from the back, joints numbered as MediaPipe does. */
    private static final float[] OPEN_HAND = {
        0.05f, -0.95f,
        -0.27f, -0.74f, -0.52f, -0.44f, -0.71f, -0.14f, -0.85f, 0.12f,
        -0.30f, 0.08f, -0.39f, 0.46f, -0.44f, 0.70f, -0.48f, 0.92f,
        -0.04f, 0.15f, -0.06f, 0.57f, -0.07f, 0.84f, -0.08f, 1.07f,
        0.20f, 0.08f, 0.25f, 0.47f, 0.28f, 0.73f, 0.30f, 0.95f,
        0.42f, -0.06f, 0.54f, 0.24f, 0.61f, 0.43f, 0.67f, 0.61f,
    };
    private static final float[] PINCHED_HAND = {
        0.05f, -0.95f,
        -0.26f, -0.73f, -0.48f, -0.39f, -0.63f, -0.07f, -0.69f, 0.21f,
        -0.30f, 0.08f, -0.42f, 0.44f, -0.59f, 0.45f, -0.69f, 0.25f,
        -0.04f, 0.15f, -0.05f, 0.55f, -0.03f, 0.80f, 0.00f, 1.01f,
        0.20f, 0.08f, 0.28f, 0.45f, 0.34f, 0.69f, 0.38f, 0.89f,
        0.42f, -0.06f, 0.56f, 0.21f, 0.65f, 0.38f, 0.72f, 0.54f,
    };
    static final int[][] BONES = {
        {0, 1}, {1, 2}, {2, 3}, {3, 4},
        {0, 5}, {5, 6}, {6, 7}, {7, 8},
        {9, 10}, {10, 11}, {11, 12},
        {13, 14}, {14, 15}, {15, 16},
        {0, 17}, {17, 18}, {18, 19}, {19, 20},
        {5, 9}, {9, 13}, {13, 17},
    };
    /** How far along the drawing each step of a finger is reached. */
    private static final float[] REACHED = {0.36f, 0.56f, 0.70f, 0.80f};
    /** Tan units per unit of the hand above. */
    private static final float SIZE = 0.19f;
    private static final float LIFT = 0.055f;

    private float drawn;
    private float pinch;
    private float open;
    private float seconds;
    private float waited;
    private String caption = "Ligando a câmera";

    /**
     * Advances the opening by one frame.
     *
     * @param problem what went wrong, or null
     */
    public void update(float dt, boolean cameraReady, boolean handsReady, String problem) {
        if (done()) return;
        seconds += dt;
        if (!cameraReady) waited += dt;
        if (problem != null) {
            caption = problem;
        } else if (!cameraReady) {
            caption = waited > SLOW_CAMERA_S ? "Feche outros apps que usam a câmera" : "Ligando a câmera";
        } else if (!handsReady) {
            caption = "Preparando suas mãos";
        } else {
            caption = "";
        }
        float target = cameraReady && handsReady ? 1f : cameraReady || handsReady ? 0.66f : 0.42f;
        drawn = Math.min(target, drawn + dt / DRAW_S);
        if (drawn >= 1f) pinch = Math.min(1f, pinch + dt / PINCH_S);
        if (pinch >= 1f) open = Math.min(1f, open + dt / OPEN_S);
    }

    /** The room starts to show: windows may open. */
    public boolean opening() {
        return open > 0.3f;
    }

    public boolean done() {
        return open >= 1f;
    }

    /** Whether anything of the room can be seen behind the opening. */
    public boolean seesRoom() {
        return open > 0f;
    }

    /** Line under the hand; empty when all is ready. */
    public String caption() {
        return caption;
    }

    float seconds() {
        return seconds;
    }

    float drawn() {
        return drawn;
    }

    float pinch() {
        return Geo.smoothstep(0f, 1f, pinch);
    }

    /** Radius of the hole in tan units: slow to leave the fingers, then quick. */
    float radius() {
        return 1.15f * open * open * (1.6f - 0.6f * open);
    }

    float open() {
        return open;
    }

    /** Position of a joint; axis 0 is x, 1 is y. */
    float joint(int i, int axis) {
        float from = OPEN_HAND[i * 2 + axis];
        float at = from + (PINCHED_HAND[i * 2 + axis] - from) * pinch();
        return at * SIZE + (axis == 1 ? LIFT : 0f);
    }

    /** Where thumb and index meet. */
    float contact(int axis) {
        return 0.5f * (joint(HandSample.THUMB_TIP, axis) + joint(HandSample.INDEX_TIP, axis));
    }

    /** Point of the drawing at which a joint lights up; the fingers follow one another. */
    float reached(int joint) {
        if (joint == 0) return 0f;
        return REACHED[(joint - 1) % 4] + 0.02f * ((joint - 1) / 4);
    }

    /** Part of a bone that is already drawn, 0..1. */
    float lit(int bone) {
        int a = BONES[bone][0];
        int b = BONES[bone][1];
        boolean bridge = (a - 1) % 4 == 0 && (b - 1) % 4 == 0 && a != 0;
        float from = reached(a);
        float to = bridge ? from + 0.12f : reached(b);
        return Geo.clamp((drawn - from) / (to - from), 0f, 1f);
    }

    /** Size of a joint, with a small overshoot as the light arrives. */
    float pop(int joint) {
        float age = (drawn - reached(joint)) / 0.12f;
        if (age <= 0f) return 0f;
        if (age >= 1f) return 1f;
        return age * (1f + 1.6f * (1f - age));
    }
}
