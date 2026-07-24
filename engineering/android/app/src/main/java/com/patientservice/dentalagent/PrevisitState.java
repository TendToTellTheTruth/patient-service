package com.patientservice.dentalagent;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONException;
import org.json.JSONObject;

public final class PrevisitState {
    public enum Type {
        PENDING,
        SUBMITTED_READY,
        SUBMITTED_BLOCKED
    }

    public final Type type;
    public final String visitId;
    public final String patientDisplayName;
    public final String patientLanguage;
    public final boolean aiConsent;
    public final boolean audioConsent;
    public final String qrPngUrl;
    public final Map<String, String> summary;
    public final Map<String, String> intakeDetails;

    private PrevisitState(
            Type type,
            String visitId,
            String patientDisplayName,
            String patientLanguage,
            boolean aiConsent,
            boolean audioConsent,
            String qrPngUrl,
            Map<String, String> summary,
            Map<String, String> intakeDetails
    ) {
        this.type = type;
        this.visitId = visitId;
        this.patientDisplayName = patientDisplayName;
        this.patientLanguage = patientLanguage;
        this.aiConsent = aiConsent;
        this.audioConsent = audioConsent;
        this.qrPngUrl = qrPngUrl;
        this.summary = Collections.unmodifiableMap(new LinkedHashMap<>(summary));
        this.intakeDetails = Collections.unmodifiableMap(new LinkedHashMap<>(intakeDetails));
    }

    public static PrevisitState parse(String body) throws JSONException {
        JSONObject value = new JSONObject(body).getJSONObject("previsit");
        JSONObject consent = value.getJSONObject("consent");
        boolean ai = consent.optBoolean("ai", false);
        boolean audio = consent.optBoolean("audio", false);
        String status = value.getString("status");
        Type type;
        if ("pending".equals(status)) {
            type = Type.PENDING;
        } else if ("submitted".equals(status)) {
            type = ai && audio ? Type.SUBMITTED_READY : Type.SUBMITTED_BLOCKED;
        } else {
            throw new JSONException("unsupported previsit status: " + status);
        }

        Map<String, String> summary = new LinkedHashMap<>();
        JSONObject source = value.optJSONObject("summary");
        if (source != null) {
            for (String key : List.of(
                    "goal",
                    "concerns",
                    "allergies",
                    "medications",
                    "anesthesiaIssues",
                    "bleedingRisk"
            )) {
                summary.put(key, source.optString(key, ""));
            }
        }
        Map<String, String> details = new LinkedHashMap<>();
        JSONObject detailSource = value.optJSONObject("intakeDetails");
        if (detailSource != null) {
            for (String key : List.of(
                    "goal", "concerns", "previousDental", "medicalHistory",
                    "allergies", "medications", "pregnancy", "anesthesiaIssues",
                    "bleedingRisk"
            )) {
                details.put(key, detailSource.optString(key, ""));
            }
            for (String key : List.of(
                    "wantsCosts", "wantsRecovery", "wantsAlternatives",
                    "aiConsent", "audioConsent"
            )) {
                details.put(key, String.valueOf(detailSource.optBoolean(key, false)));
            }
        }
        return new PrevisitState(
                type,
                value.getString("visitId"),
                value.optString("patientDisplayName", ""),
                value.optString("patientLanguage", "zh"),
                ai,
                audio,
                value.optString("qrPngUrl", ""),
                summary,
                details
        );
    }

    public boolean allowsConsultation() {
        return type == Type.SUBMITTED_READY;
    }
}
