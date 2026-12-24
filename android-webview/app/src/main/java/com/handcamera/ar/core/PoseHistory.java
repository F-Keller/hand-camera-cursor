package com.handcamera.ar.core;

/** Recent head orientations, so a camera frame can be paired with the pose it was taken from. */
public final class PoseHistory {
    private static final int SIZE = 128;
    private final long[] times = new long[SIZE];
    private final float[][] quats = new float[SIZE][4];
    private int count;
    private int head = -1;

    public synchronized void clear() {
        count = 0;
        head = -1;
    }

    public synchronized void add(long timeNs, float[] quaternion) {
        if (count > 0 && timeNs <= times[head]) return;
        int next = (head + 1) % SIZE;
        float sign = 1f;
        if (count > 0) {
            float[] last = quats[head];
            float d = last[0] * quaternion[0] + last[1] * quaternion[1]
                + last[2] * quaternion[2] + last[3] * quaternion[3];
            if (d < 0f) sign = -1f;
        }
        for (int i = 0; i < 4; i++) quats[next][i] = sign * quaternion[i];
        times[next] = timeNs;
        head = next;
        if (count < SIZE) count++;
    }

    /** Orientation at {@code timeNs}, clamped to the recorded range. False when nothing is recorded. */
    public synchronized boolean sample(long timeNs, HeadPose out) {
        if (count == 0) return false;
        int newer = head;
        if (timeNs >= times[newer]) {
            set(out, quats[newer]);
            return true;
        }
        for (int i = 1; i < count; i++) {
            int older = (head - i + SIZE) % SIZE;
            if (times[older] <= timeNs) {
                float t = (float) ((double) (timeNs - times[older]) / (double) (times[newer] - times[older]));
                float[] a = quats[older];
                float[] b = quats[newer];
                out.setQuaternion(
                    Geo.lerp(a[0], b[0], t),
                    Geo.lerp(a[1], b[1], t),
                    Geo.lerp(a[2], b[2], t),
                    Geo.lerp(a[3], b[3], t));
                return true;
            }
            newer = older;
        }
        set(out, quats[newer]);
        return true;
    }

    private static void set(HeadPose out, float[] q) {
        out.setQuaternion(q[0], q[1], q[2], q[3]);
    }
}
