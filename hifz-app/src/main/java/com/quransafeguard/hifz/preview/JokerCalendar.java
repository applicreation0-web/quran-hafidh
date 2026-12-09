package com.quransafeguard.hifz.preview;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.time.temporal.WeekFields;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Immutable Joker calendar. No learning cursor, receipt or acquisition is mutated here.
 * Keys are ISO Mondays; each reservation covers its explicit start through Saturday.
 * Full-week reservations start Monday; partial reservations preserve preceding dates.
 * Completed receipts and acquisitions are never mutated.
 * A started week cannot be cancelled; a future reservation can be cancelled.
 */
final class JokerCalendar {
    static final int DEFAULT_QUOTA = 5;
    private final int quota;
    private final Map<LocalDate, LocalDate> weeks;

    private JokerCalendar(int quota, Map<LocalDate, LocalDate> entries) {
        if (quota < 0 || quota > 53) throw new IllegalArgumentException("Invalid Joker quota");
        TreeMap<LocalDate, LocalDate> copy = new TreeMap<>();
        Map<Integer, Integer> counts = new TreeMap<>();
        for (Map.Entry<LocalDate, LocalDate> entry : entries.entrySet()) {
            LocalDate week = Objects.requireNonNull(entry.getKey());
            LocalDate start = Objects.requireNonNull(entry.getValue());
            if (!week.equals(monday(week)) || start.isBefore(week)
                    || start.isAfter(week.plusDays(5)))
                throw new IllegalArgumentException("Invalid Joker week");
            copy.put(week, start);
            int year = isoYear(week);
            int count = counts.getOrDefault(year, 0) + 1;
            if (count > quota) throw new IllegalArgumentException("Joker quota exceeded");
            counts.put(year, count);
        }
        this.quota = quota;
        this.weeks = Collections.unmodifiableMap(copy);
    }

    static JokerCalendar empty(int quota) {
        return new JokerCalendar(quota, Collections.emptyMap());
    }

    static LocalDate monday(LocalDate date) {
        return Objects.requireNonNull(date).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    static int isoYear(LocalDate date) {
        return date.get(WeekFields.ISO.weekBasedYear());
    }

    int quota() { return quota; }

    Map<LocalDate, LocalDate> reservations() { return weeks; }

    int reserved(int year) {
        int count = 0;
        for (LocalDate week : weeks.keySet()) if (isoYear(week) == year) count++;
        return count;
    }

    int remaining(int year) { return quota - reserved(year); }

    boolean isJoker(LocalDate date) {
        LocalDate start = weeks.get(monday(date));
        return start != null && !date.isBefore(start) && date.getDayOfWeek() != DayOfWeek.SUNDAY;
    }

    JokerCalendar reserve(LocalDate selectedDate, LocalDate today) {
        return reserveFrom(monday(selectedDate), today, true);
    }

    /** Explicit rest-of-week choice: no retroactivity, no Sunday start. */
    JokerCalendar reserveRemaining(LocalDate start, LocalDate today) {
        Objects.requireNonNull(start);
        Objects.requireNonNull(today);
        if (start.isBefore(today) || !monday(start).equals(monday(today)))
            throw new IllegalArgumentException("Start must be in the remaining current week");
        return reserveFrom(start, today, false);
    }

    private JokerCalendar reserveFrom(LocalDate start, LocalDate today, boolean fullWeek) {
        Objects.requireNonNull(today);
        LocalDate week = monday(start);
        if (start.getDayOfWeek() == DayOfWeek.SUNDAY)
            throw new IllegalArgumentException("Sunday is not a Joker day");
        LocalDate currentWeek = monday(today);
        if (week.isBefore(currentWeek)) throw new IllegalArgumentException("Past Joker week");
        if (weeks.containsKey(week)) return this;
        if (remaining(isoYear(week)) == 0) throw new IllegalStateException("Joker quota exhausted");
        Map<LocalDate, LocalDate> next = new TreeMap<>(weeks);
        next.put(week, fullWeek ? week : start);
        return new JokerCalendar(quota, next);
    }

    JokerCalendar cancel(LocalDate selectedDate, LocalDate today) {
        LocalDate week = monday(selectedDate);
        if (!week.isAfter(monday(today))) throw new IllegalArgumentException("Started Joker week");
        if (!weeks.containsKey(week)) return this;
        Map<LocalDate, LocalDate> next = new TreeMap<>(weeks);
        next.remove(week);
        return new JokerCalendar(quota, next);
    }

    JokerCalendar withQuota(int newQuota) {
        return new JokerCalendar(newQuota, weeks);
    }

    // Versioned deterministic representation for an additive preference/backup field.
    // Invalid or duplicate records are rejected atomically, never silently discarded.
    String encode() {
        boolean partial = weeks.entrySet().stream().anyMatch(e -> !e.getKey().equals(e.getValue()));
        StringBuilder out = new StringBuilder(partial ? "2|" : "1|").append(quota);
        for (Map.Entry<LocalDate, LocalDate> entry : weeks.entrySet())
            out.append('|').append(entry.getKey()).append(',').append(entry.getValue());
        return out.toString();
    }

    static JokerCalendar decode(String raw) {
        if (raw == null || raw.isEmpty()) return empty(DEFAULT_QUOTA);
        String[] parts = raw.split("\\|", -1);
        if (parts.length < 2 || !("1".equals(parts[0]) || "2".equals(parts[0])))
            throw new IllegalArgumentException("Invalid Joker calendar version");
        int quota = Integer.parseInt(parts[1]);
        Map<LocalDate, LocalDate> entries = new TreeMap<>();
        for (int i = 2; i < parts.length; i++) {
            String[] pair = parts[i].split(",", -1);
            if (pair.length != 2) throw new IllegalArgumentException("Invalid Joker record");
            LocalDate week = LocalDate.parse(pair[0]);
            LocalDate start = LocalDate.parse(pair[1]);
            // V1 always represented a full week in the shipped retroactive contract.
            // Preserve that behavior for historical backups; V2 stores explicit starts.
            if (!week.equals(monday(week)) || start.isBefore(week) || start.isAfter(week.plusDays(6)))
                throw new IllegalArgumentException("Invalid Joker record dates");
            if (entries.put(week, "1".equals(parts[0]) ? week : start) != null)
                throw new IllegalArgumentException("Duplicate Joker week");
        }
        return new JokerCalendar(quota, entries);
    }
}
