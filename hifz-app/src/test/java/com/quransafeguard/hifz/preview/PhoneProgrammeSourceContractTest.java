package com.quransafeguard.hifz.preview;

import org.junit.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import static org.junit.Assert.*;

public final class PhoneProgrammeSourceContractTest {
    private static String source(String name) throws Exception {
        return Files.readString(Paths.get("src/main/java/com/quransafeguard/hifz/preview/"+name),StandardCharsets.UTF_8);
    }
    @Test public void continueAlwaysPreviewsAndWeekHasClearTitles() throws Exception {
        String main=source("MainActivity.java");
        assertTrue(main.contains("R.string.today_show_sessions"));
        assertTrue(main.contains("showTodayWindow(sessions);"));
        assertTrue(main.contains("if(sessions.isEmpty()){"));
        assertFalse(main.contains("if(sessions.size()<=1){ openMode(mode,scheduled); return; }"));
        assertTrue(main.contains("localizedScheduleTitle(chosen.morning"));
        assertTrue(main.contains("String title=readableScheduleTitle(raw,postNas);"));
        assertTrue(main.contains("localizedScheduleEssentials(chosen.evening)"));
        assertTrue(main.contains("String[] tokens = readableScheduleEssentials(raw).split("));
        assertTrue(main.contains("tokens[i] = localizedScheduleLabel(tokens[i])"));
    }
    @Test public void noFakeAcquiredRangeInFreshProfiles() throws Exception {
        String prefs=source("HifzPrefs.java");
        assertTrue(prefs.contains(".putString(\"itqanRanges\", \"[]\")"));
        assertTrue(prefs.contains("return parseRangesAllowEmpty(\"itqanRanges\");"));
        assertTrue(prefs.contains("p.edit().putBoolean(\"v6AcquiredBootstrapSeeded\", true).commit()"));
        String settings=source("SettingsActivity.java");
        assertTrue(settings.contains("getString(R.string.settings_confirmed_note)"));
        assertFalse(settings.contains("corpus.addView(acquiredRangesBox)"));
        assertTrue(Files.readString(Paths.get("src/main/res/values/settings_strings.xml"),StandardCharsets.UTF_8)
            .contains("Lignes validées en séance ou restaurées depuis une sauvegarde."));
    }
    @Test public void programmeChoiceMustBeForwardDatedWithoutAlteredOpenPlan() throws Exception {
        String prefs=source("HifzPrefs.java"),regime=source("ItqanRegimeStore.java");
        assertTrue(prefs.contains("scheduleItqanProgramme(String programme,LocalDate from)"));
        assertTrue(prefs.contains("from.isBefore(HifzClock.today())"));
        assertTrue(regime.contains("if(\"ENTRETIEN\".equals(programme))return reached;"));
        assertTrue(regime.contains("if(\"CONSOLIDATION\".equals(programme))return reached;"));
        assertTrue(regime.contains("if (stamped != null) return stamped;"));
        assertTrue(source("SettingsActivity.java").contains("R.string.calendar_itqan_historical"));
        String settings=source("SettingsActivity.java");
        int jokerStart=settings.indexOf("private void showJokerSettings(");
        int jokerEnd=settings.indexOf("private void applyJokerChange(",jokerStart);
        assertTrue(jokerStart>=0 && jokerEnd>jokerStart);
        String joker=settings.substring(jokerStart,jokerEnd);
        assertTrue(joker.contains("LocalDate start=LocalDate.of(y,m+1,day)"));
        assertTrue(joker.contains("JokerCalendar.endForNewStart(start)"));
        assertTrue(joker.contains("prefs.reserveJoker(start)"));
        assertFalse("Do not backdate the selected day to Monday",
            joker.contains("LocalDate start=JokerCalendar.monday("));
        assertTrue(joker.contains("new android.app.DatePickerDialog(this,"));
        assertFalse("No misleading dated Itqan switch remains",
            (settings.substring(0,jokerStart)+settings.substring(jokerEnd))
                .contains("new android.app.DatePickerDialog(this,"));
    }
}
