package com.patientservice.dentalagent;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class VisitStagePolicyTest {
    @Test public void manualNavigationDisplaysRequestedStage() {
        VisitStagePolicy.Decision decision = VisitStagePolicy.manual(
                VisitStagePolicy.Stage.PREVISIT,
                VisitStagePolicy.Stage.POSTVISIT,
                false,
                true
        );
        assertEquals(VisitStagePolicy.Stage.PREVISIT, decision.stage());
        assertFalse(decision.pauseMic());
        assertNull(decision.restrictionMessage());
    }

    @Test public void leavingListeningConsultationRequestsPause() {
        VisitStagePolicy.Decision decision = VisitStagePolicy.manual(
                VisitStagePolicy.Stage.PREVISIT,
                VisitStagePolicy.Stage.CONSULTATION,
                true,
                false
        );
        assertTrue(decision.pauseMic());
    }

    @Test public void postvisitBeforeEndCarriesRestrictionMessage() {
        VisitStagePolicy.Decision decision = VisitStagePolicy.manual(
                VisitStagePolicy.Stage.POSTVISIT,
                VisitStagePolicy.Stage.PREVISIT,
                false,
                false
        );
        assertEquals("沟通尚未结束，暂无诊后小结", decision.restrictionMessage());
        assertTrue(decision.refreshPostvisit());
    }

    @Test public void businessEventsChooseAutomaticStages() {
        assertEquals(VisitStagePolicy.Stage.CONSULTATION,
                VisitStagePolicy.afterConsultationBegin().stage());
        assertEquals(VisitStagePolicy.Stage.POSTVISIT,
                VisitStagePolicy.afterConsultationEnd().stage());
    }
}
