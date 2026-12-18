package com.quransafeguard.hifz.preview;

import java.time.LocalDate;
import org.junit.Test;
import static org.junit.Assert.*;

public final class JokerCalendarTest {
    private static LocalDate day(String value) { return LocalDate.parse(value); }

    @Test public void currentWeekAndExactResume() {
        LocalDate today = day("2026-12-07");
        JokerCalendar c = JokerCalendar.empty(5).reserve(today, today);
        assertFalse(c.isJoker(today.minusDays(1)));
        for (int i = 0; i < 7; i++) assertTrue(c.isJoker(today.plusDays(i)));
        assertFalse(c.isJoker(today.plusDays(7)));
        assertEquals(4, c.remaining(2026));
    }

    @Test public void scheduledMidweekBeginsOnTheSelectedDateAndDoesNotAntedate() {
        LocalDate monday=day("2026-12-07"), wednesday=monday.plusDays(2);
        JokerCalendar c=JokerCalendar.empty(5).reserve(wednesday,monday);
        for (int i=0;i<7;i++) assertTrue(c.isJoker(wednesday.plusDays(i)));
        assertFalse(c.isJoker(wednesday.minusDays(1)));
        assertFalse(c.isJoker(wednesday.plusDays(7)));
        assertEquals(wednesday,c.reservations().get(monday));
        assertEquals(1,c.reserved(2026));
    }

    @Test(expected=IllegalArgumentException.class)
    public void alreadyPastMondayCannotBeBookedFromWednesday() {
        JokerCalendar.empty(5).reserve(day("2026-12-07"),day("2026-12-09"));
    }

    @Test public void mixedV3PreservesSavedHistoricalAndFutureReservations() {
        String history="3|5|2026-11-23,2026-11-25,2026-12-01|2026-12-07,2026-12-07,2026-12-12|2026-12-21,2026-12-21,2026-12-26";
        var prior=JokerCalendar.decode(history);
        assertEquals(history,prior.encode());
        var next=prior.reserve(day("2026-12-28"),day("2026-12-08"));
        assertFalse(next.isJoker(day("2026-12-13")));
        assertFalse(next.isJoker(day("2026-12-27")));
        assertTrue(next.isJoker(day("2027-01-03")));
        assertFalse(next.isJoker(day("2027-01-04")));
        assertEquals(4,next.reserved(2026));
        assertEquals(next.encode(),JokerCalendar.decode(next.encode()).encode());
    }

    @Test(expected=IllegalArgumentException.class)
    public void advanceReservationDoesNotStartOnSunday() {
        JokerCalendar.empty(5).reserve(day("2026-12-13"),day("2026-12-07"));
    }

    @Test public void rollingWeekPreservesEarlierWorkAndResumesSameWeekday() {
        LocalDate today=day("2026-12-09"), thursday=today.plusDays(1);
        JokerCalendar c=JokerCalendar.empty(5).reserveRemaining(thursday,today);
        for(int i=0;i<3;i++)assertFalse(c.isJoker(day("2026-12-07").plusDays(i)));
        for(int i=0;i<7;i++)assertTrue(c.isJoker(thursday.plusDays(i)));
        assertFalse(c.isJoker(thursday.plusDays(7)));
        assertEquals(4,c.remaining(2026));
        assertSame(c,c.reserve(today,today));
        assertSame(c,c.reserveRemaining(today,today));
        assertEquals(c.reservations(),JokerCalendar.decode(c.encode()).reservations());
        assertEquals("3|5|2026-12-07,2026-12-10,2026-12-16",c.encode());
    }

    @Test public void partialStartTodayAndMixedReservationsRoundTrip() {
        LocalDate today=day("2026-12-09");
        JokerCalendar c=JokerCalendar.empty(5).reserveRemaining(today,today)
            .reserve(today.plusWeeks(2),today);
        assertFalse(c.isJoker(today.minusDays(1)));
        assertTrue(c.isJoker(today));
        assertFalse(c.isJoker(today.plusWeeks(2).minusDays(2)));
        assertTrue(c.isJoker(today.plusWeeks(2).plusDays(6)));
        assertEquals(3,c.remaining(2026));
        assertEquals(c.encode(),JokerCalendar.decode(c.encode()).encode());
    }

    @Test public void rollingWednesdayToTuesdayAndNextWednesdayResumes(){
        LocalDate wed=day("2026-12-09");
        JokerCalendar c=JokerCalendar.empty(5).reserveRemaining(wed,wed);
        for(int i=0;i<7;i++)assertTrue(c.isJoker(wed.plusDays(i)));
        assertFalse(c.isJoker(wed.minusDays(1)));
        assertFalse(c.isJoker(wed.plusWeeks(1)));
        assertEquals(4,c.remaining(2026));
        assertEquals(c.encode(),JokerCalendar.decode(c.encode()).encode());
        JokerCalendar next=c.reserveRemaining(wed.plusWeeks(1),wed.plusWeeks(1));
        assertEquals(3,next.remaining(2026));
        assertTrue(next.isJoker(wed.plusDays(13)));
        assertFalse(next.isJoker(wed.plusDays(14)));
    }
    @Test(expected=IllegalArgumentException.class)
    public void overlappingNextCivilWeekRejected(){
        LocalDate wed=day("2026-12-09");
        JokerCalendar.empty(5).reserveRemaining(wed,wed).reserve(JokerCalendar.monday(wed).plusWeeks(1),wed);
    }
    @Test public void rollingNewYearCountsOnlyInStartingIsoYear(){
        LocalDate start=day("2026-12-31");
        JokerCalendar c=JokerCalendar.empty(5).reserveRemaining(start,start);
        for(int i=0;i<7;i++)assertTrue(c.isJoker(start.plusDays(i)));
        assertFalse(c.isJoker(day("2027-01-07")));
        assertEquals(4,c.remaining(2026));
        assertEquals(5,c.remaining(2027));
        JokerCalendar restored=JokerCalendar.decode(c.encode());
        assertEquals(c.encode(),restored.encode());
        assertTrue(restored.isJoker(day("2027-01-06")));
    }
    @Test public void legacyPartialDatesUnchanged(){
        JokerCalendar c=JokerCalendar.decode("2|5|2026-12-07,2026-12-09");
        assertTrue(c.isJoker(day("2026-12-12")));
        assertFalse(c.isJoker(day("2026-12-13")));
        assertEquals(4,c.remaining(2026));
    }

