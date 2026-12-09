package com.quransafeguard.hifz.preview;

import com.quransafeguard.hifz.core.CadenceAction;
import com.quransafeguard.hifz.core.ScheduledCadence;
import org.junit.Test;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import static org.junit.Assert.*;

public final class WeeklyProgramPolicyTest {
    @Test public void recommendedItqanIsThreeDaysWithAtMostFivePhysicalLines() {
        int itqanCount=0,sabqiCount=0,lines=0;
        for(DayOfWeek day:DayOfWeek.values()) {
            CadenceAction action=WeeklyProgramPolicy.actionFor(day,
                HifzPrefs.WeeklyProgram.RECOMMENDED,6);
            if(action==CadenceAction.STABILIZATION) {
                itqanCount++;
                lines+=WeeklyProgramPolicy.recommendedItqanTargetLines(day);
            } else if(action==CadenceAction.LEARNING) {
                sabqiCount++;
                assertEquals(0,WeeklyProgramPolicy.recommendedItqanTargetLines(day));
            } else {
                assertEquals(DayOfWeek.SUNDAY,day);
                assertEquals(CadenceAction.REVISION,action);
                assertEquals(0,WeeklyProgramPolicy.recommendedItqanTargetLines(day));
            }
        }
        assertEquals(3,itqanCount);
        assertEquals(3,sabqiCount);
        assertEquals(15,lines);
        assertEquals(5,WeeklyProgramPolicy.recommendedItqanTargetLines(DayOfWeek.TUESDAY));
        assertEquals(5,WeeklyProgramPolicy.recommendedItqanTargetLines(DayOfWeek.THURSDAY));
        assertEquals(5,WeeklyProgramPolicy.recommendedItqanTargetLines(DayOfWeek.SATURDAY));
        assertEquals(0,WeeklyProgramPolicy.recommendedItqanTargetLines(DayOfWeek.SUNDAY));
    }


    @Test public void eightWeeksAfterOctober26KeepExactCadenceAndSundayBoundary(){
        java.time.LocalDate first=java.time.LocalDate.of(2026,10,26);
        for(int week=0;week<8;week++){
            java.time.LocalDate monday=first.plusWeeks(week);
            for(int d=0;d<7;d++){
                java.time.LocalDate day=monday.plusDays(d);
                com.quransafeguard.hifz.core.CadenceAction actual=
                    WeeklyProgramPolicy.actionFor(day.getDayOfWeek(),
                        HifzPrefs.WeeklyProgram.RECOMMENDED,3);
                com.quransafeguard.hifz.core.CadenceAction expected=d==6
                    ?com.quransafeguard.hifz.core.CadenceAction.REVISION
                    :(d%2==0?com.quransafeguard.hifz.core.CadenceAction.LEARNING
                        :com.quransafeguard.hifz.core.CadenceAction.STABILIZATION);
                assertEquals("Invalid future day "+day,expected,actual);
                assertEquals("Sunday never gets Itqan ordinary units",d==6?0:
                    (d==1||d==3||d==5?5:0),
                    WeeklyProgramPolicy.recommendedItqanTargetLines(day.getDayOfWeek()));
            }
            assertEquals(java.time.DayOfWeek.SUNDAY,monday.plusDays(6).getDayOfWeek());
        }
    }
    @Test public void calendarNeverReinventsLessonOneOfThreeAfterAnyMissedDate() throws Exception {
        // A missed Sabqi day moves the physical cursor, not a pseudo-progress
        // ordinal. Neither Home nor the seven-day planner may advertise 1/3.
        java.nio.file.Path planner=java.nio.file.Path.of(
            "hifz-app/src/main/java/com/quransafeguard/hifz/preview/WeeklyDashboardPlanner.java");
        java.nio.file.Path home=java.nio.file.Path.of(
            "hifz-app/src/main/java/com/quransafeguard/hifz/preview/MainActivity.java");
        if(!java.nio.file.Files.exists(planner))
            planner=java.nio.file.Path.of("src/main/java/com/quransafeguard/hifz/preview/WeeklyDashboardPlanner.java");
        if(!java.nio.file.Files.exists(home))
            home=java.nio.file.Path.of("src/main/java/com/quransafeguard/hifz/preview/MainActivity.java");
        String plannerSource=java.nio.file.Files.readString(planner);
        String homeSource=java.nio.file.Files.readString(home);
        assertFalse(plannerSource.contains("learningSessionCue("));
        assertFalse(homeSource.contains("learningSessionCue("));
        for(String label:new String[]{" · séance 1/3"," · séance 2/3"," · séance 3/3"}) {
            assertFalse(plannerSource.contains(label));
            assertFalse(homeSource.contains(label));
        }
        LocalDate monday=LocalDate.of(2026,10,19);
        for(int week=0;week<8;week++){
            LocalDate start=monday.plusWeeks(week);
            assertEquals(CadenceAction.LEARNING,WeeklyProgramPolicy.actionFor(
                start.getDayOfWeek(),HifzPrefs.WeeklyProgram.RECOMMENDED,3));
            assertEquals(CadenceAction.LEARNING,WeeklyProgramPolicy.actionFor(
                start.plusDays(2).getDayOfWeek(),HifzPrefs.WeeklyProgram.RECOMMENDED,3));
            assertEquals(CadenceAction.LEARNING,WeeklyProgramPolicy.actionFor(
                start.plusDays(4).getDayOfWeek(),HifzPrefs.WeeklyProgram.RECOMMENDED,3));
        }
    }

