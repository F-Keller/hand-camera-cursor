package com.handcamera.ar.core;

/** One physical hand followed over time: where it aims, whether it pinches, whether it taps. */
public final class HandTrack {
    private static final long MS = 1_000_000L;

    // Measured on photos of real pinches: the fingertips read 8-25 mm apart while they touch and
    // 44 mm or more on an open hand. The model's depth is wrong by up to 70 mm on a hand seen from
    // the front, so the image decides. But with the index pointing away from the camera, or the
    // hand seen edge-on, open fingers line up in the image too; there the depth is good to 20-35 mm
    // and has to agree.
    private static final float PINCH_CLOSE = 0.0255f;
    private static final float PINCH_FIRM = 0.0175f;
    private static final float PINCH_OPEN = 0.0370f;
    /** The fingers must have been this far apart before a pinch can start. */
    private static final float PINCH_ARM = 0.0310f;
    private static final float PINCH_CLOSING_SPEED = 0.045f;
    private static final float DEPTH_TRUST = 0.15f;
    private static final float DEPTH_TRUST_HIDDEN = 0.70f;
    private static final float FIST_REACH = 0.90f;
    /** Measured on real fists: 0.73-0.80, against 0.96 or more for a pinch. */
    private static final float FIST_CERTAIN = 0.83f;

    /** Where the ray lands relative to the knuckles: a bit above, so the hand does not hide it. */
    private static final float AIM_GAIN_X = 1.10f;
    private static final float AIM_GAIN_Y = 1.30f;
    private static final float AIM_LIFT = 0.20f;
    private static final float AIM_INWARD = 0.03f;

    /** Bridges frames in which the model loses the hand, so a drag does not break. */
    public static final long LOST_AFTER_NS = 220 * MS;

    private static final float SIDE_TAU = 0.6f;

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

    /** Smoothed colour of the hand, and how sure it is (0..1). */
    public final float[] skin = new float[3];
    public float skinKnown;

    public boolean pinched;
    /** 0 open .. 1 touching. */
    public float pinchStrength;
    public long pinchStartNs;
    /** The last pinch turned out to be a closing hand: whatever it held is to be let go, unclicked. */
    public boolean spoiled;
    /** The fingers were seen apart since the last pinch or fist. */
    private boolean armed;
    private int openFrames;
    private int apartFrames;
    private int closeFrames;
    /** Smoothed {@link #lineUp}. */
    private float hidden;
    private int fistFrames;
    /** Set while the finger is over the keyboard: tapping comes first there, a pinch must be clear. */
    public boolean overKeys;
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

    /** Evidence for the right hand (1) or the left (-1), gathered over about a second. */
    private float side;
    private float inward;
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
        spoiled = false;
        overKeys = false;
        armed = false;
        openFrames = 0;
        apartFrames = 0;
        closeFrames = 0;
        fistFrames = 0;
        hidden = lineUp(s);
        skinKnown = 0f;
        pinchStrength = 0f;
        tapped = false;
        right = s.right;
        side = right ? 0.3f : -0.3f;
        inward = right ? -AIM_INWARD : AIM_INWARD;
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

        updateSide(s, dt, timeNs);
        sample.right = right;

        float measured = Geo.clamp(s.distance(), 0.18f, 1.1f);
        distance += Geo.follow(dt, 0.55f) * (measured - distance);
        float beyond = Geo.clamp(-s.wz[HandSample.INDEX_TIP], 0f, 0.11f);
        tipBeyond += Geo.follow(dt, 0.55f) * (beyond - tipBeyond);
        facing += Geo.follow(dt, 0.07f) * (sample.palmFacing() - facing);

        updateSkin(s, dt);

        for (int i = 0; i < HandSample.POINTS; i++) pose.toWorld(s.x[i], s.y[i], world[i]);

