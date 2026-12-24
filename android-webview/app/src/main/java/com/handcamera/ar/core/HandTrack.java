package com.handcamera.ar.core;

/** One physical hand followed over time: where it aims, whether it pinches, whether it taps. */
public final class HandTrack {
    private static final long MS = 1_000_000L;

    // Measured on photos of real pinches: the fingertips read 8-25 mm apart while they touch and
    // 44 mm or more on an open hand. Only the image distance is trusted; model depth is too noisy.
    private static final float PINCH_CLOSE = 0.0255f;
    private static final float PINCH_FIRM = 0.0175f;
    private static final float PINCH_OPEN = 0.0370f;
    private static final float PINCH_CLOSING_SPEED = 0.045f;
    private static final float DEPTH_TRUST = 0.15f;
    private static final float FIST_REACH = 0.90f;

    /** Where the ray lands relative to the knuckles: a bit above, so the hand does not hide it. */
    private static final float AIM_GAIN_X = 1.10f;
    private static final float AIM_GAIN_Y = 1.30f;
    private static final float AIM_LIFT = 0.20f;
    private static final float AIM_INWARD = 0.03f;

    /** Bridges frames in which the model loses the hand, so a drag does not break. */
    public static final long LOST_AFTER_NS = 220 * MS;

    private static final int HISTORY = 32;

    public final HandSample sample = new HandSample();
    /** Landmarks as world directions, so they stay on the real hand while the head turns. */
    public final float[][] world = new float[HandSample.POINTS][3];
    public final TapDetector tap = new TapDetector();

    public boolean live;
    /** Seen for long enough to act; filters one-frame ghosts. */
    public boolean ready;
    public boolean right;
    public int frames;
    public long firstSeenNs;
    public long lastSeenNs;
    /** Smoothed distance from the head, metres. */
    public float distance = 0.45f;
    /** How much further than the hand centre the index fingertip is, metres. */
    private float tipBeyond;
    /** Smoothed: 1 palm towards the user, -1 back of the hand. */
    public float facing;

    public boolean pinched;
    /** 0 open .. 1 touching. */
    public float pinchStrength;
    public long pinchStartNs;
    /** Raised once per air tap; whoever handles the tap clears it. */
    public boolean tapped;
    private float gap;
    private long lastGapNs;
    private float gapSpeed;

    private final OneEuro aimYaw = new OneEuro(1.1f, 6.5f, 1.2f, true);
    private final OneEuro aimPitch = new OneEuro(1.1f, 6.5f, 1.2f, false);
    private final OneEuro tipYaw = new OneEuro(2.2f, 9f, 1.5f, true);
    private final OneEuro tipPitch = new OneEuro(2.2f, 9f, 1.5f, false);

    private final long[] histTime = new long[HISTORY];
    private final float[] histAimYaw = new float[HISTORY];
    private final float[] histAimPitch = new float[HISTORY];
    private final float[] histTipYaw = new float[HISTORY];
    private final float[] histTipPitch = new float[HISTORY];
    private int histCount;
    private int histHead = -1;

    private float rightVotes;
    private float baseSpread;
    private float pushDepth;
    private final float[] spreadWindow = new float[3];
    private int spreadCount;
    private final float[] tmp = new float[3];

    public float aimYaw() {
        return aimYaw.value();
    }

    public float aimPitch() {
        return aimPitch.value();
    }

    public float aimYawSpeed() {
        return aimYaw.speed();
    }

    public float aimPitchSpeed() {
        return aimPitch.speed();
    }

    public float tipYaw() {
        return tipYaw.value();
    }

    public float tipPitch() {
        return tipPitch.value();
    }

    public float tipYawSpeed() {
        return tipYaw.speed();
    }

    public float tipPitchSpeed() {
        return tipPitch.speed();
    }

    public float gapMetres() {
        return gap;
    }