    @Test public void weeklyScreenPreservesActualQcfLocationWithoutInventedFraction() throws Exception {
        java.lang.reflect.Method detail=MainActivity.class.getDeclaredMethod("scheduleDetail",String.class);
        detail.setAccessible(true);
        String verseRange="p. 18 l. 4–8 · 2:94–95";
        String source="Révision active 30 min + Apprentissage · "+verseRange+" · 5 lignes";
        String actual=(String)detail.invoke(null,source);
        assertTrue(actual.contains("p. 18 l. 4–8"));
        assertTrue(actual.contains("2:94–95"));
        assertTrue(actual.contains("5 lignes"));
        assertFalse(actual.contains("séance 1/3"));
        assertTrue(((String)detail.invoke(null,"✓ Apprentissage · 5 lignes"))
            .startsWith("✓ Apprentissage"));
        // A real frozen four-date Itqan sub-session is independent of the
        // removed Sabqi pseudo-fraction and keeps its own verified 2/4 label.
        String itqan=(String)detail.invoke(null,
            "Révision active 30 min + Stabilisation · séance 2/4 · p. 515 l. 9–15 · 50:1–5");
        assertTrue(itqan.contains("séance 2/4"));
        assertTrue(itqan.contains("p. 515 l. 9–15"));
        assertTrue(itqan.contains("50:1–5"));
    }

    @Test public void rollingJokerRemovesOneFullCadenceWithoutMovingReceiptsOrCursors(){
        LocalDate monday=LocalDate.of(2026,12,7);
        for(int startOffset=0;startOffset<6;startOffset++){
            LocalDate start=monday.plusDays(startOffset);
            InMemoryPrefs disk=new InMemoryPrefs();
            disk.disk.put("weeklyProgramTransitionsV1",
                "[{\"from\":\"2026-12-07\",\"mode\":\"RECOMMENDED\"}]");
            disk.disk.put("v6LearnedLineIds","[\"p520-l07\"]");
            disk.disk.put("v6AcquiredCreditLineIds","[\"p518-l01\"]");
            disk.disk.put("itqanRep",18);
            disk.disk.put("itqanUnitStart","50:1");
            disk.disk.put("murajaahCursor","50:1");
            HifzPrefs prefs=new HifzPrefs(disk);
            Map<String,Object> before=new LinkedHashMap<>(disk.disk);
            JokerCalendar calendar=JokerCalendar.empty(5).reserveRemaining(start,start);
            disk.disk.put(HifzPrefs.JOKER_CALENDAR,calendar.encode());
            HifzPrefs restored=new HifzPrefs(disk);
            int removedSabqi=0,removedItqan=0,removedSunday=0;
            for(int i=0;i<7;i++){
                LocalDate date=start.plusDays(i);
                assertTrue(restored.isJoker(date));
                assertNull(WeeklyProgramPolicy.lessonActionFor(restored,date,3));
                CadenceAction normal=WeeklyProgramPolicy.actionFor(date.getDayOfWeek(),
                    HifzPrefs.WeeklyProgram.RECOMMENDED,3);
                if(normal==CadenceAction.LEARNING)removedSabqi++;
                else if(normal==CadenceAction.STABILIZATION)removedItqan++;
                else removedSunday++;
            }
            assertEquals(3,removedSabqi);
            assertEquals(3,removedItqan);
            assertEquals(1,removedSunday);
            assertEquals(4,restored.jokerCalendar().remaining(2026));
            assertFalse(restored.isJoker(start.minusDays(1)));
            assertFalse(restored.isJoker(start.plusWeeks(1)));
            ScheduledCadence due=WeeklyProgramPolicy.nextDue(restored,start,start.plusWeeks(1),
                new HashSet<>(),3);
            assertNotNull(due);
            assertEquals(start.plusWeeks(1),due.getScheduledDate());
            assertEquals(WeeklyProgramPolicy.actionFor(start.getDayOfWeek(),
                HifzPrefs.WeeklyProgram.RECOMMENDED,3),due.getAction());
            for(Map.Entry<String,Object> e:before.entrySet())
                assertEquals("No mutation of "+e.getKey(),e.getValue(),disk.disk.get(e.getKey()));
        }
    }

