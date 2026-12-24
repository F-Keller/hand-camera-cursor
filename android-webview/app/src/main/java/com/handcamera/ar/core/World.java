package com.handcamera.ar.core;

import java.util.HashSet;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * The whole interface: windows, keyboard, hands and apps, with no Android in it.
 *
 * <p>Runs on the GL thread. Other threads hand things over with {@link #post} and {@link #submit}.
 */
public final class World implements Interaction.Actions {
    private static final long MS = 1_000_000L;
    private static final long NOTICE_NS = 3500 * MS;
    private static final long SETTLE_NS = 500 * MS;
    private static final long HINT_AFTER_NS = 5000 * MS;
    private static final String PHOTO = "photo";
    private static final String NOTES = "notes";

    public final Stage stage = new Stage();
    public final Keyboard keyboard = new Keyboard();
    public final HandTracker tracker = new HandTracker();
    public final PoseHistory poses = new PoseHistory();
    public final Interaction interaction = new Interaction(stage, keyboard, tracker, this);
    public final Settings settings;
    /** Newest head orientation given to {@link #frame}. */
    public final HeadPose head = new HeadPose();

    private final Platform platform;
    private final Music music;
    private final PhotoApp photo = new PhotoApp(this);
    private final NotesApp notes;
    private final Queue<Runnable> tasks = new ConcurrentLinkedQueue<>();
    private final Queue<HandFrame> handFrames = new ConcurrentLinkedQueue<>();

    private volatile Library library = new Library(Library.NOT_LOADED);
    private volatile Set<String> openKinds = new HashSet<>();
    /** Set while the opening still covers the room, so nothing opens behind it. */
    public boolean covered;
    private boolean firstRun;
    private boolean started;
    private long firstFrameNs;
    private long nowNs;
    private long lastHandNs;
    private float handDelayNs = 90f * MS;
    private boolean everSawHand;
    private String notice = "";
    private long noticeNs = Long.MIN_VALUE / 2;

    /** Mirror of the text in the focused web field, shown above the keys. */
    private String webText = "";
    private boolean webPassword;
    private boolean keyboardByButton;
    private int echoRevision;

    public World(Platform platform, Settings settings, String savedNotes, boolean firstRun) {
        this.platform = platform;
        this.settings = settings;
        this.firstRun = firstRun;
        music = new Music(this, platform);
        notes = new NotesApp(this, savedNotes);
        applySettings();
    }

    // ---- called from other threads ---------------------------------------------------------------

    /** Runs a task on the GL thread at the start of the next frame. */
    public void post(Runnable task) {
        tasks.add(task);
    }

    /** Delivers what the hand model found in one camera frame. */
    public void submit(HandFrame frame) {
        handFrames.add(frame);
    }

    // ---- frame ---------------------------------------------------------------------------------

    /**
     * Advances everything by one displayed frame.
     *
     * @param shownNs when the camera picture on screen was taken
     */
    public void frame(long now, float dt, long shownNs, HeadPose pose) {
        nowNs = now;
        head.set(pose);
        for (Runnable task = tasks.poll(); task != null; task = tasks.poll()) task.run();
        HandFrame hands = handFrames.poll();
        while (hands != null) {
            handDelayNs += 0.1f * (Geo.clamp(now - hands.captureNs, 0f, 400f * MS) - handDelayNs);
            tracker.update(hands, poses);
            if (hands.hands.length > 0) {
                lastHandNs = now;
                everSawHand = true;
            }
            hands = handFrames.poll();
        }
        tracker.expire(now - (long) handDelayNs);
        start();
        interaction.frame(now, dt, shownNs);
        closeMenuBehindOthers();
        for (Win gone = stage.update(dt); gone != null; gone = stage.update(0f)) forget(gone);
        for (Win w : stage.windows) {
            w.updateCover(dt);
            if (w.closing) continue;
            fitPicture(w);
            if (w.app != null) w.app.tick(dt, interaction.isHolding(w));
        }
        if (!everSawHand && started && now - firstFrameNs > HINT_AFTER_NS && !noticeVisible()) {
            notice("Levante a mão na frente do celular");
        }
    }

    /** What each hand is taken to be doing, for the measurements on screen. */
    public String describeHands() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 2; i++) {
            HandTrack track = tracker.tracks[i];
            if (!track.live) continue;
            int mode = interaction.hands[i].mode;
            text.append(track.right ? "  D " : "  E ")
                .append(track.pinched ? "pinça " : mode == Interaction.MODE_PALM ? "palma "
                    : mode == Interaction.MODE_TOUCH ? "tecla " : "aberta ")
                .append(Math.round(track.gapMetres() * 1000f));
        }
        return text.toString();
    }

    /** Opens the first window once the head tracker has settled. */
    private void start() {
        if (started) return;
        if (firstFrameNs == 0L) firstFrameNs = nowNs;
        if (covered || nowNs - firstFrameNs < SETTLE_NS) return;
        started = true;
        firstFrameNs = nowNs;
        if (firstRun) {
            launch("help");
        } else {
            toggleMenu();
        }
    }

    private void closeMenuBehindOthers() {
        Win menu = stage.find(Stage.HOME);
        if (menu != null && stage.windows.get(stage.windows.size() - 1) != menu) stage.close(menu);
    }

    /** Asks for a picture that matches the window, unless a hand is still stretching it. */
    private void fitPicture(Win w) {
        for (Interaction.HandUi ui : interaction.hands) {
            if (ui.heldWindow() == w && ui.heldPart() == Win.CORNER) return;
        }
        int width = pixels(w.toHalfWidth);
        int height = pixels(w.toHalfHeight);
        if (width == w.pixelsWide && height == w.pixelsHigh) return;
        w.pixelsWide = width;
        w.pixelsHigh = height;
        if (w.isWeb()) {
            platform.resizeWeb(w.kind, width, height);
        } else {
            w.app.resize(width, height);
        }
    }

    private static int pixels(float half) {
        return Math.round(2f * half * Stage.PIXELS_PER_TAN / 8f) * 8;
    }

    private void forget(Win w) {
        interaction.forget(w);
        if (w.isWeb()) platform.closeWeb(w.kind);
    }

    private void refreshOpenKinds() {
        Set<String> kinds = new HashSet<>();
        for (Win w : stage.windows) if (!w.closing) kinds.add(w.kind);
        openKinds = kinds;
    }

    // ---- windows -------------------------------------------------------------------------------

    public void launch(String kind) {
        Win menu = stage.find(Stage.HOME);
        if (menu != null) stage.close(menu);
        if (Apps.RECENTER.equals(kind)) {
            recenter();
            return;
        }
        Apps.Info info = Apps.find(kind);
        if (info == null) return;
        Win open = stage.find(info.kind);
        if (open == null && stage.openCount() >= Stage.MAX_WINDOWS) {
            notice("Feche uma janela para abrir outra");
            return;
        }
        if (stage.keyboardOpen) hideKeyboard();
        if (open == null) {
            // Reopening while it still fades out: finish the old one first.
            for (Win w : stage.windows.toArray(new Win[0])) {
                if (w.closing && w.kind.equals(info.kind)) {
                    stage.windows.remove(w);
                    forget(w);
                }
            }
            open = new Win(info.kind, info.title, appFor(info.kind), info.halfWidth, info.halfHeight);
            if (open.isWeb()) {
                open.pixelsWide = pixels(open.toHalfWidth);
                open.pixelsHigh = pixels(open.toHalfHeight);
                open.loading = true;
                open.cover = 1f;
                platform.openWeb(info.kind, info.url, open.pixelsWide, open.pixelsHigh);
            }
        }
        stage.open(open, head);
        refreshOpenKinds();
    }

    private NativeApp appFor(String kind) {
        switch (kind) {
            case "gallery":
                askLibrary();
                return new GalleryApp(this);
            case "music":
                askLibrary();
                return new MusicApp(this);
            case NOTES:
                return notes;
            case "help":
                return new HelpApp();
            case "settings":
                return new SettingsApp(this);
            default:
                return null;
        }
    }

    private void askLibrary() {
        if (library.photoState != Library.READY && library.songState != Library.READY) {
            library = new Library(Library.LOADING);
        }
        platform.loadLibrary();
    }

    private void close(Win w) {
        if (stage.typing == w) hideKeyboard();
        stage.close(w);
        if (w.kind.equals("music")) music.stop();
        refreshOpenKinds();
        if (firstRun && w.kind.equals("help")) {
            firstRun = false;
            toggleMenu();
        }
    }

    @Override
    public void toggleMenu() {
        Win menu = stage.find(Stage.HOME);
        if (menu != null) {
            stage.close(menu);
            return;
        }
        if (stage.keyboardOpen) hideKeyboard();
        stage.open(new Win(Stage.HOME, "Menu", new LauncherApp(this), 0.36f, 0.30f), head);
    }

    @Override
    public void recenter() {
        stage.recenter(head);
        notice("Janelas à sua frente");
    }

    @Override
    public void windowButton(Win w, int part) {
        switch (part) {
            case Win.CLOSE:
                close(w);
                break;
            case Win.BACK:
                platform.backWeb(w.kind);
                break;
            case Win.RELOAD:
                w.loading = true;
                platform.reloadWeb(w.kind);
                break;
            case Win.KEYBOARD:
                if (stage.keyboardOpen && stage.typing == w) {
                    hideKeyboard();
                } else {
                    webText = "";
                    webPassword = false;
                    openKeyboard(w);
                    keyboardByButton = true;
                    platform.probeWebField(w.kind, 0L);
                }
                break;
            default:
                break;
        }
    }

    @Override
    public void windowResized(Win w) {
        // fitPicture() notices the new size on this same frame.
    }

    @Override
    public void sound(int sound) {
        platform.sound(sound);
    }

    // ---- web pages -----------------------------------------------------------------------------

    private boolean webDragged;

    @Override
    public void webTouch(Win w, int action, float u, float v, long timeNs) {
        platform.touchWeb(w.kind, action, u, v, timeNs);
        if (action == Interaction.TOUCH_DOWN) webDragged = false;
        if (action == Interaction.TOUCH_MOVE) webDragged = true;
        if (action == Interaction.TOUCH_UP && !webDragged) {
            // Pages focus their text field a moment after the click, some only when an animation ends.
            platform.probeWebField(w.kind, 250L);
            platform.probeWebField(w.kind, 800L);
        }
    }

    /** Answer to {@link Platform#probeWebField}. Call through {@link #post}. */
    public void onWebField(String kind, boolean focused, String text, boolean password) {
        Win w = stage.find(kind);
        if (w == null) return;
        boolean typingHere = stage.keyboardOpen && stage.typing == w;
        if (focused) {
            webText = text == null ? "" : text;
            webPassword = password;
            echoRevision++;
            if (!typingHere && (!stage.keyboardOpen || stage.typing != w)) openKeyboard(w);
            keyboardByButton = false;
        } else if (typingHere && !keyboardByButton) {
            stage.closeKeyboard();
        }
    }

    /** The page wants another shape: "home", "video" or "shorts". Call through {@link #post}. */
    public void onWebMode(String kind, String mode) {
        Win w = stage.find(kind);
        if (w != null) stage.setWebMode(w, mode);
    }

    public void onWebLoading(String kind, boolean loading) {
        Win w = stage.find(kind);
        if (w != null) w.loading = loading;
    }

    // ---- keyboard ------------------------------------------------------------------------------

    void showKeyboard(String kind) {
        Win w = stage.find(kind);
        if (w != null) openKeyboard(w);
    }

    private void openKeyboard(Win w) {
        if (stage.keyboardOpen && stage.typing == w) return;
        keyboard.open();
        stage.openKeyboard(w, head);
        keyboardByButton = false;
        echoRevision++;
    }

    @Override
    public void hideKeyboard() {
        Win w = stage.typing;
        stage.closeKeyboard();
        if (w != null && w.isWeb()) platform.blurWeb(w.kind);
    }

    @Override
    public void insert(String text) {
        Win w = stage.typing;
        if (w == null) return;
        if (w.isWeb()) {
            webText += text;
            platform.typeWeb(w.kind, text);
        } else {
            w.app.insert(text);
        }
        echoRevision++;
    }

    @Override
    public void replaceLast(String text) {
        Win w = stage.typing;
        if (w == null) return;
        if (w.isWeb()) {
            webText = dropLast(webText) + text;
            platform.replaceLastWeb(w.kind, text);
        } else {
            w.app.backspace();
            w.app.insert(text);
        }
        echoRevision++;
    }

    @Override
    public void backspace() {
        Win w = stage.typing;
        if (w == null) return;
        if (w.isWeb()) {
            webText = dropLast(webText);
            platform.backspaceWeb(w.kind);
        } else {
            w.app.backspace();
        }
        echoRevision++;
    }

    @Override
    public void enter() {
        Win w = stage.typing;
        if (w == null) return;
        if (w.isWeb()) {
            platform.enterWeb(w.kind);
            platform.probeWebField(w.kind, 700L);
        } else {
            w.app.insert("\n");
        }
        echoRevision++;
    }

    private static String dropLast(String s) {
        return s.isEmpty() ? s : s.substring(0, s.offsetByCodePoints(s.length(), -1));
    }

    /** What the user is typing, dots for passwords. */
    public String echo() {
        Win w = stage.typing;
        if (w == null) return "";
        if (!w.isWeb()) return w.app.typedText();
        if (!webPassword) return webText;
        StringBuilder dots = new StringBuilder();
        for (int i = webText.codePointCount(0, webText.length()); i > 0; i--) dots.append('•');
        return dots.toString();
    }

    /** Changes when the keyboard has to be painted again. */
    public int keyboardRevision() {
        return keyboard.revision() * 31 + echoRevision;
    }

    void saveNotes(String text) {
        platform.saveNotes(text);
    }

    // ---- photos and songs ------------------------------------------------------------------------

    Library library() {
        return library;
    }

    boolean isOpen(String kind) {
        return openKinds.contains(kind);
    }

    /** Call through {@link #post}; thumbnails may arrive in several rounds. */
    public void onLibrary(Library loaded) {
        library = loaded;
        for (Win w : stage.windows) {
            if (w.kind.equals("gallery") || w.kind.equals("music") || w.kind.equals(PHOTO)) w.app.invalidate();
        }
    }

    void openPhoto(int index) {
        Library lib = library;
        if (index < 0 || index >= lib.photoNames.length) return;
        photo.show(index, lib.thumbnails[index]);
        float aspect = Geo.clamp(lib.photoAspects[index], 0.4f, 2.5f);
        float halfWidth = Math.min(0.46f, 0.37f / aspect);
        Win w = stage.find(PHOTO);
        if (w == null) {
            if (stage.openCount() >= Stage.MAX_WINDOWS) {
                notice("Feche uma janela para abrir outra");
                return;
            }
            w = new Win(PHOTO, "Foto", photo, halfWidth, halfWidth * aspect);
            stage.open(w, head);
            refreshOpenKinds();
        } else {
            w.toHalfWidth = halfWidth;
            w.toHalfHeight = halfWidth * aspect;
            stage.focus(w);
        }
        w.aspect = aspect;
        platform.loadPhoto(index);
    }

    public void onPhoto(int index, Object image) {
        photo.sharper(index, image);
    }

    void chooseSong(int index) {
        music.choose(index);
    }

    void musicButton(int button) {
        switch (button) {
            case 0:
                music.shuffle = !music.shuffle;
                break;
            case 1:
                music.skip(-1);
                break;
            case 2:
                music.toggle();
                break;
            case 3:
                music.skip(1);
                break;
            default:
                music.repeat = !music.repeat;
                break;
        }
    }

    int currentSong() {
        return music.current;
    }

    boolean isSongPlaying() {
        return music.playing;
    }

    boolean isShuffling() {
        return music.shuffle;
    }

    boolean isRepeating() {
        return music.repeat;
    }

    int songPosition() {
        return music.current < 0 ? 0 : platform.songPosition();
    }

    /** The app went to the background and the music stopped with it. */
    public void onLeft() {
        music.stop();
    }

    public void onSongFinished() {
        music.finished();
    }

    public void onSongFailed() {
        music.failed();
        notice("Não foi possível tocar esta música");
    }

    // ---- settings and messages -------------------------------------------------------------------

    void changeSetting(String name, int value) {
        settings.set(name, value);
        platform.saveSetting(name, settings.get(name));
        applySettings();
    }

    private void applySettings() {
        tracker.setPinchEase(settings.pinchEase());
        for (HandTrack track : tracker.tracks) track.tap.setThreshold(settings.tapThreshold());
    }

    /** Short message in front of the user. */
    public void notice(String text) {
        notice = text;
        noticeNs = nowNs;
    }

    public String noticeText() {
        return notice;
    }

    public boolean noticeVisible() {
        return nowNs - noticeNs < NOTICE_NS;
    }

    /** 0..1, fades at both ends. */
    public float noticeAlpha() {
        float age = (nowNs - noticeNs) * 1e-9f;
        float left = NOTICE_NS * 1e-9f - age;
        return Geo.clamp(Math.min(age / 0.15f, left / 0.35f), 0f, 1f);
    }

    /** Milliseconds between a hand moving and the app knowing, for the measurements overlay. */
    public float handDelayMs() {
        return handDelayNs / MS;
    }

    public boolean handSeenRecently() {
        return nowNs - lastHandNs < 1000 * MS;
    }
}