    void start(HandSample s, HeadPose pose, long timeNs) {
        live = true;
        ready = false;
        frames = 0;
        firstSeenNs = timeNs;
        pinched = false;
        pinchStrength = 0f;
        tapped = false;
        rightVotes = s.right ? 0.7f : 0.3f;
        right = s.right;
        distance = Geo.clamp(s.distance(), 0.18f, 1.1f);
        tipBeyond = Geo.clamp(-s.wz[HandSample.INDEX_TIP], 0f, 0.11f);
        facing = s.palmFacing();
        gap = PINCH_OPEN * 1.5f;
        lastGapNs = 0L;
        gapSpeed = 0f;
        aimYaw.reset();
        aimPitch.reset();
        tipYaw.reset();
        tipPitch.reset();
        tap.reset();
        histCount = 0;
        histHead = -1;
        spreadCount = 0;
        baseSpread = 0f;
        update(s, pose, timeNs, 1f);
    }

    void lose() {
        live = false;
        ready = false;
        pinched = false;
        pinchStrength = 0f;
        tapped = false;
        tap.reset();
    }

    void update(HandSample s, HeadPose pose, long timeNs, float pinchEase) {
        float dt = frames == 0 ? 0.033f : Geo.clamp((timeNs - lastSeenNs) * 1e-9f, 0.001f, 0.25f);
        copy(s);
        lastSeenNs = timeNs;
        frames++;
        if (frames >= 3) ready = true;

        rightVotes += 0.15f * ((s.right ? 1f : 0f) - rightVotes);
        right = rightVotes > 0.5f;
        sample.right = right;

        float measured = Geo.clamp(s.distance(), 0.18f, 1.1f);
        distance += Geo.follow(dt, 0.55f) * (measured - distance);
        float beyond = Geo.clamp(-s.wz[HandSample.INDEX_TIP], 0f, 0.11f);
        tipBeyond += Geo.follow(dt, 0.55f) * (beyond - tipBeyond);
        facing += Geo.follow(dt, 0.07f) * (sample.palmFacing() - facing);

        for (int i = 0; i < HandSample.POINTS; i++) pose.toWorld(s.x[i], s.y[i], world[i]);

        float ax = 0.6f * s.x[HandSample.INDEX_MCP] + 0.4f * s.x[HandSample.MIDDLE_MCP];
        float ay = 0.6f * s.y[HandSample.INDEX_MCP] + 0.4f * s.y[HandSample.MIDDLE_MCP];
        float cx = AIM_GAIN_X * ax + (right ? -AIM_INWARD : AIM_INWARD);
        float cy = AIM_GAIN_Y * ay + AIM_LIFT;
        pose.toWorld(cx, cy, tmp);
        aimYaw.filter(Geo.yaw(tmp), timeNs);
        aimPitch.filter(Geo.pitch(tmp), timeNs);

        float[] tip = world[HandSample.INDEX_TIP];
        float[] knuckle = world[HandSample.INDEX_MCP];
        tipYaw.filter(Geo.yaw(tip), timeNs);
        tipPitch.filter(Geo.pitch(tip), timeNs);

        histHead = (histHead + 1) % HISTORY;
        if (histCount < HISTORY) histCount++;
        histTime[histHead] = timeNs;
        histAimYaw[histHead] = aimYaw.value();
        histAimPitch[histHead] = aimPitch.value();
        histTipYaw[histHead] = tipYaw.value();
        histTipPitch[histHead] = tipPitch.value();

        updatePinch(timeNs, dt, pinchEase);
        updatePush(dt);

        // World angles times distance: metres across the view, with head motion already removed.
        float reach = distance + tipBeyond;
        float tipX = Geo.yaw(tip) * reach;
        float knuckleX = tipX + Geo.wrap(Geo.yaw(knuckle) - Geo.yaw(tip)) * reach;
        if (tap.add(timeNs, unwrap(tipX, reach), Geo.pitch(tip) * reach,
            unwrapLike(knuckleX, tipX), Geo.pitch(knuckle) * reach, pushDepth)) {
            tapped = true;
        }
    }

    private float unwrapBase;
    private float unwrapOffset;

    /** Keeps yaw continuous when the user faces the +-180 degree seam. */
    private float unwrap(float x, float radius) {
        if (frames <= 1) {
            unwrapOffset = 0f;
        } else {
            float turn = (float) (2.0 * Math.PI) * radius;
            if (x + unwrapOffset - unwrapBase > turn / 2f) unwrapOffset -= turn;
            if (x + unwrapOffset - unwrapBase < -turn / 2f) unwrapOffset += turn;
        }
        unwrapBase = x + unwrapOffset;
        return unwrapBase;
    }

