package com.patientservice.dentalagent;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

public final class PrevisitClient implements PrevisitCoordinator.Gateway, AutoCloseable {
    public interface Callback<T> {
        void onSuccess(T value);
        void onError(int statusCode, String message);
    }

    private static final int JSON_LIMIT = 1024 * 1024;
    private static final int PNG_LIMIT = 2 * 1024 * 1024;
    private final String baseUrl;
    private final String deviceToken;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private volatile boolean closed;

    public PrevisitClient(String baseUrl) {
        this(baseUrl, "");
    }

    public PrevisitClient(String baseUrl, String deviceToken) {
        this.baseUrl = baseUrl.endsWith("/")
                ? baseUrl.substring(0, baseUrl.length() - 1)
                : baseUrl;
        this.deviceToken = deviceToken;
    }

    public void fetchState(String visitId, Callback<PrevisitState> callback) {
        execute(
                "/api/device/visits/" + encode(visitId) + "/previsit",
                JSON_LIMIT,
                new Callback<>() {
                    @Override public void onSuccess(byte[] value) {
                        try {
                            callback.onSuccess(PrevisitState.parse(
                                    new String(value, StandardCharsets.UTF_8)
                            ));
                        } catch (Exception error) {
                            callback.onError(-1, "invalid previsit response");
                        }
                    }

                    @Override public void onError(int statusCode, String message) {
                        callback.onError(statusCode, message);
                    }
                }
        );
    }

    public void fetchQr(String visitId, Callback<byte[]> callback) {
        execute(
                "/api/device/visits/" + encode(visitId) + "/previsit-qr.png",
                PNG_LIMIT,
                callback
        );
    }

    private void execute(String path, int limit, Callback<byte[]> callback) {
        if (closed) {
            callback.onError(-1, "previsit client is closed");
            return;
        }
        executor.execute(() -> {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(baseUrl + path).openConnection();
                connection.setConnectTimeout(3000);
                connection.setReadTimeout(5000);
                connection.setRequestMethod("GET");
                if (!deviceToken.isEmpty()) {
                    connection.setRequestProperty("Authorization", "Bearer " + deviceToken);
                }
                connection.setUseCaches(false);
                int status = connection.getResponseCode();
                InputStream stream = status == 200
                        ? connection.getInputStream()
                        : connection.getErrorStream();
                byte[] body = stream == null ? new byte[0] : readLimited(stream, limit);
                if (status != 200) {
                    callback.onError(status, errorMessage(body, status));
                    return;
                }
                callback.onSuccess(body);
            } catch (Exception error) {
                callback.onError(-1, "unable to load previsit data");
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private static byte[] readLimited(InputStream stream, int limit) throws IOException {
        try (InputStream input = stream; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int count;
            while ((count = input.read(buffer)) != -1) {
                total += count;
                if (total > limit) throw new IOException("response exceeds limit");
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
        }
    }

    private static String errorMessage(byte[] body, int status) {
        try {
            String message = new JSONObject(new String(body, StandardCharsets.UTF_8))
                    .optString("error", "");
            if (!message.isEmpty()) return message;
        } catch (Exception ignored) {
            // Use the stable HTTP fallback below.
        }
        return "HTTP " + status;
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.name());
        } catch (Exception error) {
            throw new IllegalArgumentException("invalid visit id", error);
        }
    }

    @Override
    public void close() {
        closed = true;
        executor.shutdownNow();
    }
}
