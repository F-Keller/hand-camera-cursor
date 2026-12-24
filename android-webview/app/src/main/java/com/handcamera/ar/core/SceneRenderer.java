package com.handcamera.ar.core;

/**
 * Draws what one eye sees: the camera, the windows, the keyboard, the user's own hands on top and
 * the cursors. One pass, no depth buffer: things are drawn from back to front.
 */
public final class SceneRenderer {
    private static final float SHADOW = 0.045f;
    private static final float KEY_FLASH_S = 0.30f;

    private final Gpu gpu;
    private final int passthrough;
    private final int hand;
    private final int pictureExternal;
    private final int pictureBitmap;
    private final int shape;
    private final int[] rayUniforms;
    private final int[] handUniforms;
    private final int[] externalUniforms;
    private final int[] bitmapUniforms;
    private final int[] shapeUniforms;

    private static final String[] RAY_NAMES = {
        "uRect", "uTan", "uWarp", "uCamera", "uCameraMatrix", "uSpin", "uCameraTan",
        "uBone", "uGirth", "uAlpha", "uSoft", "uReach", "uSkin"
    };
    private static final String[] PICTURE_NAMES = {
        "uTan", "uCentre", "uRight", "uUp", "uReach", "uPicture", "uMatrix", "uRegion", "uHalf",
        "uRadius", "uPixel", "uTint"
    };
    private static final String[] SHAPE_NAMES = {
        "uTan", "uCentre", "uRight", "uUp", "uReach", "uHalf", "uRadius", "uSoft", "uFill", "uEdge",
        "uEdgeWidth", "uSweep", "uFade"
    };

    private View view;
    private float pixel;

    // The plane that shapes and pictures are placed on, in eye axes (right, up, ahead).
    private final float[] centre = new float[3];
    private final float[] right = new float[3];
    private final float[] up = new float[3];

    private final float[] warp = new float[9];
    private final float[] tmp = new float[3];
    private final float[] tan = new float[2];
    private final float[] rect = new float[5];
    private final float[] bones = new float[Shaders.BONES * 4];
    private final float[] girth = new float[Shaders.BONES * 2];
    private final float[] jointX = new float[HandSample.POINTS];
    private final float[] jointY = new float[HandSample.POINTS];

    public SceneRenderer(Gpu gpu) {
        this.gpu = gpu;
        passthrough = gpu.program(Shaders.RAY_VERTEX, Shaders.PASSTHROUGH_FRAGMENT);
        hand = gpu.program(Shaders.RAY_VERTEX, Shaders.HAND_FRAGMENT);
        pictureExternal = gpu.program(Shaders.PLANE_VERTEX, Shaders.picture(true));
        pictureBitmap = gpu.program(Shaders.PLANE_VERTEX, Shaders.picture(false));
        shape = gpu.program(Shaders.PLANE_VERTEX, Shaders.SHAPE_FRAGMENT);
        rayUniforms = locate(passthrough, RAY_NAMES);
        handUniforms = locate(hand, RAY_NAMES);
        externalUniforms = locate(pictureExternal, PICTURE_NAMES);
        bitmapUniforms = locate(pictureBitmap, PICTURE_NAMES);
        shapeUniforms = locate(shape, SHAPE_NAMES);
    }

    private int[] locate(int program, String[] names) {
        int[] out = new int[names.length];
        for (int i = 0; i < names.length; i++) out[i] = gpu.uniform(program, names[i]);
        return out;
    }

    /** Draws into the framebuffer that is current; its size must be view.eyeWidth x eyeHeight. */
    public void draw(World world, View view, Pictures pictures) {
        this.view = view;
        pixel = 2f * view.tanY / Math.max(1, view.eyeHeight);
        gpu.blend(false);
        if (view.camera.ready) {
            drawCamera();
        } else {
            gpu.clear(0.043f, 0.125f, 0.153f, 1f);
        }
        gpu.blend(true);
        for (Win w : world.stage.windows) drawWindow(world, w, pictures);
        drawKeyboard(world, pictures);
        for (int i = 0; i < 2; i++) drawHand(world.tracker.tracks[i], world.interaction.hands[i]);
        for (int i = 0; i < 2; i++) {
            drawPointer(world, world.tracker.tracks[i], world.interaction.hands[i], pictures);
        }
        drawOverlays(world, pictures);
        gpu.blend(false);
    }

