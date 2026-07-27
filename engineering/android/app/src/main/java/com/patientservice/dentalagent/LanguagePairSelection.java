package com.patientservice.dentalagent;

import java.util.List;

public final class LanguagePairSelection {
    private static final List<LanguagePairSelection> VALUES = List.of(
            new LanguagePairSelection("中文 ↔ ไทย", "zh", "th"),
            new LanguagePairSelection("English ↔ ไทย", "en", "th"),
            new LanguagePairSelection("中文 ↔ English", "zh", "en")
    );

    public final String label;
    public final String patientLanguage;
    public final String doctorLanguage;

    private LanguagePairSelection(String label, String patientLanguage, String doctorLanguage) {
        this.label = label;
        this.patientLanguage = patientLanguage;
        this.doctorLanguage = doctorLanguage;
    }

    public static LanguagePairSelection at(int index) {
        if (index < 0 || index >= VALUES.size()) {
            throw new IllegalArgumentException("unsupported language pair index: " + index);
        }
        return VALUES.get(index);
    }

    public static String[] labels() {
        String[] labels = new String[VALUES.size()];
        for (int i = 0; i < VALUES.size(); i++) labels[i] = VALUES.get(i).label;
        return labels;
    }

    public static int indexOf(String patientLanguage, String doctorLanguage) {
        for (int i = 0; i < VALUES.size(); i++) {
            LanguagePairSelection value = VALUES.get(i);
            if (value.patientLanguage.equals(patientLanguage)
                    && value.doctorLanguage.equals(doctorLanguage)) return i;
        }
        throw new IllegalArgumentException("unsupported language pair");
    }
}
