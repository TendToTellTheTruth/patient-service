package com.patientservice.dentalagent;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ConsultationStatusTest {
    @Test
    public void submittedPrevisitTakesPriorityWhenTcpBecomesReadyLater() {
        assertEquals(
                "诊前信息已提交，请点击开始诊中翻译",
                ConsultationStatus.message(true, true, true, false)
        );
    }

    @Test
    public void pendingPrevisitStillPromptsForRegistration() {
        assertEquals(
                "本地服务已就绪，请先完成诊前登记",
                ConsultationStatus.message(true, false, false, false)
        );
    }

    @Test
    public void startedConsultationPromptsForSpeaker() {
        assertEquals(
                "已就绪，请选择当前说话人",
                ConsultationStatus.message(true, true, true, true)
        );
    }

    @Test
    public void submittedWithoutConsentKeepsBlockedMessageAfterTcpReady() {
        assertEquals(
                "患者未授权，当前不能启动 Agent 采音",
                ConsultationStatus.message(true, true, false, false)
        );
    }
}
