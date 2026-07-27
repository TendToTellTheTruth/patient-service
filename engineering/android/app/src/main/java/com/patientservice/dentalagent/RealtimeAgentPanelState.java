package com.patientservice.dentalagent;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public final class RealtimeAgentPanelState {
    public enum Section {
        CHIEF_COMPLAINT,
        RELEVANT_HISTORY,
        EXAMINATION_OBSERVATION,
        DOCTOR_EXPLANATION,
        DISCUSSED_OPTIONS,
        EFFECT_RISK_FEE,
        PATIENT_QUESTIONS,
        PENDING_ENTITIES
    }

    public enum Source {
        PATIENT_PREVISIT("患者诊前填写", false),
        PATIENT_UTTERANCE("患者原话", true),
        DOCTOR_UTTERANCE("医生原话", true),
        DOCTOR_CONFIRMED("医生确认", false);

        final String label;
        final boolean pendingConfirmation;

        Source(String label, boolean pendingConfirmation) {
            this.label = label;
            this.pendingConfirmation = pendingConfirmation;
        }
    }

    private static final List<Section> DOCTOR_ONLY_SECTIONS = List.of(
            Section.EXAMINATION_OBSERVATION,
            Section.DISCUSSED_OPTIONS,
            Section.EFFECT_RISK_FEE
    );

    private final Map<Section, List<Entry>> entries = new EnumMap<>(Section.class);

    public RealtimeAgentPanelState() {
        for (Section section : Section.values()) entries.put(section, new ArrayList<>());
    }

    public void seedPrevisit(Map<String, String> intake) {
        entries.get(Section.CHIEF_COMPLAINT).clear();
        entries.get(Section.RELEVANT_HISTORY).clear();
        addIfPresent(Section.CHIEF_COMPLAINT, "目标", intake.get("goal"), Source.PATIENT_PREVISIT);
        addIfPresent(Section.CHIEF_COMPLAINT, "症状", intake.get("concerns"), Source.PATIENT_PREVISIT);
        addIfPresent(Section.RELEVANT_HISTORY, "既往牙科", intake.get("previousDental"), Source.PATIENT_PREVISIT);
        addIfPresent(Section.RELEVANT_HISTORY, "疾病史", intake.get("medicalHistory"), Source.PATIENT_PREVISIT);
        addIfPresent(Section.RELEVANT_HISTORY, "过敏", intake.get("allergies"), Source.PATIENT_PREVISIT);
        addIfPresent(Section.RELEVANT_HISTORY, "用药", intake.get("medications"), Source.PATIENT_PREVISIT);
    }

    public void applyFinalUtterance(String speaker, String text) {
        String value = clean(text);
        if (value.isEmpty()) return;
        if ("patient".equals(speaker)) {
            add(Section.CHIEF_COMPLAINT, value, Source.PATIENT_UTTERANCE);
            if (isQuestion(value)) add(Section.PATIENT_QUESTIONS, value, Source.PATIENT_UTTERANCE);
            return;
        }
        if ("doctor".equals(speaker)) {
            add(Section.DOCTOR_EXPLANATION, value, Source.DOCTOR_UTTERANCE);
            return;
        }
        throw new IllegalArgumentException("unsupported speaker: " + speaker);
    }

    public void applyEntities(String speaker, List<String> labels) {
        Source source = "doctor".equals(speaker)
                ? Source.DOCTOR_UTTERANCE
                : "patient".equals(speaker)
                    ? Source.PATIENT_UTTERANCE
                    : null;
        if (source == null) throw new IllegalArgumentException("unsupported speaker: " + speaker);
        for (String label : labels) addIfPresent(Section.PENDING_ENTITIES, "", label, source);
    }

    public void addClinicalConclusion(Section section, String text, Source source) {
        if (!DOCTOR_ONLY_SECTIONS.contains(section)) {
            throw new IllegalArgumentException("not a doctor-only clinical section: " + section);
        }
        if (source != Source.DOCTOR_UTTERANCE && source != Source.DOCTOR_CONFIRMED) {
            throw new IllegalArgumentException("clinical conclusions require doctor provenance");
        }
        addIfPresent(section, "", text, source);
    }

    public String render(Section section) {
        List<Entry> sectionEntries = entries.get(section);
        if (sectionEntries == null || sectionEntries.isEmpty()) {
            return DOCTOR_ONLY_SECTIONS.contains(section)
                    ? "—  仅由医生原话触发"
                    : "—";
        }
        List<String> lines = new ArrayList<>();
        for (Entry entry : sectionEntries) {
            String provenance = entry.source.label;
            if (entry.source.pendingConfirmation) provenance += " · 待医生确认";
            lines.add(entry.text + "\n[" + provenance + "]");
        }
        return String.join("\n", lines);
    }

    private void addIfPresent(Section section, String prefix, String text, Source source) {
        String value = clean(text);
        if (value.isEmpty()) return;
        add(section, prefix.isEmpty() ? value : prefix + "：" + value, source);
    }

    private void add(Section section, String text, Source source) {
        List<Entry> values = entries.get(section);
        for (Entry entry : values) {
            if (entry.text.equals(text) && entry.source == source) return;
        }
        values.add(new Entry(text, source));
    }

    private static boolean isQuestion(String text) {
        return text.contains("？") || text.contains("?");
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private static final class Entry {
        final String text;
        final Source source;

        Entry(String text, Source source) {
            this.text = text;
            this.source = source;
        }
    }
}
