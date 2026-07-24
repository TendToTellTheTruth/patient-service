package com.patientservice.dentalagent;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;

public class OutboundFrameWriterTest {
    @Test
    public void writesOnDedicatedThreadInsteadOfCallerThread() throws Exception {
        String callerThread = Thread.currentThread().getName();
        CountDownLatch written = new CountDownLatch(1);
        AtomicReference<String> writerThread = new AtomicReference<>();
        ByteArrayOutputStream output = new ByteArrayOutputStream() {
            @Override public synchronized void write(byte[] bytes, int offset, int length) {
                writerThread.set(Thread.currentThread().getName());
                super.write(bytes, offset, length);
                written.countDown();
            }
        };
        OutboundFrameWriter writer = new OutboundFrameWriter(output, error -> {
            throw new AssertionError(error);
        });

        writer.enqueue(new byte[] {1, 2, 3});

        assertTrue(written.await(2, TimeUnit.SECONDS));
        assertNotEquals(callerThread, writerThread.get());
        assertArrayEquals(new byte[] {1, 2, 3}, output.toByteArray());
        writer.close();
    }
}
