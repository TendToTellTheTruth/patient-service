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

public class PrevisitClientTest {
    private ServerSocket server;
    private PrevisitClient client;
    private String baseUrl;

    @Before
    public void setUp() throws Exception {
        server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        baseUrl = "http://127.0.0.1:" + server.getLocalPort();
        client = new PrevisitClient(baseUrl);
    }

    @After
    public void tearDown() {
        if (client != null) client.close();
        if (server != null) {
            try {
                server.close();
            } catch (IOException ignored) {
                // The test server may already be closed by a completed request.
            }
        }
    }

    @Test
    public void loadsPendingStateOverRealHttp() throws Exception {
        String body = "{\"previsit\":{\"visitId\":\"RK-DEMO-001\","
                + "\"patientDisplayName\":\"演示患者\",\"patientLanguage\":\"zh\","
                + "\"status\":\"pending\",\"consent\":{\"ai\":false,\"audio\":false},"
                + "\"summary\":null,\"qrPngUrl\":"
                + "\"/api/device/visits/RK-DEMO-001/previsit-qr.png\"}}";
        serve(200, "application/json", body.getBytes(StandardCharsets.UTF_8));
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<PrevisitState> result = new AtomicReference<>();

        client.fetchState("RK-DEMO-001", callback(result, latch));

        assertTrue(latch.await(2, TimeUnit.SECONDS));
        assertEquals(PrevisitState.Type.PENDING, result.get().type);
    }

    @Test
    public void loadsQrPngBytesOverRealHttp() throws Exception {
        byte[] png = new byte[] {(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a};
        serve(200, "image/png", png);
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<byte[]> result = new AtomicReference<>();

        client.fetchQr("RK-DEMO-001", callback(result, latch));

        assertTrue(latch.await(2, TimeUnit.SECONDS));
        assertArrayEquals(png, result.get());
    }

    @Test
    public void reportsHttpStatusForMissingVisit() throws Exception {
        serve(
                404,
                "application/json",
                "{\"error\":\"visit not found\"}".getBytes(StandardCharsets.UTF_8)
        );
        CountDownLatch latch = new CountDownLatch(1);
        AtomicInteger status = new AtomicInteger();
        AtomicReference<String> message = new AtomicReference<>();

        client.fetchState("missing", new PrevisitClient.Callback<>() {
            @Override public void onSuccess(PrevisitState value) {
                latch.countDown();
            }

            @Override public void onError(int statusCode, String value) {
                status.set(statusCode);
                message.set(value);
                latch.countDown();
            }
        });

        assertTrue(latch.await(2, TimeUnit.SECONDS));
        assertEquals(404, status.get());
        assertEquals("visit not found", message.get());
    }

    private static <T> PrevisitClient.Callback<T> callback(
            AtomicReference<T> result,
            CountDownLatch latch
    ) {
        return new PrevisitClient.Callback<>() {
            @Override public void onSuccess(T value) {
                result.set(value);
                latch.countDown();
            }

            @Override public void onError(int statusCode, String message) {
                latch.countDown();
            }
        };
    }

    private void serve(
            int status,
            String contentType,
            byte[] body
    ) {
        Thread thread = new Thread(() -> {
            try (Socket socket = server.accept()) {
                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII)
                );
                while (true) {
                    String line = reader.readLine();
                    if (line == null || line.isEmpty()) break;
                }
                String reason = status == 200 ? "OK" : "Not Found";
                String headers = "HTTP/1.1 " + status + " " + reason + "\r\n"
                        + "Content-Type: " + contentType + "\r\n"
                        + "Content-Length: " + body.length + "\r\n"
                        + "Connection: close\r\n\r\n";
                OutputStream output = socket.getOutputStream();
                output.write(headers.getBytes(StandardCharsets.US_ASCII));
                output.write(body);
                output.flush();
            } catch (IOException error) {
                if (!server.isClosed()) throw new RuntimeException(error);
            }
        }, "previsit-test-http");
        thread.setDaemon(true);
        thread.start();
    }
}