    /**
     * Fills a framebuffer with the upright camera picture for the hand model, bottom row first in
     * the picture's own order, so reading it back gives the top row first.
     */
    public void drawForAnalysis(View v) {
        view = v;
        gpu.blend(false);
        gpu.use(passthrough);
        for (int i = 0; i < 9; i++) warp[i] = i % 4 == 0 ? 1f : 0f;
        cameraUniforms(rayUniforms, v.cameraTanX, v.cameraTanY);
        // Flipping one axis of the output flips the picture without touching the rays.
        gpu.set(rayUniforms[1], v.cameraTanX, -v.cameraTanY);
        gpu.quad();
    }

    // ---- camera and hands ----------------------------------------------------------------------

    private void drawCamera() {
        gpu.use(passthrough);
        computeWarp();
        cameraUniforms(rayUniforms, view.tanX, view.tanY);
        gpu.set(rayUniforms[1], view.tanX, view.tanY);
        gpu.quad();
    }

    private void computeWarp() {
        HeadPose from = view.pose;
        HeadPose to = view.cameraPose;
        column(0, from.right, to);
        column(3, from.up, to);
        column(6, from.forward, to);
    }

    private void column(int at, float[] axis, HeadPose to) {
        warp[at] = Geo.dot(axis, to.right);
        warp[at + 1] = Geo.dot(axis, to.up);
        warp[at + 2] = Geo.dot(axis, to.forward);
    }

    private void cameraUniforms(int[] u, float halfX, float halfY) {
        gpu.set(u[0], 0f, 0f, halfX, halfY);
        gpu.setMatrix3(u[2], warp);
        gpu.texture(u[3], 0, view.camera.texture, true);
        gpu.setMatrix4(u[4], view.camera.matrix);
        gpu.setMatrix2(u[5], view.cameraSpin);
        gpu.set(u[6], view.cameraTanX, view.cameraTanY);
    }

    private static final int[][] FINGERS = {
        {1, 2}, {2, 3}, {3, 4}, {5, 6}, {6, 7}, {7, 8}, {9, 10}, {10, 11}, {11, 12},
        {13, 14}, {14, 15}, {15, 16}, {17, 18}, {18, 19}, {19, 20},
    };
    private static final int[][] PALM = {{0, 1}, {1, 5}, {0, 5}, {0, 9}, {0, 13}, {0, 17}, {5, 17}};

    private void drawHand(HandTrack track, Interaction.HandUi ui) {
        if (!track.live || ui.fade < 0.02f || !view.camera.ready) return;
        // The landmarks come from an older picture than the one on screen: carry them along.
        float lead = Geo.clamp((view.shownNs - track.lastSeenNs) * 1e-9f, 0f, 0.08f) * 0.9f;
        float shiftX = track.aimYawSpeed() / 1.10f * lead;
        float shiftY = track.aimPitchSpeed() / 1.30f * lead;
        float minX = 9f;
        float maxX = -9f;
        float minY = 9f;
        float maxY = -9f;
        for (int i = 0; i < HandSample.POINTS; i++) {
            if (!view.pose.toTan(track.world[i], tan)) return;
            jointX[i] = tan[0] + shiftX;
            jointY[i] = tan[1] + shiftY;
            minX = Math.min(minX, jointX[i]);
            maxX = Math.max(maxX, jointX[i]);
            minY = Math.min(minY, jointY[i]);
            maxY = Math.max(maxY, jointY[i]);
        }
        float metre = 1f / Math.max(track.distance, 0.2f);
        int k = 0;
        for (int i = 0; i < FINGERS.length; i++) {
            boolean thumb = i < 3;
            boolean last = i % 3 == 2;
            float a = thumb ? 0.0125f : 0.0100f;
            bone(k++, FINGERS[i][0], FINGERS[i][1], a * metre, (last ? a * 0.88f : a) * metre);
        }
        for (int[] p : PALM) bone(k++, p[0], p[1], 0.0165f * metre, 0.0150f * metre);
        // A moving hand is ahead of where its bones were found: look for it a bit further out.
        float speed = Geo.hypot(track.aimYawSpeed() / 1.10f, track.aimPitchSpeed() / 1.30f);
        float ahead = Math.min(0.045f * speed, 0.05f);
        float veil = 0.034f * metre + ahead;
        float margin = 0.017f * metre + veil;
        minX = Math.max(minX - margin, -view.tanX);
        maxX = Math.min(maxX + margin, view.tanX);
        minY = Math.max(minY - margin, -view.tanY);
        maxY = Math.min(maxY + margin, view.tanY);
        if (minX >= maxX || minY >= maxY) return;

        gpu.use(hand);
        computeWarp();
        cameraUniforms(handUniforms, view.tanX, view.tanY);
        gpu.set(handUniforms[0], (minX + maxX) / 2f, (minY + maxY) / 2f, (maxX - minX) / 2f, (maxY - minY) / 2f);
        gpu.set(handUniforms[1], view.tanX, view.tanY);
        gpu.set4(handUniforms[7], bones, Shaders.BONES);
        gpu.set2(handUniforms[8], girth, Shaders.BONES);
        gpu.set(handUniforms[9], ui.fade);
        gpu.set(handUniforms[10], 0.0035f * metre);
        gpu.set(handUniforms[11], 0.0080f * metre + ahead, 0.0045f * metre + ahead, veil);
        gpu.set(handUniforms[12], track.skin[0], track.skin[1], track.skin[2], track.skinKnown);
        gpu.quad();
    }

