package com.patientservice.dentalagent;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

public class LanguagePairSelectionTest {
    @Test
    public void mapsEachCompactPairToPatientAndDoctorLanguages() {
        assertPair(0, "中文 ↔ ไทย", "zh", "th");
        assertPair(1, "English ↔ ไทย", "en", "th");
        assertPair(2, "中文 ↔ English", "zh", "en");
    }

    @Test
    public void rejectsUnknownPairIndex() {
        assertThrows(IllegalArgumentException.class, () -> LanguagePairSelection.at(-1));
        assertThrows(IllegalArgumentException.class, () -> LanguagePairSelection.at(3));
    }

    @Test
    public void findsThePairProvidedByTheBoundVisit() {
        assertEquals(1, LanguagePairSelection.indexOf("en", "th"));
        assertThrows(IllegalArgumentException.class,
                () -> LanguagePairSelection.indexOf("th", "en"));
    }

    private static void assertPair(
            int index,
            String label,
            String patientLanguage,
            String doctorLanguage
    ) {
        LanguagePairSelection value = LanguagePairSelection.at(index);
        assertEquals(label, value.label);
        assertEquals(patientLanguage, value.patientLanguage);
        assertEquals(doctorLanguage, value.doctorLanguage);
    }
}
