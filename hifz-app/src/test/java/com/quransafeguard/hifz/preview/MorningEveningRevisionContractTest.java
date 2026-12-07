package com.quransafeguard.hifz.preview;

import org.junit.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import static org.junit.Assert.*;

/** Both active slots appear in the daily and weekly schedules, with Sunday finals preserved. */
public final class MorningEveningRevisionContractTest {
    private String source(String name) throws Exception {
        String dir="hifz-app/src/main/java/com/quransafeguard/hifz/preview/";
        Path p=Paths.get(dir+name);
        if(!Files.exists(p))p=Paths.get("..",dir+name);
        return new String(Files.readAllBytes(p),StandardCharsets.UTF_8);
    }

    @Test public void weeklyPlannerSeparatesMorningAndEveningAndPreservesSunday() throws Exception {
        String plan=source("WeeklyDashboardPlanner.java");
        assertTrue(plan.contains("if(eveningScheduled)evening=joinSessions(activeEvening,evening);"));
        assertTrue(plan.contains("activeReviewLabel(am,morningDone,"));
        assertFalse(plan.contains("Révision passive · "));
        assertTrue(plan.contains("boolean eveningScheduled=prefs.activeReviewSlots().scheduled(date,pm);"));
        assertTrue(plan.contains("morning=joinSessions(activeMorning,morning);"));
        assertFalse("No obsolete user-facing Entretien label",
            plan.contains("\"Entretien ·"));
    }

    @Test public void todayActionsOfferMorningReviewsBeforeEveningLearning() throws Exception {
        String main=source("MainActivity.java");
        int begin=main.indexOf("private List<TodaySession> todaySessions(");
        int active=main.indexOf("addActiveReviewToday(out,today,ActiveReviewSlots.Slot.MORNING",begin);
        int lesson=main.indexOf("case LEARNING:",begin);
        assertTrue(begin>=0&&active>begin&&lesson>active);
        assertTrue(main.contains("String planned=todayRow.morning;"));
        assertTrue(main.indexOf("addActiveReviewToday(out,today,ActiveReviewSlots.Slot.EVENING",lesson)>lesson);
        assertTrue(main.contains("Itqān · Maintien de la maîtrise"));
        assertFalse(main.contains("addToday(out,\"Révision passive"));
    }

    @Test public void lateDisplayFixesArePresentAndSundayItqanIsNotTheFinale() throws Exception {
        String main=source("MainActivity.java");
        String planner=source("WeeklyDashboardPlanner.java");
        String session=source("HifzSessionActivity.java");
        String vocabulary=source("HifzDisplayVocabulary.java");
        assertFalse("Sunday must never offer ordinary Itqan",
            main.contains("addToday(out,anchoringTodayDetail(prefs,geometry),HifzSessionActivity.ITQAN,"));
        assertFalse("No compulsory fragility duration in the calendar", planner.contains("ActiveReviewDurationPolicy.fragilityMinutes"));
        assertTrue(session.contains("progress.setText(R.string.session_feedback_learning_evening_first)"));
        Path french = Paths.get("hifz-app/src/main/res/values/session_feedback_strings.xml");
        if (!Files.exists(french)) french = Paths.get("..").resolve(french);
        String labels = new String(Files.readAllBytes(french), StandardCharsets.UTF_8);
        assertTrue(labels.contains("name=\"session_feedback_learning_evening_first\">Validez d’abord les 5 lignes d’Apprentissage du soir."));
        assertTrue(session.contains(" · répétition d’un hizb · "));
        assertTrue(vocabulary.contains(".replace(\"Entretien\", \"Révision passive\")"));
        assertFalse("An old post-Nas user-facing label must be absent",
            session.contains(" · entretien 1 hizb · "));
    }

    @Test public void directShortcutOffersExplicitActiveSlot() throws Exception {
        String main=source("MainActivity.java");
        assertFalse(main.contains("Dimanche sans révision"));
        assertTrue(main.contains("openActiveRevision(ActiveReviewSlots.Slot slot) { openMode(slot.mode); }"));
        assertTrue(main.contains("HifzSessionActivity.MURAJAAH.equals(mode)"));
    }

    @Test public void settingsDescribeNewReviewAndRetainLegacyVocabularyInDiagnostics() throws Exception {
        String settings=source("SettingsActivity.java");
        String selector=source("RevisionSelector.java");
        assertTrue(settings.contains("renforcementSchemaNote.setText(getString(R.string.cadence_legacy_protocol,learningDays,stabilizationDays))"));
        Path strings=Paths.get("hifz-app/src/main/res/values/cadence_settings_strings.xml");
        if(!Files.exists(strings))strings=Paths.get("..").resolve(strings);
        assertTrue(Files.readString(strings,StandardCharsets.UTF_8)
            .contains("Révision active, matin et soir sauf dimanche soir"));
        assertFalse(settings.contains("Vitesse · Révision passive"));
        assertTrue(settings.contains("getString(R.string.diagnostic_passive_position,prefs.murajaahCursor())"));
        assertTrue(selector.contains("activity.getString(R.string.calendar_title_passive) + \" · \" + maintenanceCue"));
        assertTrue(settings.contains("getString(R.string.calendar_itqan_historical)"));
        assertFalse(settings.contains("Vitesse · Entretien"));
        assertFalse(selector.contains("Entretien"));
    }
}