    private void bone(int k, int a, int b, float from, float to) {
        bones[k * 4] = jointX[a];
        bones[k * 4 + 1] = jointY[a];
        bones[k * 4 + 2] = jointX[b];
        bones[k * 4 + 3] = jointY[b];
        girth[k * 2] = from;
        girth[k * 2 + 1] = to;
    }

    // ---- windows -------------------------------------------------------------------------------

    /** Uses the plane of a window for what is drawn next. False when it is behind the user. */
    private boolean onPlane(Win w, float grow) {
        toEye(w.dir, centre);
        toEye(w.right, right);
        toEye(w.up, up);
        for (int i = 0; i < 3; i++) {
            right[i] *= grow;
            up[i] *= grow;
        }
        return centre[2] > 0.15f;
    }

    private void toEye(float[] world, float[] out) {
        out[0] = Geo.dot(world, view.pose.right);
        out[1] = Geo.dot(world, view.pose.up);
        out[2] = Geo.dot(world, view.pose.forward);
    }

    private void drawWindow(World world, Win w, Pictures pictures) {
        float shown = Geo.smoothstep(0f, 1f, w.appear);
        if (shown < 0.01f || !onPlane(w, 0.93f + 0.07f * shown)) return;
        float hw = w.halfWidth;
        float hh = w.halfHeight;
        float r = Theme.WINDOW_RADIUS;
        soft(0f, -0.012f, hw, hh, r, SHADOW, Theme.alpha(0xFF000000, 0.42f * shown));

        Picture picture = pictures.window(w);
        if (w.cover < 1f && picture != null && picture.ready) {
            picture(picture, hw, hh, r, shown);
            if (w.cover > 0f) box(0f, 0f, hw, hh, r, Theme.alpha(Theme.PETROL, w.cover * shown), 0, 0f);
        } else {
            box(0f, 0f, hw, hh, r, Theme.alpha(Theme.PETROL, shown), 0, 0f);
        }
        if (w.cover > 0f) {
            cover(pictures.cover(w), w.cover * shown);
            onPlane(w, 0.93f + 0.07f * shown);
        } else if (w.loading) {
            loading(w, shown);
        }

        boolean active = false;
        for (Interaction.HandUi ui : world.interaction.hands) {
            boolean here = ui.onSomething && ui.hover.win == w || ui.heldWindow() == w;
            if (!here) continue;
            active = true;
            if (w.app != null) highlightTarget(world, w, ui, shown);
        }
        boolean held = false;
        for (Interaction.HandUi ui : world.interaction.hands) {
            if (ui.heldWindow() == w && ui.isMovingWindow()) held = true;
        }
        box(0f, 0f, hw, hh, r, 0, held ? Theme.alpha(Theme.SUNFLOWER, 0.9f * shown)
            : Theme.alpha(Theme.FOAM, (active ? 0.40f : 0.16f) * shown), held ? 0.0022f : 0.0013f);
        drawChrome(world, w, shown * (active ? 1f : 0.72f), pictures.icons());
    }

    private void highlightTarget(World world, Win w, Interaction.HandUi ui, float shown) {
        boolean holding = ui.heldWindow() == w;
        if ((holding ? ui.heldPart() : ui.hover.part) != Win.CONTENT || ui.isDragging()) return;
        float px = (0.5f + 0.5f * ui.hover.x / w.halfWidth) * w.app.width();
        float py = (0.5f - 0.5f * ui.hover.y / w.halfHeight) * w.app.height();
        if (!w.app.target(px, py, rect)) return;
        float sx = 2f * w.halfWidth / w.app.width();
        float sy = 2f * w.halfHeight / w.app.height();
        float cx = (0.5f * (rect[0] + rect[2])) * sx - w.halfWidth;
        float cy = w.halfHeight - (0.5f * (rect[1] + rect[3])) * sy;
        int edge = holding ? Theme.SUNFLOWER : Theme.FOAM;
        box(cx, cy, (rect[2] - rect[0]) * sx / 2f, (rect[3] - rect[1]) * sy / 2f, rect[4] * sx,
            Theme.alpha(edge, 0.16f * shown), Theme.alpha(edge, 0.9f * shown), 0.0015f);
    }

