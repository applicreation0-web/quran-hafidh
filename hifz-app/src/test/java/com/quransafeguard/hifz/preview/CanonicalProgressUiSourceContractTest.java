package com.quransafeguard.hifz.preview;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Phone feedback contract: structured Hifz follows the schema-6 vocabulary and cadence. */
public final class CanonicalProgressUiSourceContractTest {
    private static String read(String repoPath) throws Exception {
        Path direct = Paths.get(repoPath);
        if (Files.exists(direct)) return new String(Files.readAllBytes(direct), StandardCharsets.UTF_8);
        Path parent = Paths.get("..", repoPath);
        if (Files.exists(parent)) return new String(Files.readAllBytes(parent), StandardCharsets.UTF_8);
        throw new IllegalStateException("Missing repository file: " + repoPath);
    }

    /**
     * The retention redesign needs three Ancrage mornings (Tue/Thu/Sat) to pair with the
     * three Leçon-neuve mornings (Mon/Wed/Fri), forming weekly groups of three (S1/S2/S3 and
     * A1/A2/A3). Sunday is the sole reserved Révision day; the old two-day Tue/Thu
     * Stabilisation plus Sat/Sun Révision split is the legacy schedule being replaced here.
     * Settings now builds this summary dynamically (weeklyCadenceSummary), since Apprentissage's
     * share of the six non-Sunday days is configurable — the exact default Mon/Wed/Fri split is
     * verified against HifzSchedule.actionFor itself, not this static text, in HifzWeeklyPlanningTest.
     */
    @Test public void settingsExposeCanonicalWeeklyCadenceAndNotLegacySchedule() throws Exception {
        String settings = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/SettingsActivity.java");
        assertTrue(settings.contains("private String weeklyCadenceSummary(){"));
        assertTrue(settings.contains("getString(R.string.cadence_learning_clause,learningDays)"));
        assertTrue(settings.contains("getString(R.string.cadence_stabilization_clause,stabilizationDays)"));
        assertTrue(settings.contains("CalendarText.weekday(this,DayOfWeek.SUNDAY,true)")
            && settings.contains("R.string.cadence_finals_legacy"));
        assertTrue("Manual mode must describe Sunday as fixed, not a freely selected weekday",
            settings.contains("getString(R.string.cadence_split_finals,days,6-days)"));
        assertTrue("Standard mode must use six weekdays and a reserved Sunday",
            settings.contains("getString(R.string.cadence_split,3,3)"));
        assertFalse(settings.contains("days+\"/6 jours\""));
        assertFalse(settings.contains("Mar/Jeu · Stabilisation"));
        assertFalse(settings.contains("Sam/Dim · Révision"));
        assertFalse(settings.contains("Dim · Ancrage puis Consolidation"));
    }

    @Test public void stabilizationIsEditableButAcquiredCreditsStayReadOnly() throws Exception {
        String settings = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/SettingsActivity.java");
        String prefs = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzPrefs.java");
        assertTrue(settings.contains("section(corpus,getString(R.string.settings_stabilize_ranges))"));
        assertTrue(settings.contains("section(corpus,getString(R.string.settings_confirmed))"));
        assertTrue(settings.contains("getString(R.string.settings_confirmed_note)"));
        assertFalse("No manual Acquis add control", settings.contains("v->chooseAcquiredRange(null,-1)"));
        assertFalse("No editable Acquis list attached", settings.contains("corpus.addView(acquiredRangesBox)"));
        assertTrue(settings.contains("chooseStabilizationRange"));
        assertTrue(settings.contains("chooseAcquiredRange"));
        assertTrue(settings.contains("removeStabilizationRange"));
        assertTrue(settings.contains("removeAcquiredRange"));
        assertTrue(prefs.contains("setV6StabilizationRanges"));
        assertTrue(prefs.contains("setV6AcquiredRanges"));
        assertTrue(prefs.contains("validateV6ManualRanges"));
        assertTrue(prefs.contains("Une plage ne peut pas être à la fois Acquise et À stabiliser."));
    }

