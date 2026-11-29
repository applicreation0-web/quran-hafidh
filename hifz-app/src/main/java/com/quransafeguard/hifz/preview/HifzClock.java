package com.quransafeguard.hifz.preview;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Objects;

/** Single wall-clock boundary for every date-sensitive Hifz flow. */
final class HifzClock {
    private static volatile Clock testClock;

    private HifzClock() {}

    static LocalDate today() {
        Clock override = testClock;
        return override == null ? LocalDate.now() : LocalDate.now(override);
    }

    static void setClockForTests(Clock value) {
        testClock = Objects.requireNonNull(value, "clock");
    }

    static void resetClockForTests() {
        testClock = null;
    }
}
