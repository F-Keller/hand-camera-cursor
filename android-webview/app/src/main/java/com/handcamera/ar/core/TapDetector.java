package com.handcamera.ar.core;

/**
 * Tells when an index finger taps a key in the air.
 *
 * <p>There is no surface to touch, so a tap is a shape in time. Three shapes count:
 * <ul>
 *   <li>the finger folds down while the knuckle stays nearly put;</li>
 *   <li>the whole hand is pushed away from the face, straight at the key;</li>
 *   <li>the fingertip dips and comes back, however the hand did it.</li>
 * </ul>
 * Sliding from key to key matches none of them: reaching for a lower row moves the knuckle about
 * half as much as the tip, and does not come back. All lengths are in metres.
 */
public final class TapDetector {
    private static final int SIZE = 24;
    private static final long NS = 1_000_000L;

    private static final float FLEX = 0.0115f;
    /** Share of the tip movement that the knuckle may do in a fold. */
    private static final float FLEX_KNUCKLE = 0.38f;
    private static final float DIP = 0.0135f;
    private static final float DIP_MAX = 0.060f;
    private static final float DIP_RETURN = 0.40f;
    private static final float PUSH = 0.025f;
    private static final long FAST_WINDOW = 240 * NS;
    private static final long DIP_WINDOW = 420 * NS;
    private static final long REFRACTORY = 170 * NS;

    private final long[] t = new long[SIZE];
    private final float[] tipX = new float[SIZE];
    private final float[] tipY = new float[SIZE];
    private final float[] knuckleX = new float[SIZE];
    private final float[] knuckleY = new float[SIZE];
    private final float[] depth = new float[SIZE];
    private int count;
    private int head = -1;
    private long lastPressNs = Long.MIN_VALUE / 2;
    private boolean down;
    private boolean downByPush;
    private float downTipY;
    private float restTipY;
    private float downDepth;
    private float restDepth;
    private float threshold = 1f;
    private float progress;
    private long onsetNs;

    /** 1 is normal; smaller values accept lighter taps. */
    public void setThreshold(float scale) {
        threshold = scale;
    }

    public void reset() {
        count = 0;
        head = -1;
        down = false;
        progress = 0f;
    }

    /** 0..1, how far into a tap the finger is. Drives the key animation. */
    public float progress() {
        return progress;
    }

    public boolean isDown() {
        return down;
    }

    /** When the finger started to move for the last tap; the key under it then is the one meant. */
    public long onsetNs() {
        return onsetNs;
    }

    /** Call when something else typed (a pinch), so the same movement is not counted twice. */
    public void suppress(long nowNs) {
        lastPressNs = nowNs;
    }

    /** Adds one frame; true exactly once per tap. Positions are across the view, depth away from it. */
    public boolean add(long timeNs, float tx, float ty, float kx, float ky, float z) {
        if (count > 0 && timeNs - t[head] > 220 * NS) reset();
        head = (head + 1) % SIZE;
        if (count < SIZE) count++;
        t[head] = timeNs;
        tipX[head] = tx;
        tipY[head] = ty;
        knuckleX[head] = kx;
        knuckleY[head] = ky;
        depth[head] = z;

        if (down) {
            float dip = restTipY - downTipY;
            float push = downDepth - restDepth;
            downTipY = Math.min(downTipY, ty);
            downDepth = Math.max(downDepth, z);
            boolean released = downByPush ? z < downDepth - 0.35f * push : ty > downTipY + 0.35f * dip;
            if (released || timeNs - lastPressNs > 450 * NS) {
                down = false;
                // The way back up must not look like the start of the next tap.
                keepLast(2);
            }
            progress = down ? 1f : 0f;
            return false;
        }

        progress = 0f;
        if (timeNs - lastPressNs < REFRACTORY) return false;

        float best = 0f;
        float bestReady = 0f;
        boolean pushed = false;
        int from = -1;
        float travel = 0f;
        for (int back = 1; back < count; back++) {
            int j = index(back);
            int newer = index(back - 1);
            if (timeNs - t[j] > FAST_WINDOW) break;
            travel += Geo.hypot(knuckleX[newer] - knuckleX[j], knuckleY[newer] - knuckleY[j]);
            float tipDrop = tipY[j] - ty;
            float tipSide = tx - tipX[j];
            float knuckleMove = Geo.hypot(kx - knuckleX[j], ky - knuckleY[j]);

            // Folding: what the tip fell beyond any travel of the knuckle.
            float fold = tipDrop - 0.5f * knuckleMove - 0.5f * Math.abs(tipSide);
            float foldPart = knuckleMove < FLEX_KNUCKLE * tipDrop + 0.002f ? fold / (FLEX * threshold) : 0f;

            // Pushing: the hand goes away while staying on the same key. Moving across the view
            // also changes how large the palm looks, so any such travel counts against it.
            float push = z - depth[j] - 0.9f * Math.max(0f, travel + lastStep(j) - 0.014f);
            float pushPart = back >= 2 ? push / (PUSH * threshold) : 0f;

            float part = Math.max(foldPart, pushPart);
            best = Math.max(best, part);
            if (part > bestReady && settledBefore(j)) {
                bestReady = part;
                pushed = pushPart > foldPart;
                from = j;
            }
        }
        if (bestReady >= 1f) return press(timeNs, from, pushed);
        progress = Geo.clamp(best, 0f, 0.95f);
        return dipped(timeNs, ty);
    }

