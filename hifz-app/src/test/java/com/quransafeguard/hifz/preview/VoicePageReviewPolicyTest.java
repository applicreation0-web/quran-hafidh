package com.quransafeguard.hifz.preview;

import org.junit.Test;
import static org.junit.Assert.*;

public final class VoicePageReviewPolicyTest {
    @Test public void activePageManualAcknowledgementRequiresAttemptAndFinalization(){
        assertFalse(VoicePageReviewPolicy.canAcknowledge(true,false,false,true,false));
        assertTrue(VoicePageReviewPolicy.canAcknowledge(true,false,false,true,true));
        assertFalse(VoicePageReviewPolicy.canAcknowledge(false,false,false,true,true));
        assertFalse(VoicePageReviewPolicy.canAcknowledge(true,true,false,true,true));
        assertFalse(VoicePageReviewPolicy.canAcknowledge(true,false,true,true,true));
        assertTrue(VoicePageReviewPolicy.canAcknowledge(true,false,false,false,false));
    }
    @Test public void bothReadersRequireNativeEvaluationAndDistinguishPartialStop(){
        for(boolean matched:new boolean[]{false,true})
            for(boolean requested:new boolean[]{false,true})
                for(boolean complete:new boolean[]{false,true})
                    assertEquals(!matched||!requested&&!complete,
                        VoicePageReviewPolicy.pageUnassessed(matched,requested,complete));
    }
    @Test public void partialStopDoesNotTurnUnreadTailIntoVerification(){
        assertTrue(VoicePageReviewPolicy.eligibleVerification(1,2,false));
        assertFalse(VoicePageReviewPolicy.eligibleVerification(3,2,false));
        assertTrue(VoicePageReviewPolicy.eligibleVerification(3,2,true));
        assertFalse(VoicePageReviewPolicy.eligibleVerification(-1,2,true));
    }
}
