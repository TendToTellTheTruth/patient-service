package com.patientservice.dentalagent;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.util.List;
import java.util.concurrent.TimeUnit;

public final class TinycapMicStreamer implements AutoCloseable {
    public interface Listener {
        void onStarted();
        void onPcm(byte[] pcm16kMono);
        void onStopped();
        void onError(Exception error);
    }

    private static final int WAV_HEADER_BYTES = 44;
    private static final int OUTPUT_FRAME_BYTES = 640;
    private final File cacheDirectory;
    private final Listener listener;
    private final PcmConverter converter = new PcmConverter();
    private volatile boolean running;
    private boolean restartRequested;
    private Process process;
    private Thread worker;

    public TinycapMicStreamer(File cacheDirectory, Listener listener) {
        this.cacheDirectory = cacheDirectory;
        this.listener = listener;
    }

    static List<String> buildCommand(File output) {
        return List.of(
                "tinycap", output.getAbsolutePath(),
                "-D", "0",
                "-d", "0",
                "-c", "8",
                "-r", "48000",
                "-b", "16",
                "-T", "3600"
        );
    }

    public synchronized void start() {
        if (running) return;
        if (worker != null && worker.isAlive()) {
            restartRequested = true;
            return;
        }
        launchWorker();
    }

    private void launchWorker() {
        running = true;
        worker = new Thread(this::runCapture, "dental-agent-mic");
        worker.start();
    }

    public synchronized void stop() {
        restartRequested = false;
        running = false;
        if (process != null) process.destroy();
    }

    public boolean isRunning() {
        return running;
    }

    private void runCapture() {
        File wav = new File(cacheDirectory, "dental_agent_live_8ch.wav");
        if (wav.exists() && !wav.delete()) {
            listener.onError(new IOException("无法清除临时采音文件"));
            running = false;
            return;
        }
        ByteArrayOutputStream monoPending = new ByteArrayOutputStream();
        long position = WAV_HEADER_BYTES;
        Process ownedProcess = null;
        try {
            ownedProcess = new ProcessBuilder(buildCommand(wav)).redirectErrorStream(true).start();
            synchronized (this) {
                if (!running || Thread.currentThread() != worker) {
                    ownedProcess.destroy();
                    return;
                }
                process = ownedProcess;
            }
            drain(ownedProcess.getInputStream());
            listener.onStarted();
            byte[] raw = new byte[16 * 960];
            while (running) {
                if (!wav.exists() || wav.length() <= position) {
                    if (!ownedProcess.isAlive()) throw new IOException("tinycap 已退出");
                    sleep(10);
                    continue;
                }
                try (RandomAccessFile reader = new RandomAccessFile(wav, "r")) {
                    reader.seek(position);
                    int count = reader.read(raw);
                    if (count <= 0) continue;
                    position += count;
                    byte[] chunk = new byte[count];
                    System.arraycopy(raw, 0, chunk, 0, count);
                    monoPending.writeBytes(converter.convert(chunk));
                    emitCompleteFrames(monoPending);
                }
            }
        } catch (Exception error) {
            if (running) listener.onError(error);
        } finally {
            terminate(ownedProcess);
            if (wav.exists()) wav.delete();
            converter.reset();
            synchronized (this) {
                if (process == ownedProcess) process = null;
                if (Thread.currentThread() == worker) {
                    running = false;
                    worker = null;
                    if (restartRequested) {
                        restartRequested = false;
                        launchWorker();
                    }
                }
            }
            listener.onStopped();
        }
    }

    private void emitCompleteFrames(ByteArrayOutputStream pending) {
        byte[] data = pending.toByteArray();
        int offset = 0;
        while (data.length - offset >= OUTPUT_FRAME_BYTES) {
            byte[] frame = new byte[OUTPUT_FRAME_BYTES];
            System.arraycopy(data, offset, frame, 0, OUTPUT_FRAME_BYTES);
            listener.onPcm(frame);
            offset += OUTPUT_FRAME_BYTES;
        }
        pending.reset();
        pending.write(data, offset, data.length - offset);
    }

    private static void drain(InputStream input) {
        Thread drainer = new Thread(() -> {
            byte[] buffer = new byte[1024];
            try {
                while (input.read(buffer) >= 0) {
                    // Prevent tinycap from blocking on a full subprocess pipe.
                }
            } catch (IOException ignored) {
            }
        }, "dental-agent-tinycap-log");
        drainer.setDaemon(true);
        drainer.start();
    }

    private static void terminate(Process target) {
        if (target == null) return;
        target.destroy();
        try {
            if (!target.waitFor(500, TimeUnit.MILLISECONDS)) {
                target.destroyForcibly();
                target.waitFor(500, TimeUnit.MILLISECONDS);
            }
        } catch (InterruptedException error) {
            target.destroyForcibly();
            Thread.currentThread().interrupt();
        }
    }

    private static void sleep(long milliseconds) {
        try {
            Thread.sleep(milliseconds);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() {
        stop();
    }
}
