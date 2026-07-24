package com.patientservice.dentalagent;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

public class TinycapMicStreamerTest {
    @Test
    public void commandUsesVerifiedRkCaptureFormat() {
        List<String> command = TinycapMicStreamer.buildCommand(new File("/tmp/live.wav"));

        assertEquals(List.of(
                "tinycap", "/tmp/live.wav",
                "-D", "0",
                "-d", "0",
                "-c", "8",
                "-r", "48000",
                "-b", "16",
                "-T", "3600"
        ), command);
    }

    @Test
    public void stopThenImmediateStartNeverRunsTwoCaptureWorkersTogether() throws Exception {
        File cache = Files.createTempDirectory("tinycap-race").toFile();
        File lock = new File(cache, "dental_agent_live_8ch.wav.lock");
        File overlap = new File(cache, "dental_agent_live_8ch.wav.overlap");
        AtomicInteger started = new AtomicInteger();
        AtomicInteger errors = new AtomicInteger();
        TinycapMicStreamer streamer = new TinycapMicStreamer(cache, new TinycapMicStreamer.Listener() {
            @Override public void onStarted() { started.incrementAndGet(); }
            @Override public void onPcm(byte[] pcm16kMono) {}
            @Override public void onStopped() {}
            @Override public void onError(Exception error) { errors.incrementAndGet(); }
        });

        try {
            streamer.start();
            await(() -> started.get() == 1 && lock.exists(), 2_000);

            streamer.stop();
            streamer.start();
            await(() -> started.get() == 2, 2_000);
            Thread.sleep(300);

            assertFalse("capture workers overlapped", overlap.exists());
            assertEquals(0, errors.get());
        } finally {
            streamer.stop();
            await(() -> !streamer.isRunning(), 2_000);
            deleteRecursively(cache);
        }
    }

    private static void await(Check check, long timeoutMillis) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        while (!check.satisfied() && System.currentTimeMillis() < deadline) {
            Thread.sleep(10);
        }
        assertTrue("condition was not met before timeout", check.satisfied());
    }

    private static void deleteRecursively(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) deleteRecursively(child);
        }
        file.delete();
    }

    private interface Check {
        boolean satisfied();
    }
}