    @Test(expected=IllegalArgumentException.class)
    public void partialCannotRewritePastDay() {
        LocalDate today=day("2026-12-09");
        JokerCalendar.empty(5).reserveRemaining(today.minusDays(1),today);
    }

    @Test(expected=IllegalArgumentException.class)
    public void partialCannotStartSunday() {
        LocalDate sunday=day("2026-12-13");
        JokerCalendar.empty(5).reserveRemaining(sunday,sunday);
    }

    @Test(expected=IllegalArgumentException.class)
    public void partialCannotCrossWeekBoundary() {
        LocalDate today=day("2026-12-09");
        JokerCalendar.empty(5).reserveRemaining(day("2026-12-14"),today);
    }

    @Test public void consecutiveWeeksAndIsoYear53() {
        LocalDate today = day("2026-12-07");
        JokerCalendar c = JokerCalendar.empty(5)
                .reserve(day("2026-12-28"), today).reserve(day("2027-01-04"), today);
        assertTrue(c.isJoker(day("2027-01-01")));
        assertTrue(c.isJoker(day("2027-01-09")));
        assertTrue(c.isJoker(day("2027-01-03")));
        assertTrue(c.isJoker(day("2027-01-10")));
        assertFalse(c.isJoker(day("2027-01-11")));
        assertEquals(1, c.reserved(2026));
        assertEquals(1, c.reserved(2027));
    }

    @Test public void futureCancellationRestoresQuota() {
        LocalDate today = day("2026-12-07");
        LocalDate future = today.plusWeeks(1);
        JokerCalendar c = JokerCalendar.empty(5).reserve(future, today);
        assertEquals(4, c.remaining(2026));
        assertEquals(5, c.cancel(future, today).remaining(2026));
    }

    @Test(expected = IllegalArgumentException.class)
    public void startedWeekCannotBeCancelled() {
        LocalDate today = day("2026-12-07");
        JokerCalendar.empty(5).reserve(today, today).cancel(today, today);
    }

    @Test(expected = IllegalStateException.class)
    public void quotaCannotBeExceeded() {
        LocalDate today = day("2026-12-07");
        JokerCalendar.empty(1).reserve(today, today).reserve(today.plusWeeks(1), today);
    }

    @Test(expected = IllegalArgumentException.class)
    public void pastReservationRejected() {
        LocalDate today = day("2026-12-07");
        JokerCalendar.empty(5).reserve(today.minusWeeks(1), today);
    }

    @Test public void roundTripAndLegacyDefault() {
        LocalDate today = day("2026-12-09");
        JokerCalendar c = JokerCalendar.empty(5).reserve(today, today)
                .reserve(today.plusWeeks(2), today);
        assertEquals(c.encode(), JokerCalendar.decode(c.encode()).encode());
        assertEquals(c.reservations(), JokerCalendar.decode(c.encode()).reservations());
        assertEquals(5, JokerCalendar.decode(null).remaining(2026));
        assertFalse(JokerCalendar.decode("").isJoker(today));
    }

    @Test public void existingMidweekReservationMigratesWithoutExtraQuota() {
        JokerCalendar c=JokerCalendar.decode("1|5|2026-12-07,2026-12-09");
        assertTrue(c.isJoker(day("2026-12-07")));
        assertTrue(c.isJoker(day("2026-12-12")));
        assertFalse(c.isJoker(day("2026-12-13")));
        assertEquals(4,c.remaining(2026));
        assertEquals("1|5|2026-12-07,2026-12-07",c.encode());
    }

    @Test(expected = IllegalArgumentException.class)
    public void duplicateRecordsRejected() {
        JokerCalendar.decode("1|5|2026-12-07,2026-12-07|2026-12-07,2026-12-08");
    }

    @Test(expected = IllegalArgumentException.class)
    public void malformedEffectiveDateRejected() {
        JokerCalendar.decode("1|5|2026-12-07,2026-12-14");
    }

    @Test(expected = IllegalArgumentException.class)
    public void loweringQuotaCannotEraseReservations() {
        LocalDate today = day("2026-12-07");
        JokerCalendar.empty(5).reserve(today, today).withQuota(0);
    }

    @Test public void simulationDoesNotCountJokerDaysAsNormal() {
        LocalDate start = day("2027-01-04");
        JokerCalendar c = JokerCalendar.empty(5);
        for (int i = 0; i < 5; i++) c = c.reserve(start.plusWeeks(i * 4L), start);
        for (int days : new int[]{180, 365, 548}) {
            int normal = 0, joker = 0;
            for (int i = 0; i < days; i++) {
                if (c.isJoker(start.plusDays(i))) joker++; else normal++;
            }
            assertEquals(35, joker);
            assertEquals(days - 35, normal);
        }
    }
}
