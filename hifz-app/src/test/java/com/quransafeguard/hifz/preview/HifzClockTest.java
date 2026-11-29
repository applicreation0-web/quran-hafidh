package com.quransafeguard.hifz.preview;

import org.junit.After;
import org.junit.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.junit.Assert.assertEquals;

public final class HifzClockTest {
    @After public void reset() { HifzClock.resetClockForTests(); }

    @Test public void fixedClockMakesDateDependentFlowsDeterministicAcrossMidnight() {
        HifzClock.setClockForTests(Clock.fixed(
            Instant.parse("2026-09-13T23:30:00Z"), ZoneId.of("Europe/London")));
        assertEquals(LocalDate.of(2026, 9, 14), HifzClock.today());
    }

    @Test public void aSystemZoneChangeAppliesWithoutRestartingTheClock() {
        java.util.TimeZone saved = java.util.TimeZone.getDefault();
        try {
            for (String zone : new String[]{"Pacific/Kiritimati","Etc/GMT+12"}) {
                java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(zone));
                LocalDate before = LocalDate.now();
                LocalDate appDay = HifzClock.today();
                LocalDate after = LocalDate.now();
                org.junit.Assert.assertTrue(zone, appDay.equals(before) || appDay.equals(after));
            }
        } finally {
            java.util.TimeZone.setDefault(saved);
        }
    }

    @Test public void repeatedAndSkippedClockHoursKeepTheirLocalCalendarDate() {
        ZoneId london = ZoneId.of("Europe/London");
        for (String value : new String[]{"2026-03-29T00:59:00Z","2026-03-29T01:01:00Z"}) {
            HifzClock.setClockForTests(Clock.fixed(Instant.parse(value),london));
            assertEquals(LocalDate.of(2026,3,29),HifzClock.today());
        }
        for (String value : new String[]{"2026-10-25T00:59:00Z","2026-10-25T01:01:00Z"}) {
            HifzClock.setClockForTests(Clock.fixed(Instant.parse(value),london));
            assertEquals(LocalDate.of(2026,10,25),HifzClock.today());
        }
    }
}
