package com.patientservice.dentalagent;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Test;

public class FramedSocketClientTest {
    @Test
    public void receivesJsonAndBinaryCallbacksInWireOrder() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            CountDownLatch callbacks = new CountDownLatch(2);
            List<String> order = Collections.synchronizedList(new ArrayList<>());
            byte[][] binary = new byte[1][];
            Thread peer = new Thread(() -> sendTwoFrames(server));
            peer.start();
            FramedSocketClient client = new FramedSocketClient(
                    "127.0.0.1",
                    server.getLocalPort(),
                    new FramedSocketClient.Listener() {
                        @Override public void onConnected() {}
                        @Override public void onJson(String json) {
                            order.add("json:" + json);
                            callbacks.countDown();
                        }
                        @Override public void onBinary(int type, byte[] payload) {
                            order.add("binary:" + type);
                            binary[0] = payload;
                            callbacks.countDown();
                        }
                        @Override public void onDisconnected() {}
                        @Override public void onError(Exception error) {
                            throw new AssertionError(error);
                        }
                    }
            );

            client.connect();

            assertTrue(callbacks.await(3, TimeUnit.SECONDS));
            assertEquals(List.of("json:{\"event\":\"session.ready\"}", "binary:3"), order);
            assertArrayEquals(new byte[] {7, 8}, binary[0]);
            client.close();
            peer.join(1000);
        }
    }

    @Test
    public void sendsAudioAsTypeTwoFrame() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            CountDownLatch received = new CountDownLatch(1);
            byte[][] payload = new byte[1][];
            Thread peer = new Thread(() -> readOneFrame(server, payload, received));
            peer.start();
            CountDownLatch connected = new CountDownLatch(1);
            FramedSocketClient client = new FramedSocketClient(
                    "127.0.0.1",
                    server.getLocalPort(),
                    new NoopListener() {
                        @Override public void onConnected() { connected.countDown(); }
                    }
            );
            client.connect();
            assertTrue(connected.await(3, TimeUnit.SECONDS));

            client.sendAudio(new byte[] {1, 2, 3, 4});

            assertTrue(received.await(3, TimeUnit.SECONDS));
            assertArrayEquals(new byte[] {1, 2, 3, 4}, payload[0]);
            client.close();
            peer.join(1000);
        }
    }

    private static void sendTwoFrames(ServerSocket server) {
        try (Socket socket = server.accept(); OutputStream out = socket.getOutputStream()) {
            out.write(ProtocolCodec.encodeJson("{\"event\":\"session.ready\"}"));
            out.write(ProtocolCodec.encodeBinary(ProtocolCodec.TYPE_TTS_PCM, new byte[] {7, 8}));
            out.flush();
            Thread.sleep(100);
        } catch (Exception error) {
            throw new RuntimeException(error);
        }
    }

    private static void readOneFrame(ServerSocket server, byte[][] payload, CountDownLatch received) {
        try (Socket socket = server.accept(); InputStream in = socket.getInputStream()) {
            byte[] buffer = new byte[64];
            int count = in.read(buffer);
            ProtocolCodec.Frame frame = new ProtocolCodec.Decoder()
                    .feed(slice(buffer, count)).get(0);
            if (frame.type != ProtocolCodec.TYPE_AUDIO_PCM) throw new AssertionError("wrong type");
            payload[0] = frame.payload;
            received.countDown();
        } catch (Exception error) {
            throw new RuntimeException(error);
        }
    }

    private static byte[] slice(byte[] value, int count) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(value, 0, count);
        return out.toByteArray();
    }

    private static class NoopListener implements FramedSocketClient.Listener {
        @Override public void onConnected() {}
        @Override public void onJson(String json) {}
        @Override public void onBinary(int type, byte[] payload) {}
        @Override public void onDisconnected() {}
        @Override public void onError(Exception error) { throw new AssertionError(error); }
    }
}
