package com.patientservice.dentalagent;

import java.util.Set;

public final class AgentController {
    public enum Speaker {
        DOCTOR("doctor"),
        PATIENT("patient");

        final String wireName;

        Speaker(String wireName) {
            this.wireName = wireName;
        }
    }

    public interface Transport {
        void sendJson(String json);
    }

    public interface MicControl {
        void start();
        void stop();
    }

    private static final Set<String> LANGUAGES = Set.of("zh", "en", "th");
    private final String visitId;
    private final String deviceToken;
    private final Transport transport;
    private final MicControl mic;
    private SessionState sessionState = new SessionState();
    private String patientLanguage = "zh";
    private String doctorLanguage = "th";
    private Speaker selectedSpeaker;
    private boolean previsitAuthorized;
    private boolean consultationStarted;

    public AgentController(String visitId, Transport transport, MicControl mic) {
        this(visitId, "", transport, mic);
    }

    public AgentController(
            String visitId,
            String deviceToken,
            Transport transport,
            MicControl mic
    ) {
        this.visitId = visitId;
        this.deviceToken = deviceToken;
        this.transport = transport;
        this.mic = mic;
    }

    public void setPatientLanguage(String language) {
        requireLanguage(language);
        if (language.equals(doctorLanguage)) throw new IllegalArgumentException("languages must differ");
        patientLanguage = language;
    }

    public void setDoctorLanguage(String language) {
        requireLanguage(language);
        if (language.equals(patientLanguage)) throw new IllegalArgumentException("languages must differ");
        doctorLanguage = language;
    }

    public void connect() {
        sessionState.apply(SessionState.Event.CONNECT);
        transport.sendJson("{\"event\":\"session.start\",\"visitId\":" + quote(visitId)
                + (deviceToken.isEmpty() ? "" : ",\"deviceToken\":" + quote(deviceToken))
                + ",\"patientLanguage\":" + quote(patientLanguage)
                + ",\"doctorLanguage\":" + quote(doctorLanguage) + "}");
    }

    public void onSessionReady() {
        sessionState.apply(SessionState.Event.CONNECTED);
    }

    public void onDisconnected() {
        mic.stop();
        sessionState = new SessionState();
        selectedSpeaker = null;
        previsitAuthorized = false;
        consultationStarted = false;
    }

    public void setPrevisitAuthorized(boolean authorized) {
        previsitAuthorized = authorized;
        if (!authorized) {
            consultationStarted = false;
            mic.stop();
        }
    }

    public void beginConsultation() {
        if (!previsitAuthorized) {
            throw new IllegalStateException("previsit consent is required");
        }
        consultationStarted = true;
    }

    public void selectSpeaker(Speaker speaker) {
        if (!consultationStarted) {
            throw new IllegalStateException("consultation has not started");
        }
        if (state() == SessionState.Value.LISTENING) {
            mic.stop();
            if (selectedSpeaker != speaker) {
                transport.sendJson("{\"event\":\"utterance.cancel\"}");
            }
        } else {
            sessionState.apply(SessionState.Event.SELECT_SPEAKER);
        }
        selectedSpeaker = speaker;
        transport.sendJson(speakerMessage(speaker));
        mic.start();
    }

    public void onUtteranceEnded() {
        mic.stop();
        sessionState.apply(SessionState.Event.UTTERANCE_ENDED);
    }

    public void onTtsStarted() {
        mic.stop();
        sessionState.apply(SessionState.Event.TTS_STARTED);
    }

    public void onTtsPlaybackFinished() {
        sessionState.apply(SessionState.Event.TTS_FINISHED);
        if (selectedSpeaker != null) selectSpeaker(selectedSpeaker);
    }

    public void repeatUtterance() {
        if (state() != SessionState.Value.LISTENING) {
            throw new IllegalStateException("repeat is only available while listening");
        }
        transport.sendJson("{\"event\":\"utterance.cancel\"}");
    }

    public void pause() {
        mic.stop();
        sessionState.apply(SessionState.Event.PAUSE);
        transport.sendJson("{\"event\":\"session.pause\"}");
    }

    public void resume() {
        sessionState.apply(SessionState.Event.RESUME);
        if (selectedSpeaker != null) selectSpeaker(selectedSpeaker);
    }

    public void end() {
        mic.stop();
        transport.sendJson("{\"event\":\"session.end\"}");
        sessionState.apply(SessionState.Event.END);
    }

    public void fail() {
        mic.stop();
        sessionState.apply(SessionState.Event.FAIL);
    }

    public SessionState.Value state() {
        return sessionState.value();
    }

    public Speaker selectedSpeaker() {
        return selectedSpeaker;
    }

    public String patientLanguage() {
        return patientLanguage;
    }

    public String doctorLanguage() {
        return doctorLanguage;
    }

    private String speakerMessage(Speaker speaker) {
        String source = speaker == Speaker.PATIENT ? patientLanguage : doctorLanguage;
        String target = speaker == Speaker.PATIENT ? doctorLanguage : patientLanguage;
        return "{\"event\":\"speaker.select\",\"speaker\":" + quote(speaker.wireName)
                + ",\"sourceLanguage\":" + quote(source)
                + ",\"targetLanguage\":" + quote(target) + "}";
    }

    private static void requireLanguage(String language) {
        if (!LANGUAGES.contains(language)) throw new IllegalArgumentException("unsupported language");
    }

    private static String quote(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
