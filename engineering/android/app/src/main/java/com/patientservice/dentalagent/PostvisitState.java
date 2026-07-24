package com.patientservice.dentalagent;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class PostvisitState {
    public enum Type { NOT_READY, PENDING_APPROVAL, PUBLISHED, REVOKED }

    public final Type type;
    public final String visitId;
    public final int summaryVersion;
    public final String approvedAt;
    public final String qrPngUrl;
    public final Map<String, String> summary;

    private PostvisitState(
            Type type,
            String visitId,
            int summaryVersion,
            String approvedAt,
            String qrPngUrl,
            Map<String, String> summary
    ) {
        this.type = type;
        this.visitId = visitId;
        this.summaryVersion = summaryVersion;
        this.approvedAt = approvedAt;
        this.qrPngUrl = qrPngUrl;
        this.summary = Collections.unmodifiableMap(new LinkedHashMap<>(summary));
    }

    public static PostvisitState parse(String body) throws JSONException {
        JSONObject value = new JSONObject(body).getJSONObject("postvisit");
        Type type = switch (value.getString("status")) {
            case "not_ready" -> Type.NOT_READY;
            case "pending_approval" -> Type.PENDING_APPROVAL;
            case "published" -> Type.PUBLISHED;
            case "revoked" -> Type.REVOKED;
            default -> throw new JSONException("unsupported postvisit status");
        };
        Map<String, String> summary = new LinkedHashMap<>();
        JSONObject source = value.optJSONObject("summary");
        if (type == Type.PUBLISHED && source != null) {
            for (String key : List.of(
                    "discussion", "plan", "fees", "instructions",
                    "warningSigns", "followUp"
            )) {
                summary.put(key, source.optString(key, ""));
            }
            JSONArray questions = source.optJSONArray("teachBackQuestions");
            if (questions != null) {
                StringBuilder text = new StringBuilder();
                for (int i = 0; i < questions.length(); i++) {
                    if (i > 0) text.append('\n');
                    text.append(questions.optString(i, ""));
                }
                summary.put("teachBackQuestions", text.toString());
            }
        }
        return new PostvisitState(
                type,
                value.getString("visitId"),
                value.optInt("summaryVersion", 0),
                value.optString("approvedAt", ""),
                value.optString("qrPngUrl", ""),
                summary
        );
    }
}
