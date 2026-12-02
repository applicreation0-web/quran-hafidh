package com.quransafeguard.hifz.preview;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Source-level guards for the post-Claude audit closure. */
public final class AuditClosureSourceContractTest {
    private static String read(String repoPath) throws Exception {
        Path direct = Paths.get(repoPath);
        if (Files.exists(direct)) return new String(Files.readAllBytes(direct), StandardCharsets.UTF_8);
        Path parent = Paths.get("..", repoPath);
        if (Files.exists(parent)) return new String(Files.readAllBytes(parent), StandardCharsets.UTF_8);
        throw new IllegalStateException("Missing repository file: " + repoPath);
    }

    @Test public void anchoringFailureIsAtomicAndSinglePageRetryIsExplicit() throws Exception {
        String prefs = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzPrefs.java");
        String queue = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/AnchoringQueue.java");
        assertTrue(prefs.contains(".putLong(\"itqanElapsedMs\", 0L)"));
        assertTrue(prefs.contains("anchoringRetryAfterDate"));
        assertTrue(queue.contains("return new Deferral(Collections.singletonList(displayed), -1)"));
    }

    @Test public void queueCachingAndDashboardProjectionUsePersistedVisitOrder() throws Exception {
        String prefs = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzPrefs.java");
        String main = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/MainActivity.java");
        String dashboard = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/WeeklyDashboardPlanner.java");
        assertTrue(prefs.contains("!p.getBoolean(\"anchoringQueueInitialized\", false)"));
        assertTrue(main.contains("prefs.currentAnchoringEntry(loaded)"));
        assertTrue("P4: the dashboard preview must walk the same perpetual TAIL/FRONT order "
                + "HifzPrefs.currentAnchoringEntry actually selects from, not the old cyclic "
                + "list-index visit order",
            dashboard.contains("ItqanWeeklyForecast itqanForecast=null;")
                && dashboard.contains("itqanForecast=new ItqanWeeklyForecast(")
                && dashboard.contains("prefs.itqanRotationState(),currentItqan,prefs.itqanBlockIndex()")
                && dashboard.contains("prefs.cachedUnitsInLeg(leg,sabqiFrontier,geometry,"));

        assertTrue(dashboard.contains("date.equals(today)&&prefs.anchoringDeferredToday()"));
        assertTrue(dashboard.contains("Stabilisation · unité reportée"));
        assertFalse(dashboard.contains("Ancrage · page reportée"));
    }

    @Test public void localeTimerAndMurajaahCursorFixesRemainClosed() throws Exception {
        String prefs = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzPrefs.java");
        String session = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzSessionActivity.java");
        assertTrue(prefs.contains("toLowerCase(Locale.ROOT) + \"ElapsedMs\""));
        assertTrue(session.contains("SessionTimerPolicy.label(mode, sessionDisplayElapsed(elapsed), targetMinutes())"));
        assertTrue(session.contains("EligibleCorpus corpus = prefs.murajaahCorpus(geometry)") && session.contains("prefs.activeMurajaahCorpus()"));
        assertTrue(session.contains("if (!corpus.contains(through))"));
        assertTrue(session.contains("getString(R.string.session_feedback_confirm_anytime)"));
        assertTrue(read("hifz-app/src/main/res/values/session_feedback_strings.xml")
            .contains("Validation possible à tout moment"));
        assertFalse(session.contains("VerseRef itqanBefore = prefs.itqanCursor()"));
        assertFalse(session.contains("prefs.setItqanCursor(itqanBefore)"));
    }

    @Test public void forcedPromotionIsVisibleAndCompletionFailsClosed() throws Exception {
        String prefs = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzPrefs.java");
        String session = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzSessionActivity.java");
        assertTrue(prefs.contains("forcedPromotedRanges"));
        assertTrue(session.contains("promotion de sécurité"));
        assertTrue(prefs.contains("return false; // Retired completion without physical protocol proof."));
    }

    @Test public void slidingDashboardStartsWithToday() throws Exception {
        String dashboard = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/WeeklyDashboardPlanner.java");
        assertTrue(dashboard.contains("today.plusDays(i)"));
        String home = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/MainActivity.java");
        assertTrue(home.contains("boolean currentDay = row.date.equals(realToday);"));
        assertTrue(home.contains("getString(R.string.calendar_today)"));
        assertFalse(dashboard.contains("previousOrSame"));
    }
}