    private float unwrapLike(float x, float reference) {
        return unwrapBase + (x - reference);
    }

    private void updatePinch(long timeNs, float dt, float ease) {
        float dx = sample.x[HandSample.THUMB_TIP] - sample.x[HandSample.INDEX_TIP];
        float dy = sample.y[HandSample.THUMB_TIP] - sample.y[HandSample.INDEX_TIP];
        float across = Geo.hypot(dx, dy) * distance;
        float deep = DEPTH_TRUST * (sample.wz[HandSample.THUMB_TIP] - sample.wz[HandSample.INDEX_TIP]);
        float next = Geo.hypot(across, deep);
        if (lastGapNs != 0L) {
            float speed = (next - gap) / dt;
            gapSpeed += 0.6f * (speed - gapSpeed);
        }
        gap = next;
        lastGapNs = timeNs;

        boolean folded = sample.indexReach() < FIST_REACH;
        float close = PINCH_CLOSE * ease;
        float open = PINCH_OPEN * ease;
        // Look one frame ahead while the fingers are closing: takes ~30 ms off every click.
        float expected = gap + Math.min(0f, Math.max(gapSpeed, -0.25f)) * 0.03f;
        if (!pinched) {
            boolean closing = gapSpeed < -PINCH_CLOSING_SPEED;
            boolean touching = expected < close && closing || gap < PINCH_FIRM * ease;
            if (ready && !folded && touching) {
                pinched = true;
                pinchStartNs = timeNs;
            }
        } else if (gap > open || (folded && gap > close)) {
            pinched = false;
        }
        float strength = pinched ? 1f : 1f - Geo.smoothstep(close, open * 1.6f, gap);
        pinchStrength = folded && !pinched ? 0f : strength;
    }

    private void updatePush(float dt) {
        float spread = sample.palmSpread();
        spreadWindow[spreadCount % 3] = spread;
        spreadCount++;
        float steady = spreadCount < 3 ? spread : median(spreadWindow[0], spreadWindow[1], spreadWindow[2]);
        if (baseSpread <= 0f) baseSpread = steady;
        baseSpread += Geo.follow(dt, 0.9f) * (steady - baseSpread);
        pushDepth = distance * (baseSpread / Math.max(steady, 1e-5f) - 1f);
    }

    /** Aim at an earlier moment: a pinch drags the ray a little, so clicks land where it was. */
    public void aimAt(long timeNs, float[] yawPitch) {
        lookBack(timeNs, histAimYaw, histAimPitch, yawPitch);
    }

    public void tipAt(long timeNs, float[] yawPitch) {
        lookBack(timeNs, histTipYaw, histTipPitch, yawPitch);
    }

    private void lookBack(long timeNs, float[] yaws, float[] pitches, float[] out) {
        int best = histHead;
        for (int i = 0; i < histCount; i++) {
            int k = (histHead - i + HISTORY) % HISTORY;
            best = k;
            if (histTime[k] <= timeNs) break;
        }
        if (best < 0) return;
        out[0] = yaws[best];
        out[1] = pitches[best];
    }

    /** Middle of the palm in tan units, for telling hands apart between frames. */
    static void palmCentre(HandSample s, float[] out) {
        out[0] = 0.25f * (s.x[0] + s.x[5] + s.x[9] + s.x[17]);
        out[1] = 0.25f * (s.y[0] + s.y[5] + s.y[9] + s.y[17]);
    }

    private void copy(HandSample s) {
        System.arraycopy(s.x, 0, sample.x, 0, HandSample.POINTS);
        System.arraycopy(s.y, 0, sample.y, 0, HandSample.POINTS);
        System.arraycopy(s.wx, 0, sample.wx, 0, HandSample.POINTS);
        System.arraycopy(s.wy, 0, sample.wy, 0, HandSample.POINTS);
        System.arraycopy(s.wz, 0, sample.wz, 0, HandSample.POINTS);
        sample.score = s.score;
        sample.right = s.right;
    }

    private static float median(float a, float b, float c) {
        return Math.max(Math.min(a, b), Math.min(Math.max(a, b), c));
    }
}