    @Test public void structuredLearningRangeUsesCanonicalVocabulary() throws Exception {
        String settings = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/SettingsActivity.java");
        assertTrue(settings.contains("getString(R.string.settings_learning_start_picker)"));
        assertTrue(settings.contains("getString(R.string.settings_learning_end_picker)"));
        assertFalse(settings.contains("plage à mémoriser"));
        assertFalse(settings.contains("Position de la leçon hors de la plage"));
    }

    @Test public void settingsShowCanonicalSchemaInsteadOfLexiconDefinitions() throws Exception {
        String settings = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/SettingsActivity.java");
        assertTrue(settings.contains("subScreen(null, R.string.settings_about, 0)"));
        assertTrue(settings.contains("getString(R.string.settings_progress_schema)"));
        assertTrue(settings.contains("consolidationSchemaNote.setText(getString(R.string.cadence_consolidation_evening,stabilizationDays));"));
        assertFalse(settings.contains("section(root,\"Repères\")"));
        assertFalse(settings.contains("addRepere(root"));
    }

    @Test public void sessionMessagesUseCanonicalFrenchGrammar() throws Exception {
        String session = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzSessionActivity.java");
        String french = read("hifz-app/src/main/res/values/session_feedback_strings.xml");
        String messages = session + french;
        assertFalse(messages.contains("de la Apprentissage"));
        assertFalse(messages.contains("de Apprentissage"));
        assertFalse(messages.contains("d’Stabilisation"));
        assertTrue(french.contains("de l’Apprentissage"));
        assertTrue(french.contains("de la Stabilisation"));
        assertTrue(session.contains("R.string.session_feedback_sabqi_repeat_save"));
        assertTrue(session.contains("R.string.session_feedback_stabilisation_validation_save"));
    }

    @Test public void quickActionsAndTodayResolverUseCanonicalActionsAndCarryoverDate() throws Exception {
        String main = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/MainActivity.java");
        String session = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzSessionActivity.java");
        assertTrue(main.contains("\"Apprentissage\""));
        assertTrue(main.contains("\"Stabilisation\""));
        assertTrue(main.contains("R.string.path_active_review"));
        assertTrue(main.contains("WeeklyProgramPolicy.nextDue"));
        assertTrue(main.contains("HifzSessionActivity.EXTRA_SCHEDULED_DATE"));
        assertTrue(session.contains("case SABQI:\n            case SABQI_TODAY_REVIEW: return getString(R.string.path_learn)"));
        assertTrue(session.contains("case ITQAN: return getString(R.string.path_deepen)"));
        assertTrue(session.contains("default: return getString(R.string.session_feedback_review)"));
    }

    @Test public void weeklyProjectionUsesCanonicalCadenceAndNames() throws Exception {
        String week = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/WeeklyDashboardPlanner.java");
        assertTrue(week.contains("WeeklyProgramPolicy.actionFor"));
        assertTrue(week.contains("Apprentissage"));
        assertTrue(week.contains("Stabilisation"));
        assertTrue(week.contains("Révision"));
        assertFalse(week.contains("\"Leçon neuve ·"));
        assertFalse(week.contains("\"Reprise du soir ·"));
        assertFalse(week.contains("\"Ancrage ·"));
        assertFalse(week.contains("\"Ancrage fractionné ·"));
        // Each half-day shows its own active slot alongside its other sessions.
        assertTrue(week.contains("morning=joinSessions(activeMorning,morning);"));
        assertTrue(week.contains("if(eveningScheduled)evening=joinSessions(activeEvening,evening);"));
        assertFalse("No obsolete UI Entretien label",
            week.contains("\"Entretien ·"));
        assertFalse(week.contains("\"Révision passive ·"));
    }

    @Test public void localHusaryImportContractRemainsUntouched() throws Exception {
        String settings = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/SettingsActivity.java");
        String pack = read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzAudioPack.java");
        assertTrue(settings.contains("Al-Husary Muʿallim"));
        assertTrue(settings.contains("getString(R.string.settings_choose_audio)"));
        assertTrue(pack.contains("Quran-Hifz-Husary-Muallim.zip"));
        assertTrue(pack.contains("sha256.txt"));
    }
}