    private void loading(Win w, float shown) {
        float t = (view.nowNs / 1_000_000L % 1400L) / 1400f;
        float half = w.halfWidth * 0.16f;
        float room = w.halfWidth - half - 0.02f;
        float x = -room + 2f * room * (0.5f - 0.5f * (float) Math.cos(2.0 * Math.PI * t));
        box(x, w.halfHeight - 0.012f, half, 0.004f, 0.004f, Theme.alpha(Theme.FOAM, 0.95f * shown), 0, 0f);
    }

    /** The app's symbol with an arc running around it. Leaves the plane turned. */
    private void cover(Picture p, float alpha) {
        if (p == null || !p.ready) return;
        float scale = 1f / Stage.PIXELS_PER_TAN;
        region(p, 0f, 0f, 0.5f * p.width * scale, 0.5f * p.height * scale, 0f, 0f, 0f, 1f, 1f, alpha);
        float y = (CoverPainter.HEIGHT / 2f - CoverPainter.SYMBOL_Y) * scale;
        for (int i = 0; i < 3; i++) centre[i] += y * up[i];
        float r = 0.088f;
        shape(0f, 0f, r, r, r, pixel * 0.6f, 0, Theme.alpha(Theme.SLATE_LIGHT, 0.55f * alpha), 0.0018f, 1f, 1f, 1f);
        double turn = 2.0 * Math.PI * (view.nowNs / 1_000_000L % 1100L) / 1100.0;
        float c = (float) Math.cos(turn);
        float s = (float) Math.sin(turn);
        for (int i = 0; i < 3; i++) {
            float x = right[i];
            right[i] = c * x - s * up[i];
            up[i] = s * x + c * up[i];
        }
        shape(0f, 0f, r, r, r, pixel * 0.6f, 0, Theme.alpha(Theme.FOAM, alpha), 0.0024f, 0.22f, 1f, 1f);
    }

    private void drawChrome(World world, Win w, float alpha, Picture icons) {
        float y = w.chromeY();
        int part = Win.NONE;
        boolean holding = false;
        for (Interaction.HandUi ui : world.interaction.hands) {
            if (ui.heldWindow() == w) {
                part = ui.heldPart();
                holding = true;
            } else if (ui.onSomething && ui.hover.win == w && !holding) {
                part = ui.hover.part;
            }
        }
        int lit = holding ? Theme.SUNFLOWER : Theme.FOAM;
        boolean bar = part == Win.BAR;
        float barHalf = w.barHalfWidth() * (bar ? 1.12f : 1f);
        float barHeight = bar ? 0.0085f : 0.0065f;
        soft(w.buttonX(Win.BAR), y, barHalf, barHeight, barHeight, 0.012f, Theme.alpha(0xFF000000, 0.45f * alpha));
        box(w.buttonX(Win.BAR), y, barHalf, barHeight, barHeight,
            Theme.alpha(bar ? lit : Theme.FOAM, (bar ? 1f : 0.85f) * alpha), 0, 0f);
        button(w, Win.CLOSE, IconSheet.CLOSE, part, lit, alpha, icons);
        if (w.isWeb()) {
            button(w, Win.BACK, IconSheet.BACK, part, lit, alpha, icons);
            button(w, Win.RELOAD, IconSheet.RELOAD, part, lit, alpha, icons);
            button(w, Win.KEYBOARD, IconSheet.KEYBOARD, part, lit, alpha, icons);
        }
        if (part == Win.CORNER) {
            for (Interaction.HandUi ui : world.interaction.hands) {
                boolean mine = ui.heldWindow() == w || ui.onSomething && ui.hover.win == w;
                if (!mine) continue;
                float sx = ui.hover.x >= 0f ? 1f : -1f;
                float sy = ui.hover.y >= 0f ? 1f : -1f;
                box(sx * (w.halfWidth + 0.006f), sy * (w.halfHeight + 0.006f), 0.017f, 0.017f, 0.017f,
                    Theme.alpha(lit, 0.95f), 0, 0f);
            }
        }
    }

    private void button(Win w, int part, int icon, int hovered, int lit, float alpha, Picture icons) {
        boolean on = part == hovered;
        float x = w.buttonX(part);
        float y = w.chromeY();
        float r = Win.CHROME_HEIGHT * (on ? 0.50f : 0.43f);
        int fill = on ? (part == Win.CLOSE && lit == Theme.FOAM ? Theme.CORAL : lit) : Theme.PETROL;
        box(x, y, r, r, r, Theme.alpha(fill, (on ? 1f : 0.86f) * alpha), 0, 0f);
        icon(icons, icon, x, y, r * 0.80f, Theme.alpha(on ? Theme.INK : Theme.FOAM, alpha));
    }

