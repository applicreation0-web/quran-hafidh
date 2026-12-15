package com.quransafeguard.hifz.preview;

import org.junit.Test;
import static org.junit.Assert.*;
import static com.quransafeguard.hifz.preview.TajweedCorrectionSensitivity.Result.*;

public class TajweedCorrectionSensitivityTest {
    private static TajweedCorrectionSensitivity.Calibration fixture(String status, Double threshold) {
        return new TajweedCorrectionSensitivity.Calibration() {
            public String status(String c, String m) { return status; }
            public Double threshold(String c, String m, String p) { return threshold; }
        };
    }

    @Test public void keysAndSafeDefault() {
        assertEquals(TajweedCorrectionSensitivity.STRICT, TajweedCorrectionSensitivity.readKey(null));
        assertEquals(TajweedCorrectionSensitivity.STRICT, TajweedCorrectionSensitivity.readKey("unknown"));
        assertArrayEquals(new String[]{"strict","balanced","sensitive","very_sensitive"},
            java.util.Arrays.stream(TajweedCorrectionSensitivity.values())
                .map(p -> p.vendorKey).toArray(String[]::new));
    }

    @Test public void comparesOnlyOfficialSuppliedThresholdAndExactPreset() {
        for (TajweedCorrectionSensitivity preset : TajweedCorrectionSensitivity.values()) {
            TajweedCorrectionSensitivity.Calibration cal = new TajweedCorrectionSensitivity.Calibration() {
                public String status(String c, String m) {
                    assertEquals("ctx", c); assertEquals("vowel_sub", m);
                    return "validated";
                }
                public Double threshold(String c, String m, String p) {
                    assertEquals("ctx", c); assertEquals("vowel_sub", m);
                    assertEquals(preset.vendorKey, p);
                    return 2.0; // synthetic boundary test, never a production threshold
                }
            };
            assertEquals(BELOW_OR_AT_THRESHOLD, preset.evaluate(cal,"ctx","vowel_sub",1.9,true));
            assertEquals(BELOW_OR_AT_THRESHOLD, preset.evaluate(cal,"ctx","vowel_sub",2.0,true));
            assertEquals(ABOVE_THRESHOLD, preset.evaluate(cal,"ctx","vowel_sub",2.1,true));
        }
    }

    @Test public void noVerdictForLiveOrUnqualifiedOrInvalidEvidence() {
        for (TajweedCorrectionSensitivity p : TajweedCorrectionSensitivity.values()) {
            assertEquals(NOT_EVALUATED,p.evaluate(fixture("validated",2.0),"ctx","vowel_sub",10,false));
            assertEquals(NOT_EVALUATED,p.evaluate(fixture("off",2.0),"ctx","insertion",10,true));
            assertEquals(NOT_EVALUATED,p.evaluate(fixture("experimental",2.0),"ctx","test",10,true));
            assertEquals(NOT_EVALUATED,p.evaluate(fixture("validated",null),"ctx","vowel_sub",10,true));
            assertEquals(NOT_EVALUATED,p.evaluate(fixture("validated",2.0),"ctx","vowel_sub",Double.NaN,true));
            assertEquals(NOT_EVALUATED,p.evaluate(fixture("validated",2.0),"ctx","vowel_sub",Double.POSITIVE_INFINITY,true));
        }
    }
}
