package com.handcamera.ar.core;

/**
 * Turns tracked hands into actions on the windows and the keyboard.
 *
 * <ul>
 *   <li>Pinch and release: click.</li>
 *   <li>Pinch and drag on a page: scroll. On the bar: move. On a corner: resize. On empty space:
 *       spin the windows around you.</li>
 *   <li>Index fingertip over the keyboard: tap the keys in the air (a pinch on a key works too).</li>
 *   <li>Palm towards the face and pinch: menu. Hold it: bring the windows back to the front.</li>
 *   <li>Pinch and hold on empty space: menu as well, in case the palm is not recognised.</li>
 * </ul>
 */
public final class Interaction {
    public static final int MODE_NONE = 0;
    public static final int MODE_RAY = 1;
    public static final int MODE_TOUCH = 2;
    public static final int MODE_PALM = 3;

    public static final int TOUCH_DOWN = 0;
    public static final int TOUCH_UP = 1;
    public static final int TOUCH_MOVE = 2;
    public static final int TOUCH_CANCEL = 3;

    public static final int SOUND_CLICK = 0;
    public static final int SOUND_KEY = 1;
    public static final int SOUND_DELETE = 2;
    public static final int SOUND_MENU = 3;

    private static final int FREE = 0;
    private static final int ON_CONTENT = 1;
    private static final int ON_BAR = 2;
    private static final int ON_CORNER = 3;
    private static final int ON_BUTTON = 4;
    private static final int ON_EMPTY = 5;
    private static final int ON_PALM = 6;
    private static final int ON_KEY = 7;

    private static final long MS = 1_000_000L;
    /** A pinch bends the aim just before it is noticed; clicks use the aim from this long before. */
    private static final long CLICK_LOOKBACK = 90 * MS;
    private static final long KEY_LOOKBACK = 110 * MS;
    /**
     * Movement below this is a click, above it a drag (tan units). Closing the fingers drags the
     * hand along by up to 15 mm, which is almost three degrees of the ray.
     */
    private static final float SLOP = 0.050f;
    private static final float EMPTY_SLOP = 0.032f;
    private static final float BAR_SLOP = 0.012f;
    /** Well above a slow pinch, so that holding is always on purpose. */
    public static final long HOLD_NS = 1300 * MS;
    private static final long KEY_REPEAT_DELAY = 450 * MS;
    private static final long KEY_REPEAT_EVERY = 85 * MS;
    private static final long KEY_GUARD = 260 * MS;
    private static final float CURSOR_TAU = 0.022f;
    private static final float MAX_LEAD = 0.080f;

    /** What the interaction asks of the rest of the app. Called on the GL thread. */
    public interface Actions extends Keyboard.Sink {
        /** Touch on a web page; u and v are 0..1 from the top left corner. */
        void webTouch(Win w, int action, float u, float v, long timeNs);

        void windowButton(Win w, int part);

        /** The user finished resizing. */
        void windowResized(Win w);

        void toggleMenu();

        void recenter();

        void sound(int sound);
    }

    /** What one hand is doing, for drawing. */
    public static final class HandUi {
        public int mode;
        /** 0..1 so the cursor fades in and out. */
        public float fade;
        /** Smoothed world direction of the cursor (ray) or of the fingertip (touch). */
        public float yaw;
        public float pitch;
        public final float[] ray = new float[3];
        public final Stage.Hit hover = new Stage.Hit();
        public boolean onSomething;
        public Keyboard.Key key;
        public boolean pinched;
        /** 0..1 while holding a pinch on the palm or on empty space. */
        public float hold;
        /** 0..1 how pressed the key under the finger is. */
        public float press;
        /** The key typed last and when, for the flash. */
        public Keyboard.Key typedKey;
        public long typedNs = Long.MIN_VALUE / 2;

        private int grab;
        private Win win;
        private int part;
        private boolean wasPinched;
        private boolean dragging;
        private boolean holdDone;
        private long grabNs;
        private long nextRepeatNs;
        private float downX;
        private float downY;
        private float refX;
        private float refY;
        private float dragX;
        private float dragY;
        private float lastX;
        private float lastY;
        private float refYaw;
        private float refPitch;
        private float startYaw;
        private float startPitch;
        private long palmSinceNs;
        private boolean placed;

