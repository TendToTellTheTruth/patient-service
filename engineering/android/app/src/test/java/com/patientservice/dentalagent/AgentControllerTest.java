package com.patientservice.dentalagent;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class AgentControllerTest {
    @Test
    public void secureSessionHandshakeIncludesDeviceToken() {
        FakeTransport transport = new FakeTransport();
        AgentController controller = new AgentController(
                "demo-001", "device-secret", transport, new FakeMic());
        controller.connect();
        assertTrue(transport.messages.get(0).contains("\"deviceToken\":\"device-secret\""));
    }

    @Test
    public void selectingPatientSetsChineseToThaiAndStartsMic() {
        Fixture fixture = connected();

        fixture.controller.selectSpeaker(AgentController.Speaker.PATIENT);

        assertEquals(SessionState.Value.LISTENING, fixture.controller.state());
        assertTrue(fixture.mic.running);
        assertEquals(
                "{\"event\":\"speaker.select\",\"speaker\":\"patient\","
                        + "\"sourceLanguage\":\"zh\",\"targetLanguage\":\"th\"}",
                fixture.transport.messages.get(1)
        );
    }

    @Test
    public void selectingDoctorUsesThaiToPatientLanguage() {
        Fixture fixture = connected();
        fixture.controller.setPatientLanguage("en");

        fixture.controller.selectSpeaker(AgentController.Speaker.DOCTOR);

        assertEquals(
                "{\"event\":\"speaker.select\",\"speaker\":\"doctor\","
                        + "\"sourceLanguage\":\"th\",\"targetLanguage\":\"en\"}",
                fixture.transport.messages.get(1)
        );
    }

    @Test
    public void ttsPlaybackPausesMicThenResumesSelectedSpeaker() {
        Fixture fixture = connected();
        fixture.controller.selectSpeaker(AgentController.Speaker.PATIENT);

        fixture.controller.onUtteranceEnded();
        fixture.controller.onTtsStarted();

        assertEquals(SessionState.Value.SPEAKING, fixture.controller.state());
        assertFalse(fixture.mic.running);
        int startsBefore = fixture.mic.startCount;
        fixture.controller.onTtsPlaybackFinished();
        assertEquals(SessionState.Value.LISTENING, fixture.controller.state());
        assertTrue(fixture.mic.running);
        assertEquals(startsBefore + 1, fixture.mic.startCount);
        assertTrue(fixture.transport.messages.get(fixture.transport.messages.size() - 1)
                .contains("\"speaker\":\"patient\""));
    }

    @Test
    public void repeatCancelsCurrentUtteranceWithoutEndingSession() {
        Fixture fixture = connected();
        fixture.controller.selectSpeaker(AgentController.Speaker.PATIENT);

        fixture.controller.repeatUtterance();

        assertEquals("{\"event\":\"utterance.cancel\"}", fixture.transport.messages.get(2));
        assertEquals(SessionState.Value.LISTENING, fixture.controller.state());
    }

    @Test
    public void endStopsMicAndSendsSessionEnd() {
        Fixture fixture = connected();
        fixture.controller.selectSpeaker(AgentController.Speaker.DOCTOR);

        fixture.controller.end();

        assertFalse(fixture.mic.running);
        assertEquals(SessionState.Value.ENDED, fixture.controller.state());
        assertEquals("{\"event\":\"session.end\"}", fixture.transport.messages.get(2));
    }

    @Test
    public void disconnectResetsStateAndAllowsFreshSessionHandshake() {
        Fixture fixture = connected();
        fixture.controller.selectSpeaker(AgentController.Speaker.PATIENT);

        fixture.controller.onDisconnected();
        fixture.controller.connect();

        assertEquals(SessionState.Value.CONNECTING, fixture.controller.state());
        assertFalse(fixture.mic.running);
        assertEquals(2, fixture.transport.messages.stream()
                .filter(message -> message.contains("\"event\":\"session.start\""))
                .count());
    }

    @Test
    public void speakerCannotStartBeforeAuthorizedConsultation() {
        Fixture fixture = connectedWithoutPrevisit();

        assertThrows(
                IllegalStateException.class,
                () -> fixture.controller.selectSpeaker(AgentController.Speaker.PATIENT)
        );
        assertFalse(fixture.mic.running);
    }

    @Test
    public void authorizedPrevisitAndExplicitStartUnlockSpeaker() {
        Fixture fixture = connectedWithoutPrevisit();
        fixture.controller.setPrevisitAuthorized(true);
        fixture.controller.beginConsultation();

        fixture.controller.selectSpeaker(AgentController.Speaker.PATIENT);

        assertTrue(fixture.mic.running);
    }

    private static Fixture connected() {
        Fixture fixture = connectedWithoutPrevisit();
        fixture.controller.setPrevisitAuthorized(true);
        fixture.controller.beginConsultation();
        return fixture;
    }

    private static Fixture connectedWithoutPrevisit() {
        FakeTransport transport = new FakeTransport();
        FakeMic mic = new FakeMic();
        AgentController controller = new AgentController("demo-001", transport, mic);
        controller.connect();
        controller.onSessionReady();
        return new Fixture(controller, transport, mic);
    }

    private record Fixture(AgentController controller, FakeTransport transport, FakeMic mic) {}

    private static final class FakeTransport implements AgentController.Transport {
        final List<String> messages = new ArrayList<>();

        @Override public void sendJson(String json) {
            messages.add(json);
        }
    }

    private static final class FakeMic implements AgentController.MicControl {
        boolean running;
        int startCount;

        @Override public void start() {
            running = true;
            startCount += 1;
        }

        @Override public void stop() {
            running = false;
        }
    }
}
