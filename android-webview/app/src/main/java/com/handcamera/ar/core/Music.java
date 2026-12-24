package com.handcamera.ar.core;

import java.util.Random;

/** What is playing and what comes next. Lives on the GL thread. */
final class Music {
    volatile int current = -1;
    volatile boolean playing;
    volatile boolean shuffle;
    volatile boolean repeat;
    private final Platform platform;
    private final World world;
    private final Random random = new Random();

    Music(World world, Platform platform) {
        this.world = world;
        this.platform = platform;
    }

    void choose(int index) {
        if (index == current) {
            toggle();
        } else {
            play(index);
        }
    }

    void toggle() {
        if (current < 0) {
            play(0);
            return;
        }
        playing = !playing;
        platform.setSongPlaying(playing);
    }

    void skip(int step) {
        int count = world.library().songNames.length;
        if (count == 0) return;
        if (step > 0 && shuffle && count > 1) {
            int next = random.nextInt(count - 1);
            play(next >= current ? next + 1 : next);
        } else {
            play(((current + step) % count + count) % count);
        }
    }

    void finished() {
        if (repeat) {
            play(current);
        } else {
            skip(1);
        }
    }

    void stop() {
        if (playing) platform.setSongPlaying(false);
        playing = false;
    }

    void failed() {
        playing = false;
    }

    private void play(int index) {
        if (index < 0 || index >= world.library().songNames.length) return;
        current = index;
        playing = true;
        platform.playSong(index);
    }
}
