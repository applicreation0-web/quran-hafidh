package com.quransafeguard.hifz.preview;

/** Presentation gate; never a new phonetic or acoustic decision. */
final class VoicePageReviewPolicy {
    private VoicePageReviewPolicy(){}
    static boolean canAcknowledge(boolean finalized,boolean retryBusy,boolean mainCaptureBusy,
            boolean activePageReview,boolean unsuccessfulAttemptOrTechnicalFailure){
        return finalized&&!retryBusy&&!mainCaptureBusy
            &&(!activePageReview||unsuccessfulAttemptOrTechnicalFailure);
    }
    /** Both readers must distinguish a partial voluntary stop from a completed evaluation. */
    static boolean pageUnassessed(boolean nativeMatched,boolean requestedPageEnd,boolean nativeRangeComplete){
        return !nativeMatched||!requestedPageEnd&&!nativeRangeComplete;
    }
    static boolean eligibleVerification(int wordIndex,int lastObservedIndex,boolean requestedPageEnd){
        return wordIndex>=0&&(requestedPageEnd||wordIndex<=lastObservedIndex);
    }
}