    // ---- keyboard ------------------------------------------------------------------------------

    private void drawKeyboard(World world, Pictures pictures) {
        Win plane = world.stage.keyboardPlane;
        float shown = Geo.smoothstep(0f, 1f, plane.appear);
        if (shown < 0.01f || !onPlane(plane, 0.94f + 0.06f * shown)) return;
        float hw = plane.halfWidth;
        float hh = plane.halfHeight;
        float r = 26f * 2f * hw / KeyboardPainter.WIDTH;
        soft(0f, -0.012f, hw, hh, r, SHADOW, Theme.alpha(0xFF000000, 0.42f * shown));
        Picture picture = pictures.keyboard();
        if (picture == null || !picture.ready) {
            box(0f, 0f, hw, hh, r, Theme.alpha(Theme.PETROL, shown), 0, 0f);
            return;
        }
        picture(picture, hw, hh, r, shown);
        for (Interaction.HandUi ui : world.interaction.hands) {
            if (ui.mode == Interaction.MODE_TOUCH && ui.key != null) {
                key(ui.key, hw, hh, Theme.alpha(Theme.FOAM, (0.12f + 0.30f * ui.press) * shown),
                    Theme.alpha(Theme.FOAM, 0.95f * shown));
            }
            float age = (view.nowNs - ui.typedNs) * 1e-9f;
            if (ui.typedKey == null || age < 0f || age > KEY_FLASH_S) continue;
            float glow = 1f - Geo.smoothstep(0.35f, 1f, age / KEY_FLASH_S);
            key(ui.typedKey, hw, hh, Theme.alpha(Theme.SUNFLOWER, 0.55f * glow), Theme.alpha(Theme.SUNFLOWER, glow));
            if (ui.typedKey.kind == Keyboard.TEXT) balloon(ui.typedKey, hw, hh, picture, glow);
        }
    }

    private void key(Keyboard.Key key, float hw, float hh, int fill, int edge) {
        float inset = 0.0035f;
        box((2f * key.centreU() - 1f) * hw, (1f - 2f * key.centreV()) * hh,
            (key.right - key.left) * hw - inset, (key.bottom - key.top) * hh - inset, 0.012f, fill, edge, 0.0014f);
    }

    /** The typed letter again, larger and above the finger that covers it. */
    private void balloon(Keyboard.Key key, float hw, float hh, Picture picture, float alpha) {
        float x = (2f * key.centreU() - 1f) * hw;
        float y = (1f - 2f * key.centreV()) * hh + 0.098f;
        float halfW = (key.right - key.left) * hw * 1.25f;
        float halfH = (key.bottom - key.top) * hh * 1.25f;
        region(picture, x, y, halfW, halfH, 0.014f,
            key.left + 0.006f, 1f - key.bottom + 0.012f, key.right - 0.006f, 1f - key.top - 0.012f, alpha);
        box(x, y, halfW, halfH, 0.014f, 0, Theme.alpha(Theme.SUNFLOWER, alpha), 0.0016f);
    }

    // ---- pointers ------------------------------------------------------------------------------

    /** Uses a plane facing the eye at a world direction. */
    private boolean facing(float[] dir) {
        if (!view.pose.toTan(dir, tan)) return false;
        facingAt(tan[0], tan[1]);
        return true;
    }

    private void facingAt(float x, float y) {
        set(centre, x, y, 1f);
        set(right, 1f, 0f, 0f);
        set(up, 0f, 1f, 0f);
    }

