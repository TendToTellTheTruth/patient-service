package com.patientservice.dentalagent;

public final class SessionState {
    public enum Value {
        DISCONNECTED,
        CONNECTING,
        READY,
        LISTENING,
        TRANSLATING,
        SPEAKING,
        PAUSED,
        ENDED,
        ERROR
    }

    public enum Event {
        CONNECT,
        CONNECTED,
        SELECT_SPEAKER,
        UTTERANCE_ENDED,
        TTS_STARTED,
        TTS_FINISHED,
        PAUSE,
        RESUME,
        END,
        FAIL
    }

    private Value value = Value.DISCONNECTED;

    public Value value() {
        return value;
    }

    public void apply(Event event) {
        if (event == Event.FAIL && value != Value.ENDED) {
            value = Value.ERROR;
            return;
        }
        if (event == Event.END && value != Value.DISCONNECTED && value != Value.ENDED) {
            value = Value.ENDED;
            return;
        }
        value = switch (value) {
            case DISCONNECTED -> require(event, Event.CONNECT, Value.CONNECTING);
            case CONNECTING -> require(event, Event.CONNECTED, Value.READY);
            case READY -> switch (event) {
                case SELECT_SPEAKER -> Value.LISTENING;
                case PAUSE -> Value.PAUSED;
                default -> invalid(event);
            };
            case LISTENING -> switch (event) {
                case UTTERANCE_ENDED -> Value.TRANSLATING;
                case PAUSE -> Value.PAUSED;
                default -> invalid(event);
            };
            case TRANSLATING -> switch (event) {
                case TTS_STARTED -> Value.SPEAKING;
                case PAUSE -> Value.PAUSED;
                default -> invalid(event);
            };
            case SPEAKING -> switch (event) {
                case TTS_FINISHED -> Value.READY;
                case PAUSE -> Value.PAUSED;
                default -> invalid(event);
            };
            case PAUSED -> require(event, Event.RESUME, Value.READY);
            case ENDED, ERROR -> invalid(event);
        };
    }

    private static Value require(Event actual, Event expected, Value next) {
        if (actual != expected) return invalid(actual);
        return next;
    }

    private static Value invalid(Event event) {
        throw new IllegalStateException("invalid transition with event " + event);
    }
}
