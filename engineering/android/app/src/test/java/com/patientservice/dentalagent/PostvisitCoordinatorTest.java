package com.patientservice.dentalagent;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PostvisitCoordinatorTest {
    @Test public void pollsUntilPublished() throws Exception {
        Fixture fixture = fixture();
        fixture.coordinator.start();
        assertTrue(fixture.poller.running);
        fixture.gateway.complete(pending());
        assertTrue(fixture.poller.running);
        fixture.gateway.complete(published());
        assertFalse(fixture.poller.running);
        assertEquals(PostvisitState.Type.PUBLISHED, fixture.listener.last.type);
    }

    @Test public void revokedStopsPolling() throws Exception {
        Fixture fixture = fixture();
        fixture.coordinator.start();
        fixture.gateway.complete(revoked());
        assertFalse(fixture.poller.running);
    }

    @Test public void closeStopsPollingAndIgnoresLateCallback() throws Exception {
        Fixture fixture = fixture();
        fixture.coordinator.start();
        fixture.coordinator.close();
        fixture.gateway.complete(published());
        assertFalse(fixture.poller.running);
        assertNull(fixture.listener.last);
    }

    private static Fixture fixture() {
        FakeGateway gateway = new FakeGateway();
        FakePoller poller = new FakePoller();
        FakeListener listener = new FakeListener();
        return new Fixture(new PostvisitCoordinator(
                "RK-DEMO-001", gateway, poller, listener), gateway, poller, listener);
    }

    private static PostvisitState pending() throws Exception {
        return parse("pending_approval", "null", 0);
    }
    private static PostvisitState published() throws Exception {
        return parse("published", "{\"discussion\":\"已讨论\",\"plan\":\"复诊\"}", 1);
    }
    private static PostvisitState revoked() throws Exception {
        return parse("revoked", "null", 0);
    }
    private static PostvisitState parse(String status, String summary, int version) throws Exception {
        return PostvisitState.parse("{\"postvisit\":{\"visitId\":\"RK-DEMO-001\","
                + "\"status\":\"" + status + "\",\"summaryVersion\":" + version
                + ",\"approvedAt\":null,\"summary\":" + summary + "}}");
    }

    private record Fixture(PostvisitCoordinator coordinator, FakeGateway gateway,
                           FakePoller poller, FakeListener listener) {}

    private static final class FakeGateway implements PostvisitCoordinator.Gateway {
        PostvisitClient.Callback<PostvisitState> callback;
        @Override public void fetchState(String id, PostvisitClient.Callback<PostvisitState> cb) {
            callback = cb;
        }
        @Override public void fetchQr(String id, PostvisitClient.Callback<byte[]> cb) {}
        void complete(PostvisitState state) { callback.onSuccess(state); }
    }
    private static final class FakePoller implements PostvisitCoordinator.Poller {
        boolean running;
        @Override public void start(Runnable action) { running = true; }
        @Override public void stop() { running = false; }
    }
    private static final class FakeListener implements PostvisitCoordinator.Listener {
        PostvisitState last;
        @Override public void onState(PostvisitState state) { last = state; }
        @Override public void onQr(byte[] png) {}
        @Override public void onError(int code, String message) {}
    }
}