    @Test public void classicDelegatesOriginalCanonicalCadenceWithoutChange() {
        for(int ratio=0;ratio<=6;ratio++)
            for(DayOfWeek day:DayOfWeek.values())
                assertEquals(com.quransafeguard.hifz.core.HifzSchedule.INSTANCE.actionFor(day,ratio),
                    WeeklyProgramPolicy.actionFor(day,HifzPrefs.WeeklyProgram.CLASSIC,ratio));
    }

    @Test public void switchingProgramDoesNotChangeAnyProgressionOrHistoricalDate() {
        InMemoryPrefs disk=new InMemoryPrefs();
        disk.disk.put("v6LearnedLineIds","[\"p520-l07\"]");
        disk.disk.put("itqanUnitStart","50:1");
        disk.disk.put("itqanRep",18);
        disk.disk.put("v6AcquiredCreditLineIds","[\"p518-l01\"]");
        disk.disk.put("lastRecentSabqiReviewDate","2026-10-08");
        disk.disk.put("murajaahCursor","50:1");
        Map<String,Object> before=new LinkedHashMap<>(disk.disk);
        HifzPrefs prefs=new HifzPrefs(disk);
        LocalDate today=HifzClock.today();
        assertEquals(HifzPrefs.WeeklyProgram.CLASSIC,prefs.weeklyProgramMode());
        assertTrue(prefs.setWeeklyProgramMode(HifzPrefs.WeeklyProgram.RECOMMENDED));
        assertEquals(HifzPrefs.WeeklyProgram.CLASSIC,prefs.weeklyProgramFor(today.minusDays(1)));
        assertEquals(HifzPrefs.WeeklyProgram.RECOMMENDED,prefs.weeklyProgramFor(today));
        assertEquals(3,prefs.itqanDaysPerWeek());
        assertEquals(3,prefs.learningDaysPerWeek());
        HifzPrefs afterRestart=new HifzPrefs(disk);
        assertEquals(HifzPrefs.WeeklyProgram.RECOMMENDED,afterRestart.weeklyProgramMode());
        for(Map.Entry<String,Object> state:before.entrySet())
            assertEquals("No cursor/repetition/acquired/date mutation: "+state.getKey(),
                state.getValue(),disk.disk.get(state.getKey()));
        assertTrue(afterRestart.setWeeklyProgramMode(HifzPrefs.WeeklyProgram.CLASSIC));
        assertEquals(HifzPrefs.WeeklyProgram.CLASSIC,afterRestart.weeklyProgramMode());
        assertEquals(HifzPrefs.WeeklyProgram.CLASSIC,afterRestart.weeklyProgramFor(today.minusDays(1)));
    }

    @Test public void overdueDatesKeepOriginalModeAndTodayUsesCurrentMode() {
        InMemoryPrefs disk=new InMemoryPrefs();
        HifzPrefs prefs=new HifzPrefs(disk);
        LocalDate today=HifzClock.today();
        disk.disk.put("weeklyProgramTransitionsV1",
            "[{\"from\":\""+today.toString()+"\",\"mode\":\"RECOMMENDED\"}]");
        LocalDate yesterday=today.minusDays(1);
        assertEquals(com.quransafeguard.hifz.core.HifzSchedule.INSTANCE.actionFor(yesterday.getDayOfWeek(),3),
            WeeklyProgramPolicy.actionFor(yesterday.getDayOfWeek(),prefs.weeklyProgramFor(yesterday),3));
        HashSet<LocalDate> done=new HashSet<>();
        done.add(yesterday);
        ScheduledCadence due=WeeklyProgramPolicy.nextDue(prefs,yesterday,today,done,3);
        assertNotNull(due);
        assertEquals(today,due.getScheduledDate());
        assertEquals(WeeklyProgramPolicy.actionFor(today.getDayOfWeek(),
            HifzPrefs.WeeklyProgram.RECOMMENDED,3),due.getAction());
        assertFalse(due.getOverdue());
    }
}
