package com.quransafeguard.hifz.preview;

/** Pause acquisition sessions, including their credit-bearing cumulative reviews.
 * Ordinary active/passive review and non-crediting cumulative recall stay available.
 */
final class JokerSessionPolicy {
    private JokerSessionPolicy() {}
    static boolean suspended(String mode) {
        return HifzSessionActivity.SABQI.equals(mode)
            || HifzSessionActivity.SABQI_TODAY_REVIEW.equals(mode)
            || HifzSessionActivity.ITQAN.equals(mode)
            || HifzSessionActivity.LEARNING_CONSOLIDATION.equals(mode)
            || HifzSessionActivity.RECENT_SABQI_REVIEW.equals(mode)
            || HifzSessionActivity.LEARNING_FINAL.equals(mode)
            || HifzSessionActivity.CONSOLIDATION_FINAL.equals(mode);
    }
}
