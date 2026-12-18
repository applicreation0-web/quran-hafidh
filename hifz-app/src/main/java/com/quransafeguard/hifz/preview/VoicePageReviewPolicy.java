package com.quransafeguard.hifz.preview;

/** Presentation gate; never a new phonetic or acoustic decision. */
final class VoicePageReviewPolicy {
    private VoicePageReviewPolicy(){}

    enum Turn { WAIT, FINISH_CAPTURE, TREAT_WORDS, REPEAT_PASSAGE, ALLOW }

    static Turn pageTurn(boolean finalizing,boolean capturing,java.util.function.BooleanSupplier hasPendingWords,
            boolean unassessed){
        if(finalizing)return Turn.WAIT;
        if(capturing)return Turn.FINISH_CAPTURE;
        if(hasPendingWords.getAsBoolean())return Turn.TREAT_WORDS;
        return unassessed?Turn.REPEAT_PASSAGE:Turn.ALLOW;
    }
    static boolean canAcknowledge(boolean finalized,boolean retryBusy,boolean mainCaptureBusy,
            boolean activePageReview,boolean unsuccessfulAttemptOrTechnicalFailure){
        return finalized&&!retryBusy&&!mainCaptureBusy
            &&(!activePageReview||unsuccessfulAttemptOrTechnicalFailure);
    }
    static boolean canPostponeWord(boolean carryover,boolean confirmedPending,boolean exactAudioFailed,
            boolean captureBusy,boolean listened){
        return carryover&&confirmedPending&&exactAudioFailed&&!captureBusy&&!listened;
    }
    static boolean blocksOnWord(boolean carryover,boolean neutral,boolean postponed){
        return !carryover||!neutral&&!postponed;
    }
    static boolean eligibleVerification(int wordIndex,int lastObservedIndex,boolean requestedPageEnd){
        return wordIndex>=0&&(requestedPageEnd||wordIndex<=lastObservedIndex);
    }
}
