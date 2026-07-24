package com.patientservice.dentalagent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class ServerEvent {
    public final String name;
    public final int sequence;
    public final String speaker;
    public final String language;
    public final String text;
    public final String message;
    public final boolean simulated;
    public final int sampleRate;
    public final int channels;
    public final int byteLength;
    public final int rms;
    public final List<String> entityLabels;

    private ServerEvent(JSONObject json) throws JSONException {
        name = json.getString("event");
        sequence = json.optInt("sequence", -1);
        speaker = json.optString("speaker", "");
        language = json.optString("language", "");
        text = json.optString("text", "");
        message = json.optString("message", "");
        simulated = json.optBoolean("simulated", false);
        sampleRate = json.optInt("sampleRate", 0);
        channels = json.optInt("channels", 0);
        byteLength = json.optInt("byteLength", 0);
        rms = json.optInt("rms", 0);
        JSONArray entities = json.optJSONArray("entities");
        List<String> labels = new ArrayList<>();
        if (entities != null) {
            for (int i = 0; i < entities.length(); i++) {
                JSONObject entity = entities.getJSONObject(i);
                String label = entity.optString("label", "");
                if (!label.isEmpty()) labels.add(label);
            }
        }
        entityLabels = Collections.unmodifiableList(labels);
    }

    public static ServerEvent parse(String json) throws JSONException {
        return new ServerEvent(new JSONObject(json));
    }
}