        public boolean isDragging() {
            return grab != FREE && dragging;
        }

        public boolean isMovingWindow() {
            return grab == ON_BAR || grab == ON_CORNER;
        }

        public Win heldWindow() {
            return grab == FREE ? null : win;
        }

        public int heldPart() {
            return grab == FREE ? Win.NONE : part;
        }
    }

    public final HandUi[] hands = {new HandUi(), new HandUi()};
    private final Stage stage;
    private final Keyboard keyboard;
    private final HandTracker tracker;
    private final Actions actions;
    private final float[] angles = new float[2];
    private final float[] ray = new float[3];
    private final float[] point = new float[2];
    private final float[] uv = new float[2];
    private final Stage.Hit hit = new Stage.Hit();

    public Interaction(Stage stage, Keyboard keyboard, HandTracker tracker, Actions actions) {
        this.stage = stage;
        this.keyboard = keyboard;
        this.tracker = tracker;
        this.actions = actions;
    }

    /**
     * Runs once per rendered frame.
     *
     * @param shownNs when the camera picture on screen was taken; hands are extrapolated to it so
     *     the cursor stays glued to the hand the user sees.
     */
    public void frame(long nowNs, float dt, long shownNs) {
        for (int i = 0; i < 2; i++) hand(hands[i], tracker.tracks[i], nowNs, dt, shownNs);
    }

    private void hand(HandUi ui, HandTrack track, long nowNs, float dt, long shownNs) {
        if (!track.live || !track.ready) {
            if (ui.grab != FREE) release(ui, track, nowNs, true);
            ui.mode = MODE_NONE;
            ui.pinched = false;
            ui.wasPinched = false;
            ui.placed = false;
            ui.key = null;
            ui.onSomething = false;
            ui.hold = 0f;
            ui.press = 0f;
            ui.fade += Geo.follow(dt, 0.06f) * (0f - ui.fade);
            return;
        }
        if (ui.grab == FREE && !track.pinched) chooseMode(ui, track, nowNs);
        track.overKeys = ui.mode == MODE_TOUCH;
        follow(ui, track, dt, shownNs);

        boolean down = track.pinched && !ui.wasPinched;
        boolean up = !track.pinched && ui.wasPinched;
        ui.wasPinched = track.pinched;
        ui.pinched = track.pinched;

        if (ui.mode == MODE_TOUCH) {
            touchKeyboard(ui, track, nowNs, down);
        } else {
            ui.key = null;
            ui.press = 0f;
            track.tapped = false;
            if (down) grab(ui, track, nowNs);
        }
        if (ui.grab != FREE && !up) hold(ui, nowNs);
        if (up) release(ui, track, nowNs, track.spoiled);
        if (ui.grab == FREE) {
            ui.hold = 0f;
            ui.onSomething = ui.mode == MODE_RAY && !blockedByKeyboard(ui.ray) && stage.pick(ui.ray, ui.hover);
        }
        ui.fade += Geo.follow(dt, 0.06f) * (1f - ui.fade);
    }

    private void chooseMode(HandUi ui, HandTrack track, long nowNs) {
        boolean overKeys = overKeyboard(track);
        boolean palm = ui.mode == MODE_PALM ? track.facing > 0.30f : track.facing > 0.52f && track.sideIsSure();
        if (!palm || overKeys) {
            ui.palmSinceNs = nowNs;
            ui.mode = overKeys ? MODE_TOUCH : MODE_RAY;
        } else if (nowNs - ui.palmSinceNs > 160 * MS) {
            ui.mode = MODE_PALM;
        }
    }

    private boolean overKeyboard(HandTrack track) {
        if (!stage.keyboardOpen) return false;
        Geo.dirFromYawPitch(track.tipYaw(), track.tipPitch(), ray);
        return stage.onKeyboard(ray, uv);
    }

