package com.quransafeguard.hifz.preview;

import org.junit.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The approved memory-palace icons must be genuinely large on portrait BOOX. */
public final class BooxMemoryPalaceNavigationContractTest {
    private static String source(String relative) throws Exception {
        Path path = Paths.get(relative);
        if (!Files.exists(path)) path = Paths.get("..", relative);
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    @Test public void sixPathsAppearAndRemainIndividuallySelectable() throws Exception {
        String main = source("hifz-app/src/main/java/com/quransafeguard/hifz/preview/MainActivity.java");
        assertTrue(main.contains("pathTile(learningModes, PathDestination.LEARNING"));
        assertTrue(main.contains("pathTile(otherModes, PathDestination.DEEP"));
        assertTrue(main.contains("pathTile(reviewModes, PathDestination.ACTIVE_REVIEW"));
        assertTrue(main.contains("pathTile(reviewModes, PathDestination.FRAGILITIES"));
        assertTrue(main.contains("pathTile(learningModes, PathDestination.STRENGTHEN"));
        assertTrue(main.contains("pathTile(otherModes, PathDestination.CUMULATIVE"));
        assertTrue(main.contains("showRevisionSelector(false)"));
        assertTrue(main.contains("showFragilityQueue()"));
    }

    @Test public void vectorArtworkFillsBooxColumnsNotTinyIntrinsicBounds() throws Exception {
        String main = source("hifz-app/src/main/java/com/quransafeguard/hifz/preview/MainActivity.java");
        assertTrue(main.contains("booxIconDp(2, 112)"));
        assertTrue(main.contains("booxIconDp(2, 124)"));
        assertTrue(main.contains("primaryTile(practiceRow, R.drawable.ic_haafidh_progression"));
        assertTrue("Four compact visible captions, still no boxed cards",
            main.contains("TextView caption = Ui.bookText(this, display")
            && main.contains("tile.addView(caption)")
            && main.contains("tile.setContentDescription(display)"));
        assertTrue(main.contains("architectural.setBounds(0, 0, Ui.dp(this, sideDp), Ui.dp(this, sideDp))"));
        assertFalse(main.contains("new BooxFlowStroke(this)"));
    }

    @Test public void booxHasNoCardPavementAndMaintienChangesOnlyAfterNas() throws Exception {
        String main = source("hifz-app/src/main/java/com/quransafeguard/hifz/preview/MainActivity.java");
        assertFalse("BOOX six icons must not become bordered cards", main.contains("tileBg.setStroke("));
        assertFalse(main.contains("tile.setBackground(tileBg)"));
        assertTrue(main.contains("tile.setBackgroundColor(Ui.PAPER)"));
        assertTrue("First draw must reflect a post-Nas installation",
            main.contains("refreshItqanCardVocabulary(); // Correct title on first draw"));
        assertTrue(main.contains("setText(maintaining ? R.string.path_maintain : R.string.path_deepen_short)"));
        assertTrue(main.contains("prochain.setVisibility(universal || afterNas ? View.GONE : View.VISIBLE)"));
        assertTrue(main.contains("afterNas ? getString(R.string.path_maintain) + \" · \" + getString(R.string.maintenance_cue)"));
    }

    @Test public void weeklyBooxCirclesAreEmptyAndStateUsesFillAndOutline() throws Exception {
        String main = source("hifz-app/src/main/java/com/quransafeguard/hifz/preview/MainActivity.java");
        int start = main.indexOf("private void renderSelectedWeekDay()");
        int end = main.indexOf("private void ", start + 1);
        String calendar = main.substring(start, end > start ? end : main.length());
        assertTrue("No letters, arrows or ticks in calendar circles",
            calendar.contains("TextView node = Ui.text(this, \"\", 15f, true);"));
        assertFalse("No rotating Itqān arrows in circles", calendar.contains("↻"));
        assertFalse("No finale F inside circles", calendar.contains("done?\"✓\""));
        assertTrue("Only real receipts fill the validation circle",
            calendar.contains("boolean done = !future && row.state == WeeklyDashboardPlanner.State.VALIDATED;")
            && calendar.contains("circle.setColor(done ? Ui.INK : Ui.PAPER);"));
        assertTrue("Only the actual weekday gets its own underline",
            calendar.contains("LocalDate realToday = HifzClock.today();")
            && calendar.contains("boolean currentDay = row.date.equals(realToday);")
            && calendar.contains("if (currentDay) {")
            && calendar.contains("day.setPaintFlags(day.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);"));
        assertTrue("Consulted date has two fine outer rings",
            calendar.contains("if (active) {") && calendar.contains("ringSize : new int[] {30, 34}"));
        assertTrue("The selected date alone is underlined, without changing today's ring",
            calendar.contains("if (active) date.setPaintFlags(date.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);"));
        assertTrue("Today and the selected date have separate accessibility labels",
            calendar.contains("(currentDay?\" · \"+getString(R.string.calendar_today):\"\")")
            && calendar.contains("(active?\" · \"+getString(R.string.calendar_selected):\"\")"));
        assertTrue("Weekday and date remain separate from the circle",
            calendar.contains("station.addView(day);") && calendar.contains("station.addView(date);"));
    }

    @Test public void maintiensTitleIsAdjacentAndUsesSameTypefaceBeforeNas() throws Exception {
        String main = source("hifz-app/src/main/java/com/quransafeguard/hifz/preview/MainActivity.java");
        assertTrue("Future Maintien is a second title line, in the same font as Stabiliser",
            main.contains("Ui.bookText(this, getString(R.string.path_maintain_secondary), 19f, true)"));
        assertTrue("Subtitle is inserted immediately after heading, before weighted pictogram",
            main.contains("itqanCard.addView(maintienCue, 1);"));
        assertFalse("Do not strand future Maintien below the pictogram",
            main.contains("itqanCard.addView(maintienCue);"));
        assertTrue("After An-Nas, title becomes Maintien; parenthesized second title is hidden",
            main.contains("setText(maintaining ? R.string.path_maintain : R.string.path_deepen_short)")
            && main.contains("prochain.setVisibility(universal || afterNas ? View.GONE : View.VISIBLE)"));
        assertTrue("Restored programme cue must not overwrite visible Maintien subtitle",
            main.contains("itqanCard.getChildAt(3) instanceof TextView"));
        assertFalse("Wrong child-1 lookup must never replace the subtitle onResume",
            main.contains("Ui.settingValue(itqanCard)"));
    }

    @Test public void exactNineSemanticsAreSeparated() throws Exception {
        java.util.Set<String> vectors = new java.util.HashSet<>();
        for (String name : new String[]{"home", "route", "compass", "door", "column",
                "buttress", "keystone", "torch", "mirror"}) {
            assertTrue("Duplicate architecture vector " + name, vectors.add(source(
                "hifz-app/src/main/res/drawable/ic_palace_" + name + ".xml")));
        }
    }
}
