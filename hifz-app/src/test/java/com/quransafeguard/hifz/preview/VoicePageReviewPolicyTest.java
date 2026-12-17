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
    @Test public void bothReadersUseTheSameOrderForPageTurnDecisions(){
        assertEquals(VoicePageReviewPolicy.Turn.WAIT,VoicePageReviewPolicy.pageTurn(true,true,()->true,true));
        assertEquals(VoicePageReviewPolicy.Turn.FINISH_CAPTURE,VoicePageReviewPolicy.pageTurn(false,true,()->true,true));
        assertEquals(VoicePageReviewPolicy.Turn.TREAT_WORDS,VoicePageReviewPolicy.pageTurn(false,false,()->true,true));
        assertEquals(VoicePageReviewPolicy.Turn.REPEAT_PASSAGE,VoicePageReviewPolicy.pageTurn(false,false,()->false,true));
        assertEquals(VoicePageReviewPolicy.Turn.ALLOW,VoicePageReviewPolicy.pageTurn(false,false,()->false,false));
    }
    @Test public void partialStopDoesNotTurnUnreadTailIntoVerification(){
        assertTrue(VoicePageReviewPolicy.eligibleVerification(1,2,false));
        assertFalse(VoicePageReviewPolicy.eligibleVerification(3,2,false));
        assertTrue(VoicePageReviewPolicy.eligibleVerification(3,2,true));
        assertFalse(VoicePageReviewPolicy.eligibleVerification(-1,2,true));
    }
}
