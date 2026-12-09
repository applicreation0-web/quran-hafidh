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
 * Keys are ISO Mondays of the reservation start. New rolling reservations cover
 * seven consecutive days; legacy reservations keep their original end date.
 * Completed receipts and acquisitions are never mutated.
 * A started week cannot be cancelled; a future reservation can be cancelled.
 */
final class JokerCalendar {
    static final int DEFAULT_QUOTA = 5;
    private final int quota;
    private final Map<LocalDate, LocalDate> weeks;
    private final Map<LocalDate, LocalDate> ends;

    private JokerCalendar(int quota, Map<LocalDate, LocalDate> entries, Map<LocalDate, LocalDate> endDates) {
        if (quota < 0 || quota > 53) throw new IllegalArgumentException("Invalid Joker quota");
        TreeMap<LocalDate, LocalDate> copy = new TreeMap<>();
        Map<Integer, Integer> counts = new TreeMap<>();
        TreeMap<LocalDate, LocalDate> endCopy = new TreeMap<>();
        if(!entries.keySet().equals(endDates.keySet()))throw new IllegalArgumentException("Missing Joker end");
        for (Map.Entry<LocalDate, LocalDate> entry : entries.entrySet()) {
            LocalDate week = Objects.requireNonNull(entry.getKey());
            LocalDate start = Objects.requireNonNull(entry.getValue());
            if (!week.equals(monday(week)) || start.isBefore(week)
                    || start.isAfter(week.plusDays(5)))
                throw new IllegalArgumentException("Invalid Joker week");
            LocalDate end=Objects.requireNonNull(endDates.get(week));
            if(!end.equals(week.plusDays(5))&&!end.equals(start.plusDays(6)))
                throw new IllegalArgumentException("Invalid Joker duration");
            copy.put(week, start);
            endCopy.put(week,end);
            int year = isoYear(week);
            int count = counts.getOrDefault(year, 0) + 1;
            if (count > quota) throw new IllegalArgumentException("Joker quota exceeded");
            counts.put(year, count);
        }
        LocalDate previousEnd=null;
        for(Map.Entry<LocalDate,LocalDate> entry:copy.entrySet()){
            if(previousEnd!=null&&!entry.getValue().isAfter(previousEnd))
                throw new IllegalArgumentException("Overlapping Joker intervals");
            previousEnd=endCopy.get(entry.getKey());
        }
        this.quota = quota;
        this.weeks = Collections.unmodifiableMap(copy);
        this.ends = Collections.unmodifiableMap(endCopy);
    }

    static JokerCalendar empty(int quota) {
        return new JokerCalendar(quota, Collections.emptyMap(), Collections.emptyMap());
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

    LocalDate endForWeek(LocalDate week){return ends.get(week);}

    LocalDate activeStart(LocalDate date){
        for(Map.Entry<LocalDate,LocalDate> e:weeks.entrySet())
            if(!date.isBefore(e.getValue())&&!date.isAfter(ends.get(e.getKey())))return e.getValue();
        return null;
    }

    boolean isJoker(LocalDate date) { return activeStart(date)!=null; }

    JokerCalendar reserve(LocalDate selectedDate, LocalDate today) {
        return reserveFrom(monday(selectedDate), today, true);
    }

    /** Explicit seven-day choice: no retroactivity; resume on the same weekday. */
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
        Map<LocalDate,LocalDate> nextEnds=new TreeMap<>(ends);
        nextEnds.put(week,fullWeek?week.plusDays(5):start.plusDays(6));
        return new JokerCalendar(quota, next, nextEnds);
    }

    JokerCalendar cancel(LocalDate selectedDate, LocalDate today) {
        LocalDate week = monday(selectedDate);
        if (!week.isAfter(monday(today))) throw new IllegalArgumentException("Started Joker week");
        if (!weeks.containsKey(week)) return this;
        Map<LocalDate, LocalDate> next = new TreeMap<>(weeks);
        next.remove(week);
        Map<LocalDate,LocalDate> nextEnds=new TreeMap<>(ends);
        nextEnds.remove(week);
        return new JokerCalendar(quota, next, nextEnds);
    }

    JokerCalendar withQuota(int newQuota) {
        return new JokerCalendar(newQuota, weeks, ends);
    }

    // Versioned deterministic representation for an additive preference/backup field.
    // Invalid or duplicate records are rejected atomically, never silently discarded.
    String encode() {
        boolean rolling=weeks.keySet().stream().anyMatch(w->!ends.get(w).equals(w.plusDays(5)));
        boolean partial = weeks.entrySet().stream().anyMatch(e -> !e.getKey().equals(e.getValue()));
        StringBuilder out = new StringBuilder(rolling ? "3|" : partial ? "2|" : "1|").append(quota);
        for (Map.Entry<LocalDate, LocalDate> entry : weeks.entrySet()){
            out.append('|').append(entry.getKey()).append(',').append(entry.getValue());
            if(rolling)out.append(',').append(ends.get(entry.getKey()));
        }
        return out.toString();
    }

    static JokerCalendar decode(String raw) {
        if (raw == null || raw.isEmpty()) return empty(DEFAULT_QUOTA);
        String[] parts = raw.split("\\|", -1);
        if (parts.length < 2 || !("1".equals(parts[0]) || "2".equals(parts[0]) || "3".equals(parts[0])))
            throw new IllegalArgumentException("Invalid Joker calendar version");
        int quota = Integer.parseInt(parts[1]);
        Map<LocalDate, LocalDate> entries = new TreeMap<>();
        Map<LocalDate, LocalDate> endDates = new TreeMap<>();
        for (int i = 2; i < parts.length; i++) {
            String[] pair = parts[i].split(",", -1);
            if (pair.length != ("3".equals(parts[0])?3:2)) throw new IllegalArgumentException("Invalid Joker record");
            LocalDate week = LocalDate.parse(pair[0]);
            LocalDate start = LocalDate.parse(pair[1]);
            // V1 always represented a full week in the shipped retroactive contract.
            // Preserve that behavior for historical backups; V2 stores explicit starts.
            if (!week.equals(monday(week)) || start.isBefore(week) || start.isAfter(week.plusDays(6)))
                throw new IllegalArgumentException("Invalid Joker record dates");
            if (entries.put(week, "1".equals(parts[0]) ? week : start) != null)
                throw new IllegalArgumentException("Duplicate Joker week");
            endDates.put(week,"3".equals(parts[0])?LocalDate.parse(pair[2]):week.plusDays(5));
        }
        return new JokerCalendar(quota, entries,endDates);
    }
}
