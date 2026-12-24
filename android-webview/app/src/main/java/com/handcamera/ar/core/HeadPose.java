package com.handcamera.ar.core;

/**
 * Orientation of the head: the eye axes written in world coordinates.
 *
 * <p>CARD_VIEW_MATRIX_ROW_BASIS_VERIFIED_ON_VRBOX_2026_06_11: the axes are the ROWS of the matrix
 * the Cardboard SDK returns. That was checked in the headset: turn right -> panel exits left,
 * look up -> panel exits down. Do not switch to columns.
 */
public final class HeadPose {
    public final float[] right = {1f, 0f, 0f};
    public final float[] up = {0f, 1f, 0f};
    public final float[] forward = {0f, 0f, -1f};

    public void setQuaternion(float x, float y, float z, float w) {
        float n = (float) Math.sqrt(x * x + y * y + z * z + w * w);
        if (n < 1e-6f || Float.isNaN(n)) return;
        x /= n;
        y /= n;
        z /= n;
        w /= n;
        right[0] = 1f - 2f * (y * y + z * z);
        right[1] = 2f * (x * y - z * w);
        right[2] = 2f * (x * z + y * w);
        up[0] = 2f * (x * y + z * w);
        up[1] = 1f - 2f * (x * x + z * z);
        up[2] = 2f * (y * z - x * w);
        forward[0] = -2f * (x * z - y * w);
        forward[1] = -2f * (y * z + x * w);
        forward[2] = -(1f - 2f * (x * x + y * y));
    }

    public void set(HeadPose other) {
        Geo.copy(other.right, right);
        Geo.copy(other.up, up);
        Geo.copy(other.forward, forward);
    }

    public float yaw() {
        return Geo.yaw(forward);
    }

    public float pitch() {
        return Geo.pitch(forward);
    }

    /** Unit world direction of a point given in tan units of this pose. */
    public void toWorld(float tx, float ty, float[] out) {
        out[0] = forward[0] + tx * right[0] + ty * up[0];
        out[1] = forward[1] + tx * right[1] + ty * up[1];
        out[2] = forward[2] + tx * right[2] + ty * up[2];
        Geo.normalize(out);
    }

    /** Rotates an eye-space vector into the world. */
    public void rotateToWorld(float x, float y, float z, float[] out) {
        out[0] = x * right[0] + y * up[0] - z * forward[0];
        out[1] = x * right[1] + y * up[1] - z * forward[1];
        out[2] = x * right[2] + y * up[2] - z * forward[2];
    }

    /** Projects a world direction to tan units. Returns false when it is behind the viewer. */
    public boolean toTan(float[] dir, float[] out) {
        float depth = Geo.dot(dir, forward);
        if (depth <= 0.05f) return false;
        out[0] = Geo.dot(dir, right) / depth;
        out[1] = Geo.dot(dir, up) / depth;
        return true;
    }
}
