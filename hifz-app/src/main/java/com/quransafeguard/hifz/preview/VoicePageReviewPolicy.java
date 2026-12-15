package com.quransafeguard.hifz.preview;

/** Presentation gate; never a new phonetic or acoustic decision. */
final class VoicePageReviewPolicy {
    private VoicePageReviewPolicy(){}
    static boolean canAcknowledge(boolean finalized,boolean retryBusy,boolean mainCaptureBusy,
            boolean activePageReview,boolean unsuccessfulAttemptOrTechnicalFailure){
        return finalized&&!retryBusy&&!mainCaptureBusy
            &&(!activePageReview||unsuccessfulAttemptOrTechnicalFailure);
    }
    static boolean eligibleVerification(int wordIndex,int lastObservedIndex,boolean requestedPageEnd){
        return wordIndex>=0&&(requestedPageEnd||wordIndex<=lastObservedIndex);
    }
}
