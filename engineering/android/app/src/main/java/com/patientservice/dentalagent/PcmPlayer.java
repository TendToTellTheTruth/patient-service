package com.patientservice.dentalagent;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

import java.util.function.Consumer;

public final class PcmPlayer {
    @FunctionalInterface
    public interface Backend {
        void play(int sampleRate, int channels, byte[] pcm) throws Exception;
    }

    private final Backend backend;

    public PcmPlayer() {
        this(PcmPlayer::playWithAudioTrack);
    }

    PcmPlayer(Backend backend) {
        this.backend = backend;
    }

    public void play(
            int sampleRate,
            int channels,
            byte[] pcm,
            Runnable onComplete,
            Consumer<Exception> onError
    ) {
        Thread thread = new Thread(() -> {
            try {
                backend.play(sampleRate, channels, pcm);
                onComplete.run();
            } catch (Exception error) {
                onError.accept(error);
            }
        }, "dental-agent-tts");
        thread.start();
    }

    private static void playWithAudioTrack(int sampleRate, int channels, byte[] pcm) throws Exception {
        int channelMask = channels == 1
                ? AudioFormat.CHANNEL_OUT_MONO
                : AudioFormat.CHANNEL_OUT_STEREO;
        if (channels != 1 && channels != 2) throw new IllegalArgumentException("unsupported channels");
        int minBuffer = AudioTrack.getMinBufferSize(
                sampleRate,
                channelMask,
                AudioFormat.ENCODING_PCM_16BIT
        );
        int bufferSize = Math.max(minBuffer, pcm.length);
        AudioTrack track = new AudioTrack(
                AudioManager.STREAM_MUSIC,
                sampleRate,
                channelMask,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
                AudioTrack.MODE_STREAM
        );
        try {
            track.play();
            int offset = 0;
            while (offset < pcm.length) {
                int written = track.write(pcm, offset, pcm.length - offset);
                if (written < 0) throw new IOExceptionLike("AudioTrack write failed: " + written);
                offset += written;
            }
            long expectedFrames = pcm.length / (2L * channels);
            long deadline = System.currentTimeMillis() + Math.max(2000, expectedFrames * 2000 / sampleRate);
            while (track.getPlaybackHeadPosition() < expectedFrames && System.currentTimeMillis() < deadline) {
                Thread.sleep(10);
            }
            track.stop();
        } finally {
            track.release();
        }
    }

    private static final class IOExceptionLike extends Exception {
        IOExceptionLike(String message) {
            super(message);
        }
    }
}