    /** How far the knuckle came in the two frames before {@code j}; depth lags by about that. */
    private float lastStep(int j) {
        int span = (head - j + SIZE) % SIZE;
        float sum = 0f;
        for (int i = 0; i < 2 && span + i + 1 < count; i++) {
            int a = (j - i + SIZE) % SIZE;
            int b = (a - 1 + SIZE) % SIZE;
            sum += Geo.hypot(knuckleX[a] - knuckleX[b], knuckleY[a] - knuckleY[b]);
        }
        return sum;
    }

    /** Down and back up again: caught on the way up, so slower but works for any style of tap. */
    private boolean dipped(long timeNs, float ty) {
        int lowest = -1;
        for (int back = 1; back < count; back++) {
            int k = index(back);
            if (timeNs - t[k] > DIP_WINDOW) break;
            if (lowest < 0 || tipY[k] < tipY[lowest]) lowest = k;
        }
        if (lowest < 0) return false;
        int start = -1;
        for (int back = 1; back < count; back++) {
            int j = index(back);
            if (timeNs - t[j] > DIP_WINDOW) break;
            if (t[j] >= t[lowest]) continue;
            if (start < 0 || tipY[j] > tipY[start]) start = j;
        }
        if (start < 0) return false;
        float fall = tipY[start] - tipY[lowest];
        float rise = ty - tipY[lowest];
        float side = Math.abs(tipX[lowest] - tipX[start]);
        if (fall < DIP * threshold || fall > DIP_MAX || rise < DIP_RETURN * fall || side > 0.6f * fall) return false;
        if (!settledBefore(start) || !isTop(start)) return false;
        press(timeNs, start, false);
        down = false;
        keepLast(1);
        return true;
    }

    private boolean press(long timeNs, int from, boolean pushed) {
        down = true;
        downByPush = pushed;
        lastPressNs = timeNs;
        onsetNs = t[from];
        restTipY = tipY[from];
        downTipY = tipY[head];
        restDepth = depth[from];
        downDepth = depth[head];
        progress = 1f;
        return true;
    }

    /** False when the finger was already coming down before {@code j}: that is an arrival. */
    private boolean isTop(int j) {
        int older = (j - 1 + SIZE) % SIZE;
        return tipY[older] < tipY[j] + 0.002f;
    }

    /** A tap starts from a finger that was hovering, not from one flying across the keyboard. */
    private boolean settledBefore(int j) {
        int older = (j - 1 + SIZE) % SIZE;
        int span = (head - older + SIZE) % SIZE;
        if (span >= count) return false;
        float dt = (t[j] - t[older]) * 1e-9f;
        if (dt <= 0f) return false;
        float speed = Geo.hypot(tipX[j] - tipX[older], tipY[j] - tipY[older]) / dt;
        return speed < 0.32f;
    }

    private int index(int back) {
        return (head - back + SIZE) % SIZE;
    }

    private void keepLast(int n) {
        count = Math.min(count, n);
    }
}
