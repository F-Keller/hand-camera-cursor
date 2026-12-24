package com.handcamera.ar.core;

/**
 * What the interface needs from Android. Every call comes from the GL thread and must return at
 * once; answers go back through {@link World#post}.
 */
public interface Platform {
    /** Shows (creating it if needed) the page of a web window; the size is in texture pixels. */
    void openWeb(String kind, String url, int width, int height);

    void closeWeb(String kind);

    void resizeWeb(String kind, int width, int height);

    /** Touch at u, v (0..1 from the top left corner); see Interaction.TOUCH_*. */
    void touchWeb(String kind, int action, float u, float v, long timeNs);

    void backWeb(String kind);

    void reloadWeb(String kind);

    /** Asks which text the focused field holds; answers with {@link World#onWebField}. */
    void probeWebField(String kind, long delayMs);

    void typeWeb(String kind, String text);

    void replaceLastWeb(String kind, String text);

    void backspaceWeb(String kind);

    void enterWeb(String kind);

    /** Leaves the focused field, so the next tap on it opens the keyboard again. */
    void blurWeb(String kind);

    /** Loads photos and songs; answers with {@link World#onLibrary}. */
    void loadLibrary();

    /** Loads a photo in full size; answers with {@link World#onPhoto}. */
    void loadPhoto(int index);

    void playSong(int index);

    void setSongPlaying(boolean playing);

    /** Seconds into the current song. */
    int songPosition();

    void sound(int sound);

    void saveSetting(String name, int value);

    void saveNotes(String text);
}
