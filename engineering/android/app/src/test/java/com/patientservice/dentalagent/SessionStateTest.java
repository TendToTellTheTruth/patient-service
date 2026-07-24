package com.patientservice.dentalagent;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

public class SessionStateTest {
    @Test
    public void followsReadyListeningTranslatingSpeakingReadySequence() {
        SessionState state = new SessionState();

        state.apply(SessionState.Event.CONNECT);
        state.apply(SessionState.Event.CONNECTED);
        assertEquals(SessionState.Value.READY, state.value());
        state.apply(SessionState.Event.SELECT_SPEAKER);
        assertEquals(SessionState.Value.LISTENING, state.value());
        state.apply(SessionState.Event.UTTERANCE_ENDED);
        assertEquals(SessionState.Value.TRANSLATING, state.value());
        state.apply(SessionState.Event.TTS_STARTED);
        assertEquals(SessionState.Value.SPEAKING, state.value());
        state.apply(SessionState.Event.TTS_FINISHED);
        assertEquals(SessionState.Value.READY, state.value());
    }

    @Test
    public void pauseAndResumeReturnToReady() {
        SessionState state = connected();
        state.apply(SessionState.Event.PAUSE);
        assertEquals(SessionState.Value.PAUSED, state.value());
        state.apply(SessionState.Event.RESUME);
        assertEquals(SessionState.Value.READY, state.value());
    }

    @Test
    public void failureCanOccurFromAnyActiveState() {
        SessionState state = connected();
        state.apply(SessionState.Event.SELECT_SPEAKER);
        state.apply(SessionState.Event.FAIL);
        assertEquals(SessionState.Value.ERROR, state.value());
    }

    @Test
    public void invalidTransitionIsRejected() {
        SessionState state = new SessionState();
        assertThrows(IllegalStateException.class,
                () -> state.apply(SessionState.Event.SELECT_SPEAKER));
    }

    private static SessionState connected() {
        SessionState state = new SessionState();
        state.apply(SessionState.Event.CONNECT);
        state.apply(SessionState.Event.CONNECTED);
        return state;
    }
}
