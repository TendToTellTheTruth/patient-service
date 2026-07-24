package com.patientservice.dentalagent;

public final class ConsultationStatus {
    private ConsultationStatus() {}

    public static String message(
            boolean sessionReady,
            boolean previsitSubmitted,
            boolean previsitReady,
            boolean consultationStarted
    ) {
        if (!sessionReady) {
            return previsitReady
                    ? "授权已确认，正在等待本地翻译服务"
                    : "正在连接本地电脑…";
        }
        if (consultationStarted) return "已就绪，请选择当前说话人";
        if (previsitReady) return "诊前信息已提交，请点击开始诊中翻译";
        if (previsitSubmitted) return "患者未授权，当前不能启动 Agent 采音";
        return "本地服务已就绪，请先完成诊前登记";
    }
}
