package com.handcamera.ar;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;

import com.handcamera.ar.core.Interaction;

/**
 * Short clicks that stand in for the feel of a key. Made on the spot, no audio files. They follow
 * the media volume, so they also sound with the phone on silent.
 */
final class Sounds {
    private static final int RATE = 48000;
    private final Handler worker;
    private final AudioTrack[] tracks = new AudioTrack[4];

    Sounds(Handler worker) {
        this.worker = worker;
        worker.post(() -> {
            tracks[Interaction.SOUND_CLICK] = make(1250f, 1250f, 0.030f, 0.22f);
            tracks[Interaction.SOUND_KEY] = make(1700f, 1500f, 0.022f, 0.24f);
            tracks[Interaction.SOUND_DELETE] = make(1050f, 900f, 0.026f, 0.24f);
            tracks[Interaction.SOUND_MENU] = make(620f, 930f, 0.085f, 0.20f);
        });
    }

    void play(int sound) {
        worker.post(() -> {
            AudioTrack track = tracks[sound];
            if (track == null || track.getState() != AudioTrack.STATE_INITIALIZED) return;
            track.stop();
            track.reloadStaticData();
            track.play();
        });
    }

    void close() {
        worker.post(() -> {
            for (int i = 0; i < tracks.length; i++) {
                if (tracks[i] != null) tracks[i].release();
                tracks[i] = null;
            }
        });
    }

    private static AudioTrack make(float fromHz, float toHz, float seconds, float volume) {
        short[] wave = new short[(int) (RATE * seconds)];
        double phase = 0;
        for (int i = 0; i < wave.length; i++) {
            float t = (float) i / wave.length;
            phase += 2.0 * Math.PI * (fromHz + (toHz - fromHz) * t) / RATE;
            float fade = (float) Math.exp(-5.0 * t) * Math.min(1f, i / 40f);
            wave[i] = (short) (Math.sin(phase) * fade * volume * Short.MAX_VALUE);
        }
        AudioTrack track = new AudioTrack.Builder()
            .setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build())
            .setAudioFormat(new AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setBufferSizeInBytes(wave.length * 2)
            .build();
        track.write(wave, 0, wave.length);
        return track;
    }
}