    private boolean blockedByKeyboard(float[] dir) {
        return stage.onKeyboard(dir, uv);
    }

    /** Glides the cursor between the 20-30 hand updates a second that the camera allows. */
    private void follow(HandUi ui, HandTrack track, float dt, long shownNs) {
        float lead = Geo.clamp((shownNs - track.lastSeenNs) * 1e-9f, 0f, MAX_LEAD) * 0.8f;
        float yaw;
        float pitch;
        if (ui.mode == MODE_TOUCH) {
            yaw = track.tipYaw() + track.tipYawSpeed() * lead;
            pitch = track.tipPitch() + track.tipPitchSpeed() * lead;
        } else {
            yaw = track.aimYaw() + track.aimYawSpeed() * lead;
            pitch = track.aimPitch() + track.aimPitchSpeed() * lead;
        }
        if (!ui.placed) {
            ui.placed = true;
            ui.yaw = yaw;
            ui.pitch = pitch;
        } else {
            float k = Geo.follow(dt, CURSOR_TAU);
            ui.yaw += k * Geo.wrap(yaw - ui.yaw);
            ui.pitch += k * (pitch - ui.pitch);
        }
        Geo.dirFromYawPitch(ui.yaw, ui.pitch, ui.ray);
    }

    // ---- keyboard ------------------------------------------------------------------------------

    private void touchKeyboard(HandUi ui, HandTrack track, long nowNs, boolean pinchStarted) {
        ui.onSomething = false;
        ui.key = stage.onKeyboard(ui.ray, uv) ? keyboard.keyAt(uv[0], uv[1], ui.key) : null;
        ui.press = track.tap.progress();
        boolean recent = nowNs - ui.typedNs < KEY_GUARD;
        if (track.tapped) {
            track.tapped = false;
            if (!recent && ui.grab == FREE) {
                track.tipAt(track.tap.onsetNs(), angles);
                type(ui, keyUnder(angles), nowNs);
            }
        } else if (pinchStarted) {
            ui.grab = ON_KEY;
            ui.grabNs = nowNs;
            ui.nextRepeatNs = nowNs + KEY_REPEAT_DELAY;
            if (!recent && !track.tap.isDown()) {
                track.tipAt(track.pinchStartNs - KEY_LOOKBACK, angles);
                track.tap.suppress(track.lastSeenNs);
                type(ui, keyUnder(angles), nowNs);
            }
        }
    }

    private Keyboard.Key keyUnder(float[] yawPitch) {
        Geo.dirFromYawPitch(yawPitch[0], yawPitch[1], ray);
        return stage.onKeyboard(ray, uv) ? keyboard.keyAt(uv[0], uv[1], null) : null;
    }

    private void type(HandUi ui, Keyboard.Key key, long nowNs) {
        if (key == null) return;
        ui.typedKey = key;
        ui.typedNs = nowNs;
        actions.sound(key.kind == Keyboard.BACKSPACE ? SOUND_DELETE : SOUND_KEY);
        keyboard.press(key, actions);
    }

    // ---- pinches on windows --------------------------------------------------------------------

    private void grab(HandUi ui, HandTrack track, long nowNs) {
        ui.grabNs = nowNs;
        ui.dragging = false;
        ui.holdDone = false;
        ui.refYaw = ui.yaw;
        ui.refPitch = ui.pitch;
        ui.win = null;
        ui.part = Win.NONE;
        if (ui.mode == MODE_PALM) {
            ui.grab = ON_PALM;
            return;
        }
        track.aimAt(track.pinchStartNs - CLICK_LOOKBACK, angles);
        Geo.dirFromYawPitch(angles[0], angles[1], ray);
        if (blockedByKeyboard(ray) || !stage.pick(ray, hit)) {
            if (ui.onSomething) {
                hit.win = ui.hover.win;
                hit.part = ui.hover.part;
                hit.x = ui.hover.x;
                hit.y = ui.hover.y;
            } else {
                ui.grab = ON_EMPTY;
                return;
            }
        }
        Win w = hit.win;
        ui.win = w;
        ui.part = hit.part;
        ui.downX = hit.x;
        ui.downY = hit.y;
        ui.lastX = hit.x;
        ui.lastY = hit.y;
        w.project(ui.ray, point);
        ui.refX = point[0];
        ui.refY = point[1];
        ui.startYaw = w.toYaw;
        ui.startPitch = w.toPitch;
        if (!(stage.keyboardOpen && w.kind.equals(Stage.HOME))) stage.focus(w);
        switch (hit.part) {
            case Win.CONTENT:
                ui.grab = ON_CONTENT;
                if (w.isWeb()) sendTouch(ui, TOUCH_DOWN, nowNs);
                break;
            case Win.BAR:
                ui.grab = ON_BAR;
                break;
            case Win.CORNER:
                ui.grab = ON_CORNER;
                break;
            default:
                ui.grab = ON_BUTTON;
                break;
        }
    }

