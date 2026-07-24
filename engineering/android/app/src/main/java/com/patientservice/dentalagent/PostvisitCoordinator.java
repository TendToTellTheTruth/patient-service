package com.patientservice.dentalagent;

public final class PostvisitCoordinator implements AutoCloseable {
    public interface Gateway {
        void fetchState(String visitId, PostvisitClient.Callback<PostvisitState> callback);
        void fetchQr(String visitId, PostvisitClient.Callback<byte[]> callback);
    }
    public interface Poller {
        void start(Runnable action);
        void stop();
    }
    public interface Listener {
        void onState(PostvisitState state);
        void onQr(byte[] png);
        void onError(int statusCode, String message);
    }

    private final String visitId;
    private final Gateway gateway;
    private final Poller poller;
    private final Listener listener;
    private volatile boolean closed;

    public PostvisitCoordinator(String visitId, Gateway gateway, Poller poller, Listener listener) {
        this.visitId = visitId;
        this.gateway = gateway;
        this.poller = poller;
        this.listener = listener;
    }

    public void start() {
        if (closed) return;
        poller.start(this::refresh);
        refresh();
    }

    public void refresh() {
        if (closed) return;
        gateway.fetchState(visitId, new PostvisitClient.Callback<>() {
            @Override public void onSuccess(PostvisitState state) {
                if (closed) return;
                if (state.type == PostvisitState.Type.PUBLISHED
                        || state.type == PostvisitState.Type.REVOKED) {
                    poller.stop();
                }
                listener.onState(state);
            }
            @Override public void onError(int code, String message) {
                if (!closed) listener.onError(code, message);
            }
        });
    }

    public void openQr() {
        if (closed) return;
        gateway.fetchQr(visitId, new PostvisitClient.Callback<>() {
            @Override public void onSuccess(byte[] png) {
                if (!closed) listener.onQr(png);
            }
            @Override public void onError(int code, String message) {
                if (!closed) listener.onError(code, message);
            }
        });
    }

    public void closeQr() {}

    @Override public void close() {
        closed = true;
        poller.stop();
    }
}
