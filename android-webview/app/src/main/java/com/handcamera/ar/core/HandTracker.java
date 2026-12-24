package com.handcamera.ar.core;

/** Keeps the identity of up to two hands across frames, whatever order the model lists them in. */
public final class HandTracker {
    private static final float MIN_SCORE = 0.55f;
    /** Nobody's arm is longer than this, so such a hand belongs to someone else (metres). */
    private static final float MAX_REACH = 1.0f;
    /** Largest jump of the palm between frames that still counts as the same hand (radians). */
    private static final float MAX_JUMP = 0.42f;

    public final HandTrack[] tracks = {new HandTrack(), new HandTrack()};
    private final HeadPose pose = new HeadPose();
    private final float[] centre = new float[2];
    private final float[] dirA = new float[3];
    private final float[] dirB = new float[3];
    private float pinchEase = 1f;

    /** Above 1 accepts looser pinches, below 1 asks for a firmer touch. */
    public void setPinchEase(float ease) {
        pinchEase = ease;
    }

    public void update(HandFrame frame, PoseHistory poses) {
        poses.sample(frame.captureNs, pose);
        HandSample first = null;
        HandSample second = null;
        for (HandSample s : frame.hands) {
            if (s == null || s.score < MIN_SCORE || s.distance() > MAX_REACH) continue;
            if (first == null) {
                first = s;
            } else if (second == null) {
                second = s;
            }
        }
        if (first != null && second != null && sameHand(first, second)) {
            if (second.score > first.score) first = second;
            second = null;
        }

        HandTrack a = tracks[0];
        HandTrack b = tracks[1];
        HandSample forA = null;
        HandSample forB = null;
        if (first != null && second != null) {
            float straight = cost(a, first) + cost(b, second);
            float crossed = cost(a, second) + cost(b, first);
            if (straight <= crossed) {
                forA = first;
                forB = second;
            } else {
                forA = second;
                forB = first;
            }
        } else if (first != null) {
            if (cost(a, first) <= cost(b, first)) {
                forA = first;
            } else {
                forB = first;
            }
        }
        feed(a, forA, frame.captureNs);
        feed(b, forB, frame.captureNs);
        if (a.live && b.live && a.right == b.right) {
            // Two hands cannot both be the right one. The one seen less clearly gives in; when both
            // are as clear, the one further left is the left hand.
            boolean aFurtherRight = a.sample.x[HandSample.MIDDLE_MCP] > b.sample.x[HandSample.MIDDLE_MCP];
            float clearer = a.sideEvidence() - b.sideEvidence();
            boolean aStays = Math.abs(clearer) > 0.25f ? clearer > 0f : aFurtherRight == a.right;
            (aStays ? b : a).turnInto(!a.right);
        }
    }

    /** Drops hands that have not been seen for a while. Call once per rendered frame. */
    public void expire(long nowCaptureNs) {
        for (HandTrack track : tracks) {
            if (track.live && nowCaptureNs - track.lastSeenNs > HandTrack.LOST_AFTER_NS) track.lose();
        }
    }

    private void feed(HandTrack track, HandSample s, long timeNs) {
        if (s == null) {
            if (track.live && timeNs - track.lastSeenNs > HandTrack.LOST_AFTER_NS) track.lose();
            return;
        }
        if (track.live && jump(track, s) > MAX_JUMP) track.lose();
        if (track.live) {
            track.update(s, pose, timeNs, pinchEase);
        } else {
            track.start(s, pose, timeNs);
        }
    }

    private float cost(HandTrack track, HandSample s) {
        if (!track.live) return s.right == (track == tracks[1]) ? 0.30f : 0.34f;
        float jump = jump(track, s);
        return (jump > MAX_JUMP ? 1f + jump : jump) + (s.right == track.right ? 0f : 0.05f);
    }

    private float jump(HandTrack track, HandSample s) {
        HandTrack.palmCentre(s, centre);
        pose.toWorld(centre[0], centre[1], dirA);
        for (int i = 0; i < 3; i++) {
            dirB[i] = track.world[0][i] + track.world[5][i] + track.world[9][i] + track.world[17][i];
        }
        Geo.normalize(dirB);
        return (float) Math.acos(Geo.clamp(Geo.dot(dirA, dirB), -1f, 1f));
    }

    /** The model sometimes reports one hand twice. */
    private boolean sameHand(HandSample p, HandSample q) {
        HandTrack.palmCentre(p, centre);
        float x = centre[0];
        float y = centre[1];
        HandTrack.palmCentre(q, centre);
        float apart = Geo.hypot(x - centre[0], y - centre[1]);
        float size = Geo.hypot(p.x[0] - p.x[9], p.y[0] - p.y[9]);
        return apart < 0.45f * size;
    }
}