    private void hold(HandUi ui, long nowNs) {
        switch (ui.grab) {
            case ON_PALM:
                ui.hold = Geo.clamp((nowNs - ui.grabNs) / (float) HOLD_NS, 0f, 1f);
                if (ui.hold >= 1f && !ui.holdDone) {
                    ui.holdDone = true;
                    actions.sound(SOUND_MENU);
                    actions.recenter();
                }
                break;
            case ON_EMPTY:
                holdEmpty(ui, nowNs);
                break;
            case ON_KEY:
                if (ui.typedKey != null && ui.typedKey.kind == Keyboard.BACKSPACE && nowNs >= ui.nextRepeatNs) {
                    ui.nextRepeatNs = nowNs + KEY_REPEAT_EVERY;
                    ui.typedNs = nowNs;
                    actions.sound(SOUND_DELETE);
                    actions.backspace();
                }
                break;
            case ON_BAR: {
                float yaw = Geo.wrap(ui.yaw - ui.refYaw);
                float pitch = ui.pitch - ui.refPitch;
                if (!ui.dragging && Geo.hypot(yaw, pitch) > BAR_SLOP) ui.dragging = true;
                if (ui.dragging) stage.moveTo(ui.win, ui.startYaw + yaw, ui.startPitch + pitch);
                break;
            }
            case ON_CORNER:
                resize(ui);
                break;
            case ON_CONTENT:
                dragContent(ui, nowNs);
                break;
            default:
                break;
        }
    }

    private void holdEmpty(HandUi ui, long nowNs) {
        float yaw = Geo.wrap(ui.yaw - ui.refYaw);
        if (!ui.dragging && Geo.hypot(yaw, ui.pitch - ui.refPitch) > EMPTY_SLOP) {
            ui.dragging = true;
            ui.refYaw = ui.yaw;
            ui.hold = 0f;
            yaw = 0f;
        }
        if (ui.dragging) {
            if (!ui.holdDone) {
                stage.rotate(yaw);
                ui.refYaw = ui.yaw;
            }
            return;
        }
        float held = (nowNs - ui.grabNs) / (float) HOLD_NS;
        ui.hold = held < 0.25f ? 0f : Geo.clamp(held, 0f, 1f);
        if (held >= 1f && !ui.holdDone) {
            ui.holdDone = true;
            actions.sound(SOUND_MENU);
            actions.toggleMenu();
        }
    }

    private void resize(HandUi ui) {
        if (!ui.win.project(ui.ray, point)) return;
        float x = Math.abs(ui.downX + point[0] - ui.refX);
        float y = Math.abs(ui.downY + point[1] - ui.refY);
        if (Geo.hypot(point[0] - ui.refX, point[1] - ui.refY) > BAR_SLOP) ui.dragging = true;
        if (!ui.dragging) return;
        Win w = ui.win;
        if (w.aspect > 0f) {
            x = Geo.clamp(Math.max(x, y / w.aspect), Win.MIN_HALF_WIDTH, Win.MAX_HALF_WIDTH);
            y = x * w.aspect;
        } else {
            x = Geo.clamp(x, Win.MIN_HALF_WIDTH, Win.MAX_HALF_WIDTH);
            y = Geo.clamp(y, Win.MIN_HALF_HEIGHT, Win.MAX_HALF_HEIGHT);
        }
        w.toHalfWidth = x;
        w.toHalfHeight = y;
        w.placedByUser = true;
    }

