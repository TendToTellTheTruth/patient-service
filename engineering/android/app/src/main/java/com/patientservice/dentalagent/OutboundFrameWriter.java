package com.patientservice.dentalagent;

import java.io.OutputStream;
import java.util.Arrays;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Consumer;

final class OutboundFrameWriter implements AutoCloseable {
    private static final byte[] STOP = new byte[0];
    private final OutputStream output;
    private final Consumer<Exception> onError;
    private final BlockingQueue<byte[]> queue = new LinkedBlockingQueue<>();
    private final Thread thread;
    private volatile boolean accepting = true;

    OutboundFrameWriter(OutputStream output, Consumer<Exception> onError) {
        this.output = output;
        this.onError = onError;
        thread = new Thread(this::run, "dental-agent-writer");
        thread.setDaemon(true);
        thread.start();
    }

    void enqueue(byte[] frame) {
        if (!accepting) throw new IllegalStateException("socket writer is closed");
        queue.add(Arrays.copyOf(frame, frame.length));
    }

    private void run() {
        try {
            while (true) {
                byte[] frame = queue.take();
                if (frame == STOP) break;
                output.write(frame);
                output.flush();
            }
        } catch (Exception error) {
            if (accepting) onError.accept(error);
        } finally {
            accepting = false;
        }
    }

    @Override
    public void close() {
        if (!accepting) return;
        accepting = false;
        queue.offer(STOP);
    }
}
