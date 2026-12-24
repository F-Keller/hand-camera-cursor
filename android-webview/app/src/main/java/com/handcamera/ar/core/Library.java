package com.handcamera.ar.core;

/** Photos and songs of the phone, as loaded by the platform. Immutable once published. */
public final class Library {
    public static final int NOT_LOADED = 0;
    public static final int LOADING = 1;
    public static final int NO_PERMISSION = 2;
    public static final int READY = 3;

    public final int photoState;
    public final int songState;
    public final String[] photoNames;
    /** Platform images; an entry stays null until its thumbnail is ready. */
    public final Object[] thumbnails;
    /** Height over width of each photo. */
    public final float[] photoAspects;
    public final boolean[] isVideo;
    public final String[] songNames;
    public final String[] songArtists;
    public final int[] songSeconds;

    public Library(int state) {
        this(state, state, new String[0], new Object[0], new float[0], new boolean[0],
            new String[0], new String[0], new int[0]);
    }

    public Library(int photoState, int songState, String[] photoNames, Object[] thumbnails, float[] photoAspects, boolean[] isVideo,
        String[] songNames, String[] songArtists, int[] songSeconds) {
        this.photoState = photoState;
        this.songState = songState;
        this.photoNames = photoNames;
        this.thumbnails = thumbnails;
        this.photoAspects = photoAspects;
        this.isVideo = isVideo;
        this.songNames = songNames;
        this.songArtists = songArtists;
        this.songSeconds = songSeconds;
    }

    static String clock(int seconds) {
        int s = Math.max(0, seconds);
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }
}
