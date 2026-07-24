package com.patientservice.dentalagent;

public final class VisitStagePolicy {
    public enum Stage { PREVISIT, CONSULTATION, POSTVISIT }
    public record Decision(
            Stage stage,
            boolean pauseMic,
            String restrictionMessage,
            boolean refreshPostvisit
    ) {}

    private VisitStagePolicy() {}

    public static Decision manual(
            Stage target,
            Stage current,
            boolean micListening,
            boolean consultationEnded
    ) {
        boolean pause = current == Stage.CONSULTATION
                && target != Stage.CONSULTATION
                && micListening;
        String restriction = target == Stage.POSTVISIT && !consultationEnded
                ? "沟通尚未结束，暂无诊后小结" : null;
        return new Decision(target, pause, restriction, target == Stage.POSTVISIT);
    }

    public static Decision afterConsultationBegin() {
        return new Decision(Stage.CONSULTATION, false, null, false);
    }

    public static Decision afterConsultationEnd() {
        return new Decision(Stage.POSTVISIT, false, null, true);
    }
}