    private void drawPointer(World world, HandTrack track, Interaction.HandUi ui, Pictures pictures) {
        if (ui.fade < 0.03f || !track.live) return;
        if (ui.mode == Interaction.MODE_PALM) {
            palmButton(track, ui, pictures.icons());
            return;
        }
        if (!facing(ui.ray)) return;
        float x = tan[0];
        float y = tan[1];
        if (ui.mode == Interaction.MODE_TOUCH) {
            float r = 0.0135f - 0.004f * ui.press;
            box(0f, 0f, r + 0.002f, r + 0.002f, r + 0.002f, 0, Theme.alpha(Theme.INK, 0.8f * ui.fade), 0.0015f);
            box(0f, 0f, r, r, r, Theme.alpha(Theme.FOAM, 0.75f * ui.press * ui.fade),
                Theme.alpha(Theme.FOAM, 0.95f * ui.fade), 0.0017f);
            return;
        }
        boolean useful = ui.onSomething || ui.pinched;
        float alpha = ui.fade * (useful ? 1f : 0.45f);
        if (useful) beam(track, x, y, ui.pinched, alpha);
        facingAt(x, y);
        float squeeze = ui.pinched ? 1f : track.pinchStrength;
        float r = 0.0165f - 0.0065f * squeeze;
        // Dark rim, so it also shows on white pages.
        box(0f, 0f, r + 0.0022f, r + 0.0022f, r + 0.0022f, 0, Theme.alpha(Theme.INK, 0.85f * alpha), 0.0016f);
        if (ui.pinched) {
            box(0f, 0f, r, r, r, Theme.alpha(Theme.SUNFLOWER, alpha), 0, 0f);
        } else {
            box(0f, 0f, r, r, r, Theme.alpha(Theme.FOAM, (0.18f + 0.35f * squeeze) * alpha),
                Theme.alpha(Theme.FOAM, alpha), 0.0018f);
        }
        if (ui.hold > 0.01f) progress(0.030f, ui.hold, alpha);
    }

    private void palmButton(HandTrack track, Interaction.HandUi ui, Picture icons) {
        for (int i = 0; i < 3; i++) tmp[i] = track.world[0][i] + track.world[5][i] + track.world[9][i] + track.world[17][i];
        Geo.normalize(tmp);
        if (!facing(tmp)) return;
        float r = 0.034f * (ui.pinched ? 0.9f : 1f);
        float alpha = ui.fade;
        soft(0f, 0f, r, r, r, 0.018f, Theme.alpha(0xFF000000, 0.4f * alpha));
        box(0f, 0f, r, r, r, Theme.alpha(Theme.PETROL, 0.92f * alpha),
            Theme.alpha(Theme.FOAM, alpha), 0.0014f);
        icon(icons, ui.hold > 0.35f ? IconSheet.RECENTER : IconSheet.MENU, 0f, 0f, r * 0.72f,
            Theme.alpha(ui.pinched ? Theme.SUNFLOWER : Theme.FOAM, alpha));
        if (ui.hold > 0.01f) progress(r + 0.012f, ui.hold, alpha);
    }

    private void progress(float radius, float part, float alpha) {
        shape(0f, 0f, radius, radius, radius, pixel, 0, Theme.alpha(Theme.SUNFLOWER, alpha), 0.0030f, part, 1f, 1f);
    }

    /** Thin line from the fingertips to where they point. */
    private void beam(HandTrack track, float x, float y, boolean pinched, float alpha) {
        for (int i = 0; i < 3; i++) {
            tmp[i] = track.world[HandSample.THUMB_TIP][i] + track.world[HandSample.INDEX_TIP][i];
        }
        Geo.normalize(tmp);
        if (!view.pose.toTan(tmp, tan)) return;
        float dx = x - tan[0];
        float dy = y - tan[1];
        float length = Geo.hypot(dx, dy);
        float from = 0.030f;
        float to = 0.018f;
        if (length < from + to + 0.02f) return;
        float ux = dx / length;
        float uy = dy / length;
        float half = (length - from - to) / 2f;
        float middle = from + half;
        set(centre, tan[0] + ux * middle, tan[1] + uy * middle, 1f);
        set(right, ux, uy, 0f);
        set(up, -uy, ux, 0f);
        int color = pinched ? Theme.SUNFLOWER : Theme.FOAM;
        shape(0f, 0f, half, 0.0034f, 0.0034f, pixel, Theme.alpha(Theme.INK, 0.45f * alpha), 0, 0f, 1f, 0.05f, 1f);
        shape(0f, 0f, half, 0.0017f, 0.0017f, pixel, Theme.alpha(color, 0.75f * alpha), 0, 0f, 1f, 0.05f, 1f);
    }

    // ---- opening -------------------------------------------------------------------------------

