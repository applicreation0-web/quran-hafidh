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
    @Test public void postponementRequiresTheCurrentConfirmedWordToHaveFailed() {
        assertEquals(true,VoicePageReviewPolicy.canPostponeWord(true,true,true,false,false));
        assertEquals(false,VoicePageReviewPolicy.canPostponeWord(false,true,true,false,false)); // Other engines.
        assertEquals(false,VoicePageReviewPolicy.canPostponeWord(true,false,true,false,false)); // Provisional or doubtful.
        assertEquals(false,VoicePageReviewPolicy.canPostponeWord(true,true,false,false,false)); // Not attempted or different word.
        assertEquals(false,VoicePageReviewPolicy.canPostponeWord(true,true,true,true,false)); // Still capturing.
        assertEquals(false,VoicePageReviewPolicy.canPostponeWord(true,true,true,false,true)); // Already listened.
    }

    @Test public void theDeferredReportRemainsPendingAndOnlyOtherConfirmedWordsBlock() {
        boolean deferred=VoicePageReviewPolicy.blocksOnWord(true,false,true);
        boolean otherConfirmed=VoicePageReviewPolicy.blocksOnWord(true,false,false);
        boolean doubtful=VoicePageReviewPolicy.blocksOnWord(true,true,false);
        assertFalse(deferred);
        assertTrue(otherConfirmed);
        assertFalse(doubtful);
        assertEquals(true,VoicePageReviewPolicy.blocksOnWord(false,false,true)); // Legacy gate unchanged.
        assertEquals(VoicePageReviewPolicy.Turn.TREAT_WORDS,
            VoicePageReviewPolicy.pageTurn(false,false,()->deferred||otherConfirmed,false));
        assertEquals(VoicePageReviewPolicy.Turn.ALLOW,
            VoicePageReviewPolicy.pageTurn(false,false,()->deferred||doubtful,false));
        assertEquals(VoicePageReviewPolicy.Turn.REPEAT_PASSAGE,
            VoicePageReviewPolicy.pageTurn(false,false,()->deferred,true));
    }
}
