package com.quransafeguard.hifz.preview;

/**
 * Final correction only. Never consulted by capture, decoding, alignment,
 * progressive reveal or page navigation. The caller must supply the threshold
 * from the exact loaded Quran Lab model, for the matching context/class/preset.
 * No confidence percentage, extra acoustic threshold or family selection here.
 */
enum TajweedCorrectionSensitivity {
    STRICT("strict"),
    BALANCED("balanced"),
    SENSITIVE("sensitive"),
    VERY_SENSITIVE("very_sensitive");

    final String vendorKey;
    TajweedCorrectionSensitivity(String vendorKey) { this.vendorKey = vendorKey; }

    static TajweedCorrectionSensitivity readKey(String key) {
        for (TajweedCorrectionSensitivity p : values())
            if (p.vendorKey.equals(key)) return p;
        return STRICT;
    }

    enum Result { NOT_EVALUATED, BELOW_OR_AT_THRESHOLD, ABOVE_THRESHOLD }

    interface Calibration {
        String status(String context, String mistakeClass);
        Double threshold(String context, String mistakeClass, String preset);
    }

    /** Evidence must be from the final, applicable, reliably localized take.
     * An above-threshold result is a candidate, not an automatic learner fault.
     * Family selection and duplicate/self-correction handling are separate. */
    Result evaluate(Calibration calibration, String context, String mistakeClass,
                    double fusedLlr, boolean finalApplicableLocalized) {
        if (!finalApplicableLocalized || calibration == null || context == null ||
                context.isEmpty() || mistakeClass == null || mistakeClass.isEmpty() ||
                !Double.isFinite(fusedLlr)) return Result.NOT_EVALUATED;
        if (!"validated".equals(calibration.status(context, mistakeClass)))
            return Result.NOT_EVALUATED;
        Double threshold = calibration.threshold(context, mistakeClass, vendorKey);
        if (threshold == null || !Double.isFinite(threshold)) return Result.NOT_EVALUATED;
        return fusedLlr > threshold ? Result.ABOVE_THRESHOLD : Result.BELOW_OR_AT_THRESHOLD;
    }
}
