package com.patientservice.dentalagent;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.json.JSONException;
import org.junit.Test;

public class PrevisitStateTest {
    @Test
    public void pendingHasNoSummaryAndCannotStartConsultation() throws Exception {
        PrevisitState state = PrevisitState.parse("{\"previsit\":{"
                + "\"visitId\":\"RK-DEMO-001\","
                + "\"patientDisplayName\":\"演示患者\","
                + "\"patientLanguage\":\"zh\","
                + "\"status\":\"pending\","
                + "\"consent\":{\"ai\":false,\"audio\":false},"
                + "\"summary\":null,"
                + "\"qrPngUrl\":\"/api/device/visits/RK-DEMO-001/previsit-qr.png\"}}" );

        assertEquals(PrevisitState.Type.PENDING, state.type);
        assertFalse(state.allowsConsultation());
        assertTrue(state.summary.isEmpty());
    }

    @Test
    public void submittedRequiresBothConsents() throws Exception {
        PrevisitState ready = PrevisitState.parse(response(true, true));
        assertEquals(PrevisitState.Type.SUBMITTED_READY, ready.type);
        assertTrue(ready.allowsConsultation());
        assertEquals("青霉素过敏", ready.summary.get("allergies"));
        assertEquals("高血压", ready.intakeDetails.get("medicalHistory"));
        assertEquals("true", ready.intakeDetails.get("wantsCosts"));
        assertEquals("true", ready.intakeDetails.get("aiConsent"));

        PrevisitState blocked = PrevisitState.parse(response(true, false));
        assertEquals(PrevisitState.Type.SUBMITTED_BLOCKED, blocked.type);
        assertFalse(blocked.allowsConsultation());
    }

    @Test
    public void rejectsUnknownServerStatus() {
        String body = response(true, true).replace("submitted", "deleted");

        assertThrows(JSONException.class, () -> PrevisitState.parse(body));
    }

    @Test
    public void explicitConsentStillRequiresServerIdentityReadiness() throws Exception {
        String pending = "{\"previsit\":{"
                + "\"visitId\":\"VISIT-001\",\"patientDisplayName\":\"Patient\","
                + "\"patientLanguage\":\"en\",\"status\":\"submitted\","
                + "\"readiness\":\"pending_identity\","
                + "\"consent\":{\"ai\":\"accepted\",\"audio\":\"accepted\","
                + "\"summary\":\"accepted\",\"language\":\"en\","
                + "\"textVersion\":\"consent-v1\"},\"summary\":{}}}";
        PrevisitState pendingState = PrevisitState.parse(pending);
        assertEquals(PrevisitState.Type.SUBMITTED_IDENTITY_REQUIRED, pendingState.type);
        assertFalse(pendingState.allowsConsultation());

        PrevisitState readyState = PrevisitState.parse(pending.replace(
                "pending_identity", "ready"));
        assertEquals(PrevisitState.Type.SUBMITTED_READY, readyState.type);
        assertTrue(readyState.allowsConsultation());
    }

    private static String response(boolean ai, boolean audio) {
        return "{\"previsit\":{"
                + "\"visitId\":\"RK-DEMO-001\",\"patientDisplayName\":\"演示患者\","
                + "\"patientLanguage\":\"zh\",\"status\":\"submitted\","
                + "\"consent\":{\"ai\":" + ai + ",\"audio\":" + audio + "},"
                + "\"summary\":{\"goal\":\"检查牙痛\",\"concerns\":\"咬合痛\","
                + "\"allergies\":\"青霉素过敏\",\"medications\":\"无\","
                + "\"anesthesiaIssues\":\"否\",\"bleedingRisk\":\"否\"},"
                + "\"intakeDetails\":{\"goal\":\"检查牙痛\",\"concerns\":\"咬合痛\","
                + "\"previousDental\":\"补牙\",\"medicalHistory\":\"高血压\","
                + "\"allergies\":\"青霉素过敏\",\"medications\":\"无\","
                + "\"pregnancy\":\"不适用\",\"anesthesiaIssues\":\"否\","
                + "\"bleedingRisk\":\"否\",\"wantsCosts\":true,"
                + "\"wantsRecovery\":true,\"wantsAlternatives\":false,"
                + "\"aiConsent\":" + ai + ",\"audioConsent\":" + audio + "},"
                + "\"qrPngUrl\":\"/api/device/visits/RK-DEMO-001/previsit-qr.png\"}}";
    }
}
