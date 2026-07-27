package com.patientservice.dentalagent;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.json.JSONException;
import org.junit.Test;

public class DeviceBindingTest {
    @Test
    public void parsesBoundVisitWithoutPatientAccessSecrets() throws Exception {
        DeviceBinding binding = DeviceBinding.parse("{\"binding\":{"
                + "\"visitId\":\"VISIT-001\",\"deviceToken\":\"device-secret\","
                + "\"patientDisplayName\":\"Patient\",\"dentistName\":\"Dr. Anan\","
                + "\"patientLanguage\":\"en\",\"doctorLanguage\":\"th\"}}");

        assertEquals("VISIT-001", binding.visitId);
        assertEquals("device-secret", binding.deviceToken);
        assertEquals("Patient", binding.patientDisplayName);
        assertEquals("Dr. Anan", binding.dentistName);
        assertEquals("en", binding.patientLanguage);
        assertEquals("th", binding.doctorLanguage);
    }

    @Test
    public void rejectsBindingWithoutDeviceToken() {
        assertThrows(JSONException.class, () -> DeviceBinding.parse(
                "{\"binding\":{\"visitId\":\"VISIT-001\"}}"));
    }
}