    /** Draws the opening over whatever is in the framebuffer. */
    public void drawBoot(Boot boot, View view, Pictures pictures) {
        this.view = view;
        pixel = 2f * view.tanY / Math.max(1, view.eyeHeight);
        float x = boot.contact(0);
        float y = boot.contact(1);
        float hole = boot.radius();
        if (!boot.seesRoom()) gpu.clear(0.043f, 0.125f, 0.153f, 1f);
        gpu.blend(true);
        facingAt(0f, 0f);
        if (boot.seesRoom()) {
            // Everything but a circle: a ring so thick that its outside is never seen.
            float blur = 0.004f + 0.05f * boot.open();
            shape(x, y, hole + 3f, hole + 3f, hole + 3f, blur, 0, Theme.INK, 1.5f, 1f, 1f, 1f);
            float rim = 1f - Geo.smoothstep(0.35f, 0.9f, boot.open());
            float r = hole + 0.004f;
            shape(x, y, r, r, r, pixel, 0, Theme.alpha(Theme.SUNFLOWER, rim), 0.0028f, 1f, 1f, 1f);
        }
        float shown = 1f - Geo.smoothstep(0f, 0.35f, boot.open());
        if (shown > 0.01f) {
            soft(0f, 0.045f, 0.06f, 0.08f, 0.06f, 0.24f, Theme.alpha(Theme.SLATE, 0.62f * shown));
            light(boot, shown);
            float spark = Geo.smoothstep(0.75f, 1f, boot.pinch()) * shown;
            if (spark > 0f) {
                soft(x, y, 0.004f, 0.004f, 0.004f, 0.045f, Theme.alpha(Theme.SUNFLOWER, 0.55f * spark));
                float r = 0.0135f * spark;
                box(x, y, r, r, r, Theme.SUNFLOWER, 0, 0f);
            }
        }
        if (!boot.caption().isEmpty()) {
            Picture caption = pictures.caption(boot.caption());
            if (caption != null && caption.ready) {
                facingAt(0f, -0.245f);
                overlay(caption, 1f);
            }
        }
        gpu.blend(false);
    }

    private void light(Boot boot, float alpha) {
        for (int i = 0; i < Boot.BONES.length; i++) {
            int a = Boot.BONES[i][0];
            int b = Boot.BONES[i][1];
            float ax = boot.joint(a, 0);
            float ay = boot.joint(a, 1);
            float dx = boot.joint(b, 0) - ax;
            float dy = boot.joint(b, 1) - ay;
            float lit = boot.lit(i);
            if (lit < 1f) segment(ax, ay, ax + dx, ay + dy, 0.0016f, Theme.alpha(Theme.SLATE_LIGHT, 0.75f * alpha));
            if (lit > 0f) segment(ax, ay, ax + dx * lit, ay + dy * lit, 0.0031f, Theme.alpha(Theme.MIST, alpha));
        }
        facingAt(0f, 0f);
        for (int i = 0; i < HandSample.POINTS; i++) {
            float pop = boot.pop(i);
            boolean tip = i > 0 && i % 4 == 0;
            float r = (tip ? 0.0100f : 0.0072f) * Math.max(pop, 0.42f);
            int color = pop > 0f ? Theme.FOAM : Theme.SLATE_LIGHT;
            box(boot.joint(i, 0), boot.joint(i, 1), r, r, r, Theme.alpha(color, alpha), 0, 0f);
        }
        if (boot.drawn() < 1f) pulse(boot, alpha);
    }

    /** A gleam that keeps running up the drawn part: a wait never looks like a freeze. */
    private void pulse(Boot boot, float alpha) {
        float at = boot.seconds() / 1.25f % 1f * boot.drawn();
        float fade = Geo.smoothstep(0f, 0.12f, at) * (1f - Geo.smoothstep(boot.drawn() - 0.14f, boot.drawn(), at));
        for (int[] bone : Boot.BONES) {
            float from = boot.reached(bone[0]);
            float to = boot.reached(bone[1]);
            if (at < from || at >= to || to - from < 0.05f) continue;
            float t = (at - from) / (to - from);
            float x = boot.joint(bone[0], 0) + t * (boot.joint(bone[1], 0) - boot.joint(bone[0], 0));
            float y = boot.joint(bone[0], 1) + t * (boot.joint(bone[1], 1) - boot.joint(bone[0], 1));
            soft(x, y, 0.004f, 0.004f, 0.004f, 0.026f, Theme.alpha(Theme.FOAM, 0.85f * fade * alpha));
        }
    }

