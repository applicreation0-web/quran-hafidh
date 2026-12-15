package com.quransafeguard.hifz.preview;

import java.util.Arrays;

/**
 * Independent numerical reference for the Quran Lab V4 calibrated check,
 * https://sdk.quranlab.ai/docs/engine (steps 1–3 and 7).
 * Not wired to learner feedback. No guessed thresholds, no word verdicts.
 * Full forward is an oracle for short fixture comparisons, not a page-scale
 * production scorer (the vendor specifies windowed forward/backward for that).
 */
final class TajweedCtcReference {
    static final int CLASSES = 38;
    static final int BLANK = 0;
    static final int WORD_BAR = 1;
    private static final double NEG = Double.NEGATIVE_INFINITY;

    private TajweedCtcReference() {}

    static double logAdd(double a, double b) {
        if (a == NEG) return b;
        if (b == NEG) return a;
        double max = Math.max(a, b);
        return max + Math.log1p(Math.exp(Math.min(a, b) - max));
    }

    /** Exact full-sequence CTC forward log likelihood, summed over all paths. */
    static double likelihood(float[] head, int frames, int[] path, boolean foldWordBar) {
        if (head == null || path == null || frames < 0 ||
                (long)frames * CLASSES != head.length)
            throw new IllegalArgumentException("Invalid V4 head shape");
        for (int p : path)
            if (p <= WORD_BAR || p >= CLASSES)
                throw new IllegalArgumentException("Reference must omit blanks and word bars");
        for (float v : head)
            if (Float.isNaN(v) || v == Float.POSITIVE_INFINITY)
                throw new IllegalArgumentException("Invalid log probability");
        if (frames == 0) return path.length == 0 ? 0.0 : NEG;
        int n = 2 * path.length + 1;
        double[] prior = new double[n], next = new double[n];
        Arrays.fill(prior, NEG);
        prior[0] = 0;
        for (int t = 0; t < frames; t++) {
            for (int s = 0; s < n; s++) {
                int token = (s & 1) == 0 ? BLANK : path[s / 2];
                double mass = prior[s];
                if (s > 0) mass = logAdd(mass, prior[s - 1]);
                if (s > 1 && token != BLANK && token != path[s / 2 - 1])
                    mass = logAdd(mass, prior[s - 2]);
                int i = t * CLASSES;
                double emission = head[i + token];
                if (foldWordBar && token == BLANK)
                    emission = logAdd(emission, head[i + WORD_BAR]);
                next[s] = mass + emission;
            }
            double[] swap = prior;
            prior = next;
            next = swap;
        }
        return n == 1 ? prior[0] : logAdd(prior[n - 1], prior[n - 2]);
    }

    /** Fusion is performed before clipping; weights and bounds are supplied
     * by the exact loaded calibration, not defined by the application. */
    static double fused(double llrA, double llrB, double weight, double min, double max) {
        if (!Double.isFinite(weight) || weight < 0 || weight > 1 ||
                !Double.isFinite(min) || !Double.isFinite(max) || min > max)
            throw new IllegalArgumentException("Invalid calibration");
        double value = weight * llrA + (1 - weight) * llrB;
        if (Double.isNaN(value)) value = min;
        return Math.max(min, Math.min(max, value));
    }
}
