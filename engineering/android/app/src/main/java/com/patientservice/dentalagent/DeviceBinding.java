package com.patientservice.dentalagent;

import org.json.JSONException;
import org.json.JSONObject;

public final class DeviceBinding {
    public final String visitId;
    public final String deviceToken;
    public final String patientDisplayName;
    public final String dentistName;
    public final String patientLanguage;
    public final String doctorLanguage;

    private DeviceBinding(JSONObject value) throws JSONException {
        visitId = value.getString("visitId");
        deviceToken = value.getString("deviceToken");
        patientDisplayName = value.getString("patientDisplayName");
        dentistName = value.getString("dentistName");
        patientLanguage = value.getString("patientLanguage");
        doctorLanguage = value.getString("doctorLanguage");
    }

    public static DeviceBinding parse(String body) throws JSONException {
        return new DeviceBinding(new JSONObject(body).getJSONObject("binding"));
    }
}