    /** A round-ended line between two points of the view. */
    private void segment(float x0, float y0, float x1, float y1, float half, int color) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float length = Geo.hypot(dx, dy);
        if (length < 1e-4f) return;
        set(centre, (x0 + x1) / 2f, (y0 + y1) / 2f, 1f);
        set(right, dx / length, dy / length, 0f);
        set(up, -dy / length, dx / length, 0f);
        box(0f, 0f, length / 2f + half, half, half, color, 0, 0f);
    }

    // ---- messages ------------------------------------------------------------------------------

    private void drawOverlays(World world, Pictures pictures) {
        Picture notice = pictures.notice();
        if (world.noticeVisible() && notice != null && notice.ready) {
            facingAt(0f, 0.30f * view.tanY / 0.49f);
            overlay(notice, world.noticeAlpha());
        }
        Picture stats = pictures.stats();
        if (world.settings.stats == 1 && stats != null && stats.ready) {
            facingAt(0f, 0.41f * view.tanY / 0.49f);
            overlay(stats, 1f);
        }
    }

    private void overlay(Picture p, float alpha) {
        float hw = p.width / (2f * Stage.PIXELS_PER_TAN);
        float hh = p.height / (2f * Stage.PIXELS_PER_TAN);
        region(p, 0f, 0f, hw, hh, hh, 0f, 0f, 1f, 1f, alpha);
    }

    // ---- primitives ----------------------------------------------------------------------------

    /** The whole picture over a window of possibly another shape: keeps the top, never stretches. */
    private void picture(Picture p, float hw, float hh, float radius, float alpha) {
        float shape = hh / hw;
        float natural = p.width > 0 ? (float) p.height / p.width : shape;
        if (shape <= natural) {
            region(p, 0f, 0f, hw, hh, radius, 0f, 1f - shape / natural, 1f, 1f, alpha);
        } else {
            float cut = (1f - natural / shape) / 2f;
            region(p, 0f, 0f, hw, hh, radius, cut, 0f, 1f - cut, 1f, alpha);
        }
    }

    private void region(Picture p, float x, float y, float hw, float hh, float radius,
        float u0, float v0, float u1, float v1, float alpha) {
        int[] u = p.external ? externalUniforms : bitmapUniforms;
        gpu.use(p.external ? pictureExternal : pictureBitmap);
        plane(u, x, y);
        gpu.set(u[4], hw + pixel, hh + pixel);
        gpu.texture(u[5], 0, p.texture, p.external);
        gpu.setMatrix4(u[6], p.matrix);
        gpu.set(u[7], u0, v0, u1, v1);
        gpu.set(u[8], hw, hh);
        gpu.set(u[9], radius);
        gpu.set(u[10], pixel);
        gpu.set(u[11], 1f, 1f, 1f, alpha);
        gpu.quad();
    }

    private void icon(Picture sheet, int index, float x, float y, float half, int argb) {
        if (sheet == null || !sheet.ready) return;
        int[] u = bitmapUniforms;
        float n = IconSheet.NAMES.length;
        gpu.use(pictureBitmap);
        plane(u, x, y);
        gpu.set(u[4], half, half);
        gpu.texture(u[5], 0, sheet.texture, false);
        gpu.setMatrix4(u[6], sheet.matrix);
        gpu.set(u[7], index / n, 0f, (index + 1) / n, 1f);
        gpu.set(u[8], half, half);
        gpu.set(u[9], 0f);
        gpu.set(u[10], pixel);
        color(u[11], argb);
        gpu.quad();
    }

    private void box(float x, float y, float hw, float hh, float radius, int fill, int edge, float edgeWidth) {
        shape(x, y, hw, hh, radius, pixel * 0.6f, fill, edge, edgeWidth, 1f, 1f, 1f);
    }

    private void soft(float x, float y, float hw, float hh, float radius, float blur, int fill) {
        shape(x, y, hw, hh, radius + blur * 0.5f, blur, fill, 0, 0f, 1f, 1f, 1f);
    }

    /** {@code edgeWidth} is half the thickness of the outline, drawn inside the box. */
    private void shape(float x, float y, float hw, float hh, float radius, float soft, int fill, int edge,
        float edgeWidth, float sweep, float fadeFrom, float fadeTo) {
        int[] u = shapeUniforms;
        gpu.use(shape);
        plane(u, x, y);
        gpu.set(u[4], hw + soft, hh + soft);
        gpu.set(u[5], hw, hh);
        gpu.set(u[6], Math.min(radius, Math.min(hw, hh)));
        gpu.set(u[7], soft);
        color(u[8], fill);
        color(u[9], edge);
        gpu.set(u[10], edgeWidth);
        gpu.set(u[11], sweep);
        gpu.set(u[12], fadeFrom, fadeTo);
        gpu.quad();
    }

    private void plane(int[] u, float x, float y) {
        gpu.set(u[0], view.tanX, view.tanY);
        gpu.set(u[1], centre[0] + x * right[0] + y * up[0], centre[1] + x * right[1] + y * up[1],
            centre[2] + x * right[2] + y * up[2]);
        gpu.set(u[2], right[0], right[1], right[2]);
        gpu.set(u[3], up[0], up[1], up[2]);
    }

    private void color(int location, int argb) {
        gpu.set(location, ((argb >> 16) & 0xFF) / 255f, ((argb >> 8) & 0xFF) / 255f, (argb & 0xFF) / 255f,
            ((argb >>> 24) & 0xFF) / 255f);
    }

    private static void set(float[] v, float x, float y, float z) {
        v[0] = x;
        v[1] = y;
        v[2] = z;
    }
}
