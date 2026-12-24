package com.handcamera.ar;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;

import com.handcamera.ar.core.World;

import java.io.IOException;

/** Plays the songs of the phone. */
final class SongPlayer {
    private final Context context;
    private final Handler worker;
    private final World world;
    private MediaPlayer player;
    private boolean prepared;
    private boolean shouldPlay;
    /** The clock is computed so that asking for it never waits for the player. */
    private volatile int baseMs;
    private volatile long playingSinceMs;

    SongPlayer(Context context, Handler worker, World world) {
        this.context = context;
        this.worker = worker;
        this.world = world;
    }

    void play(Uri song) {
        worker.post(() -> {
            release();
            shouldPlay = true;
            MediaPlayer next = new MediaPlayer();
            player = next;
            next.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build());
            next.setOnPreparedListener(p -> {
                if (p != player) return;
                prepared = true;
                if (shouldPlay) startNow();
            });
            next.setOnCompletionListener(p -> {
                if (p == player) world.post(world::onSongFinished);
            });
            next.setOnErrorListener((p, what, extra) -> {
                if (p == player) failed();
                return true;
            });
            try {
                next.setDataSource(context, song);
                next.prepareAsync();
            } catch (IOException | RuntimeException e) {
                Log.w("HandCameraSongs", "cannot play", e);
                failed();
            }
        });
    }

    void setPlaying(boolean playing) {
        worker.post(() -> {
            shouldPlay = playing;
            if (player == null || !prepared) return;
            if (playing) {
                startNow();
            } else {
                player.pause();
                baseMs = player.getCurrentPosition();
                playingSinceMs = 0L;
            }
        });
    }

    private void startNow() {
        player.start();
        baseMs = player.getCurrentPosition();
        playingSinceMs = SystemClock.elapsedRealtime();
    }

    private void failed() {
        release();
        world.post(world::onSongFailed);
    }

    private void release() {
        if (player != null) player.release();
        player = null;
        prepared = false;
        baseMs = 0;
        playingSinceMs = 0L;
    }

    int positionSeconds() {
        long since = playingSinceMs;
        return (int) ((baseMs + (since == 0L ? 0L : SystemClock.elapsedRealtime() - since)) / 1000L);
    }

    void close() {
        worker.post(this::release);
    }
}
