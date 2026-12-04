package com.quransafeguard.hifz.preview;

import org.junit.Test;
import static org.junit.Assert.*;

public final class AdaptiveLayoutTest {
    @Test public void classChangesAtLogicalWidthBoundaries() {
        assertEquals(DisplayLayout.Width.COMPACT, DisplayLayout.widthClass(599));
        assertEquals(DisplayLayout.Width.MEDIUM, DisplayLayout.widthClass(600));
        assertEquals(DisplayLayout.Width.MEDIUM, DisplayLayout.widthClass(839));
        assertEquals(DisplayLayout.Width.EXPANDED, DisplayLayout.widthClass(840));
        assertEquals(DisplayLayout.Width.EXPANDED, DisplayLayout.widthClass(1199));
        assertEquals(DisplayLayout.Width.LARGE, DisplayLayout.widthClass(1200));
        assertEquals(600, DisplayLayout.dpFromPx(900, 1.5f));
        assertEquals(600, DisplayLayout.dpFromPx(1500, 2.5f));
        assertEquals(6, DisplayLayout.progressionColumns(600, true, 1.5f));
        assertEquals(2, DisplayLayout.progressionColumns(320, false, 2f));
    }

    @Test public void shortReadingPanelLeavesThePrimaryControlStrip() {
        assertEquals(271, DisplayLayout.consultationHeight(319, 1f, true, false));
        assertEquals(208, DisplayLayout.consultationHeight(320, 1f, true, false));
        assertEquals(624, DisplayLayout.consultationHeight(960, 3f, true, false));
        assertEquals(294, DisplayLayout.consultationHeight(700, 1f, false, false));
        assertEquals(245, DisplayLayout.consultationHeight(700, 1f, false, true));
    }

    @Test public void railsAndMarkersNeverCrossTextBounds() {
        float exclusion = TimelineSpacing.MARKER_RADIUS_DP + TimelineSpacing.CLEARANCE_DP;
        for (float scale : new float[]{1f, 1.3f, 1.5f, 2f}) {
            for (boolean solo : new boolean[]{true, false}) {
                for (int height : new int[]{100, 184, 330, 600}) {
                    TimelineSpacing layout = new TimelineSpacing(18 * scale, 4 * scale,
                        12 * scale, 3 * scale, 14 * scale, 3 * scale, solo, height >= 330, height);
                    assertTrue(layout.global - (layout.title + 4 * scale) >= exclusion - .001f);
                    assertTrue(layout.goal - 12 * scale - layout.global >= exclusion - .001f);
                    assertTrue(layout.annual - (layout.goal + 3 * scale) >= exclusion - .001f);
                    assertTrue(layout.caption - 14 * scale - layout.annual >= exclusion - .001f);
                    assertTrue(layout.height >= layout.caption + 3 * scale);
                }
            }
        }
    }
}
