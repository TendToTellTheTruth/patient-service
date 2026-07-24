package com.patientservice.dentalagent;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PrevisitCoordinatorTest {
    @Test
    public void startRequestsCurrentVisitState() {
        Fixture fixture = fixture();

        fixture.coordinator.start();

        assertEquals(1, fixture.gateway.stateRequests);
        assertEquals("RK-DEMO-001", fixture.gateway.lastVisitId);
    }

    @Test
    public void openingQrLoadsImageAndPollsOnlyWhilePending() throws Exception {
        Fixture fixture = fixture();

        fixture.coordinator.openQr();

        assertEquals(1, fixture.gateway.qrRequests);
        assertTrue(fixture.poller.running);
        fixture.gateway.completeState(submittedReady());
        assertFalse(fixture.poller.running);
        assertEquals(PrevisitState.Type.SUBMITTED_READY, fixture.listener.last.type);
    }

    @Test
    public void closingQrStopsPolling() {
        Fixture fixture = fixture();
        fixture.coordinator.openQr();

        fixture.coordinator.closeQr();

        assertFalse(fixture.poller.running);
    }

    @Test
    public void closeIgnoresLateNetworkCallbacks() throws Exception {
        Fixture fixture = fixture();
        fixture.coordinator.start();
        fixture.coordinator.close();

        fixture.gateway.completeState(submittedReady());

        assertNull(fixture.listener.last);
        assertFalse(fixture.poller.running);
    }

    private static Fixture fixture() {
        FakeGateway gateway = new FakeGateway();
        FakePoller poller = new FakePoller();
        FakeListener listener = new FakeListener();
        PrevisitCoordinator coordinator = new PrevisitCoordinator(
                "RK-DEMO-001",
                gateway,
                poller,
                listener
        );
        return new Fixture(coordinator, gateway, poller, listener);
    }

    private static PrevisitState submittedReady() throws Exception {
        return PrevisitState.parse("{\"previsit\":{"
                + "\"visitId\":\"RK-DEMO-001\",\"patientDisplayName\":\"演示患者\","
                + "\"patientLanguage\":\"zh\",\"status\":\"submitted\","
                + "\"consent\":{\"ai\":true,\"audio\":true},"
                + "\"summary\":{\"goal\":\"检查牙痛\"},"
                + "\"qrPngUrl\":\"/api/device/visits/RK-DEMO-001/previsit-qr.png\"}}" );
    }

    private record Fixture(
            PrevisitCoordinator coordinator,
            FakeGateway gateway,
            FakePoller poller,
            FakeListener listener
    ) {}

    private static final class FakeGateway implements PrevisitCoordinator.Gateway {
        int stateRequests;
        int qrRequests;
        String lastVisitId;
        PrevisitClient.Callback<PrevisitState> stateCallback;

        @Override
        public void fetchState(
                String visitId,
                PrevisitClient.Callback<PrevisitState> callback
        ) {
            stateRequests += 1;
            lastVisitId = visitId;
            stateCallback = callback;
        }

        @Override
        public void fetchQr(String visitId, PrevisitClient.Callback<byte[]> callback) {
            qrRequests += 1;
        }

        void completeState(PrevisitState state) {
            stateCallback.onSuccess(state);
        }
    }

    private static final class FakePoller implements PrevisitCoordinator.Poller {
        boolean running;
        Runnable action;

        @Override public void start(Runnable value) {
            running = true;
            action = value;
        }

        @Override public void stop() {
            running = false;
            action = null;
        }
    }

    private static final class FakeListener implements PrevisitCoordinator.Listener {
        PrevisitState last;

        @Override public void onState(PrevisitState state) {
            last = state;
        }

        @Override public void onQr(byte[] png) {}

        @Override public void onError(int statusCode, String message) {}
    }
}
