package com.handcamera.ar.core;

/** Everything found in one camera frame. {@code captureNs} is on the System.nanoTime() clock. */
public final class HandFrame {
    public final long captureNs;
    public final HandSample[] hands;
    public final float inferenceMs;

    public HandFrame(long captureNs, HandSample[] hands, float inferenceMs) {
        this.captureNs = captureNs;
        this.hands = hands;
        this.inferenceMs = inferenceMs;
    }
}
