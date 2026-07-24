package com.patientservice.dentalagent;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;

public class PcmPlayerTest {
    @Test
    public void completesOnlyAfterBackendFinishesPlayback() throws Exception {
        CountDownLatch backendEntered = new CountDownLatch(1);
        CountDownLatch releaseBackend = new CountDownLatch(1);
        CountDownLatch completed = new CountDownLatch(1);
        AtomicReference<byte[]> played = new AtomicReference<>();
        PcmPlayer player = new PcmPlayer((sampleRate, channels, pcm) -> {
            assertEquals(16000, sampleRate);
            assertEquals(1, channels);
            played.set(pcm);
            backendEntered.countDown();
            assertTrue(releaseBackend.await(2, TimeUnit.SECONDS));
        });

        player.play(16000, 1, new byte[] {1, 0, 2, 0}, completed::countDown, error -> {
            throw new AssertionError(error);
        });

        assertTrue(backendEntered.await(2, TimeUnit.SECONDS));
        assertEquals(1, completed.getCount());
        releaseBackend.countDown();
        assertTrue(completed.await(2, TimeUnit.SECONDS));
        assertArrayEquals(new byte[] {1, 0, 2, 0}, played.get());
    }
}
