package com.patientservice.dentalagent;

public final class PrevisitCoordinator implements AutoCloseable {
    public interface Gateway {
        void fetchState(String visitId, PrevisitClient.Callback<PrevisitState> callback);
        void fetchQr(String visitId, PrevisitClient.Callback<byte[]> callback);
    }

    public interface Poller {
        void start(Runnable action);
        void stop();
    }

    public interface Listener {
        void onState(PrevisitState state);
        void onQr(byte[] png);
        void onError(int statusCode, String message);
    }

    private final String visitId;
    private final Gateway gateway;
    private final Poller poller;
    private final Listener listener;
    private volatile boolean closed;

    public PrevisitCoordinator(
            String visitId,
            Gateway gateway,
            Poller poller,
            Listener listener
    ) {
        this.visitId = visitId;
        this.gateway = gateway;
        this.poller = poller;
        this.listener = listener;
    }

    public void start() {
        refresh();
    }

    public void refresh() {
        if (closed) return;
        gateway.fetchState(visitId, new PrevisitClient.Callback<>() {
            @Override public void onSuccess(PrevisitState state) {
                if (closed) return;
                if (state.type != PrevisitState.Type.PENDING) poller.stop();
                listener.onState(state);
            }

            @Override public void onError(int statusCode, String message) {
                if (!closed) listener.onError(statusCode, message);
            }
        });
    }

    public void openQr() {
        if (closed) return;
        gateway.fetchQr(visitId, new PrevisitClient.Callback<>() {
            @Override public void onSuccess(byte[] png) {
                if (!closed) listener.onQr(png);
            }

            @Override public void onError(int statusCode, String message) {
                if (!closed) listener.onError(statusCode, message);
            }
        });
        poller.start(this::refresh);
        refresh();
    }

    public void closeQr() {
        poller.stop();
    }

    @Override
    public void close() {
        closed = true;
        poller.stop();
    }
}
