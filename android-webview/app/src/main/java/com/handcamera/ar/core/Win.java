package com.handcamera.ar.core;

/** A window hanging in the room: a flat rectangle one metre away, facing the user. */
public final class Win {
    public static final int NONE = 0;
    public static final int CONTENT = 1;
    public static final int BAR = 2;
    public static final int CLOSE = 3;
    public static final int BACK = 4;
    public static final int RELOAD = 5;
    public static final int KEYBOARD = 6;
    public static final int CORNER = 7;

    /** Strip with the move bar and buttons, hanging under the window (tan units). */
    public static final float CHROME_GAP = 0.016f;
    public static final float CHROME_HEIGHT = 0.066f;
    private static final float CORNER_REACH = 0.050f;
    private static final float CORNER_INSIDE = 0.014f;

    public static final float MIN_HALF_WIDTH = 0.20f;
    public static final float MIN_HALF_HEIGHT = 0.15f;
    public static final float MAX_HALF_WIDTH = 0.75f;
    public static final float MAX_HALF_HEIGHT = 0.60f;

    public final String kind;
    public final String title;
    /** Null for web windows, whose content lives in a WebView. */
    public final NativeApp app;

    public float yaw;
    public float pitch;
    public float halfWidth;
    public float halfHeight;
    public float toYaw;
    public float toPitch;
    public float toHalfWidth;
    public float toHalfHeight;
    /** 0 hidden .. 1 fully shown. */
    public float appear;
    public boolean closing;
    /** Set once the user moves or resizes it, so automatic layouts leave it alone. */
    public boolean placedByUser;
    /** Mode the page asked for (YouTube video, Shorts); see {@link Stage#setWebMode}. */
    public String mode = "home";
    public boolean loading;
    /** 1 while a web page has not shown anything yet, then fades to 0. */
    public float cover;
    float coverSeconds;
    boolean uncovered;
    /** Height over width that resizing must keep, or 0 when any shape is fine. */
    public float aspect;
    /** Size of the picture that was last asked for. */
    public int pixelsWide;
    public int pixelsHigh;
    float homeHalfWidth;
    float homeHalfHeight;

    public final float[] dir = new float[3];
    public final float[] right = new float[3];
    public final float[] up = new float[3];

    public Win(String kind, String title, NativeApp app, float halfWidth, float halfHeight) {
        this.kind = kind;
        this.title = title;
        this.app = app;
        this.halfWidth = halfWidth;
        this.halfHeight = halfHeight;
        toHalfWidth = halfWidth;
        toHalfHeight = halfHeight;
        homeHalfWidth = halfWidth;
        homeHalfHeight = halfHeight;
    }

    /** Takes the cover off once the page is there, or after a while even if it never says so. */
    void updateCover(float dt) {
        if (cover <= 0f) return;
        coverSeconds += dt;
        if (!loading || coverSeconds > 12f) uncovered = true;
        if (uncovered) cover = Math.max(0f, cover - dt / 0.3f);
    }

    public boolean isWeb() {
        return app == null;
    }

    public void place(float yaw, float pitch) {
        this.yaw = yaw;
        this.pitch = pitch;
        toYaw = yaw;
        toPitch = pitch;
        updateBasis();
    }

    public void updateBasis() {
        Geo.dirFromYawPitch(yaw, pitch, dir);
        right[0] = (float) Math.cos(yaw);
        right[1] = 0f;
        right[2] = (float) Math.sin(yaw);
        Geo.cross(right, dir, up);
    }

    /** Where a ray from the head crosses the window plane, in tan units from its centre. */
    public boolean project(float[] ray, float[] out) {
        float depth = Geo.dot(ray, dir);
        if (depth < 0.2f) return false;
        out[0] = Geo.dot(ray, right) / depth;
        out[1] = Geo.dot(ray, up) / depth;
        return true;
    }

    /** Which part of the window is at a point of its plane. */
    public int partAt(float x, float y) {
        float ax = Math.abs(x);
        float ay = Math.abs(y);
        float overX = ax - halfWidth;
        float overY = ay - halfHeight;
        boolean chromeBand = y < -halfHeight - CHROME_GAP * 0.5f
            && y > -halfHeight - CHROME_GAP - CHROME_HEIGHT * 1.15f;
        if (overX > -CORNER_INSIDE && overY > -CORNER_INSIDE && overX < CORNER_REACH && overY < CORNER_REACH
            && !(chromeBand && overX < 0f)) {
            return CORNER;
        }
        if (overX <= 0f && overY <= 0f) return CONTENT;
        if (chromeBand && overX < 0.01f) {
            float fromLeft = x + halfWidth;
            float fromRight = halfWidth - x;
            if (fromRight < CHROME_HEIGHT * 1.1f) return CLOSE;
            if (isWeb()) {
                if (fromLeft < CHROME_HEIGHT * 1.05f) return BACK;
                if (fromLeft < CHROME_HEIGHT * 2.10f) return RELOAD;
                if (fromLeft < CHROME_HEIGHT * 3.15f) return KEYBOARD;
            }
            return BAR;
        }
        return NONE;
    }

    /** Centre of a chrome button in tan units from the window centre. */
    public float buttonX(int part) {
        switch (part) {
            case CLOSE:
                return halfWidth - CHROME_HEIGHT * 0.5f;
            case BACK:
                return -halfWidth + CHROME_HEIGHT * 0.5f;
            case RELOAD:
                return -halfWidth + CHROME_HEIGHT * 1.55f;
            case KEYBOARD:
                return -halfWidth + CHROME_HEIGHT * 2.60f;
            default: {
                float left = isWeb() ? CHROME_HEIGHT * 3.25f : 0f;
                return (left - CHROME_HEIGHT * 1.1f) * 0.5f;
            }
        }
    }

    public float barHalfWidth() {
        float left = isWeb() ? CHROME_HEIGHT * 3.25f : CHROME_HEIGHT * 1.1f;
        float room = 2f * halfWidth - left - CHROME_HEIGHT * 1.1f;
        return Geo.clamp(room * 0.40f, 0.03f, 0.13f);
    }

    public float chromeY() {
        return -halfHeight - CHROME_GAP - CHROME_HEIGHT * 0.5f;
    }

    /** Half the angle the window covers sideways, with a small margin. */
    float halfAngle() {
        return (float) Math.atan(toHalfWidth) + 0.03f;
    }

    void animate(float dt) {
        float k = Geo.follow(dt, 0.085f);
        yaw = Geo.wrap(yaw + k * Geo.wrap(toYaw - yaw));
        pitch += k * (toPitch - pitch);
        halfWidth += k * (toHalfWidth - halfWidth);
        halfHeight += k * (toHalfHeight - halfHeight);
        float target = closing ? 0f : 1f;
        appear += Geo.follow(dt, closing ? 0.05f : 0.09f) * (target - appear);
        updateBasis();
    }
}
