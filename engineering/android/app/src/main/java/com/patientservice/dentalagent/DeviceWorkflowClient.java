package com.patientservice.dentalagent;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

public final class DeviceWorkflowClient implements AutoCloseable {
    private final String baseUrl;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private volatile boolean closed;

    public DeviceWorkflowClient(String baseUrl) {
        this.baseUrl = baseUrl.endsWith("/")
                ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    public void pair(
            String pairingCode,
            String deviceId,
            PrevisitClient.Callback<DeviceBinding> callback
    ) {
        JSONObject body = new JSONObject();
        try {
            body.put("pairingCode", pairingCode);
            body.put("deviceId", deviceId);
        } catch (Exception error) {
            callback.onError(-1, "invalid pairing input");
            return;
        }
        post("/api/device/pair", null, body, new PrevisitClient.Callback<>() {
            @Override public void onSuccess(String value) {
                try { callback.onSuccess(DeviceBinding.parse(value)); }
                catch (Exception error) { callback.onError(-1, "invalid pairing response"); }
            }
            @Override public void onError(int statusCode, String message) {
                callback.onError(statusCode, message);
            }
        });
    }

    public void confirmIdentity(String token, PrevisitClient.Callback<String> callback) {
        post("/api/device/identity/confirm", token, new JSONObject(), callback);
    }

    public void beginConsultation(String token, PrevisitClient.Callback<String> callback) {
        post("/api/device/consultation/start", token, new JSONObject(), callback);
    }

    public void endConsultation(String token, PrevisitClient.Callback<String> callback) {
        post("/api/device/consultation/end", token, new JSONObject(), callback);
    }

    private void post(
            String path,
            String token,
            JSONObject body,
            PrevisitClient.Callback<String> callback
    ) {
        if (closed) { callback.onError(-1, "device workflow client is closed"); return; }
        executor.execute(() -> {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(baseUrl + path).openConnection();
                connection.setConnectTimeout(3000);
                connection.setReadTimeout(5000);
                connection.setRequestMethod("POST");
                connection.setRequestProperty("Content-Type", "application/json");
                if (token != null) connection.setRequestProperty("Authorization", "Bearer " + token);
                connection.setDoOutput(true);
                connection.getOutputStream().write(body.toString().getBytes(StandardCharsets.UTF_8));
                int status = connection.getResponseCode();
                InputStream input = status >= 200 && status < 300
                        ? connection.getInputStream() : connection.getErrorStream();
                String response = read(input);
                if (status < 200 || status >= 300) {
                    String message;
                    try { message = new JSONObject(response).optString("error", "HTTP " + status); }
                    catch (Exception ignored) { message = "HTTP " + status; }
                    callback.onError(status, message);
                } else callback.onSuccess(response);
            } catch (Exception error) {
                callback.onError(-1, "unable to reach visit service");
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private static String read(InputStream input) throws Exception {
        if (input == null) return "";
        try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096]; int count; int total = 0;
            while ((count = stream.read(buffer)) != -1) {
                total += count; if (total > 1024 * 1024) throw new Exception("response too large");
                output.write(buffer, 0, count);
            }
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }

    @Override public void close() {
        closed = true; executor.shutdownNow();
    }
}
