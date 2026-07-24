package com.patientservice.dentalagent;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.json.JSONException;
import org.junit.Test;

public class PostvisitStateTest {
    @Test
    public void unpublishedStatesNeverExposeSummary() throws Exception {
        PostvisitState pending = PostvisitState.parse(response("pending_approval", "null", 0));
        assertEquals(PostvisitState.Type.PENDING_APPROVAL, pending.type);
        assertTrue(pending.summary.isEmpty());

        PostvisitState notReady = PostvisitState.parse(response("not_ready", "null", 0));
        assertEquals(PostvisitState.Type.NOT_READY, notReady.type);
        assertTrue(notReady.summary.isEmpty());
    }

    @Test
    public void publishedParsesOnlyApprovedPatientFields() throws Exception {
        String summary = "{\"discussion\":\"讨论牙痛\",\"plan\":\"先检查\","
                + "\"fees\":\"待确认\",\"instructions\":\"注意清洁\","
                + "\"warningSigns\":\"肿胀请联系门诊\",\"followUp\":\"一周复诊\","
                + "\"teachBackQuestions\":[\"何时联系门诊？\",\"下一步是什么？\"],"
                + "\"doctorInternal\":\"不得显示\"}";

        PostvisitState state = PostvisitState.parse(response("published", summary, 2));

        assertEquals(PostvisitState.Type.PUBLISHED, state.type);
        assertEquals(2, state.summaryVersion);
        assertEquals("先检查", state.summary.get("plan"));
        assertEquals("何时联系门诊？\n下一步是什么？", state.summary.get("teachBackQuestions"));
        assertEquals(false, state.summary.containsKey("doctorInternal"));
    }

    @Test
    public void revokedClearsPreviouslyVisibleContentContract() throws Exception {
        PostvisitState state = PostvisitState.parse(response("revoked", "null", 0));
        assertEquals(PostvisitState.Type.REVOKED, state.type);
        assertTrue(state.summary.isEmpty());
    }

    @Test
    public void rejectsUnknownStatus() {
        assertThrows(JSONException.class, () -> PostvisitState.parse(response("deleted", "null", 0)));
    }

    private static String response(String status, String summary, int version) {
        return "{\"postvisit\":{\"visitId\":\"RK-DEMO-001\",\"status\":\"" + status
                + "\",\"summaryVersion\":" + version
                + ",\"approvedAt\":\"2026-07-23T06:00:00.000Z\","
                + "\"summary\":" + summary + ",\"qrPngUrl\":"
                + "\"/api/device/visits/RK-DEMO-001/postvisit-qr.png\"}}";
    }
}
