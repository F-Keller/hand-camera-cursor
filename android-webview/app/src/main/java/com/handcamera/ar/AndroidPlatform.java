package com.handcamera.ar;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import com.handcamera.ar.core.Platform;
import com.handcamera.ar.core.Settings;
import com.handcamera.ar.core.World;

/** Carries what the interface asks for to the right part of the phone, on the right thread. */
final class AndroidPlatform implements Platform, WebHost.Listener {
    /** Settings that need more than remembering a number. Called on the GL thread. */
    interface SettingListener {
        void onSetting(String name, int value);
    }

    private static final String NOTES = "notes";
    private static final String FIRST_RUN = "first_run_done";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final HandlerThread thread = new HandlerThread("sound");
    private final SharedPreferences memory;
    private final WebTextures textures;
    private final SettingListener settingListener;
    private final Sounds sounds;
    private final Context context;
    private WebHost webs;
    private PhoneLibrary library;
    private SongPlayer songs;
    private World world;

    AndroidPlatform(Context context, SharedPreferences memory, WebTextures textures, SettingListener settingListener) {
        this.context = context;
        this.memory = memory;
        this.textures = textures;
        this.settingListener = settingListener;
        thread.start();
        sounds = new Sounds(new Handler(thread.getLooper()));
    }

    static Settings loadSettings(SharedPreferences memory) {
        Settings settings = new Settings();
        for (String name : Settings.names()) settings.set(name, memory.getInt(name, settings.get(name)));
        return settings;
    }

    World createWorld(Settings settings, MainThread activity) {
        boolean firstRun = !memory.getBoolean(FIRST_RUN, false);
        world = new World(this, settings, memory.getString(NOTES, ""), firstRun);
        memory.edit().putBoolean(FIRST_RUN, true).apply();
        webs = activity.createWebHost(this);
        library = new PhoneLibrary(context, world);
        songs = new SongPlayer(context, new Handler(thread.getLooper()), world);
        return world;
    }

    /** Pages need an Activity to live in. */
    interface MainThread {
        WebHost createWebHost(WebHost.Listener listener);
    }

    /** The user left the app: silence. */
    void pause() {
        webs.pause();
        songs.setPlaying(false);
        world.post(world::onLeft);
    }

    void resume() {
        webs.resume();
    }

    void close() {
        webs.closeAll();
        songs.close();
        sounds.close();
        library.close();
        thread.quitSafely();
    }

    // ---- web pages -----------------------------------------------------------------------------

    private interface WebJob {
        void run(WebSlot slot);
    }

    private void onPage(String kind, WebJob job) {
        WebSlot slot = textures.get(kind);
        if (slot != null) ui.post(() -> job.run(slot));
    }

    @Override
    public void openWeb(String kind, String url, int width, int height) {
        WebSlot slot = textures.open(kind, width, height);
        ui.post(() -> webs.open(slot, url));
    }

    @Override
    public void closeWeb(String kind) {
        WebSlot slot = textures.remove(kind);
        if (slot == null) return;
        // The page goes first: it is still drawing into the texture.
        ui.post(() -> {
            webs.close(slot);
            world.post(() -> WebTextures.release(slot));
        });
    }

    @Override
    public void resizeWeb(String kind, int width, int height) {
        onPage(kind, slot -> webs.resize(slot, width, height));
    }

    @Override
    public void touchWeb(String kind, int action, float u, float v, long timeNs) {
        onPage(kind, slot -> webs.touch(slot, action, u, v, timeNs));
    }

    @Override
    public void backWeb(String kind) {
        onPage(kind, webs::back);
    }

    @Override
    public void reloadWeb(String kind) {
        onPage(kind, webs::reload);
    }

    @Override
    public void probeWebField(String kind, long delayMs) {
        onPage(kind, slot -> webs.probe(slot, delayMs));
    }

    @Override
    public void typeWeb(String kind, String text) {
        onPage(kind, slot -> webs.type(slot, text, false));
    }

    @Override
    public void replaceLastWeb(String kind, String text) {
        onPage(kind, slot -> webs.type(slot, text, true));
    }

    @Override
    public void backspaceWeb(String kind) {
        onPage(kind, webs::backspace);
    }

    @Override
    public void enterWeb(String kind) {
        onPage(kind, webs::enter);
    }

    @Override
    public void blurWeb(String kind) {
        onPage(kind, webs::blur);
    }

    @Override
    public void onField(String kind, boolean focused, String text, boolean password) {
        world.post(() -> world.onWebField(kind, focused, text, password));
    }

    @Override
    public void onMode(String kind, String mode) {
        world.post(() -> world.onWebMode(kind, mode));
    }

    @Override
    public void onLoading(String kind, boolean loading) {
        world.post(() -> world.onWebLoading(kind, loading));
    }

    // ---- the rest ------------------------------------------------------------------------------

    @Override
    public void loadLibrary() {
        library.load();
    }

    @Override
    public void loadPhoto(int index) {
        library.loadFull(index);
    }

    @Override
    public void playSong(int index) {
        Uri song = library.song(index);
        if (song != null) songs.play(song);
    }

    @Override
    public void setSongPlaying(boolean playing) {
        songs.setPlaying(playing);
    }

    @Override
    public int songPosition() {
        return songs.positionSeconds();
    }

    @Override
    public void sound(int sound) {
        sounds.play(sound);
    }

    @Override
    public void saveSetting(String name, int value) {
        memory.edit().putInt(name, value).apply();
        settingListener.onSetting(name, value);
    }

    @Override
    public void saveNotes(String text) {
        memory.edit().putString(NOTES, text).apply();
    }
}
