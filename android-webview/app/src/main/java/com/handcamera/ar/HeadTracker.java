package com.handcamera.ar;

import android.content.Context;

import com.google.cardboard.sdk.CardboardViewApi;
import com.handcamera.ar.core.HeadPose;
import com.handcamera.ar.core.PoseHistory;

/** Head orientation from the Cardboard SDK: now, in the past and a little into the future. */
final class HeadTracker {
    private final CardboardViewApi cardboard;
    private final float[] position = new float[3];
    private final float[] quaternion = new float[4];
    private boolean seen;

    HeadTracker(Context context) {
        cardboard = new CardboardViewApi(context);
    }

    void setScreen(int width, int height) {
        cardboard.setScreenParams(width, height);
    }

    void resume() {
        cardboard.resumeHeadTracker();
    }

    void pause() {
        cardboard.pauseHeadTracker();
    }

    /** GL thread. */
    void close() {
        cardboard.close();
    }

    /** Stores where the head is now. False until the sensors have answered. */
    boolean record(PoseHistory history) {
        cardboard.setDeltaTimeInNs(0L);
        cardboard.getPose(position, quaternion);
        float size = Math.abs(quaternion[0]) + Math.abs(quaternion[1]) + Math.abs(quaternion[2]) + Math.abs(quaternion[3]);
        if (Float.isNaN(size) || size < 0.1f) return seen;
        history.add(System.nanoTime(), quaternion);
        seen = true;
        return true;
    }

    /** Where the head will be in {@code aheadNs}, if it keeps turning as it does now. */
    void predict(long aheadNs, HeadPose out) {
        cardboard.setDeltaTimeInNs(aheadNs);
        cardboard.getPose(position, quaternion);
        out.setQuaternion(quaternion[0], quaternion[1], quaternion[2], quaternion[3]);
    }
}
