package com.handcamera.ar.core;

/**
 * Small allocation-free vector helpers.
 *
 * <p>Axes follow OpenGL eye space: +x right, +y up, -z forward. "Tan units" are positions on the
 * plane one metre in front of the eye, so x = tan(horizontal angle).
 */
public final class Geo {
    private Geo() {}

    public static float dot(float[] a, float[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    public static void cross(float[] a, float[] b, float[] out) {
        float x = a[1] * b[2] - a[2] * b[1];
        float y = a[2] * b[0] - a[0] * b[2];
        float z = a[0] * b[1] - a[1] * b[0];
        out[0] = x;
        out[1] = y;
        out[2] = z;
    }

    public static float normalize(float[] v) {
        float length = (float) Math.sqrt(dot(v, v));
        if (length > 1e-9f) {
            v[0] /= length;
            v[1] /= length;
            v[2] /= length;
        }
        return length;
    }

    public static void copy(float[] from, float[] to) {
        to[0] = from[0];
        to[1] = from[1];
        to[2] = from[2];
    }

    /** Yaw grows to the right, pitch grows upwards; (0, 0) is straight ahead (-z). */
    public static void dirFromYawPitch(float yaw, float pitch, float[] out) {
        float cp = (float) Math.cos(pitch);
        out[0] = (float) Math.sin(yaw) * cp;
        out[1] = (float) Math.sin(pitch);
        out[2] = -(float) Math.cos(yaw) * cp;
    }

    public static float yaw(float[] dir) {
        return (float) Math.atan2(dir[0], -dir[2]);
    }

    public static float pitch(float[] dir) {
        return (float) Math.asin(clamp(dir[1], -1f, 1f));
    }

    /** Wraps an angle to (-pi, pi]. */
    public static float wrap(float angle) {
        while (angle > Math.PI) angle -= (float) (2.0 * Math.PI);
        while (angle <= -Math.PI) angle += (float) (2.0 * Math.PI);
        return angle;
    }

    public static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    public static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    public static float smoothstep(float edge0, float edge1, float x) {
        float t = clamp((x - edge0) / (edge1 - edge0), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    public static float hypot(float x, float y) {
        return (float) Math.sqrt(x * x + y * y);
    }

    /** Share of the remaining distance to cover in {@code dt} seconds, whatever the frame rate. */
    public static float follow(float dt, float tau) {
        return tau <= 0f ? 1f : 1f - (float) Math.exp(-dt / tau);
    }

    public static float rad(float degrees) {
        return (float) Math.toRadians(degrees);
    }
}