    private void dragContent(HandUi ui, long nowNs) {
        Win w = ui.win;
        if (!w.project(ui.ray, point)) return;
        float dx = point[0] - ui.refX;
        float dy = point[1] - ui.refY;
        if (!ui.dragging) {
            if (Geo.hypot(dx, dy) < SLOP) return;
            ui.dragging = true;
            ui.dragX = dx;
            ui.dragY = dy;
        }
        float x = ui.downX + dx - ui.dragX;
        float y = ui.downY + dy - ui.dragY;
        if (w.isWeb()) {
            if (Geo.hypot(x - ui.lastX, y - ui.lastY) < 0.0007f) return;
            ui.lastX = x;
            ui.lastY = y;
            sendTouch(ui, TOUCH_MOVE, nowNs);
        } else {
            w.app.scroll((ui.lastY - y) / (2f * w.halfHeight) * w.app.height());
            ui.lastX = x;
            ui.lastY = y;
        }
    }

    private void release(HandUi ui, HandTrack track, long nowNs, boolean lost) {
        int grab = ui.grab;
        Win w = ui.win;
        ui.grab = FREE;
        ui.hold = 0f;
        switch (grab) {
            case ON_PALM:
                if (!lost && !ui.holdDone) {
                    actions.sound(SOUND_MENU);
                    actions.toggleMenu();
                }
                break;
            case ON_EMPTY:
                if (!lost && !ui.dragging && !ui.holdDone && stage.openCount() == 0
                    && stage.find(Stage.HOME) == null) {
                    actions.sound(SOUND_MENU);
                    actions.toggleMenu();
                }
                break;
            case ON_CORNER:
                if (ui.dragging) actions.windowResized(w);
                break;
            case ON_BUTTON:
                if (!lost && w.project(ui.ray, point)
                    && Geo.hypot(point[0] - ui.refX, point[1] - ui.refY) < Win.CHROME_HEIGHT * 0.8f) {
                    actions.sound(SOUND_CLICK);
                    actions.windowButton(w, ui.part);
                }
                break;
            case ON_CONTENT:
                if (w.isWeb()) {
                    // A hand that vanishes mid-pinch must not click.
                    sendTouch(ui, lost && !ui.dragging ? TOUCH_CANCEL : TOUCH_UP, nowNs);
                    if (!lost && !ui.dragging) actions.sound(SOUND_CLICK);
                } else if (!lost && !ui.dragging) {
                    float x = (0.5f + 0.5f * ui.downX / w.halfWidth) * w.app.width();
                    float y = (0.5f - 0.5f * ui.downY / w.halfHeight) * w.app.height();
                    actions.sound(SOUND_CLICK);
                    w.app.tap(x, y);
                }
                break;
            default:
                break;
        }
        ui.win = null;
        ui.part = Win.NONE;
        ui.dragging = false;
        // Opening the fingers must not count as a tap or as a palm turned to the face.
        ui.palmSinceNs = nowNs;
        track.tapped = false;
    }

    private void sendTouch(HandUi ui, int action, long nowNs) {
        Win w = ui.win;
        float u = 0.5f + 0.5f * ui.lastX / w.halfWidth;
        float v = 0.5f - 0.5f * ui.lastY / w.halfHeight;
        actions.webTouch(w, action, u, v, nowNs);
    }

    /** True when a hand holds the content of this window; its own momentum should wait. */
    public boolean isHolding(Win w) {
        for (HandUi ui : hands) if (ui.grab == ON_CONTENT && ui.win == w) return true;
        return false;
    }

    /** Lets go of a window that is going away. */
    public void forget(Win w) {
        for (HandUi ui : hands) {
            if (ui.win == w) {
                ui.grab = FREE;
                ui.win = null;
                ui.dragging = false;
            }
            if (ui.hover.win == w) {
                ui.hover.win = null;
                ui.onSomething = false;
            }
        }
    }
}