        float ax = 0.6f * s.x[HandSample.INDEX_MCP] + 0.4f * s.x[HandSample.MIDDLE_MCP];
        float ay = 0.6f * s.y[HandSample.INDEX_MCP] + 0.4f * s.y[HandSample.MIDDLE_MCP];
        float cx = AIM_GAIN_X * ax + inward;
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
        // Whatever follows a fist starts from scratch, or opening it would look like a tap.
        if (fistFrames > 0) tap.reset();
    }

    /**
     * The model mixes up left and right for a few frames at a time, which would turn the palm
     * around and make the ray jump. A hand cannot change sides, so only lasting evidence counts,
     * and none while the fingers are closed.
     */
    private void updateSide(HandSample s, float dt, long timeNs) {
        if (pinched) return;
        side += Geo.follow(dt, SIDE_TAU) * ((s.right ? 1f : -1f) - side);
        float doubt = 0.6f * Geo.clamp((timeNs - firstSeenNs) * 1e-9f / 0.7f, 0f, 1f);
        if (right ? side < -doubt : side > doubt) right = !right;
        inward += Geo.follow(dt, 0.3f) * ((right ? -AIM_INWARD : AIM_INWARD) - inward);
    }

    /** Whether it is clear which hand this is; the palm cannot be told from the back otherwise. */
    public boolean sideIsSure() {
        return right ? side > 0.45f : side < -0.45f;
    }

    /** Two hands cannot both be the right one; the tracker decides which of them gives in. */
    void turnInto(boolean rightHand) {
        if (right == rightHand || pinched) return;
        right = rightHand;
        side = rightHand ? 0.5f : -0.5f;
    }

    float sideEvidence() {
        return Math.abs(side);
    }

    private void updateSkin(HandSample s, float dt) {
        if (!s.hasSkin) {
            skinKnown *= 1f - Geo.follow(dt, 0.5f);
            return;
        }
        float k = skinKnown == 0f ? 1f : Geo.follow(dt, 0.4f);
        for (int c = 0; c < 3; c++) skin[c] += k * (s.skin[c] - skin[c]);
        skinKnown += Geo.follow(dt, 0.12f) * (1f - skinKnown);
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
        hidden += Geo.follow(dt, 0.08f) * (lineUp(sample) - hidden);
        float trust = DEPTH_TRUST + (DEPTH_TRUST_HIDDEN - DEPTH_TRUST) * hidden;
        float deep = trust * (sample.wz[HandSample.THUMB_TIP] - sample.wz[HandSample.INDEX_TIP]);
        float next = Geo.hypot(across, deep);
        if (lastGapNs != 0L) {
            float speed = (next - gap) / dt;
            gapSpeed += 0.6f * (speed - gapSpeed);
        }
        gap = next;
        lastGapNs = timeNs;

        float reach = sample.indexReach();
        boolean folded = reach < FIST_REACH;
        fistFrames = reach < FIST_CERTAIN ? fistFrames + 1 : 0;
        if (overKeys && !pinched) ease *= 0.76f;
        float close = PINCH_CLOSE * ease;
        float open = PINCH_OPEN * ease;
        // Look one frame ahead while the fingers are closing: takes ~30 ms off every click.
        float expected = gap + Math.min(0f, Math.max(gapSpeed, -0.25f)) * 0.03f;
        openFrames = gap > open ? openFrames + 1 : 0;
        apartFrames = gap > PINCH_ARM * ease ? apartFrames + 1 : 0;
        if (fistFrames > 0) {
            armed = false;
        } else if (apartFrames >= 2) {
            armed = true;
        }
        if (!pinched) {
            boolean closing = gapSpeed < -PINCH_CLOSING_SPEED;
            closeFrames = expected < close && (closing || closeFrames > 0) ? closeFrames + 1 : 0;
            // Fingertips that clearly touch count at once; a near miss has to last.
            boolean touching = closeFrames >= 2 || gap < PINCH_FIRM * ease;
            if (ready && armed && !folded && touching) {
                pinched = true;
                spoiled = false;
                closeFrames = 0;
                pinchStartNs = timeNs;
            }
        } else if (fistFrames >= 2 || folded && gap > close) {
            pinched = false;
            spoiled = true;
        } else if (openFrames >= 2 || gap > open * 1.25f) {
            // One noisy frame must not cut a drag in two; clearly open fingers need no second look.
            pinched = false;
        }
        float strength = pinched ? 1f : 1f - Geo.smoothstep(close, open * 1.6f, gap);
        pinchStrength = folded && !pinched ? 0f : strength;
    }

    /** How much the fingertips may merely line up in the image: index pointing away, or hand edge-on. */
    private float lineUp(HandSample s) {
        float away = 1f - Geo.smoothstep(0.30f, 0.55f, s.indexAcross(distance));
        float edgeOn = 1f - Geo.smoothstep(0.20f, 0.45f, Math.abs(facing));
        return Math.max(away, 0.85f * edgeOn);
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
