package com.patientservice.dentalagent;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class PostvisitClientTest {
    private ServerSocket server;
    private PostvisitClient client;

    @Before public void setUp() throws Exception {
        server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        client = new PostvisitClient("http://127.0.0.1:" + server.getLocalPort());
    }

    @After public void tearDown() throws Exception {
        if (client != null) client.close();
        if (server != null) server.close();
    }

    @Test public void loadsPostvisitStateOverRealHttp() throws Exception {
        serve(200, "application/json", ("{\"postvisit\":{\"visitId\":\"RK-DEMO-001\","
                + "\"status\":\"pending_approval\",\"summaryVersion\":0,"
                + "\"approvedAt\":null,\"summary\":null}}").getBytes(StandardCharsets.UTF_8));
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<PostvisitState> result = new AtomicReference<>();

        client.fetchState("RK-DEMO-001", callback(result, latch));

        assertTrue(latch.await(2, TimeUnit.SECONDS));
        assertEquals(PostvisitState.Type.PENDING_APPROVAL, result.get().type);
    }

    @Test public void loadsPostvisitQrPng() throws Exception {
        byte[] png = {(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a};
        serve(200, "image/png", png);
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<byte[]> result = new AtomicReference<>();

        client.fetchQr("RK-DEMO-001", callback(result, latch));

        assertTrue(latch.await(2, TimeUnit.SECONDS));
        assertArrayEquals(png, result.get());
    }

    @Test public void reportsConflictBeforePublish() throws Exception {
        serve(409, "application/json", "{\"error\":\"patient summary is not published\"}"
                .getBytes(StandardCharsets.UTF_8));
        CountDownLatch latch = new CountDownLatch(1);
        AtomicInteger status = new AtomicInteger();

        client.fetchQr("RK-DEMO-001", new PostvisitClient.Callback<>() {
            @Override public void onSuccess(byte[] value) { latch.countDown(); }
            @Override public void onError(int code, String message) {
                status.set(code); latch.countDown();
            }
        });

        assertTrue(latch.await(2, TimeUnit.SECONDS));
        assertEquals(409, status.get());
    }

    private static <T> PostvisitClient.Callback<T> callback(
            AtomicReference<T> result, CountDownLatch latch
    ) {
        return new PostvisitClient.Callback<>() {
            @Override public void onSuccess(T value) { result.set(value); latch.countDown(); }
            @Override public void onError(int code, String message) { latch.countDown(); }
        };
    }

    private void serve(int status, String contentType, byte[] body) {
        Thread thread = new Thread(() -> {
            try (Socket socket = server.accept()) {
                BufferedReader reader = new BufferedReader(new InputStreamReader(
                        socket.getInputStream(), StandardCharsets.US_ASCII));
                while (true) {
                    String line = reader.readLine();
                    if (line == null || line.isEmpty()) break;
                }
                String reason = status == 200 ? "OK" : "Conflict";
                String headers = "HTTP/1.1 " + status + " " + reason + "\r\n"
                        + "Content-Type: " + contentType + "\r\n"
                        + "Content-Length: " + body.length + "\r\n"
                        + "Connection: close\r\n\r\n";
                OutputStream output = socket.getOutputStream();
                output.write(headers.getBytes(StandardCharsets.US_ASCII));
                output.write(body); output.flush();
            } catch (IOException error) {
                if (!server.isClosed()) throw new RuntimeException(error);
            }
        }, "postvisit-test-http");
        thread.setDaemon(true); thread.start();
    }
}
