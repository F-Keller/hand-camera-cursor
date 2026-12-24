package com.handcamera.ar.core;

/**
 * One Euro filter: smooths hard while the hand is still and lets go when it moves fast, so the
 * cursor neither trembles nor lags. See Casiez et al., CHI 2012.
 */
public final class OneEuro {
    private final float minCutoff;
    private final float beta;
    private final float derivativeCutoff;
    private final boolean angle;
    private boolean ready;
    private long lastNs;
    private float value;
    private float rawPrevious;
    private float speed;

    public OneEuro(float minCutoff, float beta, float derivativeCutoff, boolean angle) {
        this.minCutoff = minCutoff;
        this.beta = beta;
        this.derivativeCutoff = derivativeCutoff;
        this.angle = angle;
    }

    public void reset() {
        ready = false;
        speed = 0f;
    }

    public float value() {
        return value;
    }

    /** Units per second. */
    public float speed() {
        return speed;
    }

    public float filter(float raw, long timeNs) {
        if (!ready) {
            ready = true;
            value = raw;
            rawPrevious = raw;
            speed = 0f;
            lastNs = timeNs;
            return value;
        }
        float dt = (timeNs - lastNs) * 1e-9f;
        if (dt <= 0f) return value;
        dt = Math.min(dt, 0.25f);
        lastNs = timeNs;
        if (angle) raw = rawPrevious + Geo.wrap(raw - rawPrevious);
        float rawSpeed = (raw - rawPrevious) / dt;
        rawPrevious = raw;
        speed += alpha(derivativeCutoff, dt) * (rawSpeed - speed);
        float cutoff = minCutoff + beta * Math.abs(speed);
        value += alpha(cutoff, dt) * (raw - value);
        return value;
    }

    private static float alpha(float cutoff, float dt) {
        float tau = 1f / (2f * (float) Math.PI * cutoff);
        return 1f / (1f + tau / dt);
    }
}
