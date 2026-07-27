package com.patientservice.dentalagent;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class RealtimeAgentPanelStateTest {
    @Test
    public void seedsComplaintAndHistoryFromPatientPrevisitAnswers() {
        RealtimeAgentPanelState state = new RealtimeAgentPanelState();
        Map<String, String> intake = new LinkedHashMap<>();
        intake.put("goal", "咨询右下后牙疼痛");
        intake.put("concerns", "遇冷疼痛三天");
        intake.put("medicalHistory", "无高血压史");
        intake.put("allergies", "青霉素过敏");

        state.seedPrevisit(intake);

        assertTrue(state.render(RealtimeAgentPanelState.Section.CHIEF_COMPLAINT)
                .contains("咨询右下后牙疼痛"));
        assertTrue(state.render(RealtimeAgentPanelState.Section.CHIEF_COMPLAINT)
                .contains("患者诊前填写"));
        assertTrue(state.render(RealtimeAgentPanelState.Section.RELEVANT_HISTORY)
                .contains("青霉素过敏"));
    }

    @Test
    public void routesOnlyFinalExactUtterancesWithoutInventingClinicalConclusions() {
        RealtimeAgentPanelState state = new RealtimeAgentPanelState();

        state.applyFinalUtterance("patient", "这颗牙平时不疼。");
        state.applyFinalUtterance("doctor", "症状大约从两周前开始，对吗？");

        assertTrue(state.render(RealtimeAgentPanelState.Section.CHIEF_COMPLAINT)
                .contains("患者原话"));
        assertTrue(state.render(RealtimeAgentPanelState.Section.DOCTOR_EXPLANATION)
                .contains("医生原话"));
        assertFalse(state.render(RealtimeAgentPanelState.Section.EXAMINATION_OBSERVATION)
                .contains("两周"));
        assertFalse(state.render(RealtimeAgentPanelState.Section.DISCUSSED_OPTIONS)
                .contains("两周"));
    }

    @Test
    public void marksPatientQuestionsAndEntitiesAsPendingDoctorConfirmation() {
        RealtimeAgentPanelState state = new RealtimeAgentPanelState();

        state.applyFinalUtterance("patient", "还有其他治疗方案吗？");
        state.applyEntities("patient", List.of("部位：右下", "否定：平时不疼"));

        assertTrue(state.render(RealtimeAgentPanelState.Section.PATIENT_QUESTIONS)
                .contains("还有其他治疗方案吗？"));
        assertTrue(state.render(RealtimeAgentPanelState.Section.PENDING_ENTITIES)
                .contains("待医生确认"));
    }

    @Test
    public void rejectsSensitiveConclusionsUnlessTheyComeFromDoctor() {
        RealtimeAgentPanelState state = new RealtimeAgentPanelState();

        assertThrows(IllegalArgumentException.class, () -> state.addClinicalConclusion(
                RealtimeAgentPanelState.Section.DISCUSSED_OPTIONS,
                "建议立即做根管治疗",
                RealtimeAgentPanelState.Source.PATIENT_UTTERANCE
        ));

        state.addClinicalConclusion(
                RealtimeAgentPanelState.Section.DISCUSSED_OPTIONS,
                "医生已解释先完成影像检查",
                RealtimeAgentPanelState.Source.DOCTOR_UTTERANCE
        );
        assertTrue(state.render(RealtimeAgentPanelState.Section.DISCUSSED_OPTIONS)
                .contains("医生原话 · 待医生确认"));
    }
}
