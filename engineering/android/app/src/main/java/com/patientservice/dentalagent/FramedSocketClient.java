package com.patientservice.dentalagent;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

public final class FramedSocketClient implements AutoCloseable {
    public interface Listener {
        void onConnected();
        void onJson(String json);
        void onBinary(int type, byte[] payload);
        void onDisconnected();
        void onError(Exception error);
    }

    private final String host;
    private final int port;
    private final Listener listener;
    private volatile boolean running;
    private Socket socket;
    private OutboundFrameWriter writer;
    private Thread readerThread;

    public FramedSocketClient(String host, int port, Listener listener) {
        this.host = host;
        this.port = port;
        this.listener = listener;
    }

    public synchronized void connect() {
        if (running) return;
        running = true;
        readerThread = new Thread(this::runReader, "dental-agent-socket");
        readerThread.start();
    }

    public void sendJson(String json) {
        send(ProtocolCodec.encodeJson(json));
    }

    public void sendAudio(byte[] pcm) {
        send(ProtocolCodec.encodeBinary(ProtocolCodec.TYPE_AUDIO_PCM, pcm));
    }

    private void send(byte[] frame) {
        OutboundFrameWriter current = writer;
        if (!running || current == null) throw new IllegalStateException("socket is not connected");
        current.enqueue(frame);
    }

    private void runReader() {
        boolean connected = false;
        try {
            Socket opened = new Socket();
            opened.connect(new InetSocketAddress(host, port), 3000);
            synchronized (this) {
                if (!running) {
                    opened.close();
                    return;
                }
                socket = opened;
                writer = new OutboundFrameWriter(opened.getOutputStream(), error -> {
                    listener.onError(error);
                    close();
                });
            }
            connected = true;
            listener.onConnected();
            InputStream input = opened.getInputStream();
            ProtocolCodec.Decoder decoder = new ProtocolCodec.Decoder();
            byte[] buffer = new byte[8192];
            while (running) {
                int count = input.read(buffer);
                if (count < 0) break;
                byte[] chunk = new byte[count];
                System.arraycopy(buffer, 0, chunk, 0, count);
                for (ProtocolCodec.Frame frame : decoder.feed(chunk)) {
                    if (frame.type == ProtocolCodec.TYPE_JSON) {
                        listener.onJson(new String(frame.payload, StandardCharsets.UTF_8));
                    } else {
                        listener.onBinary(frame.type, frame.payload);
                    }
                }
            }
        } catch (Exception error) {
            if (running) listener.onError(error);
        } finally {
            running = false;
            synchronized (this) {
                if (writer != null) {
                    writer.close();
                    writer = null;
                }
                if (socket != null) {
                    try {
                        socket.close();
                    } catch (IOException ignored) {
                    }
                    socket = null;
                }
            }
            if (connected) listener.onDisconnected();
        }
    }

    public boolean isConnected() {
        return running && writer != null;
    }

    @Override
    public synchronized void close() {
        running = false;
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }
}
