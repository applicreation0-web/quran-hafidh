package com.quransafeguard.hifz.preview;

import android.content.Context;
import android.content.SharedPreferences;

import com.quransafeguard.hifz.core.CadenceAction;
import com.quransafeguard.hifz.core.EligibleCorpus;
import com.quransafeguard.hifz.core.HifzSchedule;
import com.quransafeguard.hifz.core.QuranCanon;
import com.quransafeguard.hifz.core.VerseRange;
import com.quransafeguard.hifz.core.VerseRef;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Versioned local persistence. Structured Hifz and free memorization are intentionally isolated. */
public final class HifzPrefs {
    public static final class RecentSabqi {
        public final int startLine;
        public final int endLine;
        public final LocalDate addedOn;
        public final int reviewStreak;

        RecentSabqi(int startLine, int endLine) {
            this(startLine, endLine, HifzClock.today(), 0);
        }

        RecentSabqi(int startLine, int endLine, LocalDate addedOn) {
            this(startLine, endLine, addedOn, 0);
        }

        RecentSabqi(int startLine, int endLine, LocalDate addedOn, int reviewStreak) {
            this.startLine = startLine;
            this.endLine = endLine;
            this.addedOn = addedOn == null ? HifzClock.today() : addedOn;
            this.reviewStreak = Math.max(0, reviewStreak);
        }

        @Override public String toString() { return startLine + "–" + endLine; }
    }


    private static final String NAME = "quran_hifz_preview_v1";
    private static final String LEGACY_GATES = "hifz_preview_session_gates";
    private static final String SABQI_END_FATH_DEFAULT_MIGRATION_V1 = "sabqiEndFathDefaultMigrationV1";
    private static final Object V6_STATE_LOCK = new Object();
    private static volatile String migrationFaultPointForTest;
    private final SharedPreferences p;
    private final Context geometryContext;
    private final GeometryRepository testGeometry;

    private static void maybeInterruptMigrationForTest(String point) {
        if (point != null && point.equals(migrationFaultPointForTest)) {
            throw new IllegalStateException("Injected Hifz migration interruption at " + point);
        }
    }

    static final String UNIVERSAL_LEARNING = "universalLearningRangesV1";
    static final String UNIVERSAL_LEARNING_INDEX = "universalLearningRangeIndexV1";
    static final String UNIVERSAL_DEEP = "universalItqanDeepV1";
    static final String UNIVERSAL_MAINTENANCE = "universalItqanMaintenanceV1";
    static final String UNIVERSAL_SETUP = "universalSetupPendingV1";
    static final String UNIVERSAL_REVIEW_MINUTES = "universalActiveReviewMinutesV1";
    static final String UNIVERSAL_SABQI_REPS = "universalSabqiRepetitionsV1";
    static final String UNIVERSAL_LEARNING_LINES = "universalLearningLinesPerSessionV1";
    static final String UNIVERSAL_LEARNING_WEEKS = "universalLearningWeekdaysV1";
    static final String UNIVERSAL_ITQAN_HISTORY = "universalItqanCalendarV1";

    public HifzPrefs(Context context) {
        this(context, false);
    }

    HifzPrefs(Context context, boolean startUniversalProfile) {
        geometryContext = context.getApplicationContext();
        testGeometry = null;
        p = context.getSharedPreferences(NAME, Context.MODE_PRIVATE);
        boolean firstInstall=p.getInt("schema",0)==0;
        ensureSchema(context, firstInstall && startUniversalProfile);
        migrateLegacyGates(context);
        ensureSevenDayProgramme(HifzClock.today(),firstInstall);
        activeReviewSlots().ensureProgramme(HifzClock.today());
    }

    /** JVM tests only: wraps an already-populated store as-is (no schema bootstrap, no legacy
     *  gate migration), so a test can reopen the same store to simulate a process restart. */
    HifzPrefs(SharedPreferences store) {
        this(store, null);
    }

    HifzPrefs(SharedPreferences store, GeometryRepository geometry) {
        if (store == null) throw new IllegalArgumentException("store required");
        p = store;
        geometryContext = null;
        testGeometry = geometry;
    }

    static HifzPrefs readOnly(Context context) {
        return new HifzPrefs(context.getSharedPreferences(NAME, Context.MODE_PRIVATE));
    }

    static final String JOKER_CALENDAR = "jokerCalendarV1";

    JokerCalendar jokerCalendar() { return JokerCalendar.decode(p.getString(JOKER_CALENDAR, "")); }

    boolean isJoker(LocalDate date) { return jokerCalendar().isJoker(date); }

    boolean reserveJoker(LocalDate date) {
        synchronized (V6_STATE_LOCK) {
            return p.edit().putString(JOKER_CALENDAR, jokerCalendar().reserve(date, HifzClock.today()).encode()).commit();
        }
    }

    boolean reserveRemainingJoker(LocalDate date) {
        synchronized (V6_STATE_LOCK) {
            return p.edit().putString(JOKER_CALENDAR, jokerCalendar().reserveRemaining(date, HifzClock.today()).encode()).commit();
        }
    }

    boolean cancelJoker(LocalDate date) {
        synchronized (V6_STATE_LOCK) {
            return p.edit().putString(JOKER_CALENDAR, jokerCalendar().cancel(date, HifzClock.today()).encode()).commit();
        }
    }

    boolean setJokerQuota(int quota) {
        synchronized (V6_STATE_LOCK) {
            return p.edit().putString(JOKER_CALENDAR, jokerCalendar().withQuota(quota).encode()).commit();
        }
    }

    String dailyLessonReceiptsJson() { return p.getString(DAILY_LESSON_RECEIPTS, "[]"); }

    int forecastItqanLine(GeometryRepository geometry) {
        String pinned = p.getString(ITQAN_PHYSICAL_NEXT, "");
        return pinned.isEmpty() ? geometry.firstLineIndex(itqanRotationState().cursor)
            : geometry.linesForExactIds(Collections.singletonList(pinned)).get(0).globalIndex;
    }

    ItqanFourSessionSnapshot forecastItqanSnapshot(GeometryRepository geometry) {
        return ItqanFourSessionStore.read(p, geometry);
    }

    ItqanFourSessionPolicy.Plan forecastNajmCarryover(GeometryRepository geometry, LocalDate today) {
        JSONObject proof = ItqanPhysicalProof11711.read(p);
        if (proof == null || !ItqanPhysicalProof11711.isNajmRemainderProof(proof)) return null;
        if (!today.isAfter(LocalDate.parse(proof.optString("date")))) return null;
        ItqanFourSessionPolicy.Plan plan = weeklyItqanCandidate(geometry, itqanRotationState());
        verifyNajmRemainderMigration(proof, plan, today);
        return plan;
    }

    boolean hasLegacyItqanForecastCheckpoint() {
        return legacyItqanCheckpoint() || p.contains(ItqanPhysicalProof11711.KEY);
    }

    boolean itqanClosedThisWeek(LocalDate today) {
        return weeklyItqanPageClosed(today.plusDays(1))
            && today.getDayOfWeek() != java.time.DayOfWeek.SUNDAY;
    }

    boolean hasItqanForecastCarryover(LocalDate today) {
        String weekly = p.getString(ItqanFourSessionStore.WEEKLY_DATE, "");
        if (!weekly.isEmpty()) return LocalDate.parse(weekly).isBefore(today);
        if (p.contains(ItqanPhysicalProof11711.KEY)) {
            JSONObject proof = ItqanPhysicalProof11711.read(p);
            return proof != null && LocalDate.parse(proof.optString("date")).isBefore(today);
        }
        return false;
    }

    LocalDate sabqiReportDate(LocalDate today) {
        String raw = p.getString(SABQI_LESSON_SNAPSHOT, "");
        if (raw.isEmpty()) return null;
        try {
            LocalDate date = LocalDate.parse(new JSONObject(raw).getString("date"));
            return date.isBefore(today) ? date : null;
        } catch (Exception incomplete) {
            return null;
        }
    }

    private GeometryRepository reviewGeometry() {
        return testGeometry != null ? testGeometry
            : geometryContext != null ? GeometryRepository.get(geometryContext) : null;
    }

    private void ensureSchema(Context context, boolean universalFirstInstall) {
        int schema = p.getInt("schema", 0);
        if (schema == 0) {
            SharedPreferences.Editor e = p.edit()
                .putInt("schema", PreviewConfig.SCHEMA_VERSION)
                .putString("programStartDate", HifzClock.today().toString())
                .putString("lowerBound", "2:1")
                .putString("promotedFrontier", "2:74")
                .putString("upperTailStart", "49:1")
                .putString("sabqiStart", "2:75")
                .putString("sabqiEnd", SabqiRoute.ROUTE_END.toString())
                .putBoolean(SABQI_END_FATH_DEFAULT_MIGRATION_V1, true)
                // First install: no fictitious acquired credit from a prefilled range.
                .putString("itqanRanges", "[]")
                .putBoolean("v6AcquiredBootstrapSeeded", true)
                .putString("promotedRanges", bootstrapReconstructionJson())
                .putString("unconsolidatedPromotedRanges", bootstrapReconstructionJson())
                .putString("legacyMurajaahPromotedRanges", "[]")
                .putString("forcedPromotedRanges", "[]")
                .putString("anchoringQueue", "[]")
                .putBoolean("anchoringQueueInitialized", false)
                .putInt("anchoringQueueIndex", 0)
                .putString("anchoringRetryAfterDate", "")
                .putString("hardAnchoringSurahs", "[]")
                .putInt("itqanBlockIndex", 0)
                .putString("itqanRotationStart", "49:1")
                .putString("itqanCursor", "49:1")
                .putString("murajaahCursor", "2:1")
                .putInt("sabqiLineCursor", -1)
                .putInt("sabqiRep", 0)
                .putInt("sabqiAssisted", 0)
                .putInt("itqanRep", 0)
                .putInt("itqanAssisted", 0)
                .putInt("itqanFinalReveals", 0)
                .putString("itqanUnitStart", "")
                .putString("itqanUnitEnd", "")
                .putString("recentSabqi", "[]")
                .putString("recentConsolidationActivatedOn", "")
                .putString("consolidationAttendanceDates", "[]")
                .putLong("sabqiElapsedMs", 0L)
                .putLong("itqanElapsedMs", 0L)
                .putLong("sabqi_today_reviewElapsedMs", 0L)
                .putLong("recent_sabqi_reviewElapsedMs", 0L)
                .putLong("murajaahElapsedMs", 0L)
                .putString("sabqiTodayReviewDate", "")
                .putInt("sabqiTodayReviewStartLine", -1)
                .putInt("sabqiTodayReviewEndLine", -1)
                .putString("lastSabqiTodayReviewDate", "")
                .putString("lastSabqiTodayReviewLabel", "")
                .putInt("recentSabqiReviewIndex", 0)
                .putString("lastRecentSabqiReviewDate", "")
                .putString("lastRecentSabqiReviewLabel", "")
                .putString("murajaahActualEnd", "")
                .putFloat("murajaahSecPerLine", (float) PreviewConfig.INITIAL_MURAJAAH_SECONDS_PER_LINE_WORKING)
                .putFloat("recentSecPerLine", (float) PreviewConfig.INITIAL_RECENT_SECONDS_PER_LINE_WORKING)
                .putBoolean("murajaahSpeedCalibrated", false)
                .putInt("murajaahSpeedSamples", 0)
                .putBoolean("recentSpeedCalibrated", false)
                .putInt("recentSpeedSamples", 0)
                .putBoolean("forceEink", false)
                .putString("lastSabqiDate", "")
                .putString("lastSabqiLabel", "")
                .putString("lastItqanDate", "")
                .putString("lastItqanLabel", "")
                .putString("lastItqanCreditStart", "")
                .putString("lastItqanCreditEnd", "")
                .putInt("lastItqanCreditBlockIndex", -1)
                .putString("lastMurajaahDate", "")
                .putString("lastMurajaahLabel", "")
                .putString("lastMurajaahCreditStart", "")
                .putString("lastMurajaahCreditEnd", "")
                .putString("v6LearnedLineIds", "[]")
                .putString("v6StabilizedLineIds", "[]")
                .putString("v6AcquiredCreditLineIds", "[]")
                .putString("v6LegacyPartialAcquiredLineIds", "[]")
                .putString("v6QuarantineLineIds", "[]")
                .putString("v6QuarantineLegacyLastReviewed", "{}")
                .putString("v6ActiveJ10LastReviewed", "{}")
                .putString("v6UnknownDueLineIds", "[]")
                .putString("v6LegacyImportedLineIds", "[]")
                .putString("v6LegacyOrphanJ10Dates", "{}");
            if (universalFirstInstall) {
                e.putBoolean(UNIVERSAL_SETUP, true)
                    .putString(UNIVERSAL_LEARNING, "[]")
                    .putString("promotedRanges", "[]")
                    .putString("unconsolidatedPromotedRanges", "[]")
                    .putString("roadmapMode", RoadmapMode.MANUAL.name());
            }
            if (!e.commit()) throw new IllegalStateException("Unable to initialize Hifz schema");
            return;
        }
        if (schema == 1) {
            migrateV1ToV2();
            schema = 2;
        }
        if (schema == 2) {
            migrateV2ToV3();
            schema = 3;
        }
        if (schema == 3) {
            migrateV3ToV4();
            schema = 4;
        }
        if (schema == 4) {
            migrateV4ToV5();
            schema = 5;
        }
        if (schema == 5) {
            synchronized (J10ReviewStore.LEGACY_STORE_LOCK) {
                migrateV5ToV6(context);
                schema = 6;
            }
        }
        if (schema != PreviewConfig.SCHEMA_VERSION) {
            throw new IllegalStateException("Unsupported Hifz preview schema: " + schema);
        }
        boolean repairV5 = p.contains("stableRecentLines")
            || !p.contains("consolidationAttendanceDates")
            || !p.contains("forcedPromotedRanges")
            || !p.contains("anchoringRetryAfterDate")
            || !p.contains("hardAnchoringSurahs")
            || !p.contains("itqanBlockIndex")
            || !p.contains("lastItqanCreditStart")
            || !p.contains("lastItqanCreditEnd")
            || !p.contains("lastItqanCreditBlockIndex")
            || !p.contains("lastMurajaahCreditStart")
            || !p.contains("lastMurajaahCreditEnd");
        if (repairV5) {
            SharedPreferences.Editor repair = p.edit().remove("stableRecentLines");
            if (!p.contains("consolidationAttendanceDates")) repair.putString("consolidationAttendanceDates", "[]");
            if (!p.contains("forcedPromotedRanges")) repair.putString("forcedPromotedRanges", "[]");
            if (!p.contains("anchoringRetryAfterDate")) repair.putString("anchoringRetryAfterDate", "");
            if (!p.contains("hardAnchoringSurahs")) repair.putString("hardAnchoringSurahs", "[]");
            if (!p.contains("itqanBlockIndex")) repair.putInt("itqanBlockIndex", 0);
            if (!p.contains("lastItqanCreditStart")) repair.putString("lastItqanCreditStart", "");
            if (!p.contains("lastItqanCreditEnd")) repair.putString("lastItqanCreditEnd", "");
            if (!p.contains("lastItqanCreditBlockIndex")) repair.putInt("lastItqanCreditBlockIndex", -1);
            if (!p.contains("lastMurajaahCreditStart")) repair.putString("lastMurajaahCreditStart", "");
            if (!p.contains("lastMurajaahCreditEnd")) repair.putString("lastMurajaahCreditEnd", "");
            if (!repair.commit()) throw new IllegalStateException("Unable to repair Hifz schema v5 optional state");
        }
        migrateLegacySabqiEndDefault();
    }

    /**
     * One-time default-only expansion for existing installations. The old default 2:286
     * would otherwise stop Apprentissage at Al-Baqara even though the canonical Sabqi
     * route continues through Al-Fath 48:29. Never move the physical cursor, change
     * a frozen lesson, credits, elapsed time, or a custom end other than the former default.
     * A durable latch prevents a later deliberate manual choice of 2:286 being overridden.
     */
    void migrateLegacySabqiEndDefault() {
        synchronized (V6_STATE_LOCK) {
            if (p.getBoolean(SABQI_END_FATH_DEFAULT_MIGRATION_V1, false)) return;
            SharedPreferences.Editor edit = p.edit();
            if (SabqiRoute.BAQARA_END.toString().equals(p.getString("sabqiEnd", ""))) {
                edit.putString("sabqiEnd", SabqiRoute.ROUTE_END.toString());
            }
            edit.putBoolean(SABQI_END_FATH_DEFAULT_MIGRATION_V1, true);
            if (!edit.commit()) throw new IllegalStateException("Unable to extend legacy Sabqi default end");
        }
    }

    private void migrateV5ToV6(Context context) {
        if (context == null) throw new IllegalStateException("Context required for schema v5 to v6 migration");

        boolean calibrated = p.getBoolean("murajaahSpeedCalibrated", false);
        double existing = p.getFloat("murajaahSecPerLine", 9.0f);
        double migrated = HifzV6Migration.migratedMaintenanceSecondsPerLine(existing, calibrated);

        GeometryRepository geometry = GeometryRepository.get(context);
        ArrayList<GeometryRepository.LineMeta> allLines = new ArrayList<>();
        for (int i = 0; i < geometry.lineCount(); i++) allLines.add(geometry.line(i));

        LinkedHashSet<String> pendingLineIds = new LinkedHashSet<>(
            CorpusLinePolicy.ownedLineIds(unconsolidatedPromotedRanges(), allLines));

        // V5 stored an unfinished promoted unit in both promotedRanges and
        // unconsolidatedPromotedRanges.  Treating all promotedRanges as stable
        // therefore manufactures a pending+stable contradiction and wrongly
        // quarantines ordinary unfinished work.  Explicit legacy Murajaah/Itqan
        // evidence remains stable; promoted material is stable only once it is
        // no longer part of the physical pending tail.
        ArrayList<VerseRange> explicitStableRanges = new ArrayList<>(itqanRanges());
        explicitStableRanges.addAll(legacyMurajaahPromotedRanges());
        LinkedHashSet<String> legacyStableLineIds = new LinkedHashSet<>(
            CorpusLinePolicy.ownedLineIds(explicitStableRanges, allLines));
        LinkedHashSet<String> settledPromotedLineIds = new LinkedHashSet<>(
            CorpusLinePolicy.ownedLineIds(promotedRanges(), allLines));
        settledPromotedLineIds.removeAll(pendingLineIds);
        legacyStableLineIds.addAll(settledPromotedLineIds);

        LinkedHashMap<String, Long> recentSabqiAddedOnEpochDays = new LinkedHashMap<>();
        try {
            JSONArray recent = new JSONArray(p.getString("recentSabqi", "[]"));
            for (int itemIndex = 0; itemIndex < recent.length(); itemIndex++) {
                JSONObject item = recent.getJSONObject(itemIndex);
                int startLine = Math.max(0, item.getInt("start"));
                int endLine = Math.min(geometry.lineCount() - 1, item.getInt("end"));
                LocalDate addedOn = safeDate(item.optString("addedOn", ""), null);
                for (int lineIndex = startLine; lineIndex <= endLine; lineIndex++) {
                    String lineId = geometry.line(lineIndex).id;
                    legacyStableLineIds.add(lineId);
                    if (addedOn != null) recentSabqiAddedOnEpochDays.put(lineId, addedOn.toEpochDay());
                }
            }
        } catch (Exception error) {
            throw new IllegalStateException("Corrupt recent Sabqi queue during schema v6 migration", error);
        }

        LinkedHashMap<String, Long> legacyJ10EpochDays = new LinkedHashMap<>();
        for (java.util.Map.Entry<String, LocalDate> entry : new J10ReviewStore(context).snapshot().entrySet()) {
            legacyJ10EpochDays.put(entry.getKey(), entry.getValue().toEpochDay());
        }

        LinkedHashSet<String> structurallyCompletedPendingLineIds = new LinkedHashSet<>();
        int completedBlocks = Math.max(0, p.getInt("itqanBlockIndex", 0));
        VerseRef unitStart = optionalRef("itqanUnitStart");
        VerseRef unitEnd = optionalRef("itqanUnitEnd");
        if (unitStart != null && unitEnd != null) {
            // A dated J10 review inside the still-active Stabilisation unit is
            // genuine contradictory evidence, unlike a date attached to an
            // unrelated pending range (which the classifier archives as orphan).
            for (String lineId : geometry.lineIdsForVerseRange(unitStart, unitEnd)) {
                if (pendingLineIds.contains(lineId) && legacyJ10EpochDays.containsKey(lineId)) {
                    legacyStableLineIds.add(lineId);
                }
            }
        }
        if (completedBlocks > 0 && unitStart != null && unitEnd != null) {
            List<VerseRef> unitVerses = geometry.versesForRange(unitStart, unitEnd);
            if (containsHardAnchoringSurah(hardAnchoringSurahs(), unitVerses)) {
                List<String> unitLines = geometry.lineIdsForVerseRange(unitStart, unitEnd);
                int[] segments = geometry.surahSegmentLineCounts(unitStart, unitEnd);
                int blockCount = PreviewConfig.fractionatedBlockCount(segments);
                for (int block = 0; block < Math.min(completedBlocks, blockCount); block++) {
                    int from = PreviewConfig.fractionatedBlockStart(segments, block);
                    int length = PreviewConfig.fractionatedBlockLength(segments, block);
                    int through = Math.min(unitLines.size(), from + length);
                    for (int lineIndex = Math.max(0, from); lineIndex < through; lineIndex++) {
                        String lineId = unitLines.get(lineIndex);
                        if (pendingLineIds.contains(lineId)) structurallyCompletedPendingLineIds.add(lineId);
                    }
                }
            }
        }

        HifzCorpusState state = HifzV6Migration.classify(new HifzV6Migration.Input(
            pendingLineIds,
            structurallyCompletedPendingLineIds,
            legacyStableLineIds,
            legacyJ10EpochDays,
            recentSabqiAddedOnEpochDays));

        LinkedHashSet<String> migratedLearned = new LinkedHashSet<>(state.toAnchorLineIds());
        LinkedHashSet<String> migratedStabilized = new LinkedHashSet<>();
        LinkedHashSet<String> migratedAcquired = new LinkedHashSet<>(state.acquiredCreditLineIds());
        LinkedHashSet<String> migratedLegacyPartial = new LinkedHashSet<>(state.legacyPartialAcquiredLineIds());
        LinkedHashSet<String> migratedQuarantine = new LinkedHashSet<>(state.quarantineLineIds());
        LinkedHashMap<String, Long> migratedQuarantineDates = new LinkedHashMap<>(state.quarantineLegacyLastReviewed());
        LinkedHashMap<String, Long> migratedActiveDates = new LinkedHashMap<>(state.activeLastReviewedEpochDays());
        LinkedHashSet<String> migratedUnknownDue = new LinkedHashSet<>(state.unknownDueLineIds());
        LinkedHashSet<String> migratedImported = new LinkedHashSet<>(state.legacyImportedLineIds());
        LinkedHashMap<String, Long> migratedOrphanDates = new LinkedHashMap<>(state.legacyOrphanDates());

        for (String lineId : structurallyCompletedPendingLineIds) {
            Long historicalDate = migratedActiveDates.remove(lineId);
            Long quarantineDate = migratedQuarantineDates.remove(lineId);
            if (historicalDate == null) historicalDate = quarantineDate;
            if (historicalDate != null) migratedOrphanDates.put(lineId, historicalDate);
            migratedLearned.remove(lineId);
            migratedAcquired.remove(lineId);
            migratedLegacyPartial.remove(lineId);
            migratedQuarantine.remove(lineId);
            migratedUnknownDue.remove(lineId);
            migratedImported.remove(lineId);
            migratedStabilized.add(lineId);
        }

        boolean openLegacyStabilization = unitStart != null && unitEnd != null && (
            completedBlocks > 0
                || p.getInt("itqanRep", 0) > 0
                || p.getInt("itqanAssisted", 0) > 0
                || p.getInt("itqanFinalReveals", 0) > 0
                || p.getLong("itqanElapsedMs", 0L) > 0L);
        int migratedBlockIndex = openLegacyStabilization
            ? migratedPhysicalBlockIndex(geometry, unitStart, unitEnd, migratedStabilized)
            : Math.max(0, p.getInt("itqanBlockIndex", 0));
        boolean preserveOpenLegacyProgress = openLegacyStabilization
            && compatibleLegacyOpenStabilization(geometry, unitStart, unitEnd, completedBlocks, hardAnchoringSurahs());

        maybeInterruptMigrationForTest("BEFORE_MAIN_COMMIT");

        SharedPreferences.Editor e = p.edit()
            .putString("v6LearnedLineIds", lineIdsJson(migratedLearned))
            .putString("v6StabilizedLineIds", lineIdsJson(migratedStabilized))
            .putString("v6AcquiredCreditLineIds", lineIdsJson(migratedAcquired))
            .putString("v6LegacyPartialAcquiredLineIds", lineIdsJson(migratedLegacyPartial))
            .putString("v6QuarantineLineIds", lineIdsJson(migratedQuarantine))
            .putString("v6QuarantineLegacyLastReviewed", epochDayMapJson(migratedQuarantineDates))
            .putString("v6ActiveJ10LastReviewed", epochDayMapJson(migratedActiveDates))
            .putString("v6UnknownDueLineIds", lineIdsJson(migratedUnknownDue))
            .putString("v6LegacyImportedLineIds", lineIdsJson(migratedImported))
            .putString("v6LegacyOrphanJ10Dates", epochDayMapJson(migratedOrphanDates))
            .putFloat("murajaahSecPerLine", (float) migrated)
            .putInt("schema", 6);
        if (openLegacyStabilization) {
            e.putInt("itqanBlockIndex", migratedBlockIndex);
            if (!preserveOpenLegacyProgress) {
                e.putInt("itqanRep", 0)
                    .putInt("itqanAssisted", 0)
                    .putInt("itqanFinalReveals", 0)
                    .putLong("itqanElapsedMs", 0L);
            }
        }
        if (!e.commit()) {
            throw new IllegalStateException("Unable to migrate Hifz schema v5 to v6");
        }

        maybeInterruptMigrationForTest("AFTER_MAIN_COMMIT");

        if (p.getInt("schema", -1) != 6
                || !p.contains("v6LearnedLineIds")
                || !p.contains("v6AcquiredCreditLineIds")
                || !p.contains("v6ActiveJ10LastReviewed")) {
            throw new IllegalStateException("Incomplete Hifz schema v6 migration commit");
        }
    }

    private static boolean compatibleLegacyOpenStabilization(
            GeometryRepository geometry,
            VerseRef start,
            VerseRef endInclusive,
            int completedBlocks,
            List<Integer> hardSurahs) {
        if (geometry == null || start == null || endInclusive == null || completedBlocks != 0) return false;
        try {
            if (geometry.pageForVerse(start) != geometry.pageForVerse(endInclusive)) return false;
            List<String> owned = CorpusLinePolicy.ownedLineIdsForRangeOnPage(start, endInclusive, geometry);
            if (owned.isEmpty()) return false;
            List<StabilizationHalfPagePolicy.Unit> newPlan = StabilizationHalfPagePolicy.planPage(
                geometry.linesForExactIds(owned));
            if (newPlan.size() != 1) return false;
            List<VerseRef> legacyVerses = geometry.versesForRange(start, endInclusive);
            if (containsHardAnchoringSurah(hardSurahs, legacyVerses)) {
                int[] segments = geometry.surahSegmentLineCounts(start, endInclusive);
                if (PreviewConfig.fractionatedBlockCount(segments) > 1) return false;
            }
            return true;
        } catch (RuntimeException incompatible) {
            return false;
        }
    }

    private static int migratedPhysicalBlockIndex(
            GeometryRepository geometry,
            VerseRef start,
            VerseRef endInclusive,
            java.util.Set<String> stabilizedLineIds) {
        try {
            if (geometry.pageForVerse(start) != geometry.pageForVerse(endInclusive)) return 0;
            List<String> owned = CorpusLinePolicy.ownedLineIdsForRangeOnPage(start, endInclusive, geometry);
            List<StabilizationHalfPagePolicy.Unit> planned = StabilizationHalfPagePolicy.planPage(
                geometry.linesForExactIds(owned));
            for (int i = 0; i < planned.size(); i++) {
                if (!stabilizedLineIds.containsAll(planned.get(i).lineIds)) return i;
            }
            return 0;
        } catch (RuntimeException incompatibleLegacyUnit) {
            return 0;
        }
    }

    public enum ProgressState {
        NONE,
        LEARNED,
        STABILIZED,
        ACQUIRED
    }

    public enum ProgressAction {
        LEARNING,
        STABILIZATION,
        CONSOLIDATION,
        REVIEW
    }

    public enum ProgressEvent {
        LEARNING_COMPLETED,
        STABILIZATION_COMPLETED,
        CONSOLIDATION_COMPLETED
    }

    /**
     * Read-only snapshot of every line's real-time schema6 progression state, keyed by line id —
     * the exact same three sets every session-completion method already updates (learning,
     * Stabilisation, Consolidation/Renforcement, and the tiny-Itqan-fragment fast path alike), so a
     * caller reading these directly (ProgressMapActivity) can never show a status the app's own
     * session logic would contradict. A line absent from all three is simply NONE — "pas commencé".
     */
    public static final class ProgressionSnapshot {
        public final Set<String> learned;
        public final Set<String> stabilized;
        public final Set<String> acquired;
        private ProgressionSnapshot(Set<String> learned, Set<String> stabilized, Set<String> acquired) {
            this.learned = learned;
            this.stabilized = stabilized;
            this.acquired = acquired;
        }
    }

    public ProgressionSnapshot progressionSnapshotV6() {
        synchronized (V6_STATE_LOCK) {
            requireSchema6ProgressionState();
            return new ProgressionSnapshot(
                Collections.unmodifiableSet(v6LineIdSet("v6LearnedLineIds")),
                Collections.unmodifiableSet(v6LineIdSet("v6StabilizedLineIds")),
                Collections.unmodifiableSet(v6LineIdSet("v6AcquiredCreditLineIds")));
        }
    }

    void transitionV6Lines(List<String> lineIds, ProgressEvent event) {
        if (lineIds == null || lineIds.isEmpty()) throw new IllegalArgumentException("lineIds required");
        if (event == null) throw new IllegalArgumentException("event required");

        LinkedHashSet<String> batch = new LinkedHashSet<>();
        for (String lineId : lineIds) {
            if (lineId == null || lineId.isEmpty()) throw new IllegalArgumentException("lineId required");
            batch.add(lineId);
        }
        if (batch.isEmpty()) throw new IllegalArgumentException("lineIds required");

        synchronized (V6_STATE_LOCK) {
            requireSchema6ProgressionState();
            LinkedHashSet<String> learned = v6LineIdSet("v6LearnedLineIds");
            LinkedHashSet<String> stabilized = v6LineIdSet("v6StabilizedLineIds");
            LinkedHashSet<String> acquired = v6LineIdSet("v6AcquiredCreditLineIds");
            LinkedHashSet<String> quarantine = v6LineIdSet("v6QuarantineLineIds");
            LinkedHashSet<String> legacyPartial = v6LineIdSet("v6LegacyPartialAcquiredLineIds");

            int targetOrdinal = progressionTargetOrdinal(event);
            LinkedHashMap<String, ProgressState> before = new LinkedHashMap<>();
            boolean changed = false;

            for (String lineId : batch) {
                if (quarantine.contains(lineId) || legacyPartial.contains(lineId)) {
                    throw new IllegalStateException("Unresolved schema6 progression state for line " + lineId);
                }
                ProgressState current = progressStateFromSets(lineId, learned, stabilized, acquired);
                before.put(lineId, current);
                int currentOrdinal = progressionOrdinal(current);
                if (currentOrdinal < targetOrdinal - 1) {
                    throw new IllegalStateException(
                        "Cannot skip schema6 progression stage for line " + lineId
                            + ": state=" + current + " event=" + event);
                }
                if (currentOrdinal == targetOrdinal - 1) changed = true;
            }

            if (!changed) return;

            for (String lineId : batch) {
                ProgressState current = before.get(lineId);
                if (progressionOrdinal(current) != targetOrdinal - 1) continue;
                learned.remove(lineId);
                stabilized.remove(lineId);
                acquired.remove(lineId);
                switch (event) {
                    case LEARNING_COMPLETED:
                        learned.add(lineId);
                        break;
                    case STABILIZATION_COMPLETED:
                        stabilized.add(lineId);
                        break;
                    case CONSOLIDATION_COMPLETED:
                        acquired.add(lineId);
                        break;
                    default:
                        throw new IllegalStateException("Unsupported schema6 progression event: " + event);
                }
            }

            SharedPreferences.Editor editor = p.edit()
                .putString("v6LearnedLineIds", lineIdsJson(learned))
                .putString("v6StabilizedLineIds", lineIdsJson(stabilized))
                .putString("v6AcquiredCreditLineIds", lineIdsJson(acquired));
            if (!editor.commit()) {
                throw new IllegalStateException("Unable to persist schema6 progression transition");
            }
        }
    }

    private void requireSchema6ProgressionState() {
        if (p.getInt("schema", -1) != 6) {
            throw new IllegalStateException("Schema 6 required for progression transitions");
        }
        requiredV6String("v6LearnedLineIds");
        requiredV6String("v6StabilizedLineIds");
        requiredV6String("v6AcquiredCreditLineIds");
        requiredV6String("v6QuarantineLineIds");
        requiredV6String("v6LegacyPartialAcquiredLineIds");
    }

    private static ProgressState progressStateFromSets(
            String lineId,
            LinkedHashSet<String> learned,
            LinkedHashSet<String> stabilized,
            LinkedHashSet<String> acquired) {
        boolean isLearned = learned.contains(lineId);
        boolean isStabilized = stabilized.contains(lineId);
        boolean isAcquired = acquired.contains(lineId);
        int memberships = (isLearned ? 1 : 0) + (isStabilized ? 1 : 0) + (isAcquired ? 1 : 0);
        if (memberships > 1) {
            throw new IllegalStateException("Overlapping schema6 progression states for line " + lineId);
        }
        if (isAcquired) return ProgressState.ACQUIRED;
        if (isStabilized) return ProgressState.STABILIZED;
        if (isLearned) return ProgressState.LEARNED;
        return ProgressState.NONE;
    }

    private static int progressionOrdinal(ProgressState state) {
        switch (state) {
            case NONE: return 0;
            case LEARNED: return 1;
            case STABILIZED: return 2;
            case ACQUIRED: return 3;
            default: throw new IllegalStateException("Unsupported schema6 progression state: " + state);
        }
    }

    private static int progressionTargetOrdinal(ProgressEvent event) {
        switch (event) {
            case LEARNING_COMPLETED: return 1;
            case STABILIZATION_COMPLETED: return 2;
            case CONSOLIDATION_COMPLETED: return 3;
            default: throw new IllegalStateException("Unsupported schema6 progression event: " + event);
        }
    }

    List<String> v6QuarantineLineIds() {
        synchronized (V6_STATE_LOCK) {
            requireSchema6ProgressionState();
            return Collections.unmodifiableList(new ArrayList<>(v6LineIdSet("v6QuarantineLineIds")));
        }
    }

    /**
     * Physical lines owned by unconsolidatedPromotedRanges ("à stabiliser") that haven't reached
     * Stabilized or Acquired yet — what Diagnostic's completion estimate divides by
     * PreviewConfig.STABILIZATION_WEEKLY_LINES to project an ETA.
     */
    int stabilizationLinesRemaining(GeometryRepository geometry) {
        synchronized (V6_STATE_LOCK) {
            requireSchema6ProgressionState();
            LinkedHashSet<String> stabilized = v6LineIdSet("v6StabilizedLineIds");
            LinkedHashSet<String> acquired = v6LineIdSet("v6AcquiredCreditLineIds");
            int remaining = 0;
            for (VerseRange range : unconsolidatedPromotedRanges()) {
                for (String lineId : CorpusLinePolicy.ownedLineIdsForRangeOnPage(
                        range.getStart(), range.getEndInclusive(), geometry)) {
                    if (!stabilized.contains(lineId) && !acquired.contains(lineId)) remaining++;
                }
            }
            return remaining;
        }
    }

    /**
     * Physical lines from the current Sabqi cursor to sabqiEnd, still to memorize. Bounded below
     * by sabqiStart, so anything printed before it is never counted as remaining — under the
     * default start of 2:75, that includes all of Al-Fatiha, which was never part of the
     * Apprentissage walk to begin with.
     */
    boolean universalProfile() { return p.contains(UNIVERSAL_LEARNING); }

    int universalLearningRangeIndex() { return p.getInt(UNIVERSAL_LEARNING_INDEX, 0); }

    boolean universalSetupPending() { return p.getBoolean(UNIVERSAL_SETUP, false); }

    UniversalLearningRoute universalLearningRoute(GeometryRepository geometry) {
        return UniversalLearningRoute.of(parseRangesAllowEmpty(UNIVERSAL_LEARNING), geometry);
    }

    boolean hasUniversalReviewMaterial() {
        List<VerseRange> ranges = baseActiveReviewRanges();
        return !ranges.isEmpty() || !withAcquiredReviewRanges(ranges, null).isEmpty();
    }

    boolean configureNewProfile(List<VerseRange> learning, List<VerseRange> declared,
            List<VerseRange> deepRanges, boolean deep, boolean maintenance, int days, GeometryRepository geometry) {
        return configureNewProfile(learning, declared, deepRanges, deep, maintenance, days,
            PreviewConfig.SABQI_LINES, geometry);
    }

    boolean configureNewProfile(List<VerseRange> learning, List<VerseRange> declared,
            List<VerseRange> deepRanges, boolean deep, boolean maintenance, int days, int linesPerLesson,
            GeometryRepository geometry) {
        synchronized (V6_STATE_LOCK) {
            if (!universalSetupPending()) return false;
            if (days < 0 || days > 6 - (deep ? 1 : 0) - (maintenance ? 1 : 0)
                    || !learning.isEmpty() && days == 0 || !validLearningVolume(linesPerLesson))
                throw new IllegalArgumentException("Invalid weekly cadence");
            validateV6ManualRanges(declared, learning);
            // A declared passage may also be assigned to deep consolidation. The
            // declaration and the results of the repetitions are separate evidence.
            validateV6ManualRanges(learning, deepRanges);
            if (learning.isEmpty() && declared.isEmpty() && deepRanges.isEmpty()
                    || deep && deepRanges.isEmpty() || maintenance && declared.isEmpty())
                throw new IllegalArgumentException("A study or review range is required");
            UniversalLearningRoute.of(learning, geometry);
            UniversalLearningRoute.of(deepRanges, geometry);
            List<VerseRange> ordered = sortRangesPreservingBoundaries(learning);
            SharedPreferences.Editor editor = p.edit()
                .putString(UNIVERSAL_LEARNING, rangesJson(learning))
                .putInt(UNIVERSAL_LEARNING_INDEX, 0)
                .putString("itqanRanges", rangesJson(sortRangesPreservingBoundaries(declared)))
                .putString("promotedRanges", rangesJson(sortRangesPreservingBoundaries(deepRanges)))
                .putString("unconsolidatedPromotedRanges", rangesJson(sortRangesPreservingBoundaries(deepRanges)))
                .putBoolean(UNIVERSAL_DEEP, deep)
                .putBoolean(UNIVERSAL_MAINTENANCE, maintenance)
                .putString(UNIVERSAL_ITQAN_HISTORY, new JSONArray().put(datedConfiguration(programStartDate(), "disciplines", itqanMask(deep, maintenance))).toString())
                .putInt(UNIVERSAL_LEARNING_LINES, linesPerLesson)
                .putInt("learningDaysPerWeek", days)
                .putString(WEEKLY_PROGRAM_HISTORY, new JSONArray()
                    .put(datedConfiguration(programStartDate(), "mode", WeeklyProgram.MANUAL_SEVEN.name())).toString())
                .remove(UNIVERSAL_SETUP);
            if (!ordered.isEmpty()) editor.putString("sabqiStart", ordered.get(0).getStart().toString())
                .putString("sabqiEnd", ordered.get(ordered.size()-1).getEndInclusive().toString());
            return editor.commit();
        }
    }

    private static JSONObject datedConfiguration(LocalDate start, String property, Object value) {
        java.util.Map<String,Object> record = new java.util.LinkedHashMap<>();
        record.put("from", start.toString());
        record.put(property, value);
        return new JSONObject(record);
    }

    List<VerseRange> configuredUniversalLearningRanges() {
        return parseRangesAllowEmpty(UNIVERSAL_LEARNING);
    }

    static boolean validLearningVolume(int lines) { return lines >= 1 && lines <= PreviewConfig.SABQI_LINES; }

    int learningLinesPerSession() {
        return universalProfile() ? p.getInt(UNIVERSAL_LEARNING_LINES, PreviewConfig.SABQI_LINES)
            : PreviewConfig.SABQI_LINES;
    }

    boolean setUniversalLearningLines(int lines) {
        if (!universalProfile() || !validLearningVolume(lines)) return false;
        return p.edit().putInt(UNIVERSAL_LEARNING_LINES, lines).commit();
    }

    GeometryRepository.FiveLineBlock forecastUniversalSabqiBlock(GeometryRepository geometry, int start, int endLimit) {
        if (start == sabqiLineCursor() && !p.getString(SABQI_LESSON_SNAPSHOT, "").isEmpty())
            return frozenSabqiBlock(geometry, endLimit);
        return configuredSabqiBlock(geometry, start, endLimit);
    }

    int forecastUniversalSabqiLessons(GeometryRepository geometry) {
        var route = universalLearningRoute(geometry);
        int index = universalLearningRangeIndex();
        int cursor = sabqiLineCursor();
        int lessons = 0;
        for (var span = route.at(index); span != null; span = route.at(++index)) {
            for (int line = Math.max(span.first,cursor); line <= span.last;) {
                var block = forecastUniversalSabqiBlock(geometry,line,span.last);
                line = block.endLineIndex + 1;
                lessons++;
            }
            cursor = -1;
        }
        return lessons;
    }

    private GeometryRepository.FiveLineBlock configuredSabqiBlock(
            GeometryRepository geometry, int start, int endLimit) {
        return geometry.fiveLineBlock(start, Math.min(endLimit, start + learningLinesPerSession() - 1));
    }

    boolean updateUniversalLearning(List<VerseRange> learning, GeometryRepository geometry) {
        synchronized (V6_STATE_LOCK) {
            if (!universalProfile() || universalSetupPending()) return false;
            List<VerseRange> old = configuredUniversalLearningRanges();
            if (old.equals(learning)) return true;
            if (sabqiRep() != 0 || !p.getString(SABQI_LESSON_SNAPSHOT, "").isEmpty()) return false;
            validateV6ManualRanges(itqanRanges(), learning);
            validateV6ManualRanges(unconsolidatedPromotedRanges(), learning);
            UniversalLearningRoute nextRoute = UniversalLearningRoute.of(learning, geometry);
            int index = universalLearningRangeIndex();
            UniversalLearningRoute.Span current = universalLearningRoute(geometry).at(index);
            boolean partiallyLearned = current != null && sabqiLineCursor() > current.first;
            int lockedPrefix = index + (partiallyLearned ? 1 : 0);
            if (learning.size() < lockedPrefix
                    || !old.subList(0, lockedPrefix).equals(learning.subList(0, lockedPrefix))) return false;
            SharedPreferences.Editor editor = p.edit().putString(UNIVERSAL_LEARNING, rangesJson(learning));
            if (!partiallyLearned) {
                UniversalLearningRoute.Span next = nextRoute.at(index);
                editor.putInt("sabqiLineCursor", next == null ? -1 : next.first);
            }
            List<VerseRange> bounds = sortRangesPreservingBoundaries(learning);
            if (!bounds.isEmpty()) editor.putString("sabqiStart", bounds.get(0).getStart().toString())
                .putString("sabqiEnd", bounds.get(bounds.size()-1).getEndInclusive().toString());
            return editor.commit();
        }
    }

    int sabqiLinesRemaining(GeometryRepository geometry) {
        if (universalProfile())
            return universalLearningRoute(geometry).remaining(universalLearningRangeIndex(), sabqiLineCursor());
        int first = geometry.firstLineIndex(sabqiStart());
        int last = geometry.lastLineIndex(sabqiEnd());
        int cursor = sabqiLineCursor();
        int from = cursor >= 0 ? Math.max(cursor, first) : first;
        return Math.max(0, last - from + 1);
    }

    void resolveV6Quarantine(
            String lineId,
            HifzV6Migration.QuarantineResolution resolution) {
        if (lineId == null || lineId.isEmpty()) throw new IllegalArgumentException("lineId required");
        if (resolution == null) throw new IllegalArgumentException("resolution required");

        synchronized (V6_STATE_LOCK) {
            if (p.getInt("schema", -1) != 6) {
                throw new IllegalStateException("Schema 6 required for persisted conflict resolution");
            }

            HifzCorpusState current = schema6CorpusState();
            HifzCorpusState resolved = HifzV6Migration.resolveQuarantine(current, lineId, resolution);
            String stabilized = requiredV6String("v6StabilizedLineIds");

            SharedPreferences.Editor e = p.edit()
                .putString("v6LearnedLineIds", lineIdsJson(resolved.toAnchorLineIds()))
                .putString("v6StabilizedLineIds", stabilized)
                .putString("v6AcquiredCreditLineIds", lineIdsJson(resolved.acquiredCreditLineIds()))
                .putString("v6LegacyPartialAcquiredLineIds", lineIdsJson(resolved.legacyPartialAcquiredLineIds()))
                .putString("v6QuarantineLineIds", lineIdsJson(resolved.quarantineLineIds()))
                .putString("v6QuarantineLegacyLastReviewed", epochDayMapJson(resolved.quarantineLegacyLastReviewed()))
                .putString("v6ActiveJ10LastReviewed", epochDayMapJson(resolved.activeLastReviewedEpochDays()))
                .putString("v6UnknownDueLineIds", lineIdsJson(resolved.unknownDueLineIds()))
                .putString("v6LegacyImportedLineIds", lineIdsJson(resolved.legacyImportedLineIds()))
                .putString("v6LegacyOrphanJ10Dates", epochDayMapJson(resolved.legacyOrphanDates()));
            if (!e.commit()) {
                throw new IllegalStateException("Unable to persist schema v6 conflict resolution");
            }
            if (p.getInt("schema", -1) != 6) {
                throw new IllegalStateException("Schema changed during persisted conflict resolution");
            }
        }
    }

    private HifzCorpusState schema6CorpusState() {
        return new HifzCorpusState(
            v6LineIdSet("v6LearnedLineIds"),
            v6LineIdSet("v6LegacyPartialAcquiredLineIds"),
            v6LineIdSet("v6QuarantineLineIds"),
            v6EpochDayMap("v6QuarantineLegacyLastReviewed"),
            v6EpochDayMap("v6ActiveJ10LastReviewed"),
            v6LineIdSet("v6UnknownDueLineIds"),
            v6LineIdSet("v6LegacyImportedLineIds"),
            v6EpochDayMap("v6LegacyOrphanJ10Dates"),
            v6LineIdSet("v6AcquiredCreditLineIds")
        );
    }

    private String requiredV6String(String key) {
        if (!p.contains(key)) throw new IllegalStateException("Missing schema v6 state: " + key);
        String raw = p.getString(key, null);
        if (raw == null) throw new IllegalStateException("Missing schema v6 state: " + key);
        return raw;
    }

    private LinkedHashSet<String> v6LineIdSet(String key) {
        try {
            JSONArray array = new JSONArray(requiredV6String(key));
            LinkedHashSet<String> result = new LinkedHashSet<>();
            for (int i = 0; i < array.length(); i++) result.add(array.getString(i));
            return result;
        } catch (Exception error) {
            throw new IllegalStateException("Corrupt schema v6 line state: " + key, error);
        }
    }

    private LinkedHashMap<String, Long> v6EpochDayMap(String key) {
        try {
            JSONObject object = new JSONObject(requiredV6String(key));
            LinkedHashMap<String, Long> result = new LinkedHashMap<>();
            java.util.Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                String lineId = keys.next();
                result.put(lineId, object.getLong(lineId));
            }
            return result;
        } catch (Exception error) {
            throw new IllegalStateException("Corrupt schema v6 date state: " + key, error);
        }
    }

    private static String lineIdsJson(Iterable<String> lineIds) {
        JSONArray array = new JSONArray();
        if (lineIds != null) for (String lineId : lineIds) array.put(lineId);
        return array.toString();
    }

    private static String epochDayMapJson(java.util.Map<String, Long> values) {
        JSONObject object = new JSONObject();
        try {
            if (values != null) {
                for (java.util.Map.Entry<String, Long> entry : values.entrySet()) {
                    object.put(entry.getKey(), entry.getValue());
                }
            }
        } catch (Exception error) {
            throw new IllegalStateException("Unable to serialize schema v6 J10 state", error);
        }
        return object.toString();
    }

    private void migrateV1ToV2() {
        VerseRef legacyFrontier = safeRef(p.getString("promotedFrontier", "2:74"), new VerseRef(2,74));
        ArrayList<VerseRange> promoted = new ArrayList<>();
        if (GeometryRepository.ordinal(legacyFrontier) > GeometryRepository.ordinal(new VerseRef(2,74))) {
            promoted.add(new VerseRange(new VerseRef(2,75), legacyFrontier));
        }
        SharedPreferences.Editor e = p.edit()
            .putString("sabqiStart", p.getString("sabqiStart", "2:75"))
            .putString("sabqiEnd", p.getString("sabqiEnd", SabqiRoute.ROUTE_END.toString()))
            .putString("itqanRanges", defaultItqanRangesJson())
            .putString("promotedRanges", rangesJson(promoted))
            .putString("itqanRotationStart", p.getString("itqanRotationStart", "49:1"))
            .putFloat("recentSecPerLine", p.getFloat("recentSecPerLine", (float) PreviewConfig.INITIAL_RECENT_SECONDS_PER_LINE_WORKING))
            .putString("murajaahPhase", p.getString("murajaahPhase", "A"))
            .putString("murajaahActualEnd", p.getString("murajaahActualEnd", ""))
            .putInt("murajaahRecentLinesDone", p.getInt("murajaahRecentLinesDone", 0))
            .putLong("murajaahBlockAElapsedMs", p.getLong("murajaahBlockAElapsedMs", 0L))
            .putLong("murajaahBlockBElapsedMs", p.getLong("murajaahBlockBElapsedMs", 0L))
            .putInt("schema", 2);
        if (!e.commit()) throw new IllegalStateException("Unable to migrate Hifz schema v1 to v2");
    }

    /**
     * Schema v3 introduces snowball consolidation state without moving any existing cursor.
     * Existing promoted ranges stay visible to Murajaah for migration compatibility, but are
     * also marked unconsolidated so their next natural-cycle Itqan encounter performs a real ×40.
     */
    private void migrateV2ToV3() {
        String historical = p.getString("promotedRanges", "[]");
        long legacyRecentElapsed = p.getLong("murajaahBlockAElapsedMs", 0L);
        long legacyOldElapsed = p.getLong("murajaahBlockBElapsedMs", 0L);
        String legacyActualEnd = p.getString("murajaahActualEnd", "");
        int legacyRecentIndex = Math.max(0, p.getInt("murajaahRecentLinesDone", 0) / PreviewConfig.SABQI_LINES);
        SharedPreferences.Editor e = p.edit()
            .putString("unconsolidatedPromotedRanges", historical == null ? "[]" : historical)
            .putString("legacyMurajaahPromotedRanges", historical == null ? "[]" : historical)
            .putLong("recent_sabqi_reviewElapsedMs", legacyRecentElapsed)
            .putInt("recentSabqiReviewIndex", legacyRecentIndex)
            .putLong("murajaahElapsedMs", legacyOldElapsed)
            .putString("murajaahActualEnd", legacyActualEnd == null ? "" : legacyActualEnd)
            .remove("murajaahPhase")
            .remove("murajaahRecentLinesDone")
            .remove("murajaahBlockAElapsedMs")
            .remove("murajaahBlockBElapsedMs")
            .putInt("schema", 3);
        if (!e.commit()) throw new IllegalStateException("Unable to migrate Hifz schema v2 to v3");
    }

    /**
     * Schema v4 turns the historical upper tail into pending reconstruction work. The single
     * editor commit makes the corpus split, cursor repair and new persistent state atomic.
     */
    private void migrateV3ToV4() {
        VerseRef tailStart = new VerseRef(49, 1);
        VerseRef tailEnd = new VerseRef(114, 6);
        List<VerseRange> base = subtractCoverage(parseRanges("itqanRanges"), tailStart, tailEnd);
        if (base.isEmpty()) base = defaultItqanRanges();

        ArrayList<VerseRange> promoted = new ArrayList<>(promotedRanges());
        promoted.add(new VerseRange(tailStart, tailEnd));
        ArrayList<VerseRange> pending = new ArrayList<>(unconsolidatedPromotedRanges());
        pending.add(new VerseRange(tailStart, tailEnd));
        List<VerseRange> legacy = subtractCoverage(legacyMurajaahPromotedRanges(), tailStart, tailEnd);

        VerseRef murajaah = safeRef(p.getString("murajaahCursor", "2:1"), new VerseRef(2, 1));
        if (ordinalBetween(murajaah, tailStart, tailEnd)) murajaah = new VerseRef(2, 1);
        LocalDate migrationDay = HifzClock.today();
        String recent = normalizeRecentJson(p.getString("recentSabqi", "[]"), migrationDay);

        SharedPreferences.Editor e = p.edit()
            .putString("itqanRanges", rangesJson(normalizeRanges(base)))
            .putString("promotedRanges", rangesJson(normalizeRanges(promoted)))
            .putString("unconsolidatedPromotedRanges", rangesJson(normalizeRanges(pending)))
            .putString("legacyMurajaahPromotedRanges", rangesJson(normalizeRanges(legacy)))
            .putString("forcedPromotedRanges", "[]")
            .putString("recentSabqi", recent)
            .putString("murajaahCursor", murajaah.toString())
            .putString("anchoringQueue", p.getString("anchoringQueue", "[]"))
            .putBoolean("anchoringQueueInitialized", p.getBoolean("anchoringQueueInitialized", false))
            .putInt("anchoringQueueIndex", Math.max(0, p.getInt("anchoringQueueIndex", 0)))
            .putString("anchoringRetryAfterDate", "")
            .putString("hardAnchoringSurahs", "[]")
            .putInt("itqanBlockIndex", 0)
            .putInt("itqanFinalReveals", Math.max(0, p.getInt("itqanFinalReveals", 0)))
            .putBoolean("murajaahSpeedCalibrated", p.getBoolean("murajaahSpeedCalibrated", false))
            .putInt("murajaahSpeedSamples", Math.max(0, p.getInt("murajaahSpeedSamples", 0)))
            .putBoolean("recentSpeedCalibrated", p.getBoolean("recentSpeedCalibrated", false))
            .putInt("recentSpeedSamples", Math.max(0, p.getInt("recentSpeedSamples", 0)))
            .remove("stableRecentLines")
            .putInt("schema", 4);
        if (!e.commit()) throw new IllegalStateException("Unable to migrate Hifz schema v3 to v4");
    }

    /**
     * Schema v5 introduces structured J10 credit. Because v5 has never been published, a
     * fractionated cross-surah unit started under v4 is restarted at its unit boundary so a
     * legacy block index can never point at different physical lines after C23 segmentation.
     * Queue/corpus/unit bounds and all global cursors are deliberately left untouched.
     */
    private void migrateV4ToV5() {
        VerseRef start = optionalRef("itqanUnitStart");
        VerseRef end = optionalRef("itqanUnitEnd");
        boolean started = p.getInt("itqanBlockIndex", 0) > 0
            || p.getInt("itqanRep", 0) > 0
            || p.getInt("itqanAssisted", 0) > 0
            || p.getInt("itqanFinalReveals", 0) > 0
            || p.getLong("itqanElapsedMs", 0L) > 0L;
        boolean crossSurahFractionated = started && start != null && end != null
            && start.getSurah() != end.getSurah();

        SharedPreferences.Editor e = p.edit()
            .remove("stableRecentLines")
            .putString("lastItqanCreditStart", "")
            .putString("lastItqanCreditEnd", "")
            .putInt("lastItqanCreditBlockIndex", -1)
            .putString("lastMurajaahCreditStart", "")
            .putString("lastMurajaahCreditEnd", "")
            .putInt("schema", 5);
        if (!p.contains("consolidationAttendanceDates")) e.putString("consolidationAttendanceDates", "[]");
        if (!p.contains("forcedPromotedRanges")) e.putString("forcedPromotedRanges", "[]");
        if (!p.contains("anchoringRetryAfterDate")) e.putString("anchoringRetryAfterDate", "");
        if (!p.contains("hardAnchoringSurahs")) e.putString("hardAnchoringSurahs", "[]");
        if (!p.contains("itqanBlockIndex")) e.putInt("itqanBlockIndex", 0);
        if (crossSurahFractionated) {
            e.putInt("itqanBlockIndex", 0)
                .putInt("itqanRep", 0)
                .putInt("itqanAssisted", 0)
                .putInt("itqanFinalReveals", 0)
                .putLong("itqanElapsedMs", 0L);
        }
        if (!e.commit()) throw new IllegalStateException("Unable to migrate Hifz schema v4 to v5");
    }

    private void migrateLegacyGates(Context context) {
        SharedPreferences legacy = context.getSharedPreferences(LEGACY_GATES, Context.MODE_PRIVATE);
        if (legacy.getAll().isEmpty()) return;
        SharedPreferences.Editor e = p.edit();
        copyLegacyIfMissing(legacy, e, "lastSabqiDate");
        copyLegacyIfMissing(legacy, e, "lastSabqiLabel");
        copyLegacyIfMissing(legacy, e, "lastItqanDate");
        copyLegacyIfMissing(legacy, e, "lastItqanLabel");
        copyLegacyIfMissing(legacy, e, "lastMurajaahDate");
        copyLegacyIfMissing(legacy, e, "lastMurajaahLabel");
        e.apply();
    }

    private void copyLegacyIfMissing(SharedPreferences legacy, SharedPreferences.Editor e, String key) {
        if (p.contains(key)) return;
        String value = legacy.getString(key, "");
        if (value != null && !value.isEmpty()) e.putString(key, value);
    }

    public int schema() { return p.getInt("schema", 0); }
    public LocalDate programStartDate() { return LocalDate.parse(required("programStartDate")); }
    public LocalDate recentConsolidationActivatedOn() {
        String value = p.getString("recentConsolidationActivatedOn", "");
        return value == null || value.isEmpty() ? null : safeDate(value, null);
    }

    private static String maskEntropyKey(String mode) {
        if (mode == null || mode.trim().isEmpty()) throw new IllegalArgumentException("mask entropy mode required");
        return "maskEntropy_" + mode.toLowerCase(Locale.ROOT);
    }

    String existingMaskEntropy(String mode) {
        return p.getString(maskEntropyKey(mode), "");
    }

    public String maskEntropyFor(String mode) {
        String key = maskEntropyKey(mode);
        String current = p.getString(key, "");
        if (current != null && !current.isEmpty()) return current;
        String created = UUID.randomUUID().toString();
        if (!p.edit().putString(key, created).commit()) throw new IllegalStateException("Unable to persist Hifz mask entropy");
        return created;
    }

    public void clearMaskEntropy(String mode) {
        if (!p.edit().remove(maskEntropyKey(mode)).commit()) throw new IllegalStateException("Unable to clear Hifz mask entropy");
    }

    public VerseRef sabqiStart() { return ref("sabqiStart"); }
    public VerseRef sabqiEnd() { return ref("sabqiEnd"); }
    public void setSabqiStart(VerseRef value) { putRef("sabqiStart", value); }
    public void setSabqiEnd(VerseRef value) { putRef("sabqiEnd", value); }

    /**
     * User-facing historical range edits are transactional. In particular, declining
     * a cursor move must not leave the saved bounds incompatible with that cursor.
     * An already frozen physical lesson is never resized or silently reset.
     */
    boolean updateHistoricalLearningBounds(VerseRef start, VerseRef end, boolean allowMove,
                                            GeometryRepository geometry) {
        synchronized (V6_STATE_LOCK) {
            if (universalProfile() || start == null || end == null
                    || GeometryRepository.ordinal(start) > GeometryRepository.ordinal(end)) return false;
            if (start.equals(sabqiStart()) && end.equals(sabqiEnd())) return true;
            if (!p.getString(SABQI_LESSON_SNAPSHOT, "").isEmpty()) return false;
            int low = geometry.firstLineIndex(start), high = geometry.lastLineIndex(end);
            if (low < 0 || high < low || high >= geometry.lineCount()) return false;
            int cursor = sabqiLineCursor();
            boolean move = cursor >= 0 && (cursor < low || cursor > high);
            if (move && !allowMove) return false;
            SharedPreferences.Editor editor = p.edit().putString("sabqiStart", start.toString())
                .putString("sabqiEnd", end.toString());
            if (move) {
                // Do not erase a partially completed legacy session.
                if (sabqiRep() != 0 || sabqiAssisted() != 0
                        || elapsedFor(HifzSessionActivity.SABQI) != 0L) return false;
                editor.putInt("sabqiLineCursor", low).putInt("sabqiRep", 0)
                    .putInt("sabqiAssisted", 0);
            }
            return editor.commit();
        }
    }


    public List<VerseRange> itqanRanges() { return parseRangesAllowEmpty("itqanRanges"); }
    public List<VerseRange> promotedRanges() { return parseRangesAllowEmpty("promotedRanges"); }
    public List<VerseRange> unconsolidatedPromotedRanges() { return parseRangesAllowEmpty("unconsolidatedPromotedRanges"); }
    public List<VerseRange> legacyMurajaahPromotedRanges() { return parseRangesAllowEmpty("legacyMurajaahPromotedRanges"); }
    public List<VerseRange> forcedPromotedRanges() { return parseRangesAllowEmpty("forcedPromotedRanges"); }

    public List<LocalDate> consolidationAttendanceDates() {
        ArrayList<LocalDate> out = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(p.getString("consolidationAttendanceDates", "[]"));
            for (int i = 0; i < array.length(); i++) {
                LocalDate date = safeDate(array.getString(i), null);
                if (date != null) out = new ArrayList<>(ConsolidationAttendance.add(out, date));
            }
        } catch (Exception error) {
            throw new IllegalStateException("Corrupt Consolidation attendance", error);
        }
        return Collections.unmodifiableList(out);
    }

    public List<LocalDate> consolidationAttendanceDates(LocalDate fromInclusive, LocalDate throughInclusive) {
        return Collections.unmodifiableList(ConsolidationAttendance.between(
            consolidationAttendanceDates(), fromInclusive, throughInclusive));
    }

    /** Effective Itqan work corpus: configured base ranges plus every snowball promotion. Read-only to UI callers. */
    public List<VerseRange> effectiveItqanRanges() {
        ArrayList<VerseRange> all = new ArrayList<>(itqanRanges());
        all.addAll(promotedRanges());
        return Collections.unmodifiableList(normalizeRanges(all));
    }

    /** Schema-6 manual configuration: replace only the configured pending Stabilisation ranges. */
    public boolean setV6StabilizationRanges(List<VerseRange> ranges, GeometryRepository geometry) {
        if (geometry == null) throw new IllegalArgumentException("Géométrie Mushaf requise.");
        if (ranges != null) {
            ArrayList<GeometryRepository.LineMeta> allLines = new ArrayList<>();
            for (int i = 0; i < geometry.lineCount(); i++) allLines.add(geometry.line(i));
            for (VerseRange range : ranges) requireOwnedLineOnEveryPage(range, allLines);
        }
        synchronized (V6_STATE_LOCK) {
            return setV6ManualRanges(itqanRanges(), ranges, geometry);
        }
    }

    /** Every Mushaf page touched by a Stabilisation range must own at least one physical line. */
    private static void requireOwnedLineOnEveryPage(VerseRange range, List<GeometryRepository.LineMeta> lines) {
        if (range == null) return;
        java.util.TreeMap<Integer, Boolean> pages = new java.util.TreeMap<>();
        for (GeometryRepository.LineMeta line : lines) {
            boolean touched = false;
            for (VerseRef verse : line.verses) {
                if (range.contains(verse)) { touched = true; break; }
            }
            if (!touched) continue;
            boolean owned = range.contains(CorpusLinePolicy.ownerVerse(line));
            pages.merge(line.page, owned, Boolean::logicalOr);
        }
        for (java.util.Map.Entry<Integer, Boolean> page : pages.entrySet()) {
            if (!page.getValue()) {
                throw new IllegalArgumentException("Page " + page.getKey()
                    + " : cette plage ne contient aucune ligne complète. Commencez au premier verset de la ligne.");
            }
        }
    }

    /** Schema-6 manual configuration: replace only the configured Acquired base ranges. */
    public boolean setV6AcquiredRanges(List<VerseRange> ranges, GeometryRepository geometry) {
        synchronized (V6_STATE_LOCK) {
            return setV6ManualRanges(ranges, unconsolidatedPromotedRanges(), geometry);
        }
    }

    /**
     * Acquis is earned by verified physical-line credits, never by automatic
     * default settings or an upgrade. Keep all previous verified V6 credit,
     * history, review state and cursors byte-for-byte.
     */
    public boolean reconcileV6AcquiredBootstrap(GeometryRepository geometry) {
        if (geometry == null) throw new IllegalArgumentException("QCF geometry required");
        if (p.getBoolean("v6AcquiredBootstrapSeeded", false)) return true;
        synchronized (V6_STATE_LOCK) {
            requireSchema6ProgressionState();
            return p.edit().putBoolean("v6AcquiredBootstrapSeeded", true).commit();
        }
    }

    private boolean setV6ManualRanges(List<VerseRange> acquiredRanges,
                                      List<VerseRange> stabilizationRanges,
                                      GeometryRepository geometry) {
        if (geometry == null) throw new IllegalArgumentException("Géométrie Mushaf requise.");
        if (universalProfile()) {
            List<VerseRange> learning = configuredUniversalLearningRanges();
            validateV6ManualRanges(acquiredRanges, learning);
            validateV6ManualRanges(stabilizationRanges, learning);
            UniversalLearningRoute.of(stabilizationRanges, geometry);
        } else {
            validateV6ManualRanges(acquiredRanges, stabilizationRanges);
        }
        // Schema-6 manual ranges are ordered but deliberately NOT coalesced. Adjacent
        // ranges may sit on opposite surah boundaries; merging them would destroy the
        // physical boundary that Stabilisation/Consolidation must preserve.
        List<VerseRange> acquiredNormalized = sortRangesPreservingBoundaries(acquiredRanges);
        List<VerseRange> stabilizationNormalized = sortRangesPreservingBoundaries(stabilizationRanges);

        ArrayList<GeometryRepository.LineMeta> allLines = new ArrayList<>();
        for (int i = 0; i < geometry.lineCount(); i++) allLines.add(geometry.line(i));
        LinkedHashSet<String> newManualAcquired = new LinkedHashSet<>(
            CorpusLinePolicy.ownedLineIds(acquiredNormalized, allLines));
        LinkedHashSet<String> newManualStabilization = new LinkedHashSet<>(
            CorpusLinePolicy.ownedLineIds(stabilizationNormalized, allLines));

        requireSchema6ProgressionState();
        LinkedHashSet<String> quarantine = v6LineIdSet("v6QuarantineLineIds");
        LinkedHashSet<String> legacyPartial = v6LineIdSet("v6LegacyPartialAcquiredLineIds");
        for (String lineId : newManualAcquired) {
            if (quarantine.contains(lineId) || legacyPartial.contains(lineId))
                throw new IllegalStateException("Cette plage contient une ligne en quarantaine.");
        }
        for (String lineId : newManualStabilization) {
            if (quarantine.contains(lineId) || legacyPartial.contains(lineId))
                throw new IllegalStateException("Cette plage contient une ligne en quarantaine.");
        }

        List<VerseRange> consolidatedPromotions = new ArrayList<>(promotedRanges());
        for (VerseRange oldPending : unconsolidatedPromotedRanges()) {
            consolidatedPromotions = subtractCoverage(
                consolidatedPromotions, oldPending.getStart(), oldPending.getEndInclusive());
        }
        ArrayList<VerseRange> promotedNext = new ArrayList<>(consolidatedPromotions);
        promotedNext.addAll(stabilizationNormalized);

        ArrayList<VerseRange> effectiveNext = new ArrayList<>(acquiredNormalized);
        effectiveNext.addAll(promotedNext);
        if ((itqanRep() > 0 || itqanBlockIndex() > 0
                || p.contains(ItqanPhysicalProof11711.KEY))
                && itqanUnitStart() != null && itqanUnitEnd() != null
                && !rangeCoveredBy(effectiveNext, itqanUnitStart(), itqanUnitEnd())) {
            throw new IllegalStateException("Terminez la Stabilisation en cours avant de retirer sa plage.");
        }

        if (!acquiredNormalized.equals(itqanRanges())) {
            List<VerseRange> review = new ArrayList<>(acquiredNormalized);
            review.addAll(legacyMurajaahPromotedRanges());
            review.addAll(consolidatedPromotions);
            List<VerseRange> eligible = withAcquiredReviewRanges(review, geometry);
            EligibleCorpus replacement = eligible.isEmpty() ? null : EligibleCorpus.Companion.of(eligible);
            JuzMaintenanceStore.Draft maintenance = juzMaintenance().read();
            if ((maintenance != null && (replacement == null
                    || JuzMaintenanceStore.plan(maintenance.juz, geometry, replacement) == null))
                    || !activeReviewSlots().keepsOpenDraftCoverage(replacement)) {
                throw new IllegalStateException("Open review coverage must be preserved");
            }
        }

        // These ranges declare work or review eligibility. Only session validation can
        // change earned line levels, and an OPEN evening keeps its frozen snapshot.
        SharedPreferences.Editor editor = p.edit()
            .putString("itqanRanges", rangesJson(acquiredNormalized));
        if (!rangesJson(stabilizationNormalized).equals(rangesJson(unconsolidatedPromotedRanges()))) {
            editor.putString("promotedRanges", rangesJson(sortRangesPreservingBoundaries(promotedNext)))
                .putString("unconsolidatedPromotedRanges", rangesJson(stabilizationNormalized))
                .putBoolean("anchoringQueueInitialized", false);
        }
        return editor.commit();
    }

    private void validateV6ManualRanges(List<VerseRange> acquiredRanges,
                                        List<VerseRange> stabilizationRanges) {
        if (acquiredRanges == null)
            throw new IllegalArgumentException("Liste Acquise absente.");
        if (stabilizationRanges == null)
            throw new IllegalArgumentException("La liste À stabiliser est requise.");
        validateNoRangeOverlap(acquiredRanges, "Plages Acquises");
        validateNoRangeOverlap(stabilizationRanges, "Plages à stabiliser");
        for (VerseRange acquired : acquiredRanges) {
            for (VerseRange stabilization : stabilizationRanges) {
                if (rangesOverlap(acquired, stabilization))
                    throw new IllegalArgumentException("Une plage ne peut pas être à la fois Acquise et À stabiliser.");
            }
        }
    }

    private static void validateNoRangeOverlap(List<VerseRange> ranges, String label) {
        for (int i = 0; i < ranges.size(); i++) {
            if (ranges.get(i) == null) throw new IllegalArgumentException(label + " : plage absente.");
            for (int j = i + 1; j < ranges.size(); j++) {
                if (ranges.get(j) == null || rangesOverlap(ranges.get(i), ranges.get(j)))
                    throw new IllegalArgumentException(label + " : chevauchement interdit.");
            }
        }
    }

    private static boolean rangesOverlap(VerseRange left, VerseRange right) {
        int leftStart = GeometryRepository.ordinal(left.getStart());
        int leftEnd = GeometryRepository.ordinal(left.getEndInclusive());
        int rightStart = GeometryRepository.ordinal(right.getStart());
        int rightEnd = GeometryRepository.ordinal(right.getEndInclusive());
        return leftStart <= rightEnd && rightStart <= leftEnd;
    }

    private static boolean rangeCoveredBy(List<VerseRange> ranges, VerseRef start, VerseRef endInclusive) {
        if (ranges == null || ranges.isEmpty()) return false;
        int from = GeometryRepository.ordinal(start);
        int to = GeometryRepository.ordinal(endInclusive);
        for (int ordinal = from; ordinal <= to; ordinal++) {
            VerseRef verse = QuranCanon.INSTANCE.fromOrdinal(ordinal);
            boolean covered = false;
            for (VerseRange range : ranges) {
                if (range != null && range.contains(verse)) { covered = true; break; }
            }
            if (!covered) return false;
        }
        return true;
    }

    public VerseRef itqanRotationStart() { return ref("itqanRotationStart"); }
    public void setItqanRotationStart(VerseRef value) { putRef("itqanRotationStart", value); }

    /**
     * A Stabilisation range edit can leave itqanRotationStart outside the new corpus (Settings
     * offers a manual fix, but the anchor is only actually consumed here, in the validation path,
     * so a learner who never revisits Settings would otherwise hit EligibleCorpus.nextAnchored's
     * require() on every validation attempt). Self-heals to the corpus start instead of throwing.
     */
    public VerseRef repairedItqanRotationStart() {
        if (isRotationStartValid()) return itqanRotationStart();
        VerseRef repaired = itqanWorkCorpus().getRanges().get(0).getStart();
        setItqanRotationStart(repaired);
        return repaired;
    }

    public VerseRef itqanCursor() { return ref("itqanCursor"); }
    public VerseRef murajaahCursor() { return ref("murajaahCursor"); }
    public void setItqanCursor(VerseRef value) { putRef("itqanCursor", value); }
    public void setMurajaahCursor(VerseRef value) { putRef("murajaahCursor", value); }

    /** All base Itqan plus every snowball promotion, irrespective of consolidation status. */
    public EligibleCorpus itqanWorkCorpus() {
        return EligibleCorpus.Companion.of(effectiveItqanRanges());
    }

    /** Compatibility alias while the runtime migration is staged. */
    public EligibleCorpus corpus() { return itqanWorkCorpus(); }

    /**
     * Murajaah sees base Itqan, historical promoted ranges retained during v2->v3 migration, and
     * every promoted verse — including freshly learned material still awaiting its Stabilisation
     * pass. That inclusion is deliberate: at the current pace a page can otherwise wait most of a
     * year for its first Itqan turn, with no exposure at all in between (see the "why isn't a
     * just-learned surah in Révision" discussion). A page still counts as "unconsolidated" for
     * AnchoringQueue/promotion bookkeeping (unconsolidatedPromotedRanges) until it clears
     * Stabilisation and the weekly Consolidation snowball; that status just no longer hides it
     * from the daily Entretien / weekly Révision finale reading pool.
     */
    public EligibleCorpus murajaahCorpus() {
        return EligibleCorpus.Companion.of(withAcquiredReviewRanges(progressionMurajaahRanges(), null));
    }

    /**
     * J6 passive-only supplement: freshly validated Appris lines are eligible immediately.
     * A Quranic verse is included only when ALL of its physical lines are already
     * Appris or Acquis. Straddling unfinished
     * verses are never credited early. No promotion or cursor write occurs here.
     */
    public EligibleCorpus murajaahCorpus(GeometryRepository geometry) {
        if(geometry==null)return murajaahCorpus();
        Set<String> appris;
        Set<String> acquired;
        synchronized (V6_STATE_LOCK) {
            appris = v6LineIdSet("v6LearnedLineIds");
            acquired = v6LineIdSet("v6AcquiredCreditLineIds");
        }
        LinkedHashSet<String> eligible=new LinkedHashSet<>(appris);
        eligible.addAll(acquired);
        if(eligible.isEmpty())return EligibleCorpus.Companion.of(progressionMurajaahRanges());
        // Persisted learning order may cross sourahs or resume an older page.
        // Geometry requires physical order; canonicalize only this read view.
        ArrayList<String> physicalAppris=new ArrayList<>();
        for(int i=0;i<geometry.lineCount();i++)
            if(appris.contains(geometry.line(i).id))physicalAppris.add(geometry.line(i).id);
        if(physicalAppris.size()!=appris.size())
            throw new IllegalStateException("Unknown learned physical line id");
        ArrayList<VerseRange> combined=new ArrayList<>(progressionMurajaahRanges());
        combined.addAll(rangesFromVerses(geometry.allVersesFullyCredited(eligible)));
        return EligibleCorpus.Companion.of(combined);
    }

    /** The Révision corpus as the progression engine builds it. */
    private List<VerseRange> progressionMurajaahRanges() {
        ArrayList<VerseRange> all = new ArrayList<>(itqanRanges());
        all.addAll(legacyMurajaahPromotedRanges());
        all.addAll(promotedRanges());
        return all;
    }

    public boolean isItqanCursorValid() { try { return itqanWorkCorpus().contains(itqanCursor()); } catch (RuntimeException e) { return false; } }
    public boolean isMurajaahCursorValid() { try { return murajaahCorpus().contains(murajaahCursor()); } catch (RuntimeException e) { return false; } }
    public boolean isRotationStartValid() { try { return itqanWorkCorpus().contains(itqanRotationStart()); } catch (RuntimeException e) { return false; } }

    /**
     * Idempotent, add-only repair for data written before straddling verses were promoted: a run
     * of verses missing from the Révision corpus is added only when every one of its verses lies
     * wholly on ACQUIRED lines AND the run is enclosed on both sides by verses already in the
     * corpus — a real hole such as 2:82 between 2:81 and 2:83. A declared range's trailing edge
     * (a short next verse sharing its last, credited line) is never extended. Touches nothing
     * else (no queue reset); any failure leaves the data untouched.
     */
    public boolean repairStraddlingAcquiredVerses(GeometryRepository geometry) {
        if (geometry == null) return false;
        synchronized (V6_STATE_LOCK) {
            try {
                LinkedHashSet<String> acquired = v6LineIdSet("v6AcquiredCreditLineIds");
                if (acquired.isEmpty()) return true;
                EligibleCorpus corpus = EligibleCorpus.Companion.of(progressionMurajaahRanges());
                java.util.Set<VerseRef> credited = new java.util.HashSet<>(geometry.allVersesFullyCredited(acquired));
                ArrayList<VerseRef> missing = new ArrayList<>();
                ArrayList<VerseRef> run = new ArrayList<>();
                boolean openedByCorpus = false;
                for (VerseRef verse : geometry.allVersesInOrder()) {
                    if (corpus.contains(verse)) {
                        if (openedByCorpus && !run.isEmpty()) missing.addAll(run);
                        run.clear();
                        openedByCorpus = true;
                    } else if (openedByCorpus && credited.contains(verse)) {
                        run.add(verse);
                    } else {
                        run.clear();
                        openedByCorpus = false;
                    }
                }
                if (missing.isEmpty()) return true;
                ArrayList<VerseRange> all = new ArrayList<>(promotedRanges());
                all.addAll(rangesFromVerses(missing));
                return p.edit()
                    .putString("promotedRanges", rangesJson(sortRangesPreservingBoundaries(all)))
                    .commit();
            } catch (RuntimeException unavailable) {
                return false;
            }
        }
    }

    /**
     * User decision: Al-Fātiḥa is no longer part of the Révision loop (it is read whole at the end
     * of every session instead). A passive or active cursor that 1.14/1.15 left inside Al-Fātiḥa
     * moves to the corpus start — exactly where the loop would have continued — unless the
     * learner's own ranges include Al-Fātiḥa. Idempotent; any failure leaves the data untouched.
     */
    public void releaseRevisionCursorsFromFatiha() {
        try {
            EligibleCorpus passive = murajaahCorpus();
            VerseRef cursor = optionalRef("murajaahCursor");
            if (cursor != null && cursor.getSurah() == 1 && !passive.contains(cursor)) {
                setMurajaahCursor(passive.getRanges().get(0).getStart());
            }
            EligibleCorpus active = activeMurajaahCorpus();
            String raw = p.getString("activeMurajaahCursor", "");
            if (!raw.isEmpty()) {
                VerseRef activeCursor = GeometryRepository.parseVerse(raw);
                if (activeCursor.getSurah() == 1 && !active.contains(activeCursor)) {
                    setActiveMurajaahCursor(active.getRanges().get(0).getStart());
                }
            }
        } catch (RuntimeException unavailable) {
            // leave the cursors as they are; the session screen already reports an invalid one
        }
    }

    /** Every promoted range that has already cleared Consolidation — "Pages promues" minus "À stabiliser". */
    public List<VerseRange> consolidatedPromotedRanges() {
        return consolidatedPromotedRanges(promotedRanges(), unconsolidatedPromotedRanges());
    }

    static List<VerseRange> consolidatedPromotedRanges(List<VerseRange> promoted, List<VerseRange> outstanding) {
        List<VerseRange> settled = new ArrayList<>(promoted);
        for (VerseRange pending : outstanding) {
            settled = subtractCoverage(settled, pending.getStart(), pending.getEndInclusive());
        }
        return settled;
    }

    /**
     * Révision active only reads genuinely settled material — the declared-acquired base, historical
     * migration ranges, and every promoted range that has already cleared Consolidation — never the
     * "à stabiliser" subset still mid-Stabilisation/Consolidation. Testing recall from memory on
     * material that hasn't finished its own repetitions yet is discouraging, not constructive; passive
     * Entretien is unaffected and keeps reading everything (murajaahCorpus), fresh material included.
     */
    /** Count the effective active corpus, including historical ranges, only once per physical line. */
    int activeReviewMinutes(GeometryRepository geometry) {
        int explicit = universalActiveReviewMinutes();
        if (explicit != 0) return explicit;
        java.util.BitSet lines = new java.util.BitSet(geometry.lineCount());
        for (VerseRange range : activeReviewRanges()) {
            int first = geometry.firstLineIndex(range.getStart());
            int last = geometry.lastLineIndex(range.getEndInclusive());
            if (first < 0 || last < first || last >= geometry.lineCount())
                throw new IllegalStateException("Invalid active corpus geometry");
            lines.set(first, last + 1);
        }
        return ActiveReviewDurationPolicy.activeMinutes(lines.cardinality(), geometry.lineCount());
    }

    int universalActiveReviewMinutes() {
        return p.getInt(UNIVERSAL_REVIEW_MINUTES, 0);
    }

    boolean setUniversalActiveReviewMinutes(int minutes) {
        if (!ActiveReviewDurationPolicy.validProfileMinutes(minutes)) return false;
        return p.edit().putInt(UNIVERSAL_REVIEW_MINUTES, minutes).commit();
    }

    public EligibleCorpus activeMurajaahCorpus() {
        return EligibleCorpus.Companion.of(activeReviewRanges());
    }

    private List<VerseRange> activeReviewRanges() {
        return withAcquiredReviewRanges(baseActiveReviewRanges(), null);
    }

    private List<VerseRange> baseActiveReviewRanges() {
        ArrayList<VerseRange> ranges = new ArrayList<>(itqanRanges());
        ranges.addAll(legacyMurajaahPromotedRanges());
        ranges.addAll(consolidatedPromotedRanges());
        return ranges;
    }

    /** Add persisted credit to the review pool without modifying declared ranges or history. */
    private List<VerseRange> withAcquiredReviewRanges(List<VerseRange> ranges, GeometryRepository geometry) {
        if (geometry == null && geometryContext == null && testGeometry == null) return ranges;
        Set<String> acquired = v6LineIdSet("v6AcquiredCreditLineIds");
        if (acquired.isEmpty()) return ranges;
        if (geometry == null) geometry = reviewGeometry();
        ArrayList<VerseRange> combined = new ArrayList<>(ranges);
        combined.addAll(rangesFromVerses(geometry.allVersesFullyCredited(acquired)));
        return combined;
    }

    /**
     * Independent from murajaahCursor: active and passive now read different corpora (active
     * excludes "à stabiliser"), so they can no longer share one traversal position. Defaults to
     * the active corpus's own first range rather than a hardcoded verse, since which surahs are
     * actually settled varies per learner.
     */
    public VerseRef activeMurajaahCursor() {
        String raw = p.getString("activeMurajaahCursor", "");
        if (!raw.isEmpty()) {
            try { return GeometryRepository.parseVerse(raw); } catch (RuntimeException malformed) { /* fall through to default */ }
        }
        return activeMurajaahCorpus().getRanges().get(0).getStart();
    }

    public void setActiveMurajaahCursor(VerseRef value) { putRef("activeMurajaahCursor", value); }

    public boolean isActiveMurajaahCursorValid() {
        try { return activeMurajaahCorpus().contains(activeMurajaahCursor()); } catch (RuntimeException e) { return false; }
    }

    /**
     * Verses flagged during Révision active as a personal weak spot (light E-Ink-safe outline,
     * visible in both active and passive). Global, not scoped to a corpus range: a struggle is a
     * struggle wherever the verse sits. Phase 3 will add automatic decay after clean active
     * recalls; for now a flag only clears by tapping the same verse again while marking.
     */
    public List<VerseRef> murajaahWeakVerses() {
        LinkedHashSet<VerseRef> unique = new LinkedHashSet<>();
        try {
            JSONArray array = new JSONArray(p.getString("murajaahWeakVerses", "[]"));
            for (int i = 0; i < array.length(); i++) {
                try { unique.add(GeometryRepository.parseVerse(array.getString(i))); }
                catch (Exception malformedEntry) { /* drop a single corrupt entry, keep the rest */ }
            }
        } catch (Exception malformed) {
            return Collections.emptyList();
        }
        return new ArrayList<>(unique);
    }

    public boolean toggleMurajaahWeakVerse(VerseRef verse) {
        if (verse == null) return false;
        LinkedHashSet<VerseRef> current = new LinkedHashSet<>(murajaahWeakVerses());
        boolean removed = current.remove(verse);
        if (!removed) current.add(verse);
        JSONArray array = new JSONArray();
        for (VerseRef flagged : current) array.put(flagged.toString());
        SharedPreferences.Editor editor = p.edit().putString("murajaahWeakVerses", array.toString());
        if (removed) {
            java.util.Map<VerseRef, Integer> streaks = weakVerseStreaks();
            if (streaks.remove(verse) != null) editor.putString("murajaahWeakVerseStreaks", weakVerseStreaksJson(streaks));
        }
        return editor.commit();
    }

    /**
     * Add-only flagging (Quiz bilan, after explicit confirmation): never unflags, never touches a
     * streak, never writes Progression. Returns how many verses were newly flagged.
     */
    public int addMurajaahWeakVerses(java.util.Collection<VerseRef> verses) {
        if (verses == null || verses.isEmpty()) return 0;
        LinkedHashSet<VerseRef> current = new LinkedHashSet<>(murajaahWeakVerses());
        int added = 0;
        for (VerseRef verse : verses) if (verse != null && current.add(verse)) added++;
        if (added == 0) return 0;
        JSONArray array = new JSONArray();
        for (VerseRef flagged : current) array.put(flagged.toString());
        return p.edit().putString("murajaahWeakVerses", array.toString()).commit() ? added : 0;
    }

    /** How many clean active recalls in a row auto-clear a weak-spot flag (see advanceWeakVerseStreaks). */
    public static final int WEAK_VERSE_CLEAN_STREAK_TO_CLEAR = 3;

    /** 0 if never attempted since being flagged (or not flagged at all); otherwise its current clean-recall count, &lt; WEAK_VERSE_CLEAN_STREAK_TO_CLEAR. */
    public int weakVerseStreak(VerseRef verse) {
        Integer streak = weakVerseStreaks().get(verse);
        return streak == null ? 0 : streak;
    }

    private java.util.Map<VerseRef, Integer> weakVerseStreaks() {
        LinkedHashMap<VerseRef, Integer> out = new LinkedHashMap<>();
        try {
            JSONObject object = new JSONObject(p.getString("murajaahWeakVerseStreaks", "{}"));
            java.util.Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                try { out.put(GeometryRepository.parseVerse(key), object.optInt(key, 0)); }
                catch (Exception malformedEntry) { /* drop a single corrupt entry, keep the rest */ }
            }
        } catch (Exception malformed) {
            return new LinkedHashMap<>();
        }
        return out;
    }

    private static String weakVerseStreaksJson(java.util.Map<VerseRef, Integer> streaks) {
        JSONObject object = new JSONObject();
        try {
            for (java.util.Map.Entry<VerseRef, Integer> entry : streaks.entrySet()) object.put(entry.getKey().toString(), entry.getValue());
        } catch (Exception impossible) { /* JSONObject.put(String,int) never throws */ }
        return object.toString();
    }

    /**
     * Advances each flagged verse's clean-active-recall streak after today's Révision active pass
     * — a verse covered without any reveal on its page counts toward automatically clearing its
     * flag after WEAK_VERSE_CLEAN_STREAK_TO_CLEAR such passes; a verse whose page WAS revealed
     * resets its streak to 0 instead. Passive viewing never calls this — only active recall moves
     * the streak, since only active tests whether the verse is actually held from memory. Returns
     * the (possibly now smaller) set of still-flagged verses.
     */
    public List<VerseRef> advanceWeakVerseStreaks(java.util.Collection<VerseRef> cleanThisSession,
                                                  java.util.Collection<VerseRef> revealedThisSession) {
        SharedPreferences.Editor editor = p.edit();
        List<VerseRef> remaining = stageWeakVerseStreaks(editor, cleanThisSession, revealedThisSession);
        if (!editor.commit()) return murajaahWeakVerses();
        return remaining;
    }

    private List<VerseRef> stageWeakVerseStreaks(SharedPreferences.Editor editor,
            java.util.Collection<VerseRef> cleanThisSession, java.util.Collection<VerseRef> revealedThisSession) {
        LinkedHashSet<VerseRef> weak = new LinkedHashSet<>(murajaahWeakVerses());
        if (weak.isEmpty()) return new ArrayList<>(weak);
        java.util.Map<VerseRef, Integer> streaks = weakVerseStreaks();
        boolean changed = false;
        if (cleanThisSession != null) {
            for (VerseRef verse : cleanThisSession) {
                if (!weak.contains(verse)) continue;
                changed = true;
                int next = streaks.getOrDefault(verse, 0) + 1;
                if (next >= WEAK_VERSE_CLEAN_STREAK_TO_CLEAR) {
                    weak.remove(verse);
                    streaks.remove(verse);
                } else {
                    streaks.put(verse, next);
                }
            }
        }
        if (revealedThisSession != null) {
            for (VerseRef verse : revealedThisSession) {
                if (weak.contains(verse) && streaks.remove(verse) != null) changed = true;
            }
        }
        if (!changed) return new ArrayList<>(weak);
        JSONArray array = new JSONArray();
        for (VerseRef verse : weak) array.put(verse.toString());
        editor.putString("murajaahWeakVerses", array.toString())
            .putString("murajaahWeakVerseStreaks", weakVerseStreaksJson(streaks));
        return new ArrayList<>(weak);
    }

    List<Integer> weakVersePages(GeometryRepository geometry) {
        LinkedHashSet<Integer> pages = new LinkedHashSet<>();
        for (VerseRef verse : murajaahWeakVerses()) pages.add(geometry.pageForVerse(verse));
        return new ArrayList<>(pages);
    }

    void stageConfirmedWeakVerseRecall(SharedPreferences.Editor editor, GeometryRepository geometry,
            String proof, java.util.Set<Integer> revealedPages) {
        java.util.BitSet covered = ActiveReviewCoverage.decode(proof);
        List<VerseRef> clean = new ArrayList<>(), assisted = new ArrayList<>();
        for (VerseRef verse : murajaahWeakVerses()) {
            if (!covered.get(GeometryRepository.ordinal(verse))) continue;
            int firstPage = geometry.line(geometry.firstLineIndex(verse)).page;
            int lastPage = geometry.line(geometry.lastLineIndex(verse)).page;
            boolean revealed = false;
            for (int page = firstPage; page <= lastPage; page++) revealed |= revealedPages.contains(page);
            (revealed ? assisted : clean).add(verse);
        }
        stageWeakVerseStreaks(editor, clean, assisted);
    }

    public int sabqiLineCursor() { return p.getInt("sabqiLineCursor", -1); }
    public void setSabqiLineCursor(int value) { p.edit().putInt("sabqiLineCursor", value).apply(); }
    public int sabqiRep() { return p.getInt("sabqiRep", 0); }
    public int sabqiAssisted() { return p.getInt("sabqiAssisted", 0); }
    public boolean setSabqiProgress(int rep, int assisted) {
        synchronized(V6_STATE_LOCK) {
            // Old callers may reset an unbound legacy counter, never overwrite
            // repetitions owned by a different frozen physical lesson.
            if(rep!=0 || assisted!=0 || !p.getString(SABQI_LESSON_SNAPSHOT,"").isEmpty())return false;
            return p.edit().putInt("sabqiRep",0).putInt("sabqiAssisted",0).commit();
        }
    }

    /** Sabqi completion queues the five-line block; promotion is deliberately deferred to calendar/attendance policy. */
    public boolean completeSabqiBlock(int startLine, int endLine, int nextLineCursor, String date, String label) {
        // Retired unproved endpoint: the V6 physical lesson protocol owns completion.
        return false;
    }

    /** Compatibility overload: promotion is handled by the calendar/attendance rebalance. */
    public boolean completeSabqiBlock(int startLine, int endLine, VerseRef ignoredPromotion,
                                      int nextLineCursor, String date, String label) {
        return completeSabqiBlock(startLine, endLine, nextLineCursor, date, label);
    }

    static final String SABQI_LESSON_SNAPSHOT="sabqiPhysicalLessonSnapshotV1";

    int configuredSabqiReps() {
        return universalProfile() ? p.getInt(UNIVERSAL_SABQI_REPS, SabqiFortyFiveRecoveryPolicy.BASE)
            : SabqiFortyFiveRecoveryPolicy.BASE;
    }

    boolean setConfiguredSabqiReps(int base) {
        return universalProfile() && SabqiFortyFiveRecoveryPolicy.validConfiguredBase(base)
            && p.edit().putInt(UNIVERSAL_SABQI_REPS, base).commit();
    }

    private static boolean supportedSabqiLessonVersion(int version) {
        return version == 1 || version == SabqiFortyFiveRecoveryPolicy.VERSION
            || version == SabqiFortyFiveRecoveryPolicy.CONFIGURED_VERSION;
    }

    int sabqiLessonTargetReps() {
        try {
            JSONObject frozen=new JSONObject(p.getString(SABQI_LESSON_SNAPSHOT,""));
            int v=frozen.getInt("version");
            if(v==1)return PreviewConfig.SABQI_TOTAL_REPS;
            int target=frozen.getInt("target");
            if (v == SabqiFortyFiveRecoveryPolicy.CONFIGURED_VERSION)
                return universalProfile() && SabqiFortyFiveRecoveryPolicy.validConfiguredTarget(
                    frozen.getInt("base"), target) ? target : -1;
            return v==2 && SabqiFortyFiveRecoveryPolicy.validTarget(target) ? target : -1;
        }catch(Exception invalid){return -1;}
    }

    int sabqiLessonMaskForNextRep(int completed) {
        try {
            JSONObject frozen=new JSONObject(p.getString(SABQI_LESSON_SNAPSHOT,""));
            if(frozen.getInt("version")==2)
                return SabqiFortyFiveRecoveryPolicy.maskForNextRep(completed);
            if(frozen.getInt("version")==1)return PreviewConfig.sabqiMaskForNextRep(completed);
            if(frozen.getInt("version")==SabqiFortyFiveRecoveryPolicy.CONFIGURED_VERSION)
                return SabqiFortyFiveRecoveryPolicy.configuredMaskForNextRep(frozen.getInt("base"), completed);
        }catch(Exception ignored){}
        throw new IllegalStateException("Invalid frozen Sabqi mask profile");
    }

    boolean sabqiLessonReadyForCredit() {
        try {
            JSONObject frozen=new JSONObject(p.getString(SABQI_LESSON_SNAPSHOT,""));
            int target=sabqiLessonTargetReps();
            if(target<1 || frozen.getInt("reps")!=target || sabqiRep()!=target
                    || frozen.getInt("assisted")!=sabqiAssisted())return false;
            if(frozen.getInt("version")==1)
                return StructuredSessionPolicy.assistancePasses(sabqiAssisted());
            return frozen.getInt("passReveals")==0;
        }catch(Exception ignored){return false;}
    }

    boolean usesSabqiRecoveryPass() {
        try {
            int version = new JSONObject(p.getString(SABQI_LESSON_SNAPSHOT, "")).getInt("version");
            return version != 1 && supportedSabqiLessonVersion(version) && sabqiLessonTargetReps() > 0;
        } catch (JSONException invalid) {
            return false;
        }
    }

    boolean beginSabqiRecovery(String expectedToken) {
        synchronized(V6_STATE_LOCK){
            try {
                JSONObject frozen=new JSONObject(p.getString(SABQI_LESSON_SNAPSHOT,""));
                int version=frozen.getInt("version");
                if(!supportedSabqiLessonVersion(version) || version==1 || expectedToken==null
                        || !expectedToken.equals(frozen.getString("sessionId")))return false;
                int target=sabqiLessonTargetReps();
                if(target<1
                        || frozen.getInt("reps")!=target || sabqiRep()!=target
                        || frozen.getInt("passReveals")!=0)return false;
                frozen.put("target",nextSabqiRecoveryTarget(frozen, target));
                return p.edit().putString(SABQI_LESSON_SNAPSHOT,frozen.toString()).commit();
            }catch(Exception invalid){return false;}
        }
    }

    private static int nextSabqiRecoveryTarget(JSONObject frozen, int target) throws JSONException {
        return frozen.getInt("version") == SabqiFortyFiveRecoveryPolicy.CONFIGURED_VERSION
            ? SabqiFortyFiveRecoveryPolicy.nextConfiguredRecoveryTarget(frozen.getInt("base"), target)
            : SabqiFortyFiveRecoveryPolicy.nextRecoveryTarget(target);
    }

    String sabqiLessonToken() {
        try{return new JSONObject(p.getString(SABQI_LESSON_SNAPSHOT,"")).getString("sessionId");}
        catch(Exception invalid){return "";}
    }

    boolean markSabqiReveal(String expectedToken, int expectedRep) {
        synchronized (V6_STATE_LOCK) {
            if (!universalProfile() || expectedToken == null || expectedToken.isEmpty()) return false;
            try {
                JSONObject lesson = new JSONObject(p.getString(SABQI_LESSON_SNAPSHOT,""));
                if (!expectedToken.equals(lesson.getString("sessionId")) || expectedRep != sabqiRep()
                        || expectedRep != lesson.getInt("reps") || expectedRep >= sabqiLessonTargetReps()
                        || sabqiLessonMaskForNextRep(expectedRep) <= 0) return false;
                if (lesson.optBoolean("revealPending")) return true;
                lesson.put("revealPending",true);
                return p.edit().putString(SABQI_LESSON_SNAPSHOT,lesson.toString()).commit();
            } catch (JSONException | RuntimeException invalid) {
                return false;
            }
        }
    }

    boolean recordSabqiRepetition(String expectedToken,int expectedRep,boolean revealed) {
        synchronized(V6_STATE_LOCK) {
            try {
                JSONObject root=new JSONObject(p.getString(SABQI_LESSON_SNAPSHOT,""));
                int version=root.getInt("version");
                int target=sabqiLessonTargetReps();
                if(!supportedSabqiLessonVersion(version) || target<1
                    || expectedToken==null || expectedToken.isEmpty()
                    || !expectedToken.equals(root.getString("sessionId"))
                    || root.getInt("reps")!=expectedRep || sabqiRep()!=expectedRep
                    || expectedRep<0 || expectedRep>=target)return false;
                boolean assistedThisRep = revealed || root.optBoolean("revealPending");
                int next=expectedRep+1,assisted=root.getInt("assisted")+(assistedThisRep?1:0);
                root.put("reps",next).put("assisted",assisted).remove("revealPending");
                if(version!=1) {
                    int passReveals=root.getInt("passReveals");
                    if(passReveals<0)return false;
                    boolean finalMask = version == 2 ? SabqiFortyFiveRecoveryPolicy.maskedFinalRep(expectedRep)
                        : SabqiFortyFiveRecoveryPolicy.configuredMaskForNextRep(root.getInt("base"), expectedRep) == 100;
                    if(assistedThisRep && finalMask) passReveals++;
                    if(next==target && passReveals>0){
                        // Failure cannot earn the learned-lines receipt.
                        target=nextSabqiRecoveryTarget(root,target);
                        root.put("target",target);
                        passReveals=0;
                    }
                    root.put("passReveals",passReveals);
                }
                return p.edit().putString(SABQI_LESSON_SNAPSHOT,root.toString())
                    .putInt("sabqiRep",next).putInt("sabqiAssisted",assisted).commit();
            }catch(Exception invalid){return false;}
        }
    }

    boolean restartSabqiLesson(String expectedToken) {
        synchronized(V6_STATE_LOCK) {
            String actual=sabqiLessonToken();
            if(!actual.isEmpty() && !actual.equals(expectedToken))return false;
            try{
                String raw=p.getString(SABQI_LESSON_SNAPSHOT,"");
                if(raw==null || raw.isEmpty())
                    return p.edit().putInt("sabqiRep",0).putInt("sabqiAssisted",0).commit();
                JSONObject frozen=new JSONObject(raw);
                int version=frozen.getInt("version");
                if(!supportedSabqiLessonVersion(version))return false;
                frozen.put("reps",0).put("assisted",0)
                    .put("sessionId",UUID.randomUUID().toString()).remove("revealPending");
                if(version!=1)frozen.put("target",version == 2 ? SabqiFortyFiveRecoveryPolicy.BASE : frozen.getInt("base"))
                    .put("passReveals",0);
                return p.edit().putString(SABQI_LESSON_SNAPSHOT,frozen.toString())
                    .putInt("sabqiRep",0).putInt("sabqiAssisted",0).commit();
            }catch(Exception invalid){return false;}
        }
    }

    GeometryRepository.FiveLineBlock frozenSabqiBlock(GeometryRepository geometry, int endLimit) {
        int cursor=sabqiLineCursor();
        try {
            JSONObject frozen=new JSONObject(p.getString(SABQI_LESSON_SNAPSHOT,""));
            int end=frozen.getInt("end");
            if (frozen.getInt("start")!=cursor || end<cursor || end>endLimit)
                throw new IllegalStateException("Sabqi frozen lesson is outside its saved range");
            GeometryRepository.FiveLineBlock block=geometry.fiveLineBlock(cursor,end);
            if (block.endLineIndex!=end
                    || !frozen.getJSONArray("lines").toString().equals(new JSONArray(block.lineIds).toString()))
                throw new IllegalStateException("Sabqi frozen physical lesson mismatch");
            return block;
        } catch (org.json.JSONException invalid) {
            throw new IllegalStateException("Unreadable Sabqi physical lesson",invalid);
        }
    }

    /** Freeze physical material and original date BEFORE the first repetition. */
    LocalDate openSabqiLesson(GeometryRepository geometry,LocalDate day) {
        synchronized(V6_STATE_LOCK) {
            int cursor=sabqiLineCursor();
            int endLimit=geometry.lastLineIndex(sabqiEnd());
            if (universalProfile()) {
                UniversalLearningRoute.Span span=universalLearningRoute(geometry).at(universalLearningRangeIndex());
                if (span==null || cursor<span.first) throw new IllegalStateException("Sabqi cursor outside the route");
                endLimit=span.last;
            }
            String raw=p.getString(SABQI_LESSON_SNAPSHOT,"");
            try {
                if(!raw.isEmpty()) {
                    JSONObject saved=new JSONObject(raw);
                    if(!supportedSabqiLessonVersion(saved.getInt("version"))
                            || sabqiLessonTargetReps()<1)
                        throw new IllegalStateException("Unknown frozen Sabqi repetition protocol");
                    frozenSabqiBlock(geometry,endLimit);
                    return LocalDate.parse(saved.getString("date"));
                }
                if(sabqiRep()!=0 || sabqiAssisted()!=0)
                    throw new IllegalStateException("Legacy Sabqi repetition date is unverified");
                GeometryRepository.FiveLineBlock block=universalProfile()
                    ? configuredSabqiBlock(geometry,cursor,endLimit) : geometry.fiveLineBlock(cursor,endLimit);
                int base = configuredSabqiReps();
                if (!SabqiFortyFiveRecoveryPolicy.validConfiguredBase(base))
                    throw new IllegalStateException("Invalid Sabqi repetitions in profile");
                int version = base == SabqiFortyFiveRecoveryPolicy.BASE ? SabqiFortyFiveRecoveryPolicy.VERSION
                    : SabqiFortyFiveRecoveryPolicy.CONFIGURED_VERSION;
                JSONObject snapshot=new JSONObject().put("version",version)
                    .put("date",day.toString()).put("sessionId",UUID.randomUUID().toString())
                    .put("reps",0).put("assisted",0).put("passReveals",0)
                    .put("target",base)
                    .put("start",cursor).put("end",block.endLineIndex).put("lines",new JSONArray(block.lineIds));
                if (version == SabqiFortyFiveRecoveryPolicy.CONFIGURED_VERSION) snapshot.put("base", base);
                if(!p.edit().putString(SABQI_LESSON_SNAPSHOT,snapshot.toString()).commit())
                    throw new IllegalStateException("Unable to persist Sabqi physical lesson");
                return day;
            } catch(org.json.JSONException invalid) {
                throw new IllegalStateException("Corrupt Sabqi physical lesson; keep original progression",invalid);
            }
        }
    }

    private boolean matchesSabqiLesson(int start,int end,List<String> lines,String date) {
        try {
            JSONObject frozen=new JSONObject(p.getString(SABQI_LESSON_SNAPSHOT,""));
            int version=frozen.getInt("version");
            if(!supportedSabqiLessonVersion(version))return false;
            return sabqiLessonReadyForCredit()
                && frozen.getInt("assisted")==sabqiAssisted()
                && frozen.getInt("start")==start
                && frozen.getInt("end")==end && frozen.getString("date").equals(date)
                && frozen.getJSONArray("lines").toString().equals(new JSONArray(lines).toString());
        }catch(Exception invalid){return false;}
    }

    /** Atomically closes Apprentissage and advances exactly these physical lines to Appris. */
    public boolean completeSabqiBlockV6(int startLine, int endLine, int nextLineCursor,
                                        List<String> lineIds, String date, String label) {
        return completeSabqiBlockV6(startLine,endLine,nextLineCursor,lineIds,date,date,label);
    }

    boolean completeCurrentSabqi(GeometryRepository.FiveLineBlock block, String token,
            LocalDate proofDate, LocalDate creditDate, String label) {
        synchronized (V6_STATE_LOCK) {
            if (!creditDate.equals(HifzClock.today()) || creditDate.isBefore(proofDate)
                    || !lastSabqiDate().isEmpty() && !creditDate.isAfter(LocalDate.parse(lastSabqiDate()))
                    || token.isEmpty() || !token.equals(sabqiLessonToken())
                    || WeeklyProgramPolicy.actionFor(this,creditDate,learningDaysPerWeek()) != com.quransafeguard.hifz.core.CadenceAction.LEARNING) return false;
            return completeSabqiBlockV6(block.startLineIndex,block.endLineIndex,block.endLineIndex+1,
                block.lineIds,proofDate.toString(),creditDate.toString(),label);
        }
    }

    private boolean completeSabqiBlockV6(int startLine, int endLine, int nextLineCursor,
            List<String> lineIds, String proofDate, String date, String label) {
        if (lineIds == null || lineIds.isEmpty()) throw new IllegalArgumentException("Apprentissage line ids required");
        synchronized (V6_STATE_LOCK) {
            if(isJoker(HifzClock.today()))return false;
            if(!matchesSabqiLesson(startLine,endLine,lineIds,proofDate)
                    || !sabqiLessonReadyForCredit()
                    || startLine!=sabqiLineCursor() || startLine<0
                    || endLine<startLine || nextLineCursor!=endLine+1
                    || lineIds.size()!=endLine-startLine+1
                    || lineIds.size()>PreviewConfig.SABQI_LINES
                    || new LinkedHashSet<>(lineIds).size()!=lineIds.size()
                    || safeDate(date,null)==null)return false;
            int nextProfileRange = 0;
            int nextPhysicalLine = nextLineCursor;
            boolean universal = universalProfile();
            if (universal) {
                UniversalLearningRoute route = universalLearningRoute(reviewGeometry());
                nextProfileRange = universalLearningRangeIndex();
                UniversalLearningRoute.Span span = route.at(nextProfileRange);
                if (span == null || startLine < span.first || endLine > span.last) return false;
                if (endLine == span.last) {
                    UniversalLearningRoute.Span upcoming = route.at(++nextProfileRange);
                    if (upcoming != null) nextPhysicalLine = upcoming.first;
                }
            }
            requireSchema6ProgressionState();
            LinkedHashSet<String> learned = v6LineIdSet("v6LearnedLineIds");
            LinkedHashSet<String> stabilized = v6LineIdSet("v6StabilizedLineIds");
            LinkedHashSet<String> acquired = v6LineIdSet("v6AcquiredCreditLineIds");
            LinkedHashSet<String> quarantine = v6LineIdSet("v6QuarantineLineIds");
            LinkedHashSet<String> legacyPartial = v6LineIdSet("v6LegacyPartialAcquiredLineIds");
            for (String lineId : new LinkedHashSet<>(lineIds)) {
                if (quarantine.contains(lineId) || legacyPartial.contains(lineId))
                    throw new IllegalStateException("Unresolved schema6 progression state for line " + lineId);
                ProgressState state = progressStateFromSets(lineId, learned, stabilized, acquired);
                if (state == ProgressState.NONE) learned.add(lineId);
            }
            List<RecentSabqi> queue = recentSabqi();
            LocalDate blockDate = safeDate(date, null);
            if (blockDate == null) blockDate = HifzClock.today();
            queue.add(new RecentSabqi(startLine, endLine, blockDate, 0));
            java.util.Map<String, String> snowball = weeklySnowballAppendEntries(
                ConsolidationCycleEngine.Family.LEARNING, lineIds, blockDate);
            SharedPreferences.Editor e = p.edit()
                .putString("v6LearnedLineIds", lineIdsJson(learned))
                .putString("v6StabilizedLineIds", lineIdsJson(stabilized))
                .putString("v6AcquiredCreditLineIds", lineIdsJson(acquired))
                .putString("recentSabqi", recentJson(queue))
                .putInt("sabqiLineCursor", nextPhysicalLine)
                .putInt("sabqiRep", 0).putInt("sabqiAssisted", 0).putLong("sabqiElapsedMs", 0L)
                .putString("sabqiTodayReviewDate", date).putInt("sabqiTodayReviewStartLine", startLine)
                .putInt("sabqiTodayReviewEndLine", endLine).putLong("sabqi_today_reviewElapsedMs", 0L)
                .putString("lastSabqiDate", date).putString("lastSabqiLabel", label)
                .putString(DAILY_LESSON_RECEIPTS,appendDailyLessonReceipt(
                    ConsolidationCycleEngine.Family.LEARNING,date,lineIds))
                .remove(SABQI_LESSON_SNAPSHOT);
            if (universal) e.putInt(UNIVERSAL_LEARNING_INDEX, nextProfileRange);
            for (java.util.Map.Entry<String, String> entry : snowball.entrySet()) e.putString(entry.getKey(), entry.getValue());
            return e.commit();
        }
    }

    /** Legacy remnant endpoint uses the SAME real protocol and snowball as any lesson. */
    boolean completeSabqiTinyBlockV6(List<String> lineIds,int nextLineCursor,String date,String label) {
        if(lineIds==null||lineIds.isEmpty()||lineIds.size()>=PreviewConfig.SABQI_LINES)
            throw new IllegalArgumentException("Tiny Sabqi fragment must contain 1..4 lines");
        int start=sabqiLineCursor();
        return completeSabqiBlockV6(start,start+lineIds.size()-1,nextLineCursor,lineIds,date,label);
    }

    public int itqanRep() { return p.getInt("itqanRep", 0); }
    public int itqanAssisted() { return p.getInt("itqanAssisted", 0); }
    public int itqanFinalReveals() { return p.getInt("itqanFinalReveals", 0); }
    public int itqanBlockIndex() { return Math.max(0, p.getInt("itqanBlockIndex", 0)); }
    public VerseRef itqanUnitStart() { return optionalRef("itqanUnitStart"); }
    public VerseRef itqanUnitEnd() { return optionalRef("itqanUnitEnd"); }

    public List<Integer> hardAnchoringSurahs() {
        LinkedHashSet<Integer> unique = new LinkedHashSet<>();
        try {
            JSONArray array = new JSONArray(p.getString("hardAnchoringSurahs", "[]"));
            for (int i = 0; i < array.length(); i++) {
                int surah = array.optInt(i, -1);
                if (surah >= 1 && surah <= 114) unique.add(surah);
            }
        } catch (Exception ignored) {
            return Collections.emptyList();
        }
        ArrayList<Integer> out = new ArrayList<>(unique);
        Collections.sort(out);
        return out;
    }

    public boolean setHardAnchoringSurahs(List<Integer> surahs) {
        LinkedHashSet<Integer> unique = new LinkedHashSet<>();
        if (surahs != null) {
            for (Integer value : surahs) if (value != null && value >= 1 && value <= 114) unique.add(value);
        }
        ArrayList<Integer> ordered = new ArrayList<>(unique);
        Collections.sort(ordered);
        JSONArray array = new JSONArray();
        for (int value : ordered) array.put(value);
        return p.edit().putString("hardAnchoringSurahs", array.toString()).commit();
    }

    static boolean containsHardAnchoringSurah(List<Integer> hardSurahs, List<VerseRef> unitVerses) {
        if (hardSurahs == null || hardSurahs.isEmpty() || unitVerses == null || unitVerses.isEmpty()) return false;
        for (VerseRef verse : unitVerses) if (verse != null && hardSurahs.contains(verse.getSurah())) return true;
        return false;
    }

    /** Retired unproved legacy endpoint. Only physical-proof V7 can close a block. */
    public boolean advanceItqanBlock(int nextBlockIndex, String date, String label) {
        return false;
    }

    /** Retired legacy endpoint: verse bounds and a date are not evidence. */
    public boolean advanceItqanBlock(int nextBlockIndex, VerseRef unitStart, VerseRef unitEnd,
                                     String date, String label) {
        return false;
    }

    public boolean setItqanProgress(int rep, int assisted, VerseRef unitStart, VerseRef unitEnd) {
        return setItqanProgress(rep, assisted, itqanFinalReveals(), unitStart, unitEnd);
    }

    public boolean setItqanProgress(int rep, int assisted, int finalReveals,
                                     VerseRef unitStart, VerseRef unitEnd) {
        synchronized(V6_STATE_LOCK){
            // Legacy scalar counters cannot authenticate or advance a frozen V7 block.
            // A deliberate zero restart preserves the old protocol but starts new proof.
            // An old scalar writer must never reset a token-bound OPEN from
            // another Activity or after a process/session transition.
            if(ItqanPhysicalProof11711.read(p)!=null)return false;
            SharedPreferences.Editor e=p.edit().putInt("itqanRep",rep)
                .putInt("itqanAssisted",assisted)
                .putInt("itqanFinalReveals",Math.max(0,finalReveals))
                .putString("itqanUnitStart",unitStart==null?"":unitStart.toString())
                .putString("itqanUnitEnd",unitEnd==null?"":unitEnd.toString());
            if(rep==0)e.remove(ItqanPhysicalProof11711.KEY);
            return e.commit();
        }
    }

    /** Frozen Itqan is opt-in only at a clean pre-An-Nas boundary.
     * A legacy OPEN block always stays on its original immutable protocol. */
    ItqanFourSessionSnapshot frozenItqanSnapshot(GeometryRepository geo) {
        return ItqanFourSessionStore.read(p,geo);
    }

    /** Read-only physical Itqan forecast: uses the exact same QCF boundary
     * as the live opener, never writes progression, dates or rotation. */
    ItqanFourSessionPolicy.Plan previewFourDateItqanPlan(GeometryRepository geo) {
        if(geo==null)throw new IllegalArgumentException("QCF required");
        if(itqanPostNasMaintenance()
                ||p.getInt("itqanRep",0)!=0||p.getInt("itqanBlockIndex",0)!=0
                ||!p.getString("itqanUnitStart","").isEmpty()
                ||!p.getString("itqanUnitEnd","").isEmpty())return null;
        ItqanRotationPolicy.State rotation=itqanRotationState();
        if(rotation.initialTailCompleted ||
                rotation.leg!=ItqanRotationPolicy.Leg.TAIL_HUJURAT_NAS)return null;
        String physicalId=p.getString("itqanFourNextPhysicalLineIdV1","");
        int firstLine;
        if(physicalId.isEmpty())firstLine=geo.firstLineIndex(rotation.cursor);
        else {
            List<GeometryRepository.LineMeta> verified=geo.linesForExactIds(
                Collections.singletonList(physicalId));
            if(verified.size()!=1)throw new IllegalStateException("Lost physical Itqan cursor");
            firstLine=verified.get(0).globalIndex;
        }
        if(firstLine<0||firstLine>=geo.lineCount()
                ||geo.line(firstLine).verses.get(0).getSurah()<49)
            throw new IllegalStateException("Itqan physical cursor outside first tail");
        LinkedHashSet<String> eligible=new LinkedHashSet<>();
        for(int i=firstLine;i<geo.lineCount();i++)eligible.add(geo.line(i).id);
        return ItqanFourSessionPolicy.fromGeometry(geo,firstLine,eligible);
    }

    ItqanFourSessionSnapshot openOrResumeFrozenItqan(
            GeometryRepository geo,LocalDate date) {
        if(geo==null||date==null)throw new IllegalArgumentException("Itqan QCF and date required");
        ItqanFourSessionSnapshot existing=ItqanFourSessionStore.read(p,geo);
        if(existing!=null)return existing; // frozen forever, never dynamically replanned
        if(date.toString().equals(lastItqanDate())
                ||p.getInt("itqanRep",0)!=0||p.getInt("itqanBlockIndex",0)!=0
                ||!p.getString("itqanUnitStart","").isEmpty()
                ||!p.getString("itqanUnitEnd","").isEmpty()
                ||itqanPostNasMaintenance())return null;
        // Never bootstrap/shift rotation while a historical 1.17.1
        // unit is OPEN, even if its snapshot has not yet been stamped.
        // Resolve only clean-boundary bootstrapping before pinning the cursor.
        itqanRotationLiveCursor(geo);
        ItqanFourSessionPolicy.Plan geometryPlan=previewFourDateItqanPlan(geo);
        if(geometryPlan==null)return null; // post-Nas or in-progress 1.17.1 session
        ItqanFourSessionSnapshot frozen=ItqanFourSessionSnapshot.freeze(
            geometryPlan,itqanRotationState(),mondayOf(date),geo);
        if(!ItqanFourSessionStore.open(p,frozen,geo))
            throw new IllegalStateException("Conflicting Itqan plan: preserve previous progress");
        return ItqanFourSessionStore.read(p,geo);
    }

    private static final String WEEKLY_ITQAN_CLOSED = "itqanWeeklyPageClosuresV2";
    private static final String ITQAN_PHYSICAL_NEXT = "itqanFourNextPhysicalLineIdV1";

    boolean weeklyItqanPageClosed(LocalDate date) {
        try {
            JSONObject closures = new JSONObject(p.getString(WEEKLY_ITQAN_CLOSED, "{}"));
            LocalDate closed = safeDate(closures.optString(mondayOf(date).toString()), null);
            return closed != null && date.isAfter(closed) && mondayOf(closed).equals(mondayOf(date));
        } catch (org.json.JSONException malformed) {
            throw new IllegalStateException("Unreadable Itqan week closures", malformed);
        }
    }

    private boolean weeklyItqanDay(LocalDate date) {
        return weeklyProgramFor(date) == WeeklyProgram.RECOMMENDED
            && WeeklyProgramPolicy.recommendedItqanTargetLines(date.getDayOfWeek()) > 0;
    }

    private boolean currentItqanDay(LocalDate date) {
        return WeeklyProgramPolicy.actionFor(this,date,learningDaysPerWeek()) == com.quransafeguard.hifz.core.CadenceAction.STABILIZATION;
    }

    ItqanFourSessionPolicy.Plan previewWeeklyItqan(GeometryRepository geo, LocalDate date) {
        if (universalProfile()) return null;
        if (!weeklyItqanDay(date) || weeklyItqanPageClosed(date) || itqanPostNasMaintenance()) return null;
        if (p.contains(ItqanPhysicalProof11711.KEY)) {
            JSONObject proof = ItqanPhysicalProof11711.read(p);
            if (proof == null || !ItqanPhysicalProof11711.isNajmRemainderProof(proof)
                    || !date.isAfter(LocalDate.parse(proof.optString("date")))) return null;
            ItqanFourSessionPolicy.Plan plan = weeklyItqanCandidate(geo, itqanRotationState());
            verifyNajmRemainderMigration(proof, plan, date);
            return plan;
        }
        if (legacyItqanCheckpoint()) return null;
        return weeklyItqanCandidate(geo, itqanRotationState());
    }

    private boolean legacyItqanCheckpoint() {
        return itqanRep() != 0 || itqanBlockIndex() != 0 || itqanAssisted() != 0
            || p.getInt("itqanFinalReveals", 0) != 0
            || !p.getString("itqanUnitStart", "").isEmpty() || !p.getString("itqanUnitEnd", "").isEmpty();
    }

    private ItqanFourSessionPolicy.Plan weeklyItqanCandidate(GeometryRepository geo,
            ItqanRotationPolicy.State rotation) {
        if (rotation.initialTailCompleted || rotation.leg != ItqanRotationPolicy.Leg.TAIL_HUJURAT_NAS)
            return null;
        String pinned = p.getString(ITQAN_PHYSICAL_NEXT, "");
        int first = pinned.isEmpty() ? geo.firstLineIndex(rotation.cursor)
            : geo.linesForExactIds(Collections.singletonList(pinned)).get(0).globalIndex;
        if (first < 0 || first >= geo.lineCount() || geo.line(first).verses.get(0).getSurah() < 49)
            throw new IllegalStateException("Missing weekly Itqan physical cursor");
        if (!pinned.isEmpty()) {
            if (first==0) throw new IllegalStateException("Invalid saved Itqan continuation");
            List<VerseRef> previous = geo.line(first-1).verses;
            VerseRef expected = QuranCanon.INSTANCE.next(previous.get(previous.size()-1));
            if (!rotation.cursor.equals(expected))
                throw new IllegalStateException("Itqan verse and physical continuation disagree");
        }

        ProgressionSnapshot progression = progressionSnapshotV6();
        Set<String> quarantine = v6LineIdSet("v6QuarantineLineIds");
        Set<String> partial = v6LineIdSet("v6LegacyPartialAcquiredLineIds");
        while (first < geo.lineCount()) {
            String id = geo.line(first).id;
            if (quarantine.contains(id) || partial.contains(id))
                throw new IllegalStateException("Unresolved Itqan line " + id);
            if (!progression.stabilized.contains(id) && !progression.acquired.contains(id)) break;
            first++;
        }
        if (first == geo.lineCount()) return null;
        int page = geo.line(first).page;
        Set<String> eligible = new LinkedHashSet<>();
        for (int i = first; i < geo.lineCount() && geo.line(i).page == page; i++) {
            String id = geo.line(i).id;
            if (quarantine.contains(id) || partial.contains(id))
                throw new IllegalStateException("Unresolved Itqan line " + id);
            if (progression.stabilized.contains(id) || progression.acquired.contains(id)) break;
            eligible.add(id);
        }
        return ItqanFourSessionPolicy.weeklyPage(geo, first, eligible);
    }

    /** Open the next genuine weekly slot. Reopening on an eligible later date
     * rebinds the receipt date, without changing the frozen lines or repetitions. */
    ItqanFourSessionSnapshot openWeeklyItqan(GeometryRepository geo, LocalDate date) {
        if (universalProfile()) return null;
        synchronized (V6_STATE_LOCK) {
            synchronized (p) {
                ItqanFourSessionSnapshot existing = ItqanFourSessionStore.read(p, geo);
                if (existing != null && !existing.weeklyPage()) return existing;
                if (!date.equals(HifzClock.today())
                        || !(existing == null ? weeklyItqanDay(date) : currentItqanDay(date))
                        || weeklyItqanPageClosed(date) || itqanPostNasMaintenance()
                        || !lastItqanDate().isEmpty() && !date.isAfter(LocalDate.parse(lastItqanDate())))
                    return null;
                if (existing != null) {
                    verifyWeeklyItqanPosition(existing, geo);
                    String previous = p.getString(ItqanFourSessionStore.WEEKLY_DATE, "");
                    if (!previous.isEmpty() && date.isBefore(LocalDate.parse(previous)))
                        throw new IllegalStateException("Cannot reopen Itqan before its saved date");
                    if (!date.toString().equals(previous) && !p.edit()
                            .putString(ItqanFourSessionStore.WEEKLY_DATE, date.toString()).commit())
                        throw new IllegalStateException("Unable to bind weekly Itqan date");
                    return existing;
                }

                JSONObject proof = ItqanPhysicalProof11711.read(p);
                boolean migration = p.contains(ItqanPhysicalProof11711.KEY);
                if (migration && proof == null)
                    throw new IllegalStateException("Unknown V7 checkpoint; preserve it for verification");
                if (migration && !ItqanPhysicalProof11711.isNajmRemainderProof(proof)) return null;
                if (!migration && legacyItqanCheckpoint()) return null;
                if (!migration && anchoringDeferredToday()) return null;
                if (!migration) ensureItqanRotationBootstrapped(geo);
                ItqanRotationPolicy.State rotation = itqanRotationState();
                ItqanFourSessionPolicy.Plan plan = weeklyItqanCandidate(geo, rotation);
                if (migration) verifyNajmRemainderMigration(proof, plan, date);
                if (plan == null) return null;
                ItqanFourSessionSnapshot fresh = ItqanFourSessionSnapshot.freeze(plan, rotation, mondayOf(date), geo, !migration);
                SharedPreferences.Editor e = p.edit()
                    .putString(ItqanFourSessionStore.WEEKLY_KEY, fresh.encode())
                    .putString(ItqanFourSessionStore.WEEKLY_DATE, date.toString());
                if (migration) e.remove(ItqanPhysicalProof11711.KEY)
                    .remove(ItqanRegimeStore.UNIT_PLAN)
                    .remove("itqanBonusSnapshotV1")
                    .putString("itqanUnitStart", "").putString("itqanUnitEnd", "")
                    .putInt("itqanBlockIndex", 0).putLong("itqanElapsedMs", 0L);
                if (!e.commit()) throw new IllegalStateException("Unable to save weekly Itqan");
                return fresh;
            }
        }
    }

    private void verifyWeeklyItqanPosition(ItqanFourSessionSnapshot snapshot, GeometryRepository geo) {
        ItqanRotationPolicy.State rotation = itqanRotationState();
        ItqanFourSessionPolicy.Plan pending = weeklyItqanCandidate(geo, rotation);
        if (!rotation.cursor.toString().equals(snapshot.originCursor)
                || !rotation.leg.name().equals(snapshot.originLeg)
                || pending == null || pending.firstPage != snapshot.plan.firstPage) {
            throw new IllegalStateException("Weekly Itqan rotation changed");
        }
        List<String> expected = new ArrayList<>(), remaining = new ArrayList<>();
        for (int index = snapshot.sessionIndex; index < snapshot.plan.sessions.size(); index++)
            for (ItqanFourSessionPolicy.Block block : snapshot.plan.sessions.get(index).blocks)
                expected.addAll(block.lineIds);
        for (ItqanFourSessionPolicy.Session slot : pending.sessions)
            for (ItqanFourSessionPolicy.Block block : slot.blocks) remaining.addAll(block.lineIds);
        if (!expected.equals(remaining))
            throw new IllegalStateException("Weekly Itqan physical continuation changed");
    }

    private void verifyNajmRemainderMigration(JSONObject proof, ItqanFourSessionPolicy.Plan plan,
            LocalDate date) {
        List<String> remainder = java.util.Arrays.asList("527:10", "527:11", "527:12", "527:13", "527:14");
        List<String> legacy = new ArrayList<>(remainder);
        legacy.add("528:0");
        JSONArray ids = proof.optJSONArray("lines");
        JSONArray bonus = proof.optJSONArray("bonus");
        String originalDate = proof.optString("date");
        boolean safe = "53:33".equals(proof.optString("start")) && "53:62".equals(proof.optString("end"))
            && ids != null && new JSONArray(legacy).toString().equals(ids.toString())
            && bonus != null && bonus.length() == 0 && date.isAfter(LocalDate.parse(originalDate))
            && "2026-11-10".equals(lastItqanDate())
            && proof.optInt("target", -1) == 40 && proof.optInt("reps", -1) == 0
            && proof.optInt("block", -1) == itqanBlockIndex() && itqanBlockIndex() >= 0
            && "DEEP_FIRST_PASS".equals(proof.optString("regime"))
            && "FULL".equals(proof.optString("protocol"))
            && "BALANCED_20_5_5_5_5".equals(proof.optString("mask"))
            && "54:1".equals(proof.optString("cursor")) && proof.has("final")
            && !proof.optBoolean("final", true)
            && itqanRep() == 0 && itqanAssisted() == 0 && p.getInt("itqanFinalReveals", 0) == 0
            // Elapsed time is not proof of repetitions: legitimate device/session timing
            // varies. Require a valid stored counter, never a fixture-specific millisecond.
            // Dated physical proof, receipts, geometry and zero reps remain mandatory.
            && p.getLong("itqanElapsedMs", -1L) >= 0L
            && ("".equals(p.getString("itqanUnitStart", "")) || "53:33".equals(p.getString("itqanUnitStart", "")))
            && ("".equals(p.getString("itqanUnitEnd", "")) || "53:62".equals(p.getString("itqanUnitEnd", "")))
            && itqanConsumedBonusLineIds().isEmpty()
            && plan != null && plan.firstPage == 527 && plan.lines() == 5
            && plan.sessions.get(0).blocks.size() == 1
            && remainder.equals(plan.sessions.get(0).blocks.get(0).lineIds);
        ProgressionSnapshot progression = progressionSnapshotV6();
        safe = safe && progression.learned.containsAll(legacy) && progression.acquired.contains("527:0");
        for (int i = 1; i <= 9; i++) safe = safe && progression.stabilized.contains("527:" + i);
        try {
            JSONArray receipts = new JSONArray(p.getString(DAILY_LESSON_RECEIPTS, "[]"));
            for (int i = 0; i < receipts.length(); i++) {
                JSONObject receipt = receipts.getJSONObject(i);
                if ("STABILIZATION".equals(receipt.getString("family"))) {
                    if (!LocalDate.parse(receipt.getString("date")).isBefore(LocalDate.parse(originalDate)))
                        safe = false;
                    JSONArray credited = receipt.getJSONArray("lines");
                    for (int j = 0; j < credited.length(); j++)
                        if (legacy.contains(credited.getString(j))) safe = false;
                }
            }
            JSONArray history = new JSONArray(p.getString("stabilizationSnowball8WeekHistory", "[]"));
            for (int i = 0; i < history.length(); i++) {
                JSONArray units = history.getJSONObject(i).getJSONArray("units");
                for (int j = 0; j < units.length(); j++)
                    if (!Collections.disjoint(legacy,
                            ConsolidationPhysicalUnitPolicy.decodeLineUnit(units.getString(j)))) safe = false;
            }
        } catch (org.json.JSONException malformed) {
            throw new IllegalStateException("Unreadable lesson receipts; preserve V7 checkpoint", malformed);
        }
        if (!safe) throw new IllegalStateException("Cannot prove the unused Najm checkpoint; no migration");
    }

    boolean frozenItqanReady(ItqanFourSessionSnapshot snapshot) {
        return ItqanFourSessionStore.ready(p,snapshot);
    }

    boolean recordFrozenItqanRep(ItqanFourSessionSnapshot expected,
            GeometryRepository geo,boolean revealed) {
        return ItqanFourSessionStore.recordRep(p,expected,geo,revealed);
    }

    boolean recordFrozenItqanRep(ItqanFourSessionSnapshot expected,
            GeometryRepository geo, boolean revealed, LocalDate sessionDate) {
        return ItqanFourSessionStore.recordRep(p, expected, geo, revealed, sessionDate);
    }

    boolean restartFrozenItqanBlock(ItqanFourSessionSnapshot expected, GeometryRepository geo,
            LocalDate sessionDate) {
        return ItqanFourSessionStore.restartBlock(p, expected, geo, sessionDate);
    }

    boolean restartFrozenItqanBlock(ItqanFourSessionSnapshot expected,
                                     GeometryRepository geo) {
        return ItqanFourSessionStore.restartBlock(p,expected,geo);
    }

    /**
     * Atomic V6 close of a verified ×40 subblock from a frozen four-date window.
     * This endpoint is not used by legacy OPEN 22-line sessions.
     */
    boolean completeFrozenItqanSubblockV6(ItqanFourSessionSnapshot expected,
            GeometryRepository geo,String date,String label) {
        if(expected==null||geo==null||date==null||label==null)
            throw new IllegalArgumentException("Frozen Itqan block required");
        synchronized(V6_STATE_LOCK) {
            if(isJoker(HifzClock.today()))return false;
            synchronized(p) {
                ItqanFourSessionSnapshot actual=ItqanFourSessionStore.read(p,geo);
                if(actual==null||!actual.encode().equals(expected.encode()))return false;
                // One frozen slot belongs to one Itqan date. Multiple surah-local
                // blocks may finish on that date; only crossing into the NEXT
                // slot requires a strictly later date. A UI replay, a clock
                // rollback, or a direct call must never credit tomorrow today.
                LocalDate requestedDay=LocalDate.parse(date);
                String lastDate=p.getString("lastItqanDate","");
                if(!lastDate.isEmpty()&&!requestedDay.isAfter(LocalDate.parse(lastDate)))
                    return false;
                if (!ItqanFourSessionStore.isCurrentWeeklyDate(p, actual, requestedDay)
                        || actual.weeklyPage() && !currentItqanDay(requestedDay)) return false;
                if(actual.sessionIndex>=actual.plan.sessions.size()||itqanPostNasMaintenance()
                    ||p.getInt("itqanRep",-1)!=actual.targetReps() || !ItqanFourSessionStore.ready(p,actual))
                    throw new IllegalStateException("Incomplete, assisted or deprecated Itqan window");
                ItqanRotationPolicy.State rotation=itqanRotationState();
                if(!rotation.leg.name().equals(actual.originLeg)
                    ||!rotation.cursor.toString().equals(actual.originCursor))
                    throw new IllegalStateException("Itqan cursor moved during frozen window");
                if (actual.weeklyPage()) verifyWeeklyItqanPosition(actual, geo);
                ItqanFourSessionPolicy.Session slot = actual.plan.sessions.get(actual.sessionIndex);
                ItqanFourSessionSnapshot next = ItqanFourSessionStore.nextAfterValidatedBlock(actual, geo);
                boolean finishedDate = next.sessionIndex > actual.sessionIndex;
                boolean finishedWindow = next.sessionIndex == actual.plan.sessions.size();
                String key = ItqanFourSessionStore.keyFor(actual);
                if (actual.weeklyPage() && !finishedDate) {
                    // Stage every fully recited subblock in the snapshot. The
                    // lesson credits and receipt all belong to the final slot date.
                    return p.edit().putString(key, next.encode())
                        .putInt("itqanRep", 0).putInt("itqanAssisted", 0)
                        .putInt("itqanFinalReveals", 0).putLong("itqanElapsedMs", 0L).commit();
                }
                List<String> creditIds = new ArrayList<>();
                if (actual.weeklyPage()) {
                    for (ItqanFourSessionPolicy.Block part : slot.blocks) creditIds.addAll(part.lineIds);
                } else creditIds.addAll(slot.blocks.get(actual.blockIndex).lineIds);
                List<GeometryRepository.LineMeta> physical=geo.linesForExactIds(creditIds);
                GeometryRepository.LineMeta first=physical.get(0),last=physical.get(physical.size()-1);
                VerseRef firstVerse=first.verses.get(0);
                VerseRef lastVerse=last.verses.get(last.verses.size()-1);
                requireSchema6ProgressionState();
                LinkedHashSet<String> learned=v6LineIdSet("v6LearnedLineIds");
                LinkedHashSet<String> stabilized=v6LineIdSet("v6StabilizedLineIds");
                LinkedHashSet<String> acquired=v6LineIdSet("v6AcquiredCreditLineIds");
                Set<String> quarantine=v6LineIdSet("v6QuarantineLineIds");
                Set<String> partial=v6LineIdSet("v6LegacyPartialAcquiredLineIds");
                ArrayList<String> newLines=new ArrayList<>();
                for(String id:creditIds){
                    if(quarantine.contains(id)||partial.contains(id))
                        throw new IllegalStateException("Unresolved V6 Itqan line: "+id);
                    ProgressState state=progressStateFromSets(id,learned,stabilized,acquired);
                    if(state==ProgressState.LEARNED||state==ProgressState.NONE){
                        learned.remove(id);stabilized.add(id);newLines.add(id);
                    }
                }
                if(actual.weeklyPage() && newLines.size()!=creditIds.size())
                    throw new IllegalStateException("Weekly Itqan slot contains already credited lines");
                if(!newLines.isEmpty()&&newLines.size()!=creditIds.size())
                    throw new IllegalStateException("Partial acquired subblock requires reconciled snowball ownership");
                java.util.Map<String,String> snowball=Collections.emptyMap();
                if(!newLines.isEmpty()){
                    LocalDate day=LocalDate.parse(date);
                    JSONArray before=rolledSnowballUnits(ConsolidationCycleEngine.Family.STABILIZATION,day);
                    snowball=weeklySnowballAppendEntries(ConsolidationCycleEngine.Family.STABILIZATION,newLines,day);
                    int afterSize;
                    try {
                        JSONArray after=new JSONArray(snowball.get(snowballUnitsKey(
                            ConsolidationCycleEngine.Family.STABILIZATION)));
                        afterSize=after.length();
                    }catch(Exception malformed){
                        throw new IllegalStateException("Corrupt composite Consolidation enrollment",malformed);
                    }
                    if(afterSize!=before.length()+1)
                        throw new IllegalStateException("No free weekly Consolidation slot for composite Itqan");
                }
                SharedPreferences.Editor e=p.edit()
                    .putString("v6LearnedLineIds",lineIdsJson(learned))
                    .putString("v6StabilizedLineIds",lineIdsJson(stabilized))
                    .putString("v6AcquiredCreditLineIds",lineIdsJson(acquired))
                    .putInt("itqanRep",0).putInt("itqanAssisted",0)
                    .putInt("itqanFinalReveals",0).putInt("itqanBlockIndex",0)
                    .putString("itqanUnitStart","").putString("itqanUnitEnd","")
                    .putString("lastItqanCreditStart",firstVerse.toString())
                    .putString("lastItqanCreditEnd",lastVerse.toString())
                    .putString("itqanBonusSnapshotV1","");
                for(java.util.Map.Entry<String,String> row:snowball.entrySet())
                    e.putString(row.getKey(),row.getValue());
                if (actual.weeklyPage()) {
                    e.remove(ItqanFourSessionStore.WEEKLY_DATE).putLong("itqanElapsedMs", 0L);
                    if (finishedWindow && last.globalIndex+1 < geo.lineCount()) {
                        try {
                            JSONObject closures = new JSONObject(p.getString(WEEKLY_ITQAN_CLOSED, "{}"));
                            e.putString(WEEKLY_ITQAN_CLOSED, closures
                                .put(mondayOf(requestedDay).toString(), date).toString());
                        } catch (org.json.JSONException malformed) {
                            throw new IllegalStateException("Unreadable Itqan week closures", malformed);
                        }
                    }
                }
                if(finishedWindow) {
                    e.remove(key);
                    // The legacy rotation advances by VERSE; an Itqan 2-page
                    // window advances by PHYSICAL QCF LINE. Their boundaries
                    // can differ. Pin the exact following physical line in
                    // the same V6 completion commit, or a later window could
                    // silently omit a continuation of the last verse.
                    int physicalNext=last.globalIndex+1;
                    if(physicalNext<geo.lineCount())
                        e.putString("itqanFourNextPhysicalLineIdV1",geo.line(physicalNext).id);
                    else e.remove("itqanFourNextPhysicalLineIdV1");
                } else e.putString(key,next.encode());
                if(finishedDate)e.putString("lastItqanDate",date).putString("lastItqanLabel",label)
                    .putString(DAILY_LESSON_RECEIPTS,appendDailyLessonReceipt(
                        ConsolidationCycleEngine.Family.STABILIZATION,date,creditIds));
                if(finishedWindow)e=appendFinalItqanRotation(e,true,lastVerse);
                return e.commit();
            }
        }
    }

    /** Explicit assistance/legacy restart. A stale window cannot reset the
     * repetition proof belonging to another physical block or dated session. */
    boolean restartItqanBlockV7(String expectedToken,VerseRef start,VerseRef end){
        if(start==null||end==null)return false;
        synchronized(V6_STATE_LOCK){
            if(!start.equals(itqanUnitStart())||!end.equals(itqanUnitEnd()))return false;
            JSONObject proof=ItqanPhysicalProof11711.read(p);
            String token=expectedToken==null?"":expectedToken;
            if(proof==null){
                if(!token.isEmpty())return false;
            }else{
                if(token.isEmpty()||!token.equals(proof.optString("token",""))
                        ||!start.toString().equals(proof.optString("start"))
                        ||!end.toString().equals(proof.optString("end"))
                        ||itqanBlockIndex()!=proof.optInt("block",-1))return false;
            }
            // The chosen restart intentionally discards unearned repetitions,
            // never physical progress, dates, cursors or historical receipts.
            return p.edit().putInt("itqanRep",0).putInt("itqanAssisted",0)
                .putInt("itqanFinalReveals",0)
                .remove(ItqanPhysicalProof11711.KEY).commit();
        }
    }

    boolean ensureItqanBlockProofV7(GeometryRepository geometry,List<String> lines,
            VerseRef start,VerseRef end,ItqanRegimeStore.UnitPlan plan,String date){
        synchronized(V6_STATE_LOCK){
            return ItqanPhysicalProof11711.begin(this,p,geometry,lines,start,end,plan,date);
        }
    }
    String itqanBlockProofTokenV7(){return ItqanPhysicalProof11711.token(p);}
    String itqanBlockProofDateV7(){return ItqanPhysicalProof11711.date(p);}
    int itqanBlockProofTargetV7(ItqanRegimeStore.UnitPlan plan){
        synchronized(V6_STATE_LOCK) {return ItqanPhysicalProof11711.target(p,plan);}
    }
    boolean itqanBlockProofReadyV7(ItqanRegimeStore.UnitPlan plan){
        synchronized(V6_STATE_LOCK) {return ItqanPhysicalProof11711.readyForCredit(p,plan);}
    }
    boolean beginItqanBlockRecoveryV7(String token,ItqanRegimeStore.UnitPlan plan){
        synchronized(V6_STATE_LOCK) {return ItqanPhysicalProof11711.beginRecovery(p,token,plan);}
    }
    boolean markUniversalItqanReveal(String token, int expectedRep, ItqanRegimeStore.UnitPlan plan) {
        synchronized (V6_STATE_LOCK) {
            return universalProfile() && ItqanPhysicalProof11711.markReveal(p, token, expectedRep, plan);
        }
    }

    boolean recordItqanRepV7(String token,int expectedRep,boolean revealed,
                             ItqanRegimeStore.UnitPlan plan){
        synchronized(V6_STATE_LOCK){
            return ItqanPhysicalProof11711.record(p,token,expectedRep,revealed,plan);
        }
    }

    /** A V7 final credit is bound to its specific frozen mask profile and proof. */
    private boolean legacyItqanRepetitionProof(VerseRef start,VerseRef end) {
        if(!start.equals(itqanUnitStart()) || !end.equals(itqanUnitEnd()))return false;
        AnchoringQueue.Entry entry=new AnchoringQueue.Entry(start.toString(),end.toString(),
            AnchoringQueue.Origin.PROMOTED,AnchoringQueue.ItqanProtocol.FULL,0);
        ItqanRegimeStore.UnitPlan plan=itqanUnitPlan(entry);
        if (ItqanThirtyRecoveryPolicy.eligible(plan))
            return ItqanPhysicalProof11711.readyForCredit(p,plan);
        return itqanRep()==ItqanMaintenancePolicy.totalReps(plan)
            && ItqanMaintenancePolicy.validationAllowed(plan.regime,itqanAssisted());
    }

    /**
     * Atomically advances one frozen Stabilisation half-page and its schema6 line state.
     * bonusLineIds is P3's "finish the page" subset of lineIds actually consumed this commit
     * (empty when no bonus was accepted) — folded into the same commit as everything else so a
     * crash can never credit it without also recording it, or vice versa. Tracked in
     * itqanConsumedBonusLineIds (reset once the parent unit itself is finished, i.e. finalBlock)
     * so a later render of the parent's remaining sub-blocks knows which of their own lines were
     * already claimed here; the block's own pending +1/+2 decision snapshot is cleared
     * unconditionally, since once a block is committed that decision can never apply again.
     */
    boolean completeStabilizationBlockV6(List<String> lineIds, int nextBlockIndex, boolean finalBlock,
                                         VerseRef unitStart, VerseRef unitEnd, VerseRef nextCursor,
                                         String date, String label, List<String> bonusLineIds) {
        if (lineIds == null || lineIds.isEmpty() || unitStart == null || unitEnd == null)
            throw new IllegalArgumentException("Stabilisation unit required");
        List<String> bonus = bonusLineIds == null ? Collections.emptyList() : bonusLineIds;
        synchronized (V6_STATE_LOCK) {
            if(isJoker(HifzClock.today()))return false;
            if (universalProfile() && juzMaintenance().ownsDate(date)) return false;
            if(!ItqanPhysicalProof11711.complete(p,lineIds,bonus,nextBlockIndex,
                    finalBlock,unitStart,unitEnd,nextCursor,date)
                    ||!legacyItqanRepetitionProof(unitStart,unitEnd))return false;
            if(finalBlock&&alreadyCompletedItqanUnit(unitStart,unitEnd))return false;
            requireSchema6ProgressionState();
            LinkedHashSet<String> learned = v6LineIdSet("v6LearnedLineIds");
            LinkedHashSet<String> stabilized = v6LineIdSet("v6StabilizedLineIds");
            LinkedHashSet<String> acquired = v6LineIdSet("v6AcquiredCreditLineIds");
            LinkedHashSet<String> quarantine = v6LineIdSet("v6QuarantineLineIds");
            LinkedHashSet<String> legacyPartial = v6LineIdSet("v6LegacyPartialAcquiredLineIds");
            for (String lineId : new LinkedHashSet<>(lineIds)) {
                if (quarantine.contains(lineId) || legacyPartial.contains(lineId))
                    throw new IllegalStateException("Unresolved schema6 progression state for line " + lineId);
                // Ancrage material enters directly from "À ancrer" (the default/bootstrap
                // corpus or a manually added range): it never passes through Apprentissage,
                // so NONE is its normal starting state here, not an error. A LEARNED line is
                // only ever a pre-redesign migration leftover, kept for compatibility.
                ProgressState state = progressStateFromSets(lineId, learned, stabilized, acquired);
                if (state == ProgressState.NONE || state == ProgressState.LEARNED) {
                    learned.remove(lineId);
                    stabilized.add(lineId);
                }
            }
            LocalDate blockDate = safeDate(date, HifzClock.today());
            java.util.Map<String, String> snowball = weeklySnowballAppendEntries(
                ConsolidationCycleEngine.Family.STABILIZATION, lineIds, blockDate);
            LinkedHashSet<String> consumedBonus = optionalLineIdSet("itqanConsumedBonusLineIds");
            consumedBonus.addAll(bonus);
            SharedPreferences.Editor e = p.edit()
                .putString("v6LearnedLineIds", lineIdsJson(learned))
                .putString("v6StabilizedLineIds", lineIdsJson(stabilized))
                .putString("v6AcquiredCreditLineIds", lineIdsJson(acquired))
                .putInt("itqanRep", 0).putInt("itqanAssisted", 0).putInt("itqanFinalReveals", 0)
                .putInt("itqanBlockIndex", finalBlock ? 0 : Math.max(0, nextBlockIndex))
                .putString("itqanUnitStart", finalBlock ? "" : unitStart.toString())
                .putString("itqanUnitEnd", finalBlock ? "" : unitEnd.toString())
                .putLong("itqanElapsedMs", 0L)
                .putString("lastItqanDate", date).putString("lastItqanLabel", label)
                .putString("lastItqanCreditStart", unitStart.toString())
                .putString("lastItqanCreditEnd", unitEnd.toString())
                .putString("itqanConsumedBonusLineIds",
                    finalBlock ? "[]" : lineIdsJson(consumedBonus))
                .putString("itqanTinyBlockDecisionValue", "")
                .putString("itqanBonusSnapshotV1", "")
                 .remove(ItqanPhysicalProof11711.KEY)
                .putString(DAILY_LESSON_RECEIPTS,appendDailyLessonReceipt(
                    ConsolidationCycleEngine.Family.STABILIZATION,date,lineIds));
            for (java.util.Map.Entry<String, String> entry : snowball.entrySet()) e.putString(entry.getKey(), entry.getValue());
            if (finalBlock && nextCursor != null) e.putString("itqanCursor", nextCursor.toString());
            return appendFinalItqanRotation(e,finalBlock,unitEnd).commit();
        }
    }

    /**
     * Post-An-Nās Itqān maintenance validation (one hizb, ×4 = 2 visible + 2 anchored passes). Only lines never credited anywhere become Stabilisé, and only they join the
     * Stabilisation snowball — as StabilizationHalfPagePolicy half-page blocks Consolidation can
     * re-verify. Stabilisé/Acquis lines are reinforcement only (no V6 change, no snowball entry),
     * Appris lines stay in their Apprentissage chain, and no Sabqi key is ever written here.
     */
    boolean completeItqanMaintenanceUnitV6(List<String> lineIds, VerseRef unitStart, VerseRef unitEnd,
                                           VerseRef nextCursor, String date, String label,
                                           GeometryRepository geometry) {
        if (lineIds == null || lineIds.isEmpty() || unitStart == null || unitEnd == null || geometry == null)
            throw new IllegalArgumentException("Stabilisation maintenance unit required");
        if (lineIds.size() > ItqanMaintenancePolicy.MAX_UNIT_LINES)
            throw new IllegalStateException("Post-An-Nās Itqān unit exceeds one hizb");
        synchronized (V6_STATE_LOCK) {
            if(isJoker(HifzClock.today()))return false;
            if(!ItqanPhysicalProof11711.complete(p,lineIds,Collections.emptyList(),
                    1,true,unitStart,unitEnd,nextCursor,date)
                    ||!legacyItqanRepetitionProof(unitStart,unitEnd))return false;
            requireSchema6ProgressionState();
            LinkedHashSet<String> learned = v6LineIdSet("v6LearnedLineIds");
            LinkedHashSet<String> stabilized = v6LineIdSet("v6StabilizedLineIds");
            LinkedHashSet<String> acquired = v6LineIdSet("v6AcquiredCreditLineIds");
            LinkedHashSet<String> quarantine = v6LineIdSet("v6QuarantineLineIds");
            LinkedHashSet<String> legacyPartial = v6LineIdSet("v6LegacyPartialAcquiredLineIds");
            List<String> fresh = ItqanMaintenancePolicy.newlyCreditableLines(lineIds, learned, stabilized, acquired);
            for (String lineId : fresh) {
                if (quarantine.contains(lineId) || legacyPartial.contains(lineId))
                    throw new IllegalStateException("Unresolved schema6 progression state for line " + lineId);
            }
            SharedPreferences.Editor e = p.edit()
                .putInt("itqanRep", 0).putInt("itqanAssisted", 0).putInt("itqanFinalReveals", 0)
                .putInt("itqanBlockIndex", 0)
                .putString("itqanUnitStart", "").putString("itqanUnitEnd", "")
                .putLong("itqanElapsedMs", 0L)
                .putString("lastItqanDate", date).putString("lastItqanLabel", label)
                .putString("lastItqanCreditStart", unitStart.toString())
                .putString("lastItqanCreditEnd", unitEnd.toString())
                .putString("itqanConsumedBonusLineIds", "[]")
                .putString("itqanTinyBlockDecisionValue", "")
                .putString("itqanBonusSnapshotV1", "")
                 .remove(ItqanPhysicalProof11711.KEY);
            if (!fresh.isEmpty()) {
                stabilized.addAll(fresh);
                List<List<String>> enrolled = ItqanMaintenancePolicy.consolidationEnrollment(
                    geometry.linesForExactIds(fresh));
                java.util.Map<String, String> snowball = weeklySnowballAppendUnits(
                    ConsolidationCycleEngine.Family.STABILIZATION, enrolled, safeDate(date, HifzClock.today()));
                e.putString("v6StabilizedLineIds", lineIdsJson(stabilized));
                for (java.util.Map.Entry<String, String> entry : snowball.entrySet()) e.putString(entry.getKey(), entry.getValue());
            }
            appendPostNasMaintainedUnit(p,e,safeDate(date,HifzClock.today()),lineIds);
            if (nextCursor != null) e.putString("itqanCursor", nextCursor.toString());
            return appendFinalItqanRotation(e,true,unitEnd).commit();
        }
    }

    /**
     * P4 tiny-fragment fast path: an Itqān sub-block of only 1 or 2 physical lines (a leg-boundary
     * or Sabqi-frontier remnant too small for a real repeated session) is credited straight to
     * Acquis instead of Stabilisé — skipping both the repetition protocol and the Consolidation
     * snowball entirely, since running either for a 1-2 line scrap is pure overhead for material
     * this short. Unlike completeStabilizationBlockV6, this deliberately never touches
     * lastItqanDate/lastItqanLabel: the caller immediately chains into the next real (7-8 line)
     * sub-block the same day, and setting today's date here would wrongly lock that next block out
     * until tomorrow. lastItqanCreditStart/End still records what was just credited, for Diagnostic.
     */
    boolean completeItqanTinyBlockV6(List<String> lineIds, int nextBlockIndex, boolean finalBlock,
                                      VerseRef unitStart, VerseRef unitEnd, VerseRef nextCursor) {
        // No fragment may bypass repetitions, evening proof, and Sunday promotion.
        return false;
    }

    /** Tolerant counterpart to v6LineIdSet for P3's non-schema6 bookkeeping keys: missing (a
     *  field new to this install) or corrupt both degrade to empty rather than throwing, since
     *  losing this bookkeeping only means a future bonus offer might not be made — never a wrong
     *  progression-state commit. */
    private LinkedHashSet<String> optionalLineIdSet(String key) {
        try {
            JSONArray array = new JSONArray(p.getString(key, "[]"));
            LinkedHashSet<String> result = new LinkedHashSet<>();
            for (int i = 0; i < array.length(); i++) result.add(array.getString(i));
            return result;
        } catch (Exception corruptOrMissing) {
            return new LinkedHashSet<>();
        }
    }

    /** The pending "finish the page?" decision for whichever Itqān sub-block is currently at
     *  rep 0, if any. Never throws: a missing or corrupt snapshot is indistinguishable from no
     *  pending decision, since either way the safe fallback is to (re)compute the offer fresh. */
    ItqanPlanSnapshot itqanBonusSnapshot() {
        String raw = p.getString("itqanBonusSnapshotV1", "");
        if (raw.isEmpty()) return null;
        try {
            return ItqanPlanSnapshot.fromJson(new JSONObject(raw));
        } catch (Exception corrupt) {
            return null;
        }
    }

    /** Persists a +1/+2 decision. Only legal before the first repetition of the block it names —
     *  once repetitions have started, the accepted lines must never change underneath them. */
    boolean saveItqanBonusDecision(ItqanPlanSnapshot snapshot) {
        if (p.getInt("itqanRep", 0) != 0)
            throw new IllegalStateException("Itqān bonus decision must be settled before rep 1");
        return p.edit().putString("itqanBonusSnapshotV1", snapshot.toJson().toString()).commit();
    }

    /**
     * The learner's answer to "credit this tiny (1-2 line) fragment straight to Acquis, or do a
     * normal session on it?" — tied to the exact sub-block it was asked for (same unitStart/
     * unitEnd/blockIndex identity as itqanBonusSnapshot), so a stale answer left over from a
     * different block, or a different parent unit, can never apply here. Returns null when no
     * decision has been made yet for this exact block (the caller must ask).
     */
    Boolean itqanTinyBlockDecisionFor(VerseRef unitStart, VerseRef unitEnd, int blockIndex) {
        String value = p.getString("itqanTinyBlockDecisionValue", "");
        if (value.isEmpty()) return null;
        if (p.getInt("itqanTinyBlockDecisionBlockIndex", -1) != blockIndex) return null;
        VerseRef savedStart = optionalRef("itqanTinyBlockDecisionUnitStart");
        VerseRef savedEnd = optionalRef("itqanTinyBlockDecisionUnitEnd");
        if (savedStart == null || savedEnd == null
                || !unitStart.equals(savedStart) || !unitEnd.equals(savedEnd)) {
            return null;
        }
        return "SKIP".equals(value);
    }

    /** Only legal before the first repetition of the block it names, same as saveItqanBonusDecision. */
    boolean saveItqanTinyBlockDecision(VerseRef unitStart, VerseRef unitEnd, int blockIndex, boolean skipToAcquis) {
        if (p.getInt("itqanRep", 0) != 0)
            throw new IllegalStateException("Itqān tiny-block decision must be settled before rep 1");
        return p.edit()
            .putString("itqanTinyBlockDecisionUnitStart", unitStart.toString())
            .putString("itqanTinyBlockDecisionUnitEnd", unitEnd.toString())
            .putInt("itqanTinyBlockDecisionBlockIndex", blockIndex)
            .putString("itqanTinyBlockDecisionValue", skipToAcquis ? "SKIP" : "NORMAL")
            .commit();
    }

    /** Lines already claimed as a previous sub-block's bonus within the current parent unit — a
     *  later sub-block of the same parent must exclude these from its own naive re-derivation, or
     *  they would be repeated. Reset to empty once the parent itself finishes (finalBlock). */
    List<String> itqanConsumedBonusLineIds() {
        return new ArrayList<>(optionalLineIdSet("itqanConsumedBonusLineIds"));
    }

    /** P4: how much physical material is truly ACQUIRED, for MaintenanceCoveragePolicy's J-15
     *  Entretien sizing and RoadmapPolicy's lag measurement. Exposes only a count/list copy —
     *  never the live internal set — so a caller cannot mutate schema6 progression state through
     *  this accessor. */
    int acquiredLineCountV6() {
        return v6LineIdSet("v6AcquiredCreditLineIds").size();
    }

    enum RoadmapMode { AUTO, MANUAL }

    /** Whether the Roadmap decides the weekly Apprentissage/Stabilisation ratio automatically, or
     *  the user's own learningDaysPerWeek setting still applies. Defaults to AUTO for a feature
     *  meant to replace manual tuning; MANUAL is always the escape hatch back to today's setting. */
    public RoadmapMode roadmapMode() {
        return "MANUAL".equals(p.getString("roadmapMode", "AUTO")) ? RoadmapMode.MANUAL : RoadmapMode.AUTO;
    }

    public boolean setRoadmapMode(RoadmapMode mode) {
        if (mode == null) throw new IllegalArgumentException("mode required");
        return p.edit().putString("roadmapMode", mode.name()).commit();
    }

    /** The verse at the current Sabqi cursor (or sabqiStart if no cursor has been set yet) — the
     *  one real-progress signal RoadmapPolicy's Sabqi-side inputs are derived from. */
    VerseRef currentSabqiPosition(GeometryRepository geometry) {
        int cursor = sabqiLineCursor();
        if (cursor < 0) cursor = geometry.firstLineIndex(sabqiStart());
        return geometry.fiveLineBlock(cursor).startVerse;
    }

    /**
     * The Roadmap's own automatic decision for today, or null if automatic control isn't active —
     * either the user chose MANUAL, or the decision would leave Phase.CURRENT. BRIDGE onward needs
     * the perpetual Itqān rotation's real lag/lap data (not yet wired into this class), so the
     * caller keeps using the manual learningDaysPerWeek setting until that lands — this method
     * never guesses with stubbed lag data once Al-Baqara's own Sabqi is done.
     */
    RoadmapPolicy.Decision currentRoadmapDecision(GeometryRepository geometry) {
        if (roadmapMode() == RoadmapMode.MANUAL) return null;
        VerseRef position = currentSabqiPosition(geometry);
        RoadmapPolicy.Input input = new RoadmapPolicy.Input(
            false, null,
            SabqiRoute.baqaraComplete(position), false, HifzClock.today(),
            RoadmapPolicy.Phase.CURRENT, true, 0, 0, null,
            RoadmapPolicy.CruiseWeek.A_4_2, RoadmapPolicy.Regulator.NORMAL);
        RoadmapPolicy.Decision decision = RoadmapPolicy.decide(input);
        return decision.phase == RoadmapPolicy.Phase.CURRENT ? decision : null;
    }

    /** Atomically advances the natural Itqan cycle and consolidates the exact completed queue entry. */
    public boolean completeItqanUnitAndConsolidate(VerseRef start, VerseRef endInclusive,
                                                   VerseRef nextCursor, String date, String label) {
        return completeItqanUnitAndConsolidate(start, endInclusive, nextCursor, date, label, -1);
    }

    public boolean completeItqanUnitAndConsolidate(VerseRef start, VerseRef endInclusive,
                                                   VerseRef nextCursor, String date, String label,
                                                   int creditBlockIndex) {
        return false; // Retired completion without physical protocol proof.

    }

    public List<AnchoringQueue.Entry> anchoringQueue() {
        ArrayList<AnchoringQueue.Entry> out = new ArrayList<>();
        boolean repaired = false;
        try {
            JSONArray array = new JSONArray(p.getString("anchoringQueue", "[]"));
            for (int i = 0; i < array.length(); i++) {
                try {
                    JSONObject o = array.getJSONObject(i);
                    String start = o.getString("start");
                    String end = o.getString("end");
                    VerseRef startRef = GeometryRepository.parseVerse(start);
                    VerseRef endRef = GeometryRepository.parseVerse(end);
                    if (GeometryRepository.ordinal(startRef) > GeometryRepository.ordinal(endRef)) {
                        repaired = true;
                        continue;
                    }
                    out.add(new AnchoringQueue.Entry(
                        start, end,
                        AnchoringQueue.Origin.valueOf(o.getString("origin")),
                        AnchoringQueue.ItqanProtocol.valueOf(o.getString("protocol")),
                        Math.max(0, o.optInt("failures", 0))));
                } catch (Exception malformedEntry) {
                    repaired = true;
                }
            }
        } catch (Exception malformedQueue) {
            repaired = true;
        }
        if (repaired) {
            p.edit()
                .putString("anchoringQueue", anchoringQueueJson(out))
                .putBoolean("anchoringQueueInitialized", false)
                .commit();
        }
        return out;
    }

    public int anchoringQueueIndex(int size) {
        if (size <= 0) return 0;
        return Math.floorMod(p.getInt("anchoringQueueIndex", 0), size);
    }

    public int anchoringQueueIndex() { return anchoringQueueIndex(anchoringQueue().size()); }

    public AnchoringQueue.Entry anchoringEntryFor(VerseRef start, VerseRef endInclusive) {
        if (start == null || endInclusive == null) return null;
        return AnchoringQueue.findByRange(anchoringQueue(), start.toString(), endInclusive.toString());
    }

    /** Persisted identity of the anchoring unit actually started, or null when none is open. */
    public AnchoringQueue.Entry inProgressAnchoringEntry() {
        if (p.getInt("itqanRep", 0) <= 0 && p.getInt("itqanBlockIndex", 0) <= 0) return null;
        VerseRef start = itqanUnitStart();
        VerseRef end = itqanUnitEnd();
        if (start == null || end == null) return null;
        return AnchoringQueue.findByRange(anchoringQueue(), start.toString(), end.toString());
    }

    public boolean anchoringDeferredToday() {
        String value = p.getString("anchoringRetryAfterDate", "");
        LocalDate retry = safeDate(value, null);
        return retry != null && !HifzClock.today().isAfter(retry);
    }

    private static boolean overlaps(List<VerseRange> ranges, VerseRef start, VerseRef endInclusive) {
        int a = GeometryRepository.ordinal(start), b = GeometryRepository.ordinal(endInclusive);
        for (VerseRange range : ranges) {
            int ra = GeometryRepository.ordinal(range.getStart());
            int rb = GeometryRepository.ordinal(range.getEndInclusive());
            if (a <= rb && b >= ra) return true;
        }
        return false;
    }

    /** Reconcile pending page units while retaining failure/protocol state and explicit deferrals. */
    public boolean reconcileAnchoringQueue(GeometryRepository geometry) {
        List<VerseRange> pendingRanges = unconsolidatedPromotedRanges();
        List<VerseRange> forcedRanges = forcedPromotedRanges();
        LinkedHashMap<String, AnchoringQueue.Entry> expected = new LinkedHashMap<>();
        if (!pendingRanges.isEmpty()) {
            EligibleCorpus pendingCorpus = EligibleCorpus.Companion.of(pendingRanges);
            for (VerseRange range : pendingRanges) {
                VerseRef cursor = range.getStart();
                while (range.contains(cursor)) {
                    GeometryRepository.VerseUnit unit = geometry.eligibleWeeklyStabilizationUnit(
                        cursor, range.getEndInclusive(), pendingCorpus);
                    // A page portion whose verses all sit on lines owned by an earlier verse has no
                    // physical Stabilisation unit. Queueing it would block the queue (never complete).
                    if (!CorpusLinePolicy.ownedLineIdsForRangeOnPage(unit.start, unit.end, geometry).isEmpty()) {
                        String key = anchoringKey(unit.start.toString(), unit.end.toString());
                        boolean reconstruction = ordinalBetween(unit.start, new VerseRef(49, 1), new VerseRef(114, 6));
                        boolean forced = !reconstruction && overlaps(forcedRanges, unit.start, unit.end);
                        expected.put(key, new AnchoringQueue.Entry(unit.start.toString(), unit.end.toString(),
                            AnchoringQueue.originFor(reconstruction, forced),
                            ItqanMaintenancePolicy.protocolForNewSession(), 0));
                    }
                    VerseRef next = pendingCorpus.next(unit.end);
                    if (GeometryRepository.ordinal(next) <= GeometryRepository.ordinal(unit.end)) break;
                    cursor = next;
                }
            }
        }

        ArrayList<AnchoringQueue.Entry> next = new ArrayList<>();
        for (AnchoringQueue.Entry existing : anchoringQueue()) {
            String key = anchoringKey(existing.start, existing.end);
            AnchoringQueue.Entry wanted = expected.remove(key);
            if (wanted != null) {
                next.add(new AnchoringQueue.Entry(existing.start, existing.end, wanted.origin,
                    existing.protocol, existing.failures));
            }
        }
        next.addAll(expected.values());
        int index = anchoringQueueIndex(next.size());
        boolean keepCurrent = p.getInt("itqanBlockIndex", 0) > 0 || p.getInt("itqanRep", 0) > 0;
        if (keepCurrent) {
            VerseRef savedStart = itqanUnitStart();
            VerseRef savedEnd = itqanUnitEnd();
            if (savedStart != null && savedEnd != null) {
                int savedIndex = findAnchoringEntry(next, savedStart, savedEnd);
                if (savedIndex >= 0) index = savedIndex;
            }
        }
        next = new ArrayList<>(AnchoringQueue.mergeWithPromotionPriority(
            next, index, keepCurrent, Collections.emptyList()));
        index = 0;
        return p.edit()
            .putString("anchoringQueue", anchoringQueueJson(next))
            .putBoolean("anchoringQueueInitialized", true)
            .putInt("anchoringQueueIndex", index)
            .commit();
    }

    /** Never used to decide whether a unit is reached by the perpetual rotation (see
     *  itqanRotationState) — only to decide, once a unit IS reached, whether this is a first
     *  build (credit progression + Consolidation snowball) or a later reinforcement lap over
     *  material already ACQUIRED long ago (repeat the full protocol, touch nothing else). */
    boolean entryIsFullyStabilizedOrAcquired(AnchoringQueue.Entry entry, GeometryRepository geometry) {
        if (entry == null) return false;
        LinkedHashSet<String> stabilized = v6LineIdSet("v6StabilizedLineIds");
        LinkedHashSet<String> acquired = v6LineIdSet("v6AcquiredCreditLineIds");
        List<String> ids = CorpusLinePolicy.ownedLineIdsForRangeOnPage(
            GeometryRepository.parseVerse(entry.start), GeometryRepository.parseVerse(entry.end), geometry);
        if (ids.isEmpty()) return true; // ownerless entry: nothing physical to stabilise, never block the queue
        for (String id : ids) if (!stabilized.contains(id) && !acquired.contains(id)) return false;
        return true;
    }

    /** P4: the perpetual Itqān macro-cycle's own leg+cursor position — see ItqanRotationPolicy.
     *  A fresh install with no prior rotation state starts at TAIL_START. An install upgrading
     *  from the older (0.7.13) leg-only rotation, which never tracked a cursor, restarts that
     *  same leg from its own beginning — the closest safe reconstruction, since no material is
     *  ever skipped or lost by revisiting a leg's start once more on the very next upgrade. */
    ItqanRotationPolicy.State itqanRotationState() {
        return ItqanRegimeStore.readRotationState(p);
    }

    /** Synchronous; the post-An-Nās latch it carries is one-way (see ItqanRegimeStore). */
    boolean saveItqanRotationState(ItqanRotationPolicy.State state) {
        return ItqanRegimeStore.saveRotationState(p, state);
    }

    /** True once the first Itqān arrival at An-Nās 114:6 has been recorded — permanently. */
    public boolean itqanPostNasMaintenance() {
        return ItqanRegimeStore.postNasMaintenance(p);
    }

    boolean universalDeepEnabled() { return p.getBoolean(UNIVERSAL_DEEP, false); }

    boolean universalMaintenanceEnabled() { return p.getBoolean(UNIVERSAL_MAINTENANCE, false); }

    boolean setUniversalItqanDisciplines(boolean deep, boolean maintenance) {
        synchronized (V6_STATE_LOCK) {
            if (!universalProfile() || Math.max(learningDaysPerWeek(), learningDaysPerWeek(nextLearningWeek()))
                    > 6 - (deep ? 1 : 0) - (maintenance ? 1 : 0))
                return false;
            try {
                var history = WeeklyProgramPolicy.decodeDatedMasks(
                    p.getString(UNIVERSAL_ITQAN_HISTORY, "[]"), "disciplines", 3, false);
                if (history.isEmpty())
                    history.put(programStartDate(), itqanMask(universalDeepEnabled(), universalMaintenanceEnabled()));
                history.tailMap(HifzClock.today(), true).clear();
                history.put(HifzClock.today(), itqanMask(deep, maintenance));
                JSONArray calendar = new JSONArray();
                for (var entry : history.entrySet())
                    calendar.put(new JSONObject().put("from", entry.getKey().toString())
                        .put("disciplines", entry.getValue()));
                return p.edit().putBoolean(UNIVERSAL_DEEP, deep)
                    .putBoolean(UNIVERSAL_MAINTENANCE, maintenance)
                    .putString(UNIVERSAL_ITQAN_HISTORY, calendar.toString()).commit();
            } catch (org.json.JSONException broken) {
                return false;
            }
        }
    }

    private static int itqanMask(boolean deep, boolean maintenance) {
        return (deep ? 1 : 0) | (maintenance ? 2 : 0);
    }

    boolean itqanDisciplineScheduled(LocalDate date) {
        if (!universalProfile()) return true;
        try {
            var transition = WeeklyProgramPolicy.decodeDatedMasks(
                p.getString(UNIVERSAL_ITQAN_HISTORY, "[]"), "disciplines", 3, false).floorEntry(date);
            return transition == null ? universalDeepEnabled() || universalMaintenanceEnabled()
                : transition.getValue() != 0;
        } catch (org.json.JSONException broken) {
            throw new IllegalStateException("Unreadable Itqān calendar", broken);
        }
    }

    boolean universalMaintenanceDue(LocalDate date) { return universalMaintenanceFor(p, date); }

    boolean universalItqanAvailable(LocalDate date, GeometryRepository geometry) {
        if (universalMaintenanceDue(date)) {
            if (!hasUniversalReviewMaterial()) return false;
            return juzMaintenance().hasEligibleJuz(geometry, activeMurajaahCorpus());
        }
        return universalDeepEnabled() && currentUniversalAnchoringEntry(geometry) != null;
    }

    static boolean universalMaintenanceFor(SharedPreferences store, LocalDate date) {
        if (!store.getBoolean(UNIVERSAL_MAINTENANCE, false)) return false;
        if (JuzMaintenanceStore.hasDraft(store)) return true;
        boolean deep = store.getBoolean(UNIVERSAL_DEEP, false);
        if (deep && !store.getString("itqanUnitStart", "").isEmpty()) return false;
        int learningDays = store.getInt("learningDaysPerWeek", HifzSchedule.DEFAULT_LEARNING_DAYS_PER_WEEK);
        int mask = universalLearningWeekMask(store, date);
        if (universalCalendarAction(date.getDayOfWeek(), learningDays, mask)
                != com.quransafeguard.hifz.core.CadenceAction.STABILIZATION) return false;
        if (!deep) return true;
        for (int weekday = 6; weekday >= 1; weekday--) {
            java.time.DayOfWeek day = java.time.DayOfWeek.of(weekday);
            var action = universalCalendarAction(day, learningDays, mask);
            if (action == com.quransafeguard.hifz.core.CadenceAction.STABILIZATION)
                return date.getDayOfWeek() == day;
        }
        return false;
    }

    private static com.quransafeguard.hifz.core.CadenceAction universalCalendarAction(
            java.time.DayOfWeek day, int learningDays, int mask) {
        if (day == java.time.DayOfWeek.SUNDAY) return com.quransafeguard.hifz.core.CadenceAction.REVISION;
        return mask < 0 ? HifzSchedule.INSTANCE.actionFor(day, learningDays)
            : WeeklyProgramPolicy.universalAction(day, mask);
    }

    boolean usesJuzMaintenance() {
        LocalDate today = HifzClock.today();
        if (universalProfile()) return universalMaintenanceFor(p, today);
        // New personal post-An-Nās sessions use the existing hizb rotation.
        // Keep a started juki, and let a just-completed juki retain this day's receipt screen.
        return itqanPostNasMaintenance()
            && (JuzMaintenanceStore.hasDraft(p) || p.contains(JuzMaintenanceStore.RECEIPT + today))
            && !legacyItqanCheckpoint() && !p.contains(ItqanPhysicalProof11711.KEY)
            && !ItqanFourSessionStore.hasPlan(p);
    }

    JuzMaintenanceStore juzMaintenance() { return new JuzMaintenanceStore(p); }

    /** A voluntary, forward-dated programme switch never overwrites old credits. */
    public String itqanProgrammeChoice() {
        String mode=p.getString("itqanProgrammeChoiceV1","AUTO");
        return "CONSOLIDATION".equals(mode)||"ENTRETIEN".equals(mode)?mode:"AUTO";
    }

    public LocalDate itqanProgrammeStartDate() {
        String raw=p.getString("itqanProgrammeStartsOnV1","");
        return raw==null||raw.isEmpty()?null:safeDate(raw,null);
    }

    public boolean scheduleItqanProgramme(String programme,LocalDate from) {
        if (!"CONSOLIDATION".equals(programme) && !"ENTRETIEN".equals(programme))
            throw new IllegalArgumentException("Invalid Itqān programme");
        if (from==null || from.isBefore(HifzClock.today()))
            throw new IllegalArgumentException("Les journées passées sont préservées.");
        // Do not change An-Nās latch, OPEN repetition plan or any schema-6 credit.
        return p.edit().putString("itqanProgrammeChoiceV1",programme)
            .putString("itqanProgrammeStartsOnV1",from.toString()).commit();
    }

    public boolean itqanEntretienActive() {
        return ItqanRegimeStore.selectionRegime(p)
            ==ItqanMaintenancePolicy.Regime.POST_NAS_MAINTENANCE;
    }

    /**
     * Regime + protocol for the Itqān unit [entry.start, entry.end] about to be rendered — see
     * ItqanRegimeStore.resolvePlan. The legacy protocol mirrors exactly what pre-decision code
     * gave such a unit (its queue entry's own protocol, else LIGHT on the TAIL leg), and is only
     * ever used to finish a unit that was already mid-repetition before this upgrade.
     */
    ItqanRegimeStore.UnitPlan itqanUnitPlan(AnchoringQueue.Entry entry) {
        if (entry == null) throw new IllegalArgumentException("Itqān unit required");
        AnchoringQueue.Entry queued = AnchoringQueue.findByRange(anchoringQueue(), entry.start, entry.end);
        AnchoringQueue.ItqanProtocol legacy;
        if (queued != null) legacy = queued.protocol;
        else legacy = ordinalBetween(GeometryRepository.parseVerse(entry.start),
                ItqanRotationPolicy.TAIL_START, ItqanRotationPolicy.TAIL_END)
            ? AnchoringQueue.ItqanProtocol.LIGHT : AnchoringQueue.ItqanProtocol.FULL;
        return ItqanRegimeStore.resolvePlan(p, entry.start, entry.end, legacy);
    }

    boolean stampItqanUnitPlan(AnchoringQueue.Entry entry, ItqanRegimeStore.UnitPlan plan) {
        return ItqanRegimeStore.stampPlan(p, entry.start, entry.end, plan);
    }

    /** Lines of this unit that have never been credited anywhere (no Appris/Stabilisé/Acquis). */
    List<String> itqanUncreditedLines(List<String> lineIds) {
        return ItqanMaintenancePolicy.newlyCreditableLines(lineIds,
            v6LineIdSet("v6LearnedLineIds"), v6LineIdSet("v6StabilizedLineIds"),
            v6LineIdSet("v6AcquiredCreditLineIds"));
    }

    /** True only the very first time the perpetual rotation ever needs a position and none was
     *  ever persisted — see reconciledLegStartCursor for why that case can't just trust
     *  itqanRotationState's own default. */
    private boolean needsItqanRotationBootstrap() {
        return p.getString("p4ItqanRotationCursor", "").isEmpty() && !p.contains("p4AncrageLeg");
    }

    /** Runs and persists the one-time rotation bootstrap (see reconciledLegStartCursor) if it has
     *  never run before; a no-op every other call. Shared by currentAnchoringEntry (which needs
     *  the real position to pick a unit) and itqanRotationLiveCursor (display only), so neither
     *  path can ever show/use the unreconciled leg-start default. */
    private void ensureItqanRotationBootstrapped(GeometryRepository geometry) {
        if (!needsItqanRotationBootstrap()) return;
        VerseRef bootstrapped = reconciledLegStartCursor(ItqanRotationPolicy.Leg.TAIL_HUJURAT_NAS, geometry);
        if (!saveItqanRotationState(new ItqanRotationPolicy.State(
                ItqanRotationPolicy.Leg.TAIL_HUJURAT_NAS, bootstrapped, false))) {
            throw new IllegalStateException("Unable to persist Itqān rotation bootstrap");
        }
    }

    /**
     * Reported directly, from an audit requested right after the rotation-reset bug: Settings and
     * Diagnostic displayed "Position Stabilisation" from the legacy itqanCursor field — a value
     * only ever written by the Settings "reposition on invalid range" repair action, never by a
     * real session completion. It had been silently disconnected from the actual position driving
     * Stabilisation (the perpetual rotation's own itqanRotationState) since P4 replaced the older
     * cursor-based selection, so the number shown to the learner could be pure fiction. Use this
     * for any display that claims to show the current Stabilisation position instead.
     */
    public VerseRef itqanRotationLiveCursor(GeometryRepository geometry) {
        if (universalProfile()) {
            AnchoringQueue.Entry current = currentUniversalAnchoringEntry(geometry);
            return current == null ? null : GeometryRepository.parseVerse(current.start);
        }
        ensureItqanRotationBootstrapped(geometry);
        return itqanRotationState().cursor;
    }

    /**
     * Reported directly: a program that had already declared/consolidated real progress into
     * Surah 49 (Plages Acquises plus a Renforcement/Consolidation finale) got sent all the way
     * back to 49:1 the moment the rotation needed a fresh position for the first time — because
     * itqanRotationState's documented "closest safe reconstruction" for a never-tracked cursor is
     * to restart the leg from its own start. Safe in that nothing real is skipped, but costly in
     * practice: a full 35-repetition drill on material already mastered weeks earlier. Walks the
     * leg verse by verse from its start and stops at the first verse not yet fully
     * Stabilisé/Acquis, so the one-time bootstrap resumes exactly where real progress actually
     * leaves off instead of redoing it. Only ever runs once per install: currentAnchoringEntry
     * persists the result immediately via saveItqanRotationState.
     */
    private VerseRef reconciledLegStartCursor(ItqanRotationPolicy.Leg leg, GeometryRepository geometry) {
        VerseRef start = leg == ItqanRotationPolicy.Leg.TAIL_HUJURAT_NAS
            ? ItqanRotationPolicy.TAIL_START : ItqanRotationPolicy.FRONT_START;
        VerseRef end = leg == ItqanRotationPolicy.Leg.TAIL_HUJURAT_NAS
            ? ItqanRotationPolicy.TAIL_END : ItqanRotationPolicy.FRONT_END;
        LinkedHashSet<String> stabilized = v6LineIdSet("v6StabilizedLineIds");
        LinkedHashSet<String> acquired = v6LineIdSet("v6AcquiredCreditLineIds");
        // Plages Acquises is the learner's own explicit "I already know this by heart" declaration
        // (unlike promotedRanges/effectiveItqanRanges, which only mark material ELIGIBLE for
        // stabilisation work, not already stabilised) — honour it here too, so extending a declared
        // range in Settings can move the one-time bootstrap past a verse never actually drilled.
        List<VerseRange> declaredAcquired = itqanRanges();
        VerseRef cursor = start;
        while (GeometryRepository.ordinal(cursor) <= GeometryRepository.ordinal(end)) {
            boolean done = false;
            for (VerseRange range : declaredAcquired) {
                if (range.contains(cursor)) { done = true; break; }
            }
            if (!done) {
                List<String> ids = CorpusLinePolicy.ownedLineIdsForRangeOnPage(cursor, cursor, geometry);
                done = !ids.isEmpty();
                for (String id : ids) {
                    if (!stabilized.contains(id) && !acquired.contains(id)) { done = false; break; }
                }
            }
            if (!done) return cursor;
            VerseRef next = QuranCanon.INSTANCE.next(cursor);
            if (next == null || GeometryRepository.ordinal(next) <= GeometryRepository.ordinal(cursor)) break;
            cursor = next;
        }
        return end;
    }

    /** Keep final Itqan credit, rotation and An-Nas latch in one transaction. */
    private boolean alreadyCompletedItqanUnit(VerseRef start,VerseRef end) {
        return start!=null && end!=null
            && p.getString("itqanUnitStart","").isEmpty()
            && p.getString("itqanUnitEnd","").isEmpty()
            && start.toString().equals(p.getString("lastItqanCreditStart",""))
            && end.toString().equals(p.getString("lastItqanCreditEnd",""));
    }

    private SharedPreferences.Editor appendFinalItqanRotation(
            SharedPreferences.Editor editor,boolean finalBlock,VerseRef unitEnd) {
        if(!finalBlock || universalProfile())return editor;
        ItqanRotationPolicy.State next=ItqanRotationPolicy.advancedPast(itqanRotationState(),unitEnd);
        return ItqanRegimeStore.appendRotationState(p,editor,next);
    }

    /** P4: advances the perpetual Itqān leg/cursor past a just-completed unit's last verse —
     *  called once a unit's final block validates, whether that was a first build or a later
     *  reinforcement lap; never called for a non-final sub-block. */
    public boolean advanceItqanRotationPast(VerseRef unitEnd) {
        if (unitEnd == null) throw new IllegalArgumentException("unitEnd required");
        return saveItqanRotationState(ItqanRotationPolicy.advancedPast(itqanRotationState(), unitEnd));
    }

    /** P4: every physical Itqān unit spanning a leg's own fixed bounds — all of TAIL, or FRONT
     *  strictly before Sabqi's current not-yet-validated block (ItqanRotationPolicy.frontLegEnd)
     *  — independent of unconsolidatedPromotedRanges, since a perpetual Itqān lap keeps visiting
     *  a unit forever. Empty for FRONT before Sabqi has put anything behind it. Deep first-pass
     *  units keep the ~22-line weekly size (8/7/7 sub-blocks); post-An-Nās maintenance units are
     *  one hizb each (its real boundaries, clipped to the leg). Every unit is planned FULL. */
    static List<AnchoringQueue.Entry> physicalUnitsInLeg(
            ItqanRotationPolicy.Leg leg, VerseRef sabqiCurrentBlockStart, GeometryRepository geometry,
            ItqanMaintenancePolicy.Regime regime) {
        boolean tail = leg == ItqanRotationPolicy.Leg.TAIL_HUJURAT_NAS;
        VerseRef legStart = tail ? ItqanRotationPolicy.TAIL_START : ItqanRotationPolicy.FRONT_START;
        VerseRef effectiveEnd = tail ? ItqanRotationPolicy.TAIL_END
            : ItqanRotationPolicy.frontLegEnd(sabqiCurrentBlockStart);
        if (effectiveEnd == null) return Collections.emptyList();
        ArrayList<AnchoringQueue.Entry> out = new ArrayList<>();
        if (regime == ItqanMaintenancePolicy.Regime.POST_NAS_MAINTENANCE) {
            for (VerseRef[] hizb : ItqanMaintenancePolicy.hizbUnits(legStart, effectiveEnd)) {
                if (CorpusLinePolicy.ownedLineIdsForRangeOnPage(hizb[0], hizb[1], geometry).isEmpty()) continue;
                out.add(new AnchoringQueue.Entry(hizb[0].toString(), hizb[1].toString(),
                    AnchoringQueue.Origin.PROMOTED, ItqanMaintenancePolicy.protocolForNewSession(), 0));
            }
            return out;
        }
        VerseRange range = new VerseRange(legStart, effectiveEnd);
        EligibleCorpus legCorpus = EligibleCorpus.Companion.of(Collections.singletonList(range));
        VerseRef cursor = legStart;
        while (range.contains(cursor)) {
            GeometryRepository.VerseUnit unit = geometry.eligibleWeeklyStabilizationUnit(cursor, effectiveEnd, legCorpus);
            if (!CorpusLinePolicy.ownedLineIdsForRangeOnPage(unit.start, unit.end, geometry).isEmpty()) {
                out.add(new AnchoringQueue.Entry(unit.start.toString(), unit.end.toString(),
                    AnchoringQueue.Origin.PROMOTED, ItqanMaintenancePolicy.protocolForNewSession(), 0));
            }
            VerseRef next = legCorpus.next(unit.end);
            if (GeometryRepository.ordinal(next) <= GeometryRepository.ordinal(unit.end)) break;
            cursor = next;
        }
        return out;
    }

    /** P4: perpetual Itqān reinforcement of a unit whose lines are already ACQUIRED/STABILIZED —
     *  a later lap, not a first build. Repeats the full protocol exactly like a first pass but
     *  never re-touches v6 progression state or the Consolidation snowball, which already
     *  credited this material once and must never see it again as newly promoted. */
    public boolean completeItqanReinforcementBlock(int nextBlockIndex, boolean finalBlock,
                                                    VerseRef unitStart, VerseRef unitEnd,
                                                    String date, String label) {
        if (unitStart == null || unitEnd == null) throw new IllegalArgumentException("Stabilisation unit required");
        synchronized(V6_STATE_LOCK) {
            JSONObject proof=ItqanPhysicalProof11711.read(p);
            if(proof==null||!ItqanPhysicalProof11711.complete(p,null,null,
                    nextBlockIndex,finalBlock,unitStart,unitEnd,
                    proof.optString("cursor","").isEmpty()?null:
                        GeometryRepository.parseVerse(proof.optString("cursor")),date)
                    ||!legacyItqanRepetitionProof(unitStart,unitEnd))return false;
            SharedPreferences.Editor editor=p.edit()
            .putInt("itqanRep", 0).putInt("itqanAssisted", 0).putInt("itqanFinalReveals", 0)
            .putInt("itqanBlockIndex", finalBlock ? 0 : Math.max(0, nextBlockIndex))
            .putString("itqanUnitStart", finalBlock ? "" : unitStart.toString())
            .putString("itqanUnitEnd", finalBlock ? "" : unitEnd.toString())
            .putLong("itqanElapsedMs", 0L)
            .putString("lastItqanDate", date).putString("lastItqanLabel", label)
            .putString("lastItqanCreditStart", unitStart.toString())
            .putString("lastItqanCreditEnd", unitEnd.toString())
            .putString("itqanBonusSnapshotV1", "")
             .remove(ItqanPhysicalProof11711.KEY)
            .putString("itqanTinyBlockDecisionValue", "")
            ;
            return appendFinalItqanRotation(editor,finalBlock,unitEnd).commit();
        }
    }

    /**
     * P4: the perpetual Itqān rotation's own current unit — TAIL(Al-Hujurāt→An-Nās) then
     * FRONT(Al-Baqara→wherever Sabqi has actually reached) then TAIL again, forever. Every
     * physical unit in bounds is visited on its turn regardless of Stabilisation/Acquis status;
     * status only decides, once a unit is reached, whether the session builds it (still pending)
     * or gives it another full reinforcement pass (already ACQUIRED from an earlier lap) — see
     * HifzSessionActivity.validateItqan and completeItqanReinforcementBlock. Consolidation needs
     * no separate ordering of its own: it only ever processes material that has already cleared
     * Stabilisation here, so it inherits this same order for free.
     */
    public AnchoringQueue.Entry currentAnchoringEntry(GeometryRepository geometry) {
        if (universalProfile()) return currentUniversalAnchoringEntry(geometry);
        // Dashboard/Settings may query this even while a frozen physical-line
        // window is open. Never invoke the old 22-line picker then: at An-Nas
        // it could flip the rotation leg before ×40/V6 completion.
        ItqanFourSessionSnapshot frozen=ItqanFourSessionStore.read(p,geometry);
        if(frozen!=null) {
            if(frozen.sessionIndex>=frozen.plan.sessions.size())throw new IllegalStateException("Completed Itqan snapshot not closed");
            ItqanFourSessionPolicy.Session slot=frozen.plan.sessions.get(frozen.sessionIndex);
            if(frozen.blockIndex>=slot.blocks.size())
                throw new IllegalStateException("Frozen Itqan cursor outside current slot");
            ItqanFourSessionPolicy.Block part=slot.blocks.get(frozen.blockIndex);
            List<GeometryRepository.LineMeta> lines=geometry.linesForExactIds(part.lineIds);
            GeometryRepository.LineMeta first=lines.get(0),last=lines.get(lines.size()-1);
            VerseRef start=first.verses.get(0);
            VerseRef end=last.verses.get(last.verses.size()-1);
            return new AnchoringQueue.Entry(start.toString(),end.toString(),
                AnchoringQueue.Origin.PROMOTED,AnchoringQueue.ItqanProtocol.FULL,0);
        }
        if (!p.getBoolean("anchoringQueueInitialized", false)
                && !reconcileAnchoringQueue(geometry)) {
            throw new IllegalStateException("Unable to persist anchoring queue");
        }
        ensureItqanRotationBootstrapped(geometry);
        String retryText = p.getString("anchoringRetryAfterDate", "");
        LocalDate retry = safeDate(retryText, null);
        if (retry != null) {
            if (!HifzClock.today().isAfter(retry)) return null;
            if (!p.edit().putString("anchoringRetryAfterDate", "").commit())
                throw new IllegalStateException("Unable to clear Stabilisation retry deferral");
        }
        AnchoringQueue.Entry inProgress = inProgressAnchoringEntry();
        if (inProgress != null) {
            // Reported directly: a session already mid-repetition on a unit the (now-fixed)
            // bootstrap would never have picked in the first place — because it sits entirely
            // inside a declared Plage Acquise — kept reappearing no matter what the bootstrap fix
            // computed, since this in-progress check runs first and just resumes it verbatim.
            // Discard that stale progress here so the fresh-pick logic below actually gets a turn.
            // Never done for genuine reinforcement-lap material: physicalUnitsInLeg deliberately
            // revisits every unit forever regardless of Stabilisation/Acquis status, and only the
            // one-time bootstrap itself needs to skip declared material on the very first lap.
            if (!fullyDeclaredAcquired(inProgress.start, inProgress.end, geometry)) return inProgress;
            if (!discardStaleItqanProgress()) {
                throw new IllegalStateException("Unable to discard a stale Stabilisation session");
            }
        }

        LocalDate today = HifzClock.today();
        if (weeklyProgramFor(today) == WeeklyProgram.RECOMMENDED && !itqanPostNasMaintenance()
                && !p.contains(ItqanPhysicalProof11711.KEY) && !legacyItqanCheckpoint()) {
            if (weeklyItqanPageClosed(today)) return null;
            ItqanFourSessionPolicy.Plan plan = weeklyItqanCandidate(geometry, itqanRotationState());
            if (plan != null) {
                List<GeometryRepository.LineMeta> physical = geometry.linesForExactIds(
                    plan.sessions.get(0).blocks.get(0).lineIds);
                VerseRef start = physical.get(0).verses.get(0);
                GeometryRepository.LineMeta last = physical.get(physical.size()-1);
                VerseRef end = last.verses.get(last.verses.size()-1);
                return new AnchoringQueue.Entry(start.toString(), end.toString(),
                    AnchoringQueue.Origin.PROMOTED, AnchoringQueue.ItqanProtocol.FULL, 0);
            }
        }
        AnchoringQueue.Entry remainder=legacyFourDateRemainder(geometry);
        if(remainder!=null)return remainder;
        ItqanRotationPolicy.State original = itqanRotationState();
        ItqanRotationPolicy.State state = original;
        VerseRef sabqiFrontier = currentSabqiPosition(geometry);
        ItqanMaintenancePolicy.Regime regime = ItqanRegimeStore.selectionRegime(p);
        ItqanRotationPolicy.Pick pick = ItqanRotationPolicy.pick(original,
            leg -> cachedUnitsInLeg(leg, sabqiFrontier, geometry, regime));
        state = pick.state;
        AnchoringQueue.Entry selected = pick.unit;
        if (selected == null) return null; // nothing physical at all
        boolean moved = state.leg != original.leg || !state.cursor.equals(original.cursor)
            || state.initialTailCompleted != original.initialTailCompleted;
        if (moved && !saveItqanRotationState(state)) {
            throw new IllegalStateException("Unable to persist Itqān rotation state");
        }
        return selected;
    }

    private AnchoringQueue.Entry currentUniversalAnchoringEntry(GeometryRepository geometry) {
        if (!universalDeepEnabled() || anchoringDeferredToday()) return null;
        VerseRef openStart = itqanUnitStart();
        VerseRef openEnd = itqanUnitEnd();
        if (openStart != null && openEnd != null) return universalEntry(openStart, openEnd);
        Set<String> alreadyWorked = v6LineIdSet("v6StabilizedLineIds");
        alreadyWorked.addAll(v6LineIdSet("v6AcquiredCreditLineIds"));
        for (VerseRange range : unconsolidatedPromotedRanges()) {
            EligibleCorpus corpus = EligibleCorpus.Companion.of(Collections.singletonList(range));
            VerseRef cursor = range.getStart();
            while (range.contains(cursor)) {
                GeometryRepository.VerseUnit unit =
                    geometry.eligibleWeeklyStabilizationUnit(cursor, range.getEndInclusive(), corpus);
                List<String> lines = universalOwnedLineIds(unit.start, unit.end, geometry);
                if (!lines.isEmpty() && Collections.disjoint(alreadyWorked, lines))
                    return universalEntry(unit.start, unit.end);
                VerseRef next = QuranCanon.INSTANCE.next(cursor);
                if (next == null || next.compareTo(cursor) <= 0) break;
                cursor = next;
            }
        }
        return null;
    }

    private static List<String> universalOwnedLineIds(VerseRef start, VerseRef end, GeometryRepository geometry) {
        List<String> owned = new ArrayList<>();
        for (int index = geometry.firstLineIndex(start); index <= geometry.lastLineIndex(end); index++) {
            GeometryRepository.LineMeta line = geometry.line(index);
            VerseRef owner = CorpusLinePolicy.ownerVerse(line);
            if (owner.compareTo(start) >= 0 && owner.compareTo(end) <= 0) owned.add(line.id);
        }
        return owned;
    }

    private static AnchoringQueue.Entry universalEntry(VerseRef start, VerseRef end) {
        return new AnchoringQueue.Entry(start.toString(), end.toString(), AnchoringQueue.Origin.PROMOTED,
            ItqanMaintenancePolicy.protocolForNewSession(), 0);
    }

    /** Compatibility at the exact V1 -> ordinary boundary only. Keep the
     * remainder of the containing historical unit instead of rounding up to
     * the next unit's start. No cursor, credit or protocol is written here. */
    private AnchoringQueue.Entry legacyFourDateRemainder(GeometryRepository geometry) {
        String id=p.getString("itqanFourNextPhysicalLineIdV1","");
        if(id.isEmpty()||itqanPostNasMaintenance())return null;
        GeometryRepository.LineMeta first=geometry.linesForExactIds(Collections.singletonList(id)).get(0);
        if(first.globalIndex==0)return null;
        GeometryRepository.LineMeta previous=geometry.line(first.globalIndex-1);
        VerseRef expected=com.quransafeguard.hifz.core.QuranCanon.INSTANCE.next(
            previous.verses.get(previous.verses.size()-1));
        ItqanRotationPolicy.State state=itqanRotationState();
        if(state.leg!=ItqanRotationPolicy.Leg.TAIL_HUJURAT_NAS
                ||expected==null||!state.cursor.equals(expected))return null;
        VerseRef owner=CorpusLinePolicy.ownerVerse(first);
        for(AnchoringQueue.Entry unit:cachedUnitsInLeg(state.leg,currentSabqiPosition(geometry),
                geometry,ItqanMaintenancePolicy.Regime.DEEP_FIRST_PASS)) {
            VerseRef start=GeometryRepository.parseVerse(unit.start),end=GeometryRepository.parseVerse(unit.end);
            if(owner.compareTo(start)>=0&&owner.compareTo(end)<=0)
                return new AnchoringQueue.Entry(owner.toString(),unit.end,unit.origin,unit.protocol,unit.failures);
        }
        throw new IllegalStateException("Unresolved legacy physical Itqan boundary");
    }

    /** A V1 page can end inside a verse. Keep only its still-due physical
     * continuation when rendering/restoring the ordinary compatibility unit. */
    List<String> ordinaryItqanLineIds(VerseRef start,VerseRef end,GeometryRepository geometry) {
        if (universalProfile()) return universalOwnedLineIds(start,end,geometry);
        List<String> owned=CorpusLinePolicy.ownedLineIdsForRangeOnPage(start,end,geometry);
        AnchoringQueue.Entry remainder=legacyFourDateRemainder(geometry);
        if(remainder==null||!remainder.start.equals(start.toString())||!remainder.end.equals(end.toString()))return owned;
        String first=p.getString("itqanFourNextPhysicalLineIdV1","");
        int at=owned.indexOf(first);
        if(at<0)throw new IllegalStateException("Lost legacy physical Itqan continuation");
        return Collections.unmodifiableList(new ArrayList<>(owned.subList(at,owned.size())));
    }

    /** Read-only position of the current Stabilisation unit in the whole rotation (TAIL then FRONT). */
    static final class ItqanRotationProgress {
        final int index;
        final int total;
        final VerseRef start;
        ItqanRotationProgress(int index, int total, VerseRef start) {
            this.index = index; this.total = total; this.start = start;
        }
    }

    /**
     * Display only (Parcours Hifz › Stabilisation): where today's unit sits among the persisted
     * leg plans. Never moves the cursor or rewrites anything beyond the plan cache those plans
     * already use; null when the unit cannot be located exactly.
     */
    ItqanRotationProgress itqanRotationProgress(GeometryRepository geometry) {
        try {
            AnchoringQueue.Entry entry = inProgressAnchoringEntry();
            if (entry == null) entry = currentAnchoringEntry(geometry);
            if (entry == null) return null;
            VerseRef sabqi = currentSabqiPosition(geometry);
            ItqanMaintenancePolicy.Regime regime = ItqanRegimeStore.selectionRegime(p);
            List<AnchoringQueue.Entry> tail = cachedUnitsInLeg(ItqanRotationPolicy.Leg.TAIL_HUJURAT_NAS, sabqi, geometry, regime);
            List<AnchoringQueue.Entry> front = cachedUnitsInLeg(ItqanRotationPolicy.Leg.FRONT_BAQARA_HUJURAT, sabqi, geometry, regime);
            int total = tail.size() + front.size();
            for (int i = 0; i < tail.size(); i++) {
                if (tail.get(i).start.equals(entry.start)) return new ItqanRotationProgress(i + 1, total, GeometryRepository.parseVerse(entry.start));
            }
            for (int i = 0; i < front.size(); i++) {
                if (front.get(i).start.equals(entry.start)) return new ItqanRotationProgress(tail.size() + i + 1, total, GeometryRepository.parseVerse(entry.start));
            }
            return null;
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    static final String LEG_PLAN_PREFIX = "itqanLegPlanV1.";

    /**
     * A leg's physical units, persisted and reused until its inputs change: the leg, its real end
     * (FRONT moves only when Sabqi validates a new block) and the regime. The plan is a pure function of those inputs, so reusing it is exact — it only spares
     * re-walking the ~9 000 Mushaf lines on every screen.
     */
    List<AnchoringQueue.Entry> cachedUnitsInLeg(ItqanRotationPolicy.Leg leg, VerseRef sabqiCurrentBlockStart,
                                                GeometryRepository geometry, ItqanMaintenancePolicy.Regime regime) {
        VerseRef end = leg == ItqanRotationPolicy.Leg.TAIL_HUJURAT_NAS
            ? ItqanRotationPolicy.TAIL_END : ItqanRotationPolicy.frontLegEnd(sabqiCurrentBlockStart);
        if (end == null) return Collections.emptyList();
        String signature = "v4|" + leg.name() + "|" + end + "|" + regime.name();
        String raw = p.getString(LEG_PLAN_PREFIX + leg.name(), "");
        if (raw != null && raw.startsWith(signature + "\n")) {
            try {
                ArrayList<AnchoringQueue.Entry> cached = new ArrayList<>();
                for (String row : raw.substring(signature.length() + 1).split("\n")) {
                    if (row.isEmpty()) continue;
                    String[] range = row.split(" ");
                    GeometryRepository.parseVerse(range[0]);
                    GeometryRepository.parseVerse(range[1]);
                    cached.add(new AnchoringQueue.Entry(range[0], range[1], AnchoringQueue.Origin.PROMOTED,
                        ItqanMaintenancePolicy.protocolForNewSession(), 0));
                }
                return Collections.unmodifiableList(cached);
            } catch (RuntimeException corrupt) {
                // fall through: recompute and overwrite
            }
        }
        List<AnchoringQueue.Entry> units = physicalUnitsInLeg(leg, sabqiCurrentBlockStart, geometry, regime);
        StringBuilder out = new StringBuilder(signature).append('\n');
        for (AnchoringQueue.Entry unit : units) out.append(unit.start).append(' ').append(unit.end).append('\n');
        p.edit().putString(LEG_PLAN_PREFIX + leg.name(), out.toString()).apply();
        return units;
    }

    /** True only when every verse of [startText, endText] sits inside a declared Plage Acquise. */
    private boolean fullyDeclaredAcquired(String startText, String endText, GeometryRepository geometry) {
        VerseRef start = GeometryRepository.parseVerse(startText);
        VerseRef end = GeometryRepository.parseVerse(endText);
        List<String> ids = CorpusLinePolicy.ownedLineIdsForRangeOnPage(start, end, geometry);
        if (ids.isEmpty()) return false;
        List<VerseRange> declared = itqanRanges();
        for (VerseRef verse : geometry.versesForRange(start, end)) {
            boolean covered = false;
            for (VerseRange range : declared) if (range.contains(verse)) { covered = true; break; }
            if (!covered) return false;
        }
        return true;
    }

    /** Clears an in-progress Stabilisation session's rep/block/unit state. Used both here (a
     *  session pinned to declared-Acquis material) and by HifzSessionActivity.renderItqan (a saved
     *  itqanUnitStart/End that no longer matches currentAnchoringEntry's own current unit — see
     *  that call site for the concrete bug this recovers from). */
    boolean discardStaleItqanProgress() {
        return p.edit()
            .putInt("itqanRep", 0).putInt("itqanBlockIndex", 0)
            .putInt("itqanAssisted", 0).putInt("itqanFinalReveals", 0)
            .putString("itqanUnitStart", "").putString("itqanUnitEnd", "")
            .putLong("itqanElapsedMs", 0L)
            .putString("itqanBonusSnapshotV1", "")
            .putString("itqanTinyBlockDecisionValue", "")
            .commit();
    }

    private static String snowballAnchorKey(ConsolidationCycleEngine.Family family) {
        return family == ConsolidationCycleEngine.Family.LEARNING
            ? "learningSnowballWeekAnchor" : "stabilizationSnowballWeekAnchor";
    }

    private static String snowballUnitsKey(ConsolidationCycleEngine.Family family) {
        return family == ConsolidationCycleEngine.Family.LEARNING
            ? "learningSnowballUnitIds" : "stabilizationSnowballUnitIds";
    }

    private static String snowballHistoryKey(ConsolidationCycleEngine.Family family) {
        return family == ConsolidationCycleEngine.Family.LEARNING
            ? "learningSnowball8WeekHistory" : "stabilizationSnowball8WeekHistory";
    }

    /** A due history is not proof of ×7/×10 evening work. Earned receipts are
     * durable per physical block and never inferred from dates alone. */
    private static String earnedEveningKey(ConsolidationCycleEngine.Family family) {
        return family==ConsolidationCycleEngine.Family.LEARNING
            ?"v6LearningEarnedEveningUnitsV1":"v6StabilizationEarnedEveningUnitsV1";
    }

    private LinkedHashSet<String> earnedEveningUnits(ConsolidationCycleEngine.Family family) {
        try {
            JSONArray raw=new JSONArray(p.getString(earnedEveningKey(family),"[]"));
            LinkedHashSet<String> out=new LinkedHashSet<>();
            for(int i=0;i<raw.length();i++) {
                String id=raw.getString(i);
                if(id.isEmpty())throw new IllegalStateException("Empty unit receipt");
                out.add(id);
            }
            return out;
        }catch(Exception corrupt){
            throw new IllegalStateException("Corrupt Hifz evening receipts: fail closed",corrupt);
        }
    }

    private static String unitReceiptsJson(Set<String> ids) {
        JSONArray arr=new JSONArray();
        for(String id:ids)arr.put(id);
        return arr.toString();
    }

    /** Exact verified repetitions: on STABILIZATION only newest block is ×7,
     * older blocks receive ×1; LEARNING repeats every physical block ×10. */
    private static List<String> earnedFromClosedEvening(
            ConsolidationCycleEngine.Session done,ConsolidationCycleEngine.Family family) {
        if(done==null||!done.open()||!done.readyToClose()||done.cycle()==null
                ||done.cycle().family()!=family)
            throw new IllegalStateException("Complete frozen evening proof required");
        List<ConsolidationCycleEngine.Unit> units=done.cycle().units();
        if(units.isEmpty())throw new IllegalStateException("Empty frozen evening");
        ArrayList<String> earned=new ArrayList<>();
        if(family==ConsolidationCycleEngine.Family.STABILIZATION){
            // Composite days can have several same-surah NEW ×7 subblocks.
            // A combined old ×1 pass NEVER earns a ×7 receipt.
            ArrayList<String> exactPhysicalOrder = new ArrayList<>();
            boolean hasFinalPass = false;
            for(int i=0;i<units.size();i++){
                ConsolidationCycleEngine.Unit unit=units.get(i);
                if(unit.protocol()==ConsolidationCycleEngine.Protocol.SNOWBALL_ALL_PARTS
                        || unit.protocol()==ConsolidationCycleEngine.Protocol.SNOWBALL_ALL_PARTS_FIVE){
                    // The whole must come AFTER its separately verified parts.
                    if(hasFinalPass || i!=units.size()-1 || exactPhysicalOrder.isEmpty()
                            || !exactPhysicalOrder.equals(
                                ConsolidationPhysicalUnitPolicy.decodeLineUnit(unit.id())))
                        throw new IllegalStateException("Final all-parts pass is not the exact physical group");
                    hasFinalPass=true;
                } else if(unit.protocol()==ConsolidationCycleEngine.Protocol.SNOWBALL_STABILIZATION_SEVEN
                        || unit.protocol()==ConsolidationCycleEngine.Protocol.SNOWBALL_CONTINUOUS){
                    exactPhysicalOrder.addAll(ConsolidationPhysicalUnitPolicy.decodeLineUnit(unit.id()));
                    if(unit.protocol()==ConsolidationCycleEngine.Protocol.SNOWBALL_STABILIZATION_SEVEN)
                        earned.add(unit.id());
                } else throw new IllegalStateException("Invalid Stabilisation evening protocol");
            }
            if(new LinkedHashSet<>(exactPhysicalOrder).size()!=exactPhysicalOrder.size())
                throw new IllegalStateException("Overlapping physical lines in evening cycle");
            if(earned.isEmpty())throw new IllegalStateException("Missing NEW ×7 receipts");
        } else {
            // An extra continuous pass exists ONLY when at least two physical
            // blocks really follow one another on the Mushaf. Older OPEN
            // sessions retain their exact frozen units; disjoint physical
            // blocks legitimately close without an invented combined pass.
            int physical=units.size();
            if(units.size()>=3) {
                ArrayList<String> candidateParts=new ArrayList<>();
                for(int i=0;i<units.size()-1;i++)candidateParts.add(units.get(i).id());
                String candidate=ConsolidationPhysicalUnitPolicy.encodeContinuousUnit(candidateParts);
                if(candidate.equals(units.get(units.size()-1).id()))physical--;
            }
            LinkedHashSet<String> seenLines=new LinkedHashSet<>();
            for(int i=0;i<physical;i++){
                ConsolidationCycleEngine.Unit unit=units.get(i);
                if(unit.protocol()!=ConsolidationCycleEngine.Protocol.SNOWBALL)
                    throw new IllegalStateException("Missing ×10 physical Renforcement");
                for(String line:ConsolidationPhysicalUnitPolicy.decodeLineUnit(unit.id()))
                    if(!seenLines.add(line))
                        throw new IllegalStateException("Overlapping Sabqi physical lines in one evening");
                earned.add(unit.id());
            }
            if(physical<units.size()) {
                ConsolidationCycleEngine.Unit continuous=units.get(units.size()-1);
                if(earned.size()<2 || continuous.protocol()!=ConsolidationCycleEngine.Protocol.SNOWBALL
                        || !continuous.id().equals(ConsolidationPhysicalUnitPolicy.encodeContinuousUnit(earned)))
                    throw new IllegalStateException("Invalid frozen Sabqi continuous pass");
            }
        }
        return earned;
    }

    private static final String POST_NAS_WEEK_ANCHOR="postNasMaintainedWeekAnchorV1";
    private static final String POST_NAS_WEEK_UNITS="postNasMaintainedHizbsV1";
    private static final String POST_NAS_WEEK_DONE="postNasConsolidationCompletedWeekSnapshotV1";
    private static final int SNOWBALL_EXTENDED_WEEKS = 4; // historical acquired material rotates to ordinary review; unacquired never expires

    private static LocalDate mondayOf(LocalDate date) {
        return date.minusDays(date.getDayOfWeek().getValue() - 1L);
    }

    /**
     * This week's (Monday-anchored) accumulated snowball units, or an empty array if the stored
     * accumulator belongs to an earlier, never Sunday-reviewed week — that week's evening work is
     * discarded rather than carried forward or allowed to grow past the configured weekly day
     * count for this family (learningDaysPerWeek/itqanDaysPerWeek).
     */

    /** One exact physical unit per successfully completed maintenance session. */
    static void appendPostNasMaintainedUnit(SharedPreferences prefs, SharedPreferences.Editor editor,
            LocalDate date, List<String> lines) {
        JSONArray maintained=postNasMaintainedUnits(prefs,date);
        String unit=ConsolidationPhysicalUnitPolicy.encodeLineUnit(lines);
        for(int i=0;i<maintained.length();i++)
            if(unit.equals(maintained.optString(i)))return;
        maintained.put(unit);
        editor.putString(POST_NAS_WEEK_ANCHOR,mondayOf(date).toString());
        editor.putString(POST_NAS_WEEK_UNITS,maintained.toString());
    }

    /** Completed Maintien hizbs, pinned to their actual calendar week. */
    private JSONArray postNasMaintainedHizbs(LocalDate date) {
        return postNasMaintainedUnits(p,date);
    }

    private static JSONArray postNasMaintainedUnits(SharedPreferences prefs, LocalDate date) {
        if(!mondayOf(date).toString().equals(prefs.getString(POST_NAS_WEEK_ANCHOR,"")))
            return new JSONArray();
        try { return new JSONArray(prefs.getString(POST_NAS_WEEK_UNITS,"[]")); }
        catch(Exception invalid) { throw new IllegalStateException("Invalid saved Maintien history",invalid); }
    }

    /** Once after the last planned Itqan day, normally Saturday; not a Sunday finale. */
    private boolean postNasConsolidationDay(LocalDate date) {
        if(date.getDayOfWeek()==java.time.DayOfWeek.SUNDAY)return false;
        for(LocalDate next=date.plusDays(1);next.getDayOfWeek()!=java.time.DayOfWeek.SUNDAY;next=next.plusDays(1)){
            if(WeeklyProgramPolicy.actionFor(this,next,learningDaysPerWeek())==CadenceAction.STABILIZATION)return false;
        }
        return true;
    }

    private String postNasConsolidationSnapshot(LocalDate date) {
        JSONArray units=postNasMaintainedHizbs(date);
        if (universalProfile()) {
            String old = mondayOf(date)+"|"+units.toString();
            LinkedHashSet<String> selected = new LinkedHashSet<>();
            if (!old.equals(p.getString(POST_NAS_WEEK_DONE,""))) {
                for (int i = 0; i < units.length(); i++) selected.add(units.optString(i));
            }
            int max = ConsolidationCycleEngine.maxUnitsFor(ConsolidationCycleEngine.Protocol.POST_NAS_WEEKLY_MASKED);
            for (String id : juzMaintenance().pendingReviews(date).values()) {
                if (selected.size() == max) break;
                selected.add(id);
            }
            units = new JSONArray(selected);
        }
        return units.length()==0?"":mondayOf(date).toString()+"|"+units.toString();
    }

    private boolean postNasConsolidationPending(LocalDate date) {
        String snapshot=postNasConsolidationSnapshot(date);
        return postNasConsolidationDay(date)&&!snapshot.isEmpty()
            && (universalProfile() || !snapshot.equals(p.getString(POST_NAS_WEEK_DONE,"")));
    }

    boolean universalMaintenanceReviewDue(LocalDate date) {
        if (!universalProfile()) return false;
        String openDate = unfinishedConsolidationSessionDate(
            ConsolidationCycleEngine.Family.STABILIZATION, "stabilization-");
        if (openDate != null) {
            var open = restoreConsolidationSession(new ConsolidationCycleEngine(),
                ConsolidationCycleEngine.Family.STABILIZATION, "stabilization-" + openDate);
            return date.toString().equals(openDate) && open != null
                && open.cycle().units().get(0).protocol() == ConsolidationCycleEngine.Protocol.POST_NAS_WEEKLY_MASKED;
        }
        return universalMaintenanceEnabled() && postNasConsolidationPending(date);
    }

    private List<ConsolidationCycleEngine.Unit> postNasConsolidationUnits(LocalDate date) {
        if(!postNasConsolidationPending(date))return Collections.emptyList();
        String snapshot = postNasConsolidationSnapshot(date);
        JSONArray hizbs;
        try {
            hizbs = new JSONArray(snapshot.substring(snapshot.indexOf('|')+1));
        } catch (JSONException invalid) {
            throw new IllegalStateException("Unreadable weekly maintenance review source", invalid);
        }
        ArrayList<ConsolidationCycleEngine.Unit> units=new ArrayList<>();
        for(int i=0;i<hizbs.length();i++) {
            String id=hizbs.optString(i,"");
            if(id.isEmpty())throw new IllegalStateException("Empty maintained hizb");
            units.add(new ConsolidationCycleEngine.Unit(id,
                ConsolidationCycleEngine.Protocol.POST_NAS_WEEKLY_MASKED));
        }
        if(units.size()>ConsolidationCycleEngine.maxUnitsFor(
                ConsolidationCycleEngine.Protocol.POST_NAS_WEEKLY_MASKED))
            throw new IllegalStateException("More than six Maintien hizbs in a week");
        return Collections.unmodifiableList(units);
    }

    private static boolean maintainedUnitsMatch(LocalDate day, String snapshot,
            List<ConsolidationCycleEngine.Unit> units) throws org.json.JSONException {
        String prefix = mondayOf(day) + "|";
        if (!snapshot.startsWith(prefix)) return false;
        JSONArray expected = new JSONArray(snapshot.substring(prefix.length()));
        if (expected.length() != units.size()) return false;
        for (int i = 0; i < units.size(); i++) {
            var unit = units.get(i);
            if (unit.protocol() != ConsolidationCycleEngine.Protocol.POST_NAS_WEEKLY_MASKED
                    || !unit.id().equals(expected.getString(i))) return false;
        }
        return true;
    }

    private JSONArray rolledSnowballUnits(ConsolidationCycleEngine.Family family, LocalDate today) {
        String weekAnchor = mondayOf(today).toString();
        if (!weekAnchor.equals(p.getString(snowballAnchorKey(family), ""))) return new JSONArray();
        try { return new JSONArray(p.getString(snowballUnitsKey(family), "[]")); }
        catch (Exception error) {
            // An invalid in-week accumulator cannot be interpreted as zero
            // completed physical units. Block the edit instead of overwriting
            // the missing historic queue or losing access to its receipts.
            throw new IllegalStateException("Corrupt weekly Hifz snowball units: preserve backup",error);
        }
    }

    /**
     * The {anchor, units, history} triple a state-changing edit should merge in atomically so
     * today's fresh Appris/Stabilisé physical unit joins this week's Renforcement/Consolidation
     * snowball, and the rolling 8-week history Sunday's extended review reads from, in the very
     * same commit that created it.
     */
    private java.util.Map<String, String> weeklySnowballAppendEntries(
            ConsolidationCycleEngine.Family family, List<String> unitLineIds, LocalDate today) {
        return weeklySnowballAppendUnits(family, Collections.singletonList(unitLineIds), today);
    }

    /** Several frozen physical units enrolled by one commit (a post-An-Nās maintenance session
     *  whose new lines re-plan as two half-page blocks), in order, under the same weekly cap. */
    private java.util.Map<String, String> weeklySnowballAppendUnits(
            ConsolidationCycleEngine.Family family, List<List<String>> units, LocalDate today) {
        JSONArray current = rolledSnowballUnits(family, today);
        // A four-date window may have >4 independent surah-local subblocks.
        // Its cap is physical SUBBLOCKS, not the number of Itqan dates. Legacy
        // weekly plans keep their original caps while their OPEN state runs out.
        int learningDays = learningDaysPerWeek(today);
        int weeklyCap = family == ConsolidationCycleEngine.Family.LEARNING
            ? learningDays
            : ItqanFourSessionStore.hasPlan(p) ? 30 : 6 - learningDays;
        for (List<String> unitLineIds : units) {
            if (current.length() < weeklyCap) current.put(ConsolidationPhysicalUnitPolicy.encodeLineUnit(unitLineIds));
        }
        java.util.LinkedHashMap<String, String> out = new java.util.LinkedHashMap<>();
        out.put(snowballAnchorKey(family), mondayOf(today).toString());
        out.put(snowballUnitsKey(family), current.toString());
        out.put(snowballHistoryKey(family), appendToSnowballHistory(family, units, today).toString());
        return out;
    }

    /**
     * Rolling 8-calendar-week (Monday-anchored) history of every physical block promoted this
     * family's way, retained so Sunday's extended review (stabilizationSnowballFinalUnits/
     * learningSnowballFinalUnits) can re-read the current + 7 previous weeks' material instead of
     * just the current week. Pruned to the current + 7 previous week-entries on every append —
     * except a week whose blocks haven't all graduated to Acquis yet (weekFullyAcquired), which is
     * kept regardless of age so a long absence spanning an unrun Sunday can never quietly drop a
     * block that was never actually promoted.
     */
    private JSONArray appendToSnowballHistory(
            ConsolidationCycleEngine.Family family, List<List<String>> units, LocalDate today) {
        String weekAnchor = mondayOf(today).toString();
        JSONArray history;
        try { history = new JSONArray(p.getString(snowballHistoryKey(family), "[]")); }
        catch (Exception malformed) {
            // P0: silently resetting corrupt multi-week history loses every
            // ungraduated older Sabqi/Itqan block at the next lesson commit.
            // No credit, cursor or receipt may advance when provenance is damaged.
            throw new IllegalStateException("Corrupt Hifz snowball history: preserve original",malformed);
        }

        try {
            JSONObject currentWeek = null;
            for (int i = 0; i < history.length(); i++) {
                JSONObject week = history.optJSONObject(i);
                if (week != null && weekAnchor.equals(week.optString("week"))) { currentWeek = week; break; }
            }
            if (currentWeek == null) {
                currentWeek = new JSONObject().put("week", weekAnchor).put("units", new JSONArray());
                history.put(currentWeek);
            }
            for (List<String> unitLineIds : units) {
                currentWeek.getJSONArray("units").put(ConsolidationPhysicalUnitPolicy.encodeLineUnit(unitLineIds));
            }
        } catch (Exception error) {
            throw new IllegalStateException("Unable to update the snowball's 8-week history", error);
        }

        LocalDate cutoff = mondayOf(today).minusWeeks(SNOWBALL_EXTENDED_WEEKS - 1L);
        LinkedHashSet<String> acquired = v6LineIdSet("v6AcquiredCreditLineIds");
        JSONArray pruned = new JSONArray();
        for (int i = 0; i < history.length(); i++) {
            JSONObject week = history.optJSONObject(i);
            if (week == null) continue;
            LocalDate weekStart = safeDate(week.optString("week"), null);
            if (weekStart == null) continue;
            if (!weekStart.isBefore(cutoff) || !weekFullyAcquired(week, acquired)) pruned.put(week);
        }
        return pruned;
    }

    /**
     * A week older than the 8-week cutoff is only safe to drop once every block it produced has
     * actually been graduated to Acquis — otherwise a long absence spanning an unrun Sunday could
     * silently retire a block that never got its promotion pass, leaving it stuck at Stabilisé/
     * Appris forever. An ungraduated week is kept past the cutoff and simply keeps resurfacing in
     * extendedSnowballUnits until the next Sunday that actually runs graduates it.
     */
    private boolean weekFullyAcquired(JSONObject week, java.util.Set<String> acquired) {
        JSONArray units = week.optJSONArray("units");
        if (units == null) return true;
        for (int u = 0; u < units.length(); u++) {
            String encoded = units.optString(u, "");
            if (encoded.isEmpty()) continue;
            if (!acquired.containsAll(ConsolidationPhysicalUnitPolicy.decodeLineUnit(encoded))) return false;
        }
        return true;
    }

    /**
     * This week's accumulated snowball units, tagged for the given review pass: each day's block
     * on its own, plus — once there are at least two — one extra unit combining every accumulated
     * block's lines into a single continuous pass, so the growing week is also read as one whole,
     * not just as separate blocks.
     */
    private List<ConsolidationCycleEngine.Unit> weeklySnowballUnits(
            ConsolidationCycleEngine.Family family, LocalDate today, ConsolidationCycleEngine.Protocol protocol) {
        JSONArray current = rolledSnowballUnits(family, today);
        ArrayList<String> encodedBlocks = new ArrayList<>();
        for (int i = 0; i < current.length(); i++) encodedBlocks.add(current.optString(i));
        ArrayList<ConsolidationCycleEngine.Unit> out = new ArrayList<>();
        for (String encoded : encodedBlocks) out.add(new ConsolidationCycleEngine.Unit(encoded, protocol));
        if (encodedBlocks.size() > 1) {
            out.add(new ConsolidationCycleEngine.Unit(
                ConsolidationPhysicalUnitPolicy.encodeContinuousUnit(encodedBlocks), protocol));
        }
        return Collections.unmodifiableList(out);
    }

    /**
     * First-pass Itqan recovery: a physical block may have been Stabilised last week
     * but missed its verified ×7 evening receipt (for example 525:8..525:14).
     * The old week is not an excuse to drop it forever. Re-offer the exact
     * unreceipted physical block at the NEXT eligible evening session.
     *
     * Historical snowball entries are evidence that lines were Stabilised, NOT
     * evidence that evening repetitions were completed. This read-only planner
     * never manufactures receipts or Acquis credit. A genuine frozen ×7 cycle
     * must still complete and commit through completeSnowballEvening().
     *
     * Keep current-week units in their original order, even if already earned:
     * they receive only the ×1 continuous pass while overdue units earn ×7.
     * Cap the oldest outstanding units before the composite 31-unit limit;
     * the remainder stays in history and will be offered on later days.
     */
    private JSONArray stabilizationEveningSource(LocalDate today) {
        JSONArray current = rolledSnowballUnits(ConsolidationCycleEngine.Family.STABILIZATION, today);
        if (itqanPostNasMaintenance()) return current;
        JSONArray history;
        try {
            history = new JSONArray(p.getString(
                snowballHistoryKey(ConsolidationCycleEngine.Family.STABILIZATION), "[]"));
        } catch (Exception invalid) {
            throw new IllegalStateException("Invalid Stabilisation history; cannot plan recovery", invalid);
        }
        Set<String> earned = earnedEveningUnits(ConsolidationCycleEngine.Family.STABILIZATION);
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        for (int i = 0; i < current.length(); i++) {
            String id = current.optString(i, "");
            if (id.isEmpty() || !seen.add(id))
                throw new IllegalStateException("Invalid current-week Stabilisation unit");
        }

        JSONArray due = new JSONArray();
        int room = Math.max(0, ConsolidationCycleEngine.maxUnitsFor(
            ConsolidationCycleEngine.Protocol.SNOWBALL_STABILIZATION_SEVEN) - 2 - current.length());
        // Legacy OPEN sessions and historical unit-only tests may have no V6 line
        // ledger at all. The old ordinary snowball must remain read-only and
        // operational when there is no prior-week work to recover.
        if (history.length() == 0 || room == 0) return current;
        LocalDate thisWeek = mondayOf(today);
        Set<String> acquired = null, stabilized = null; // load only for a prior-week unreceipted unit
        for (int w = 0; w < history.length() && due.length() < room; w++) {
            JSONObject week = history.optJSONObject(w);
            if (week == null) continue;
            LocalDate anchor = safeDate(week.optString("week", ""), null);
            if (anchor == null || !anchor.isBefore(thisWeek)) continue;
            JSONArray units = week.optJSONArray("units");
            if (units == null) continue;
            for (int u = 0; u < units.length() && due.length() < room; u++) {
                String id = units.optString(u, "");
                if (id.isEmpty()) throw new IllegalStateException("Empty historical Stabilisation unit");
                if (earned.contains(id) || !seen.add(id)) continue;
                if (acquired == null) {
                    acquired = v6LineIdSet("v6AcquiredCreditLineIds");
                    stabilized = v6LineIdSet("v6StabilizedLineIds");
                }
                List<String> lines = ConsolidationPhysicalUnitPolicy.decodeLineUnit(id);
                if (lines.isEmpty()) throw new IllegalStateException("Empty historical physical block");
                boolean remaining = false, valid = true;
                for (String line : lines) {
                    if (stabilized.contains(line)) remaining = true;
                    else if (!acquired.contains(line)) { valid = false; break; }
                }
                // Never offer work that has not actually been Stabilised.
                // A fully Acquis block likewise needs no retroactive receipt.
                if (valid && remaining) due.put(id);
            }
        }
        JSONArray source = new JSONArray();
        for (int i = 0; i < due.length(); i++) source.put(due.optString(i));
        for (int i = 0; i < current.length(); i++) source.put(current.optString(i));
        return source;
    }

    /** A new Itqan physical block earns ×7. Already receipted lines read ×1.
     * On each addition of adjacent physical blocks, the full A+B or A+B+C
     * is repeated ×5 (NOT a second ×7 receipt); old OPEN ×1 plans are frozen. */
    /** Combine already-earned ×1 blocks ONLY when they are truly adjacent on the QCF page.
     * A missed calendar lesson leaves the cursor still, while a physical gap must
     * break the pass rather than quietly jump over unlearned Quran. */
    private static void appendOldConsolidationRun(List<ConsolidationCycleEngine.Unit> out,
            List<String> oldRun, GeometryRepository geometry) {
        if (oldRun.isEmpty()) return;
        ArrayList<String> run = new ArrayList<>();
        for(String block:oldRun) {
            if(!run.isEmpty()) {
                ArrayList<String> pair = new ArrayList<>();
                pair.add(run.get(run.size()-1));
                pair.add(block);
                if(!ConsolidationPhysicalUnitPolicy.physicallyContinuous(pair,geometry)) {
                    String id=run.size()==1?run.get(0)
                        :ConsolidationPhysicalUnitPolicy.encodeContinuousUnit(run);
                    out.add(new ConsolidationCycleEngine.Unit(id,
                        ConsolidationCycleEngine.Protocol.SNOWBALL_CONTINUOUS));
                    run.clear();
                }
            }
            run.add(block);
        }
        if(!run.isEmpty()) {
            String id=run.size()==1?run.get(0)
                :ConsolidationPhysicalUnitPolicy.encodeContinuousUnit(run);
            out.add(new ConsolidationCycleEngine.Unit(id,
                ConsolidationCycleEngine.Protocol.SNOWBALL_CONTINUOUS));
        }
        oldRun.clear();
    }

    List<ConsolidationCycleEngine.Unit> stabilizedConsolidationUnits(LocalDate today) {
        if (itqanPostNasMaintenance() || universalMaintenanceReviewDue(today))
            return postNasConsolidationUnits(today);
        JSONArray source = stabilizationEveningSource(today);
        if (source.length() == 0) return Collections.emptyList();
        Set<String> earned = earnedEveningUnits(ConsolidationCycleEngine.Family.STABILIZATION);
        ArrayList<ConsolidationCycleEngine.Unit> physical = new ArrayList<>();
        boolean hasNew = false;
        for (int i = 0; i < source.length(); i++) {
            String id = source.optString(i);
            if (id.isEmpty()) throw new IllegalStateException("Empty stabilized snowball unit");
            boolean repeated = earned.contains(id);
            hasNew |= !repeated;
            physical.add(new ConsolidationCycleEngine.Unit(id, repeated
                ? ConsolidationCycleEngine.Protocol.SNOWBALL_CONTINUOUS
                : ConsolidationCycleEngine.Protocol.SNOWBALL_STABILIZATION_SEVEN));
        }
        if (!hasNew) return Collections.emptyList();
        // Attendance dates are not reading order. Keep each line's authentic
        // protocol while presenting the physical Mushaf from top to bottom.
        physical.sort((left, right) -> Long.compare(
            ConsolidationPhysicalUnitPolicy.firstPhysicalLineOrder(left.id()),
            ConsolidationPhysicalUnitPolicy.firstPhysicalLineOrder(right.id())));
        GeometryRepository geometry = reviewGeometry();
        ArrayList<ConsolidationCycleEngine.Unit> units = new ArrayList<>();
        ArrayList<String> oldRun = new ArrayList<>();
        ArrayList<String> allBlocks = new ArrayList<>();
        for (ConsolidationCycleEngine.Unit block : physical) {
            allBlocks.add(block.id());
            if (block.protocol() == ConsolidationCycleEngine.Protocol.SNOWBALL_CONTINUOUS) {
                oldRun.add(block.id());
            } else {
                appendOldConsolidationRun(units, oldRun, geometry);
                units.add(block);
            }
        }
        appendOldConsolidationRun(units, oldRun, geometry);
        // The missing final step: AFTER all ×1 and ×7 subblocks, read every
        // eligible line together in canonical order. This pass earns no ×7 receipt.
        if (allBlocks.size() > 1
                && ConsolidationPhysicalUnitPolicy.physicallyContinuous(allBlocks, geometry)) {
            units.add(new ConsolidationCycleEngine.Unit(
                ConsolidationPhysicalUnitPolicy.encodeContinuousUnit(allBlocks),
                ConsolidationCycleEngine.Protocol.SNOWBALL_ALL_PARTS_FIVE));
        }
        if (units.size() > ConsolidationCycleEngine.maxUnitsFor(
                ConsolidationCycleEngine.Protocol.SNOWBALL_STABILIZATION_SEVEN))
            throw new IllegalStateException("Composite snowball exceeds safe frozen capacity");
        return Collections.unmodifiableList(units);
    }

    /** Unreceipted Sabqi evening work is not a missed morning lesson. Recover
     * actual learned blocks from earlier weeks without advancing the Sabqi cursor.
     * Reserve the newest week's physical blocks first; older debt stays durable
     * in the historical ledger if the grouped-cycle safety cap is reached. */
    private JSONArray learningEveningSource(LocalDate today) {
        JSONArray current = rolledSnowballUnits(ConsolidationCycleEngine.Family.LEARNING,today);
        JSONArray history;
        try {
            history = new JSONArray(p.getString(snowballHistoryKey(
                ConsolidationCycleEngine.Family.LEARNING),"[]"));
        } catch(Exception invalid) {
            throw new IllegalStateException("Invalid Sabqi history; preserve due repetitions",invalid);
        }
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        for(int i=0;i<current.length();i++) {
            String id=current.optString(i,"");
            if(id.isEmpty()||!seen.add(id))
                throw new IllegalStateException("Invalid weekly Sabqi physical unit");
        }
        if(history.length()==0 || current.length()>=6) return current;
        Set<String> receipts=earnedEveningUnits(ConsolidationCycleEngine.Family.LEARNING);
        Set<String> learned=v6LineIdSet("v6LearnedLineIds");
        Set<String> stabilized=v6LineIdSet("v6StabilizedLineIds");
        Set<String> acquired=v6LineIdSet("v6AcquiredCreditLineIds");
        JSONArray due=new JSONArray();
        int remaining=6-current.length(); // 6 physical units + one combined pass
        LocalDate monday=mondayOf(today);
        for(int w=0;w<history.length() && due.length()<remaining;w++) {
            JSONObject week=history.optJSONObject(w);
            if(week==null)continue;
            LocalDate anchor=safeDate(week.optString("week",""),null);
            if(anchor==null || !anchor.isBefore(monday))continue;
            JSONArray blocks=week.optJSONArray("units");
            if(blocks==null)continue;
            for(int i=0;i<blocks.length() && due.length()<remaining;i++) {
                String id=blocks.optString(i,"");
                if(id.isEmpty())throw new IllegalStateException("Empty historical Sabqi block");
                if(!seen.add(id)||receipts.contains(id))continue;
                List<String> lines=ConsolidationPhysicalUnitPolicy.decodeLineUnit(id);
                boolean real=true, outstanding=false;
                for(String line:lines){
                    if(acquired.contains(line))continue;
                    if(learned.contains(line)||stabilized.contains(line))outstanding=true;
                    else {real=false;break;}
                }
                if(real && outstanding)due.put(id);
            }
        }
        JSONArray source=new JSONArray();
        for(int i=0;i<due.length();i++)source.put(due.optString(i));
        for(int i=0;i<current.length();i++)source.put(current.optString(i));
        return source;
    }

    /** Sabqi evening: physical Mushaf order, never attendance order.
     * An extra complete pass is earned only for genuinely adjacent QCF lines.
     * Disconnected blocks remain valid independent ×10 reading units.
     * Previously OPEN sessions retain the original frozen order on restore. */
    List<ConsolidationCycleEngine.Unit> learningConsolidationUnits(LocalDate today) {
        JSONArray source=learningEveningSource(today);
        ArrayList<String> blocks=new ArrayList<>();
        for(int i=0;i<source.length();i++)blocks.add(source.optString(i));
        GeometryRepository geometry=reviewGeometry();
        blocks.sort((left,right)->{
            if(geometry==null) return Long.compare(
                ConsolidationPhysicalUnitPolicy.firstPhysicalLineOrder(left),
                ConsolidationPhysicalUnitPolicy.firstPhysicalLineOrder(right));
            int a=geometry.linesForExactIds(
                ConsolidationPhysicalUnitPolicy.decodeLineUnit(left)).get(0).globalIndex;
            int b=geometry.linesForExactIds(
                ConsolidationPhysicalUnitPolicy.decodeLineUnit(right)).get(0).globalIndex;
            return Integer.compare(a,b);
        });
        LinkedHashSet<String> seenLines=new LinkedHashSet<>();
        ArrayList<ConsolidationCycleEngine.Unit> units=new ArrayList<>();
        for(String id:blocks) {
            List<String> lines=ConsolidationPhysicalUnitPolicy.decodeLineUnit(id);
            if(geometry!=null)geometry.linesForExactIds(lines); // exact canonical QCF order
            for(String line:lines)
                if(!seenLines.add(line))
                    throw new IllegalStateException("Overlapping Sabqi lines in cumulative review");
            units.add(new ConsolidationCycleEngine.Unit(id,
                ConsolidationCycleEngine.Protocol.SNOWBALL));
        }
        if(blocks.size()>1
                && ConsolidationPhysicalUnitPolicy.physicallyContinuous(blocks,geometry))
            units.add(new ConsolidationCycleEngine.Unit(
                ConsolidationPhysicalUnitPolicy.encodeContinuousUnit(blocks),
                ConsolidationCycleEngine.Protocol.SNOWBALL));
        return Collections.unmodifiableList(units);
    }

    /**
     * Sunday's extended review: every physical block from the current + 7 previous calendar weeks
     * (see appendToSnowballHistory), each read ×3, plus one combined continuous pass over all of
     * them — replacing the old this-week-only ×10 final review so recently learned/stabilized
     * material keeps coming back for roughly 8 weeks instead of dropping out of active review the
     * moment its own week ends. A week past that window still contributes its blocks here as long
     * as any of them hasn't graduated yet (see weekFullyAcquired) — covers a long absence that
     * skipped the Sunday session(s) that would otherwise have promoted them.
     */
    private List<ConsolidationCycleEngine.Unit> extendedSnowballUnits(
            ConsolidationCycleEngine.Family family, LocalDate today) {
        JSONArray history;
        try { history = new JSONArray(p.getString(snowballHistoryKey(family), "[]")); }
        catch (Exception malformed) {
            // A corrupt Sunday corpus is not a successfully emptied final.
            // Fail closed and preserve the original historical evidence.
            throw new IllegalStateException("Corrupt Hifz snowball history: preserve original",malformed);
        }
        LocalDate cutoff = mondayOf(today).minusWeeks(SNOWBALL_EXTENDED_WEEKS - 1L);
        LinkedHashSet<String> acquired = v6LineIdSet("v6AcquiredCreditLineIds");
        LinkedHashSet<String> earned=earnedEveningUnits(family);

        ArrayList<String> encodedBlocks = new ArrayList<>();
        for (int i = 0; i < history.length(); i++) {
            JSONObject week = history.optJSONObject(i);
            if (week == null) continue;
            LocalDate weekStart = safeDate(week.optString("week"), null);
            if (weekStart == null) continue;
            boolean withinWindow = !weekStart.isBefore(cutoff);
            // Once credited Acquis, an old week must never be offered for promotion again,
            // even while it still falls inside the eight-week reference window.
            if (weekFullyAcquired(week, acquired)) continue;
            JSONArray units = week.optJSONArray("units");
            if (units == null) continue;
            for (int u = 0; u < units.length(); u++) {
                String encoded = units.optString(u, "");
                if (!encoded.isEmpty() && earned.contains(encoded)
                        && !acquired.containsAll(
                        ConsolidationPhysicalUnitPolicy.decodeLineUnit(encoded))) {
                    // Contradictory audit #2: a PARTLY acquired week is not proof that
                    // every block in it still needs its Sunday graduation. Only keep
                    // physical units with at least one unacquired line.
                    encodedBlocks.add(encoded);
                }
            }
        }

        // A week is only ever retained past the cutoff for being ungraduated (weekFullyAcquired
        // above), which normally self-limits — but a long enough absence from Sunday specifically,
        // combined with continued weekday practice, could in principle still pile up more blocks
        // than the cycle's cap. History is append-ordered oldest-first, so keep the oldest (most
        // overdue) ones and let the rest wait for a later Sunday rather than overflow the cycle.
        int cap = ConsolidationCycleEngine.maxUnitsFor(ConsolidationCycleEngine.Protocol.SNOWBALL_EXTENDED) - 1;
        if (encodedBlocks.size() > cap) encodedBlocks = new ArrayList<>(encodedBlocks.subList(0, cap));

        ArrayList<ConsolidationCycleEngine.Unit> out = new ArrayList<>();
        for (String encoded : encodedBlocks) {
            out.add(new ConsolidationCycleEngine.Unit(encoded, ConsolidationCycleEngine.Protocol.SNOWBALL_EXTENDED));
        }
        if (encodedBlocks.size() > 1) {
            out.add(new ConsolidationCycleEngine.Unit(
                ConsolidationPhysicalUnitPolicy.encodeContinuousUnit(encodedBlocks),
                ConsolidationCycleEngine.Protocol.SNOWBALL_EXTENDED));
        }
        return Collections.unmodifiableList(out);
    }

    /**
     * Sunday's extended review: every physical Stabilisation block from the current + 7 previous
     * weeks, ×3 each plus one combined pass, then graduated to Acquis — replacing the old
     * this-week-only ×10 final review (see extendedSnowballUnits).
     */
    List<ConsolidationCycleEngine.Unit> stabilizationSnowballFinalUnits(LocalDate today) {
        return extendedSnowballUnits(ConsolidationCycleEngine.Family.STABILIZATION, today);
    }

    /**
     * New Sunday sessions use QCF page boundaries; existing OPEN finals retain the
     * pinned SNOWBALL_EXTENDED protocol on restore. Never synthesize a combined pass.
     * The source receipts continue to describe their original physical subblocks.
     *
     * A missed calendar lesson has NO physical line receipt; it remains at the
     * same family cursor and is offered on the NEXT eligible lesson day.
     * Consequently Sunday's current-week finale can legitimately contain
     * FEWER than 15 Sabqi lines (5+5+5) or 22 Itqan lines (8+7+7).
     * These are weekly targets, never minima for graduation. Even a single
     * verified physical block may qualify; zero verified blocks yields no
     * finale, never a fake completed one. Previous weeks' truly outstanding
     * units can also appear through extendedSnowballUnits(). Every promoted
     * line must still have its real evening receipt and page repetition.
     */
    private List<ConsolidationCycleEngine.Unit> sundayFinalPageUnits(
            ConsolidationCycleEngine.Family family, LocalDate today, GeometryRepository geometry) {
        if (geometry == null) throw new IllegalArgumentException("Exact QCF geometry required");
        List<ConsolidationCycleEngine.Unit> legacy = extendedSnowballUnits(family, today);
        if (legacy.isEmpty()) return Collections.emptyList();
        int physical = legacy.size() > 1 ? legacy.size() - 1 : legacy.size();
        ArrayList<String> inputs = new ArrayList<>();
        java.util.LinkedHashMap<String, SundayFinalPagePolicy.LinePosition> positions =
            new java.util.LinkedHashMap<>();
        LinkedHashSet<String> acquired=v6LineIdSet("v6AcquiredCreditLineIds");
        for (int i = 0; i < physical; i++) {
            String encoded = legacy.get(i).id();
            List<String> ids = ConsolidationPhysicalUnitPolicy.decodeLineUnit(encoded);
            List<GeometryRepository.LineMeta> physicalLines = geometry.linesForExactIds(ids);
            if (physicalLines.size() != ids.size())
                throw new IllegalStateException("Incomplete exact physical QCF line metadata");
            ArrayList<String> outstanding=new ArrayList<>();
            for (GeometryRepository.LineMeta line : physicalLines) {
                if (acquired.contains(line.id)) continue; // never repeat already earned portions
                outstanding.add(line.id);
                positions.put(line.id, new SundayFinalPagePolicy.LinePosition(line.page, line.globalIndex));
            }
            if(!outstanding.isEmpty())
                inputs.add(ConsolidationPhysicalUnitPolicy.encodeLineUnit(outstanding));
        }
        if(inputs.isEmpty())return Collections.emptyList();
        List<String> exactPages=SundayFinalPagePolicy.physicalPageUnits(inputs, positions);
        // A long absence may yield more than 30 Mushaf pages even though the
        // legacy receipt cap is only 29 subblocks. Keep the oldest first;
        // outstanding, unacquired history is still eligible next Sunday.
        int limit=Math.min(exactPages.size(),
            ConsolidationCycleEngine.maxUnitsFor(ConsolidationCycleEngine.Protocol.SUNDAY_PAGE));
        ArrayList<ConsolidationCycleEngine.Unit> out = new ArrayList<>();
        for (int i=0;i<limit;i++)
            out.add(new ConsolidationCycleEngine.Unit(exactPages.get(i), ConsolidationCycleEngine.Protocol.SUNDAY_PAGE));
        return Collections.unmodifiableList(out);
    }

    List<ConsolidationCycleEngine.Unit> stabilizationSnowballFinalUnits(LocalDate today, GeometryRepository geometry) {
        return sundayFinalPageUnits(ConsolidationCycleEngine.Family.STABILIZATION, today, geometry);
    }
    List<ConsolidationCycleEngine.Unit> learningSnowballFinalUnits(LocalDate today, GeometryRepository geometry) {
        return sundayFinalPageUnits(ConsolidationCycleEngine.Family.LEARNING, today, geometry);
    }


    /**
     * Sunday's extended review: every physical Apprentissage block from the current + 7 previous
     * weeks, ×3 each plus one combined pass, then graduated to Acquis — replacing the old
     * this-week-only ×10 final review (see extendedSnowballUnits).
     */
    List<ConsolidationCycleEngine.Unit> learningSnowballFinalUnits(LocalDate today) {
        return extendedSnowballUnits(ConsolidationCycleEngine.Family.LEARNING, today);
    }

    /** Navigation date only: retain the earliest ungraduated week's Sunday,
     * even when the final was blocked before an OPEN snapshot could exist. */
    LocalDate pendingLearningFinalDate(LocalDate today) {
        JSONArray history;
        try { history=new JSONArray(p.getString(snowballHistoryKey(ConsolidationCycleEngine.Family.LEARNING),"[]")); }
        catch(Exception invalid){throw new IllegalStateException("Invalid learning final history",invalid);}
        Set<String> acquired=v6LineIdSet("v6AcquiredCreditLineIds");
        LocalDate completed=safeDate(lastLearningConsolidationDate(),null);
        LocalDate oldest=null;
        for(int i=0;i<history.length();i++) {
            JSONObject week=history.optJSONObject(i);
            if(week==null||weekFullyAcquired(week,acquired))continue;
            LocalDate monday=safeDate(week.optString("week"),null);
            if(monday==null)continue;
            LocalDate sunday=monday.plusDays(6);
            // A capacity-limited earlier final may leave genuine source
            // history pending. Its already-closed date cannot be reopened.
            if(completed!=null&&!sunday.isAfter(completed))sunday=completed.plusWeeks(1);
            if(!sunday.isAfter(today)&&(oldest==null||sunday.isBefore(oldest)))oldest=sunday;
        }
        return oldest;
    }

    public String lastLearningSnowballEveningDate() { return p.getString("lastLearningSnowballEveningDate", ""); }
    public String lastStabilizationSnowballEveningDate() { return p.getString("lastStabilizationSnowballEveningDate", ""); }

    /**
     * J5: an evening review is due ONLY for a NEW weekly cumulative set. Calendar dates
     * alone are insufficient: reopening the exact same units after midnight must not
     * re-credit them. A changed list (new Sabqi/Itqan block) is legitimately due.
     *
     * The original YYYY-MM-DD keys are kept untouched for pre-existing histories.
     */
    private static String snowballCompletedSnapshotKey(ConsolidationCycleEngine.Family family) {
        return family == ConsolidationCycleEngine.Family.LEARNING
            ? "v6LastLearningSnowballCompletedSnapshotV1"
            : "v6LastStabilizationSnowballCompletedSnapshotV1";
    }

    /**
     * The OPEN session pins the exact source set from the instant it started.
     * New units added after a BOOX restart must NOT be swallowed by an old validation.
     */
    String frozenConsolidationSnapshot(ConsolidationCycleEngine.Family family,
                                      String cycleId) {
        String raw=p.getString(consolidationStateKeyForCycle(family,cycleId),"");
        if(raw==null||raw.isEmpty())return "";
        try {
            JSONObject root=new JSONObject(raw);
            if(!cycleId.equals(root.optString("cycleId","")) || !root.optBoolean("open",false))
                return "";
            return root.optString("sourceSnapshot","");
        } catch(Exception invalid) {return "";}
    }

    String unfinishedConsolidationSessionDate(ConsolidationCycleEngine.Family family,
                                               String prefix) {
        if(prefix==null||prefix.isEmpty())throw new IllegalArgumentException("Frozen cycle prefix required");
        // Sunday and ordinary grouped sessions now have separate persistence slots.
        // Read the requested slot, including the one-time migration of old finals.
        migrateLegacyFinalSlot(family);
        String key=isFinalCycleId(prefix)?consolidationFinalStateKey(family):consolidationStateKey(family);
        String raw=p.getString(key,"");
        if(raw==null||raw.isEmpty())return null;
        try {
            JSONObject root=new JSONObject(raw);
            String id=root.getString("cycleId");
            if(!root.getBoolean("open") || !id.startsWith(prefix))return null;
            LocalDate date=LocalDate.parse(id.substring(prefix.length()));
            return date.toString();
        } catch(Exception corrupt){return null;}
    }

    private String exactSnowballSnapshotToValidate(
            ConsolidationCycleEngine.Family family,LocalDate date) {
        for(String prefix:new String[]{"learning-","stabilization-"}) {
            String frozen=frozenConsolidationSnapshot(family,prefix+date);
            if(!frozen.isEmpty())return frozen;
        }
        return snowballSnapshot(family,date);
    }

    private String snowballSnapshot(ConsolidationCycleEngine.Family family, LocalDate date) {
        JSONArray current = rolledSnowballUnits(family,date);
        if (family == ConsolidationCycleEngine.Family.STABILIZATION
                && !itqanPostNasMaintenance()) current = stabilizationEveningSource(date);
        if (family == ConsolidationCycleEngine.Family.LEARNING)
            current = learningEveningSource(date);
        if(current.length()==0)return "";
        return mondayOf(date).toString()+"|"+current.toString();
    }

    /** A cross-week catch-up source can shrink after its authentic receipt was
     * committed. Losing an already-paid historical unit is not NEW work and
     * must not reopen that evening; a truly new physical unit still does. */
    private static boolean snapshotAlreadyCovered(String completed,String source) {
        try {
            int older=completed.indexOf('|'), newer=source.indexOf('|');
            if(older<1||newer<1 || !completed.substring(0,older)
                    .equals(source.substring(0,newer)))return false;
            JSONArray past=new JSONArray(completed.substring(older+1));
            JSONArray now=new JSONArray(source.substring(newer+1));
            Set<String> paid=new LinkedHashSet<>();
            for(int i=0;i<past.length();i++)paid.add(past.getString(i));
            for(int i=0;i<now.length();i++)if(!paid.contains(now.getString(i)))return false;
            return true;
        } catch(Exception malformed) {
            return false; // Never dismiss new work on a damaged fingerprint.
        }
    }

    boolean snowballEveningPending(ConsolidationCycleEngine.Family family,LocalDate date) {
        if(family==null||date==null)throw new IllegalArgumentException("evening review required");
        if (family == ConsolidationCycleEngine.Family.STABILIZATION && universalMaintenanceReviewDue(date))
            return true;
        if(family==ConsolidationCycleEngine.Family.STABILIZATION && itqanPostNasMaintenance()) {
            // An old first-pass OPEN Consolidation keeps its frozen receipts.
            String old=p.getString(consolidationStateKey(family),"");
            if(old.isEmpty()||old.contains("POST_NAS_WEEKLY_MASKED"))
                return postNasConsolidationPending(date);
        }
        String marker=family==ConsolidationCycleEngine.Family.LEARNING
            ?lastLearningSnowballEveningDate():lastStabilizationSnowballEveningDate();
        String completedSnapshot=p.getString(snowballCompletedSnapshotKey(family),"");
        // An older date-only completed cycle remains closed when it has no
        // fingerprint. Newer verified cycles store the exact source snapshot:
        // a NEW physical block completed later on the SAME day must still
        // receive its own real evening repetitions and receipt.
        if(date.toString().equals(marker) && completedSnapshot.isEmpty())return false;
        String snapshot=exactSnowballSnapshotToValidate(family,date);
        if(snapshot.isEmpty() || snapshot.equals(completedSnapshot))return false;
        if(snapshotAlreadyCovered(completedSnapshot,snapshot))
            return false;
        return true;
    }

    private static final String DAILY_LESSON_RECEIPTS = "v6DailyLessonReceiptsV1";

    /** Stored in the SAME edit as the physical morning credit, never from the dashboard. */
    private String appendDailyLessonReceipt(ConsolidationCycleEngine.Family family,
            String date,List<String> lines) {
        LocalDate.parse(date);
        try {
            JSONArray receipts=new JSONArray(p.getString(DAILY_LESSON_RECEIPTS,"[]"));
            receipts.put(new JSONObject().put("family",family.name()).put("date",date)
                .put("lines",new JSONArray(lines)));
            return receipts.toString();
        } catch(org.json.JSONException invalid) {
            throw new IllegalStateException("Corrupt daily lesson receipts: preserve prior progression",invalid);
        }
    }

    private boolean hasDailyLessonReceipt(ConsolidationCycleEngine.Family family,
            LocalDate day,String snapshot) {
        try {
            JSONArray receipts=new JSONArray(p.getString(DAILY_LESSON_RECEIPTS,"[]"));
            int split=snapshot.indexOf('|');
            if(split<0)return false;
            JSONArray units=new JSONArray(snapshot.substring(split+1));
            LinkedHashSet<String> source=new LinkedHashSet<>();
            for(int i=0;i<units.length();i++)
                source.addAll(ConsolidationPhysicalUnitPolicy.decodeLineUnit(units.getString(i)));
            for(int i=0;i<receipts.length();i++) {
                JSONObject row=receipts.getJSONObject(i);
                if(!family.name().equals(row.getString("family"))
                        ||!day.toString().equals(row.getString("date")))continue;
                JSONArray lines=row.getJSONArray("lines");
                if(lines.length()==0)continue;
                boolean exact=true;
                for(int j=0;j<lines.length();j++)if(!source.contains(lines.getString(j)))exact=false;
                if(exact)return true;
            }
        }catch(Exception invalid){return false;}
        return false;
    }

    /** A new evening requires today's physical morning receipt in its actual source. */
    boolean hasDailyLessonForNewEvening(ConsolidationCycleEngine.Family family, LocalDate day) {
        return hasDailyLessonReceipt(family, day, snowballSnapshot(family, day));
    }

    /** Central gate: a new learning evening always needs its dated physical lesson.
     * Historical stabilization catch-up on a non-Itqan day retains its original protocol. */
    private boolean eveningLessonEligible(ConsolidationCycleEngine.Family family,
            LocalDate day,String snapshot) {
        CadenceAction action=WeeklyProgramPolicy.actionFor(this,day,learningDaysPerWeek());
        if(family==ConsolidationCycleEngine.Family.STABILIZATION
                && action!=CadenceAction.STABILIZATION)return true;
        return hasDailyLessonReceipt(family,day,snapshot);
    }

    /** Verified production closure: the completed session, its date and all
     * earned physical-unit receipts are committed atomically. The legacy
     * date-only overload below deliberately earns no protocol receipts. */
    boolean completeSnowballEvening(ConsolidationCycleEngine.Family family,String date,
                                    ConsolidationCycleEngine.Session completed) {
        if(family==null||date==null)return false;
        LocalDate day;
        try { day=LocalDate.parse(date); } catch(RuntimeException e){return false;}
        String id=(family==ConsolidationCycleEngine.Family.LEARNING
            ?"learning-":"stabilization-")+date;
        if(completed==null||completed.cycle()==null||!id.equals(completed.cycle().cycleId()))
            throw new IllegalStateException("Evening receipt date mismatch");
        synchronized(V6_STATE_LOCK) {
            if(isJoker(HifzClock.today()))return false;
        if(!completed.open()||!completed.readyToClose())
            throw new IllegalStateException("Complete frozen evening proof required");
            // Every receipt, including the FIRST one, requires the exact durable
            // fully completed OPEN. An in-memory session is never a disk proof.
            ConsolidationCycleEngine.Session persisted=restoreConsolidationSession(
                new ConsolidationCycleEngine(),family,id);
            if(persisted==null || !persisted.readyToClose()
                    || !persisted.cycle().cycleId().equals(id)
                    || !persisted.sessionId().equals(completed.sessionId())
                    || !persisted.unitIds().equals(completed.unitIds()))return false;
            for(int i=0;i<persisted.cycle().units().size();i++)
                if(persisted.cycle().units().get(i).protocol()
                    !=completed.cycle().units().get(i).protocol())return false;
        // The post-Nas consolidation earns NO Acquis and has no Sunday finale.
        // Its proof is one masked pass per completed hizb, with its exact frozen snapshot.
        if(family==ConsolidationCycleEngine.Family.STABILIZATION
                && !completed.cycle().units().isEmpty()
                && completed.cycle().units().get(0).protocol()==ConsolidationCycleEngine.Protocol.POST_NAS_WEEKLY_MASKED) {
            for(ConsolidationCycleEngine.Unit unit:completed.cycle().units())
                if(unit.protocol()!=ConsolidationCycleEngine.Protocol.POST_NAS_WEEKLY_MASKED)
                    throw new IllegalStateException("Mixed Maintenance weekly protocols");
            synchronized(V6_STATE_LOCK) {
                boolean universal = universalProfile();
                String snapshot = universal ? frozenConsolidationSnapshot(family, id)
                    : postNasConsolidationSnapshot(day);
                if (snapshot.isEmpty() || !universal && !postNasConsolidationPending(day)) return false;
                try {
                    if (!maintainedUnitsMatch(day, snapshot, completed.cycle().units()))
                        throw new IllegalStateException("Maintien units changed during weekly consolidation");
                } catch (org.json.JSONException damaged) {
                    throw new IllegalStateException("Invalid saved Maintien evidence", damaged);
                }
                SharedPreferences.Editor editor = p.edit().putString(POST_NAS_WEEK_DONE,snapshot)
                    .remove(consolidationStateKey(family));
                if (!universal) editor.putString("lastStabilizationSnowballEveningDate",date);
                else {
                    try {
                        JSONObject checkpoint = new JSONObject(p.getString(consolidationStateKey(family),""));
                        JSONArray refs = checkpoint.optJSONArray("maintenanceReviewRefs");
                        if (refs == null && snapshot.equals(p.getString(POST_NAS_WEEK_DONE,""))) return false;
                        if (refs != null) juzMaintenance().closeFrozenReviews(editor,refs,persisted.unitIds());
                    } catch (JSONException invalid) {
                        throw new IllegalStateException("Unreadable maintenance review receipts", invalid);
                    }
                    // The old single-week store is only for sessions opened before this queue.
                    String legacy = mondayOf(day)+"|"+postNasMaintainedHizbs(day).toString();
                    JSONArray oldUnits = postNasMaintainedHizbs(day);
                    boolean covered = oldUnits.length() != 0;
                    for (int i = 0; i < oldUnits.length(); i++)
                        covered &= persisted.unitIds().contains(oldUnits.optString(i));
                    if (covered) editor.putString(POST_NAS_WEEK_DONE,legacy);
                }
                return editor.commit();
            }
        }
        List<String> justEarned=earnedFromClosedEvening(completed,family);
        synchronized(V6_STATE_LOCK) {
            String provenSource=frozenConsolidationSnapshot(family,id);
            if(provenSource.isEmpty() || !eveningLessonEligible(family,day,provenSource))return false;
            // Snapshot and completed cycle must cover the SAME physical lines.
            try {
                boolean legacy=provenSource.startsWith("LEGACY_OPEN|");
                JSONArray source=legacy
                    ? (family==ConsolidationCycleEngine.Family.LEARNING
                        ? learningEveningSource(day) : stabilizationEveningSource(day))
                    : new JSONArray(provenSource.substring(provenSource.indexOf('|')+1));
                LinkedHashSet<String> expected=new LinkedHashSet<>(),actual=new LinkedHashSet<>();
                for(int i=0;i<source.length();i++)expected.addAll(
                    ConsolidationPhysicalUnitPolicy.decodeLineUnit(source.getString(i)));
                for(ConsolidationCycleEngine.Unit unit:completed.cycle().units())
                    actual.addAll(ConsolidationPhysicalUnitPolicy.decodeLineUnit(unit.id()));
                if(expected.isEmpty() || (legacy?!expected.containsAll(actual):!expected.equals(actual)))return false;
            }catch(Exception invalid){return false;}
            LinkedHashSet<String> receipts=earnedEveningUnits(family);
            if(family==ConsolidationCycleEngine.Family.STABILIZATION) {
                LinkedHashSet<String> alreadyEarnedLines=new LinkedHashSet<>();
                for(String unit:receipts)alreadyEarnedLines.addAll(ConsolidationPhysicalUnitPolicy.decodeLineUnit(unit));
                for(ConsolidationCycleEngine.Unit unit:completed.cycle().units())
                    if(unit.protocol()==ConsolidationCycleEngine.Protocol.SNOWBALL_CONTINUOUS
                        && !alreadyEarnedLines.containsAll(ConsolidationPhysicalUnitPolicy.decodeLineUnit(unit.id())))return false;
            }
            // Sabqi's Wednesday/Friday snowball legitimately repeats previously
            // receipted blocks alongside NEW work. Accept that overlap only for
            // the exact, fully checkpointed OPEN session. An old Session object
            // must never close a different batch or consume its source snapshot.
            boolean overlaps=false,hasNewReceipt=false;
            for(String physicalReceiptId:justEarned) {
                if(receipts.contains(physicalReceiptId))overlaps=true;
                else hasNewReceipt=true;
            }
            if(!hasNewReceipt)return false;
            if(overlaps) {
                if(family!=ConsolidationCycleEngine.Family.LEARNING)return false;
                ConsolidationCycleEngine.Session frozen=restoreConsolidationSession(
                    new ConsolidationCycleEngine(),family,id);
                if(frozen==null || !frozen.readyToClose()
                        || !frozen.cycle().cycleId().equals(completed.cycle().cycleId())
                        || !frozen.sessionId().equals(completed.sessionId())
                        || !frozen.unitIds().equals(completed.unitIds()))return false;
                for(int i=0;i<frozen.cycle().units().size();i++)
                    if(frozen.cycle().units().get(i).protocol()
                            !=completed.cycle().units().get(i).protocol())return false;
            }
            if(!snowballEveningPending(family,day))return false;
            String snapshot=exactSnowballSnapshotToValidate(family,day);
            if(snapshot.isEmpty())throw new IllegalStateException("Missing frozen evening source");
            receipts.addAll(justEarned);
            String lastDate=family==ConsolidationCycleEngine.Family.LEARNING
                ?"lastLearningSnowballEveningDate":"lastStabilizationSnowballEveningDate";
            return p.edit().putString(lastDate,date)
                .putString(snowballCompletedSnapshotKey(family),snapshot)
                .putString(earnedEveningKey(family),unitReceiptsJson(receipts))
                .remove(consolidationStateKey(family)).commit();
        }
        }
    }

    /** Legacy date-only closure: no verified x7/x10 receipt, never re-close on the
     * same calendar date even if new physical units arrived after the old closure.
     * Only the Session-verified overload may record a second same-day set. */
    boolean completeSnowballEvening(ConsolidationCycleEngine.Family family, String date) {
        // Compatibility entry point remains callable, but has no protocol proof.
        // It must NEVER create a completed marker, delete an OPEN, or earn credit.
        return false;
    }

    public String sabqiTodayReviewDate() { return p.getString("sabqiTodayReviewDate", ""); }
    public int sabqiTodayReviewStartLine() { return p.getInt("sabqiTodayReviewStartLine", -1); }
    public int sabqiTodayReviewEndLine() { return p.getInt("sabqiTodayReviewEndLine", -1); }
    public String lastSabqiTodayReviewDate() { return p.getString("lastSabqiTodayReviewDate", ""); }
    public String lastSabqiTodayReviewLabel() { return p.getString("lastSabqiTodayReviewLabel", ""); }
    public boolean completeSabqiTodayReview(String date, String label) {
        synchronized(V6_STATE_LOCK){
        if(isJoker(HifzClock.today()))return false;
        return p.edit()
            .putLong("sabqi_today_reviewElapsedMs", 0L)
            .putString("lastSabqiTodayReviewDate", date)
            .putString("lastSabqiTodayReviewLabel", label)
            .commit();
        }
    }

    public int recentSabqiReviewIndex() { return Math.max(0, p.getInt("recentSabqiReviewIndex", 0)); }
    public String lastRecentSabqiReviewDate() { return p.getString("lastRecentSabqiReviewDate", ""); }
    public String lastRecentSabqiReviewLabel() { return p.getString("lastRecentSabqiReviewLabel", ""); }

    public VerseRef murajaahActualEnd() { return optionalRef("murajaahActualEnd"); }
    public void setMurajaahActualEnd(VerseRef value) {
        p.edit().putString("murajaahActualEnd", value == null ? "" : value.toString()).apply();
    }
    public int murajaahPage() { return p.getInt("murajaahPage", 0); }
    public void setMurajaahPage(int value) {
        if (value >= 1 && value <= 604) p.edit().putInt("murajaahPage", value).apply();
        else p.edit().remove("murajaahPage").apply();
    }

    /** Active's own progress markers — independent from passive's, since they now read different corpora. */
    public VerseRef activeMurajaahActualEnd() { return optionalRef("activeMurajaahActualEnd"); }
    public void setActiveMurajaahActualEnd(VerseRef value) {
        p.edit().putString("activeMurajaahActualEnd", value == null ? "" : value.toString()).apply();
    }
    public int activeMurajaahPage() { return p.getInt("activeMurajaahPage", 0); }
    public void setActiveMurajaahPage(int value) {
        if (value >= 1 && value <= 604) p.edit().putInt("activeMurajaahPage", value).apply();
        else p.edit().remove("activeMurajaahPage").apply();
    }

    public boolean completeMurajaah(VerseRef nextCursor, String date, String label) {
        return completeMurajaah(nextCursor, null, null, date, label);
    }

    public boolean completeMurajaah(VerseRef nextCursor, VerseRef reviewedStart, VerseRef reviewedEnd,
                                    String date, String label) {
        if (nextCursor == null) return false;
        return p.edit()
            .putString("murajaahCursor", nextCursor.toString())
            .putLong("murajaahElapsedMs", 0L)
            .putString("murajaahActualEnd", "")
            .remove("murajaahPage")
            .putString("lastMurajaahDate", date)
            .putString("lastMurajaahLabel", label)
            .putString("lastMurajaahCreditStart", reviewedStart == null ? "" : reviewedStart.toString())
            .putString("lastMurajaahCreditEnd", reviewedEnd == null ? "" : reviewedEnd.toString())
            .commit();
    }

    String activeCoverageSummary(){
        List<VerseRange> ranges = activeReviewRanges();
        if (ranges.isEmpty()) return null;
        return ActiveReviewCoverage.summary(p,activeReviewSlots(),EligibleCorpus.Companion.of(ranges),HifzClock.today());
    }

    ActiveReviewSlots activeReviewSlots() { return new ActiveReviewSlots(p); }

    /** Closes a correction that began under the historical single-review protocol. */
    public boolean completeActiveMurajaah(VerseRef nextCursor, String date, String label) {
        if (nextCursor == null) return false;
        return p.edit()
            .putString("activeMurajaahCursor", nextCursor.toString())
            .putString("activeMurajaahActualEnd", "")
            .remove("activeMurajaahPage")
            .putString("lastActiveMurajaahDate", date)
            .putString("lastActiveMurajaahLabel", label)
            .commit();
    }

    private static String consolidationStateKey(ConsolidationCycleEngine.Family family) {
        if (family == null) throw new IllegalArgumentException("Consolidation family required");
        switch (family) {
            case LEARNING:
                return "v6ConsolidationLearningState";
            case STABILIZATION:
                return "v6ConsolidationStabilizationState";
            default:
                throw new IllegalArgumentException("Unsupported Consolidation family: " + family);
        }
    }


    /** The Sunday finale owns a different frozen slot from the evening protocol. */
    private static String consolidationFinalStateKey(ConsolidationCycleEngine.Family family) {
        return consolidationStateKey(family) + "FinalV1";
    }

    private static boolean isFinalCycleId(String cycleId) {
        return cycleId != null && (cycleId.startsWith("learning-final-")
            || cycleId.startsWith("stabilization-final-"));
    }

    /** Atomic, byte-preserving migration for legacy final snapshots in the weekday slot. */
    private void migrateLegacyFinalSlot(ConsolidationCycleEngine.Family family) {
        String weekdayKey = consolidationStateKey(family);
        String raw = p.getString(weekdayKey, "");
        if (raw == null || raw.isEmpty()) return;
        try {
            if (!isFinalCycleId(new JSONObject(raw).optString("cycleId", ""))) return;
        } catch (Exception malformed) {
            return; // Corruption is not permission to remove user data.
        }
        String finalKey = consolidationFinalStateKey(family);
        String existing = p.getString(finalKey, "");
        if (existing != null && !existing.isEmpty() && !existing.equals(raw))
            throw new IllegalStateException("Two incompatible Sunday finale snapshots");
        SharedPreferences.Editor editor = p.edit();
        if (existing == null || existing.isEmpty()) editor.putString(finalKey, raw);
        if (!editor.remove(weekdayKey).commit())
            throw new IllegalStateException("Unable to migrate Sunday finale snapshot");
    }

    private String consolidationStateKeyForCycle(ConsolidationCycleEngine.Family family,
                                                 String cycleId) {
        migrateLegacyFinalSlot(family);
        return isFinalCycleId(cycleId)
            ? consolidationFinalStateKey(family) : consolidationStateKey(family);
    }

    /**
     * Audit #2: upgrade an OPEN session saved before sourceSnapshot existed.
     * Match its frozen physical blocks to an EXACT prefix of the same week's
     * persisted accumulator; never attach the entire newer accumulator to it.
     * A mismatched legacy session retains a distinct fingerprint, meaning a
     * subsequent review can occur but future work is never silently consumed.
     */
    private String recoverLegacyFrozenSnowballSnapshot(
            ConsolidationCycleEngine.Cycle cycle) {
        String id=cycle.cycleId();
        String fallback="LEGACY_OPEN|"+id+"|";
        StringBuilder frozen=new StringBuilder(fallback);
        for(ConsolidationCycleEngine.Unit unit:cycle.units())
            frozen.append(unit.protocol().name()).append(':').append(unit.id()).append('|');
        if(id.contains("-final-"))return frozen.toString(); // never an evening snapshot
        LocalDate day;
        try { day=LocalDate.parse(id.substring(id.length()-10)); }
        catch(RuntimeException badDate) {return frozen.toString();}
        JSONArray current=rolledSnowballUnits(cycle.family(),day);
        if(current.length()==0)return frozen.toString();
        List<ConsolidationCycleEngine.Unit> units=cycle.units();
        if(cycle.family()==ConsolidationCycleEngine.Family.STABILIZATION
                && units.get(units.size()-1).protocol()
                    ==ConsolidationCycleEngine.Protocol.SNOWBALL_STABILIZATION_SEVEN) {
            // J4 stabilization = [previous continuous x1, newest physical x7],
            // rather than a list of independent daily x7 blocks.
            String newest=units.get(units.size()-1).id();
            for(int i=0;i<current.length();i++) {
                if(!newest.equals(current.optString(i)))continue;
                if((i==0)!=(units.size()==1))continue;
                if(i>0) {
                    ArrayList<String> previous=new ArrayList<>();
                    for(int j=0;j<i;j++)previous.add(current.optString(j));
                    String expected=previous.size()==1?previous.get(0)
                        :ConsolidationPhysicalUnitPolicy.encodeContinuousUnit(previous);
                    if(!expected.equals(units.get(0).id()))continue;
                }
                JSONArray prefix=new JSONArray();
                for(int j=0;j<=i;j++)prefix.put(current.optString(j));
                return mondayOf(day)+"|"+prefix.toString();
            }
            return frozen.toString();
        }
        int physical=units.size()>1?units.size()-1:units.size();
        if(current.length()<physical)return frozen.toString();
        for(int i=0;i<physical;i++)
            if(!units.get(i).id().equals(current.optString(i)))
                return frozen.toString();
        JSONArray prefix=new JSONArray();
        for(int i=0;i<physical;i++)prefix.put(current.optString(i));
        return mondayOf(day)+"|"+prefix.toString();
    }

    /** Persist one OPEN grouped Consolidation session without touching individual counters. */
    boolean persistConsolidationSession(ConsolidationCycleEngine.Session session) {
        if (session == null) throw new IllegalArgumentException("Consolidation session required");
        if (!session.open()) throw new IllegalStateException("Only an OPEN Consolidation session can be persisted");
        ConsolidationCycleEngine.Cycle cycle = session.cycle();
        if (cycle == null || cycle.family() == null || cycle.units().isEmpty()) {
            throw new IllegalStateException("Consolidation cycle/family required");
        }
        int cap = ConsolidationCycleEngine.maxUnitsFor(cycle.units().get(0).protocol());
        if (session.sessionGroupSize() < 1 || session.sessionGroupSize() > cap
                || cycle.units().size() != session.sessionGroupSize()) {
            throw new IllegalStateException("Invalid frozen Consolidation session size");
        }
        try {
            JSONObject root = new JSONObject();
            root.put("version", 1);
            root.put("cycleId", cycle.cycleId());
            root.put("family", cycle.family().name());
            root.put("sessionId", session.sessionId());
            root.put("sessionGroupSize", session.sessionGroupSize());
            root.put("stage", session.stage());
            root.put("nextUnitIndex", session.nextUnitIndex());
            root.put("donePerStage", session.donePerStage());
            root.put("open", true);
            // Freeze the source corpus once and KEEP it when saving later repetitions.
            String prior=frozenConsolidationSnapshot(cycle.family(),cycle.cycleId());
            String snapshot=prior;
            if (universalProfile() && cycle.family() == ConsolidationCycleEngine.Family.STABILIZATION
                    && cycle.units().get(0).protocol() == ConsolidationCycleEngine.Protocol.POST_NAS_WEEKLY_MASKED) {
                String prefix = "stabilization-";
                if (!cycle.cycleId().startsWith(prefix)) return false;
                LocalDate day = LocalDate.parse(cycle.cycleId().substring(prefix.length()));
                if (prior.isEmpty()) {
                    JSONArray refs = new JSONArray();
                    for (var pending : juzMaintenance().pendingReviews(day).entrySet())
                        if (session.unitIds().contains(pending.getValue())) refs.put(pending.getKey());
                    root.put("maintenanceReviewRefs",refs);
                } else {
                    JSONObject existing = new JSONObject(p.getString(consolidationStateKey(cycle.family()),""));
                    if (existing.has("maintenanceReviewRefs"))
                        root.put("maintenanceReviewRefs",existing.getJSONArray("maintenanceReviewRefs"));
                }
                if (!maintainedUnitsMatch(day, snapshot, cycle.units())) {
                    snapshot = postNasConsolidationSnapshot(day);
                    if (!postNasConsolidationPending(day) || !maintainedUnitsMatch(day, snapshot, cycle.units()))
                        return false;
                }
            }
            if(snapshot.isEmpty()) {
                // NEW first-pass Consolidation sessions can have several ×7
                // subblocks (or an overdue week + this week's ×1 pass).
                // The legacy-prefix decoder only knows a single newest ×7:
                // treating a genuinely new composite as LEGACY_OPEN makes its
                // validated snapshot differ from the real due source forever.
                //
                // Only freeze the current full source when NO persisted OPEN
                // session exists, and when every planned physical unit matches
                // the cycle exactly. An old session missing sourceSnapshot
                // must still recover only its historical prefix, never absorb
                // newly added lines after interruption or upgrade.
                if (!isFinalCycleId(cycle.cycleId())
                        && (cycle.family()==ConsolidationCycleEngine.Family.LEARNING
                            || (cycle.family()==ConsolidationCycleEngine.Family.STABILIZATION
                                && !itqanPostNasMaintenance()))) {
                    String existingSlot=p.getString(
                        consolidationStateKeyForCycle(cycle.family(),cycle.cycleId()),"");
                    if(existingSlot==null||existingSlot.isEmpty()) {
                        try {
                            String prefix=cycle.family()==ConsolidationCycleEngine.Family.LEARNING
                                ? "learning-" : "stabilization-";
                            if(!cycle.cycleId().startsWith(prefix))
                                throw new IllegalStateException("Wrong evening cycle family");
                            LocalDate day=LocalDate.parse(cycle.cycleId().substring(prefix.length()));
                            List<ConsolidationCycleEngine.Unit> planned=
                                cycle.family()==ConsolidationCycleEngine.Family.LEARNING
                                    ? learningConsolidationUnits(day)
                                    : stabilizedConsolidationUnits(day);
                            boolean exact=planned.size()==cycle.units().size();
                            for(int i=0;exact&&i<planned.size();i++) {
                                exact=planned.get(i).id().equals(cycle.units().get(i).id())
                                    && planned.get(i).protocol()==cycle.units().get(i).protocol();
                            }
                            if(exact) snapshot=snowballSnapshot(cycle.family(),day);
                        } catch(RuntimeException invalid) {
                            // Fall back to legacy prefix below. Never infer credits.
                        }
                    }
                }
                if(snapshot.isEmpty())snapshot=recoverLegacyFrozenSnowballSnapshot(cycle);
            }
            root.put("sourceSnapshot",snapshot);

            JSONArray units = new JSONArray();
            for (ConsolidationCycleEngine.Unit unit : cycle.units()) {
                JSONObject encoded = new JSONObject();
                encoded.put("id", unit.id());
                encoded.put("protocol", unit.protocol().name());
                units.put(encoded);
            }
            root.put("units", units);
            synchronized (V6_STATE_LOCK) {
                String key = consolidationStateKeyForCycle(cycle.family(),cycle.cycleId());
                String existing = p.getString(key, "");
                if (existing != null && !existing.isEmpty()) {
                    JSONObject frozen = new JSONObject(existing);
                    if (!frozen.getBoolean("open")
                            || !cycle.cycleId().equals(frozen.getString("cycleId"))
                            || !cycle.family().name().equals(frozen.getString("family"))
                            || !session.sessionId().equals(frozen.getString("sessionId"))
                            || !units.toString().equals(frozen.getJSONArray("units").toString()))
                        throw new IllegalStateException("Another frozen OPEN Consolidation session must be resumed first");
                    int oldStage = frozen.getInt("stage"), oldUnit = frozen.getInt("nextUnitIndex");
                    if (session.stage() < oldStage
                            || (session.stage() == oldStage && session.nextUnitIndex() < oldUnit)
                            || (session.stage() == oldStage && session.nextUnitIndex() == oldUnit
                                && session.donePerStage() < frozen.getInt("donePerStage")))
                        throw new IllegalStateException("Stale Consolidation repetition cannot roll back persisted progress");
                }
                return p.edit().putString(key, root.toString()).commit();
            }
        } catch (Exception error) {
            throw new IllegalStateException("Unable to persist Consolidation session", error);
        }
    }

    /** Restore the exact frozen OPEN grouped session after process recreation; corruption fails closed. */
    ConsolidationCycleEngine.Session restoreConsolidationSession(
            ConsolidationCycleEngine engine, ConsolidationCycleEngine.Family family) {
        return restoreConsolidationSession(engine,family,null);
    }

    ConsolidationCycleEngine.Session restoreConsolidationSession(
            ConsolidationCycleEngine engine, ConsolidationCycleEngine.Family family,
            String cycleId) {
        if (engine == null) throw new IllegalArgumentException("Consolidation engine required");
        String raw = p.getString(consolidationStateKeyForCycle(family,cycleId), null);
        if (raw == null || raw.trim().isEmpty()) return null;
        try {
            JSONObject root = new JSONObject(raw);
            if (root.getInt("version") != 1) {
                throw new IllegalStateException("Unsupported Consolidation persistence version");
            }
            if (!family.name().equals(root.getString("family"))) {
                throw new IllegalStateException("Consolidation family mismatch");
            }
            if (!root.getBoolean("open")) {
                throw new IllegalStateException("Persisted Consolidation session is not OPEN");
            }

            int groupSize = root.getInt("sessionGroupSize");
            JSONArray units = root.getJSONArray("units");
            if (groupSize < 1 || units.length() != groupSize) {
                throw new IllegalStateException("Corrupt frozen Consolidation group size");
            }

            ConsolidationCycleEngine.Cycle cycle = null;
            for (int i = 0; i < units.length(); i++) {
                JSONObject encoded = units.getJSONObject(i);
                String id = encoded.getString("id");
                ConsolidationCycleEngine.Protocol protocol =
                    ConsolidationCycleEngine.Protocol.valueOf(encoded.getString("protocol"));
                ConsolidationCycleEngine.Unit unit = new ConsolidationCycleEngine.Unit(id, protocol);
                if (i == 0) {
                    cycle = engine.startCycle(root.getString("cycleId"), family, unit);
                } else {
                    cycle = engine.addUnit(cycle, unit);
                }
            }
            if (cycle == null) throw new IllegalStateException("Persisted Consolidation session has no units");

            return engine.restoreOpenSession(
                cycle,
                root.getString("sessionId"),
                groupSize,
                root.getInt("stage"),
                root.getInt("nextUnitIndex"),
                root.getInt("donePerStage"));
        } catch (IllegalStateException error) {
            throw error;
        } catch (Exception error) {
            throw new IllegalStateException("Corrupt persisted Consolidation session", error);
        }
    }

    /**
     * Abandons a frozen OPEN grouped session without marking the evening as validated — unlike
     * completeSnowballEvening, this does NOT set lastLearningSnowballEveningDate/
     * lastStabilizationSnowballEveningDate, since the evening's repetitions were not actually
     * finished. Used when the week's own accumulator has grown a new block since this session was
     * opened (e.g. a session frozen at 2 units on Wednesday, still unfinished when Friday's own
     * block appears): the stale session's unfinished progress on its own units is discarded so a
     * fresh session covering every block accumulated so far — including the new one — can open in
     * its place, rather than silently finishing out a session that can no longer see it.
     */
    boolean discardConsolidationSession(ConsolidationCycleEngine.Family family) {
        return discardConsolidationSession(family,null);
    }

    boolean discardConsolidationSession(ConsolidationCycleEngine.Family family,String cycleId) {
        return p.edit().remove(consolidationStateKeyForCycle(family,cycleId)).commit();
    }

    /**
     * The session's real per-day physical blocks, excluding the weekly snowball's synthetic
     * "continuous" pass — both completion methods are only ever reached from a Sunday final review
     * (weeklySnowballUnits' only caller for grouped completion), where a session with more than one
     * unit always has that continuous unit last, already covered line-for-line by the blocks before
     * it, so graduating it again would double-process the same lines.
     */
    private static List<String> physicalUnitIds(ConsolidationCycleEngine.Session session) {
        List<String> unitIds = session.unitIds();
        boolean pages = !session.cycle().units().isEmpty()
            && session.cycle().units().get(0).protocol() == ConsolidationCycleEngine.Protocol.SUNDAY_PAGE;
        return pages || unitIds.size() == 1
            ? unitIds : unitIds.subList(0, unitIds.size() - 1);
    }

    private static boolean sundayPageSession(ConsolidationCycleEngine.Session session) {
        return session != null && !session.cycle().units().isEmpty()
            && session.cycle().units().get(0).protocol() == ConsolidationCycleEngine.Protocol.SUNDAY_PAGE;
    }

    /** A stale Activity cannot close or remove a different persisted finale. */
    private void requireCurrentFinalSession(ConsolidationCycleEngine.Session session,
            ConsolidationCycleEngine.Family family, String date) {
        String prefix = family == ConsolidationCycleEngine.Family.LEARNING
            ? "learning-final-" : "stabilization-final-";
        if (session.cycle().family() != family
                || (isFinalCycleId(session.cycle().cycleId())
                    && !(prefix + date).equals(session.cycle().cycleId())))
            throw new IllegalStateException("Finale family/date does not match its frozen session");
        // Historical OPEN finals can still occupy the weekday slot; migrate first.
        migrateLegacyFinalSlot(family);
        String raw = p.getString(consolidationFinalStateKey(family), "");
        if (raw == null || raw.isEmpty())
            throw new IllegalStateException("Missing persisted OPEN Sunday finale proof");
        try {
            JSONObject frozen = new JSONObject(raw);
            if (!frozen.getBoolean("open") || !session.cycle().cycleId().equals(frozen.getString("cycleId"))
                    || !session.sessionId().equals(frozen.getString("sessionId"))
                    || session.stage() != frozen.getInt("stage")
                    || session.nextUnitIndex() != frozen.getInt("nextUnitIndex")
                    || session.donePerStage() != frozen.getInt("donePerStage")
                    || session.sessionGroupSize() != frozen.getInt("sessionGroupSize"))
                throw new IllegalStateException("Finale differs from the persisted OPEN session");
            JSONArray units = frozen.getJSONArray("units");
            if (units.length() != session.cycle().units().size())
                throw new IllegalStateException("Frozen finale unit count changed");
            for (int i = 0; i < units.length(); i++) {
                if (!session.cycle().units().get(i).id().equals(units.getJSONObject(i).getString("id"))
                        || !session.cycle().units().get(i).protocol().name().equals(units.getJSONObject(i).getString("protocol")))
                    throw new IllegalStateException("Frozen finale units changed");
            }
        } catch (Exception invalid) {
            throw new IllegalStateException("Refusing stale or incompatible finale without changing saved progress", invalid);
        }
    }

    /** Atomically closes a frozen 1..3 physical-unit Consolidation group and makes its exact lines Acquired. */
    boolean completeConsolidationSessionV6(ConsolidationCycleEngine.Session session, GeometryRepository geometry,
                                           String date, String label) {
        if (session == null || !session.open() || !session.readyToClose())
            throw new IllegalStateException("Consolidation session must be OPEN and complete");
        if (geometry == null) throw new IllegalArgumentException("Consolidation geometry required");
        synchronized (V6_STATE_LOCK) {
            if(isJoker(HifzClock.today()))return false;
            // Idempotent final: a replay must not re-promote or rewrite the earned history.
            LocalDate completed = safeDate(p.getString("lastRecentSabqiReviewDate", ""), null);
            if (completed != null && !LocalDate.parse(date).isAfter(completed)) return false;
            requireCurrentFinalSession(session, ConsolidationCycleEngine.Family.STABILIZATION, date);
            requireSchema6ProgressionState();
            LinkedHashSet<String> learned = v6LineIdSet("v6LearnedLineIds");
            LinkedHashSet<String> stabilized = v6LineIdSet("v6StabilizedLineIds");
            LinkedHashSet<String> acquired = v6LineIdSet("v6AcquiredCreditLineIds");
            // No Acquis without the verified weekday protocol receipt.
            LinkedHashSet<String> paid=earnedEveningUnits(ConsolidationCycleEngine.Family.STABILIZATION);
            for(String unitId:physicalUnitIds(session)){
                List<String> due=ConsolidationPhysicalUnitPolicy.decodeLineUnit(unitId);
                if(!acquired.containsAll(due)
                        && !(sundayPageSession(session)
                            ? SundayFinalPagePolicy.earnedEveryLine(due, new ArrayList<>(paid), acquired)
                            : paid.contains(unitId)))
                    throw new IllegalStateException("Missing exact-line evening receipt: "+unitId);
            }

            for (String unitId : physicalUnitIds(session)) {
                List<String> ids = ConsolidationPhysicalUnitPolicy.decodeLineUnit(unitId);
                List<GeometryRepository.LineMeta> physical = geometry.linesForExactIds(ids);
                if (sundayPageSession(session)) {
                    if (physical.size() != ids.size() || physical.isEmpty())
                        throw new IllegalStateException("Invalid Sunday page QCF geometry");
                    int page = physical.get(0).page;
                    for (GeometryRepository.LineMeta line : physical)
                        if (line.page != page) throw new IllegalStateException("Sunday finale spans pages");
                } else {
                    List<StabilizationHalfPagePolicy.Unit> verified = StabilizationHalfPagePolicy.planPage(physical);
                    if (verified.size() != 1 || !verified.get(0).lineIds.equals(ids))
                        throw new IllegalStateException("Invalid frozen physical Consolidation unit");
                }
                for (String lineId : ids) {
                    ProgressState state = progressStateFromSets(lineId, learned, stabilized, acquired);
                    if (state == ProgressState.STABILIZED) {
                        stabilized.remove(lineId);
                        acquired.add(lineId);
                    } else if (state != ProgressState.ACQUIRED) {
                        throw new IllegalStateException("Consolidation requires Stabilisé lines: " + lineId);
                    }
                }
            }

            ArrayList<VerseRange> pending = new ArrayList<>(unconsolidatedPromotedRanges());
            ArrayList<VerseRange> forced = new ArrayList<>(forcedPromotedRanges());
            ArrayList<AnchoringQueue.Entry> originalQueue = new ArrayList<>(anchoringQueue());
            int oldIndex = anchoringQueueIndex(originalQueue.size());
            ArrayList<AnchoringQueue.Entry> keptQueue = new ArrayList<>();
            for (AnchoringQueue.Entry entry : originalQueue) {
                List<String> parentIds = CorpusLinePolicy.ownedLineIdsForRangeOnPage(
                    GeometryRepository.parseVerse(entry.start), GeometryRepository.parseVerse(entry.end), geometry);
                boolean allAcquired = !parentIds.isEmpty() && acquired.containsAll(parentIds);
                if (allAcquired) {
                    VerseRef start = GeometryRepository.parseVerse(entry.start);
                    VerseRef end = GeometryRepository.parseVerse(entry.end);
                    pending = new ArrayList<>(subtractCoverage(pending, start, end));
                    forced = new ArrayList<>(subtractCoverage(forced, start, end));
                } else {
                    keptQueue.add(entry);
                }
            }

            int nextIndex = 0;
            if (!keptQueue.isEmpty() && !originalQueue.isEmpty()) {
                outer:
                for (AnchoringQueue.Entry visit : AnchoringQueue.visitOrder(originalQueue, oldIndex)) {
                    for (int i = 0; i < keptQueue.size(); i++) {
                        AnchoringQueue.Entry kept = keptQueue.get(i);
                        if (kept.start.equals(visit.start) && kept.end.equals(visit.end)) {
                            nextIndex = i;
                            break outer;
                        }
                    }
                }
            }

            SharedPreferences.Editor editor = p.edit()
                .putString("v6LearnedLineIds", lineIdsJson(learned))
                .putString("v6StabilizedLineIds", lineIdsJson(stabilized))
                .putString("v6AcquiredCreditLineIds", lineIdsJson(acquired))
                .putString("unconsolidatedPromotedRanges", rangesJson(sortRangesPreservingBoundaries(pending)))
                .putString("forcedPromotedRanges", rangesJson(sortRangesPreservingBoundaries(forced)))
                .putString("anchoringQueue", anchoringQueueJson(keptQueue))
                .putBoolean("anchoringQueueInitialized", true).putInt("anchoringQueueIndex", nextIndex)
                .putString("lastRecentSabqiReviewDate", date).putString("lastRecentSabqiReviewLabel", label)
                .putString(snowballUnitsKey(ConsolidationCycleEngine.Family.STABILIZATION), "[]")
                .remove(consolidationFinalStateKey(ConsolidationCycleEngine.Family.STABILIZATION));
            return editor.commit();
        }
    }

    /**
     * Atomically closes a frozen 1..3 unit Sabqi Renforcement group and sends its exact physical
     * lines from Appris directly to Acquis. Sabqi never passes through Stabilisation/À-ancrer:
     * these verses enter the acquired corpus (and leave any pending/forced overlap) in this one
     * step, replacing the old attendance/age-gated rebalanceRecentWindow promotion for the units
     * this session actually reinforced.
     */
    boolean completeLearningConsolidationSessionV6(ConsolidationCycleEngine.Session session, GeometryRepository geometry,
                                                    String date, String label) {
        if (session == null || !session.open() || !session.readyToClose())
            throw new IllegalStateException("Consolidation session must be OPEN and complete");
        if (geometry == null) throw new IllegalArgumentException("Consolidation geometry required");
        synchronized (V6_STATE_LOCK) {
            if(isJoker(HifzClock.today()))return false;
            // Idempotent final: a replay must not re-promote or rewrite the earned history.
            LocalDate completed = safeDate(p.getString("lastLearningConsolidationDate", ""), null);
            if (completed != null && !LocalDate.parse(date).isAfter(completed)) return false;
            requireCurrentFinalSession(session, ConsolidationCycleEngine.Family.LEARNING, date);
            requireSchema6ProgressionState();
            LinkedHashSet<String> learned = v6LineIdSet("v6LearnedLineIds");
            LinkedHashSet<String> stabilized = v6LineIdSet("v6StabilizedLineIds");
            LinkedHashSet<String> acquired = v6LineIdSet("v6AcquiredCreditLineIds");
            // No Acquis without the verified weekday protocol receipt.
            LinkedHashSet<String> paid=earnedEveningUnits(ConsolidationCycleEngine.Family.LEARNING);
            for(String unitId:physicalUnitIds(session)){
                List<String> due=ConsolidationPhysicalUnitPolicy.decodeLineUnit(unitId);
                if(!acquired.containsAll(due)
                        && !(sundayPageSession(session)
                            ? SundayFinalPagePolicy.earnedEveryLine(due, new ArrayList<>(paid), acquired)
                            : paid.contains(unitId)))
                    throw new IllegalStateException("Missing exact-line evening receipt: "+unitId);
            }

            ArrayList<RecentSabqi> processed = new ArrayList<>();
            LinkedHashSet<Integer> creditedPhysicalLines=new LinkedHashSet<>();
            ArrayList<VerseRef> versesToPromote = new ArrayList<>();

            for (String unitId : physicalUnitIds(session)) {
                List<String> ids = ConsolidationPhysicalUnitPolicy.decodeLineUnit(unitId);
                List<GeometryRepository.LineMeta> physical = geometry.linesForExactIds(ids);
                if (physical.size() != ids.size())
                    throw new IllegalStateException("Invalid frozen physical Renforcement unit");
                for (String lineId : ids) {
                    ProgressState state = progressStateFromSets(lineId, learned, stabilized, acquired);
                    if (state == ProgressState.LEARNED) { learned.remove(lineId); acquired.add(lineId); }
                    else if (state != ProgressState.ACQUIRED) {
                        throw new IllegalStateException("Renforcement requires Appris lines: " + lineId);
                    }
                }
                int startLine = physical.get(0).globalIndex;
                int endLine = physical.get(physical.size() - 1).globalIndex;
                for(GeometryRepository.LineMeta line:physical)
                    creditedPhysicalLines.add(line.globalIndex);
                processed.add(new RecentSabqi(startLine, endLine));
            }
            // Device report (2:82, 2:85 missing from Révision although acquired): a verse that
            // straddles two Renforcement units was fully covered by neither, so it was never
            // promoted. Promote every verse touching these units whose lines are all acquired now,
            // the earlier unit's lines included.
            LinkedHashSet<VerseRef> promotable = new LinkedHashSet<>();
            for (RecentSabqi unit : processed) {
                promotable.addAll(geometry.versesFullyCredited(unit.startLine, unit.endLine, acquired));
            }
            versesToPromote.addAll(promotable);

            List<RecentSabqi> remaining = withoutCreditedRecentLines(recentSabqi(), creditedPhysicalLines);

            ArrayList<VerseRef> fresh = new ArrayList<>();
            for (VerseRef verse : versesToPromote) if (!isPromoted(verse)) fresh.add(verse);
            fresh.sort(Comparator.comparingInt(GeometryRepository::ordinal));
            ArrayList<VerseRange> allPromoted = new ArrayList<>(promotedRanges());
            allPromoted.addAll(rangesFromVerses(fresh));
            List<VerseRange> pending = unconsolidatedPromotedRanges();
            List<VerseRange> forced = forcedPromotedRanges();
            for (VerseRef verse : versesToPromote) {
                pending = subtractCoverage(pending, verse, verse);
                forced = subtractCoverage(forced, verse, verse);
            }

            SharedPreferences.Editor editor = p.edit()
                .putString("v6LearnedLineIds", lineIdsJson(learned))
                .putString("v6AcquiredCreditLineIds", lineIdsJson(acquired))
                .putString("recentSabqi", recentJson(remaining))
                .putString("promotedRanges", rangesJson(sortRangesPreservingBoundaries(allPromoted)))
                .putString("unconsolidatedPromotedRanges", rangesJson(pending))
                .putString("forcedPromotedRanges", rangesJson(forced))
                .putBoolean("anchoringQueueInitialized", false)
                .putString("lastLearningConsolidationDate", date)
                .putString("lastLearningConsolidationLabel", label)
                .putString(snowballUnitsKey(ConsolidationCycleEngine.Family.LEARNING), "[]")
                .remove(consolidationFinalStateKey(ConsolidationCycleEngine.Family.LEARNING));
            return editor.commit();
        }
    }

    public String lastLearningConsolidationDate() { return p.getString("lastLearningConsolidationDate", ""); }
    public String lastLearningConsolidationLabel() { return p.getString("lastLearningConsolidationLabel", ""); }

    public String lastSabqiDate() { return p.getString("lastSabqiDate", ""); }
    public String lastSabqiLabel() { return p.getString("lastSabqiLabel", ""); }
    public String lastItqanDate() { return p.getString("lastItqanDate", ""); }
    public String lastItqanLabel() { return p.getString("lastItqanLabel", ""); }
    public VerseRef lastItqanCreditStart() { return optionalRef("lastItqanCreditStart"); }
    public VerseRef lastItqanCreditEnd() { return optionalRef("lastItqanCreditEnd"); }
    public int lastItqanCreditBlockIndex() { return p.getInt("lastItqanCreditBlockIndex", -1); }
    public String lastMurajaahDate() { return p.getString("lastMurajaahDate", ""); }
    public String lastMurajaahLabel() { return p.getString("lastMurajaahLabel", ""); }
    public VerseRef lastMurajaahCreditStart() { return optionalRef("lastMurajaahCreditStart"); }
    public VerseRef lastMurajaahCreditEnd() { return optionalRef("lastMurajaahCreditEnd"); }
    public String lastActiveMurajaahDate() { return p.getString("lastActiveMurajaahDate", ""); }
    public String lastActiveMurajaahLabel() { return p.getString("lastActiveMurajaahLabel", ""); }

    static String elapsedKey(String mode) {
        if (mode == null || mode.trim().isEmpty()) throw new IllegalArgumentException("elapsed mode required");
        return mode.toLowerCase(Locale.ROOT) + "ElapsedMs";
    }
    public long elapsedFor(String mode) { return p.getLong(elapsedKey(mode), 0L); }
    public void setElapsedFor(String mode, long value) {
        if (!p.edit().putLong(elapsedKey(mode), Math.max(0L, value)).commit()) {
            throw new IllegalStateException("Unable to persist Hifz session elapsed time");
        }
    }

    public double murajaahSecondsPerLine() { return p.getFloat("murajaahSecPerLine", (float) PreviewConfig.INITIAL_MURAJAAH_SECONDS_PER_LINE_WORKING); }

    public boolean forceEink() { return p.getBoolean("forceEink", false); }
    public void setForceEink(boolean value) { p.edit().putBoolean("forceEink", value).apply(); }

    /**
     * How many of the six non-Sunday days a week give their morning to Apprentissage instead of
     * Stabilisation (Sunday stays the fixed Révision day regardless). Defaults to 3, the original
     * Mon/Wed/Fri split; see HifzSchedule.actionFor for how this spreads across the week and
     * ConsolidationCycleEngine.maxUnitsFor for the matching weekly-snowball capacity.
     */
    public int learningDaysPerWeek() {
        return learningDaysPerWeek(HifzClock.today());
    }

    private int learningDaysPerWeek(LocalDate date) {
        int saved = universalProfile() ? universalLearningWeekMask(date) : -1;
        return saved < 0 ? defaultLearningDaysPerWeek() : Integer.bitCount(saved);
    }

    int defaultLearningDaysPerWeek() {
        int stored = p.getInt("learningDaysPerWeek", HifzSchedule.DEFAULT_LEARNING_DAYS_PER_WEEK);
        return Math.max(HifzSchedule.MIN_LEARNING_DAYS_PER_WEEK,
            Math.min(HifzSchedule.MAX_LEARNING_DAYS_PER_WEEK, stored));
    }

    int universalLearningWeekMask(LocalDate date) {
        return universalLearningWeekMask(p,date);
    }

    private static int universalLearningWeekMask(SharedPreferences store, LocalDate date) {
        if (!store.contains(UNIVERSAL_LEARNING_WEEKS)) return -1;
        try {
            var transition = WeeklyProgramPolicy.decodeDatedMasks(
                store.getString(UNIVERSAL_LEARNING_WEEKS,"[]"), "days", 63, true).floorEntry(date);
            return transition == null ? -1 : transition.getValue();
        } catch (org.json.JSONException broken) {
            throw new IllegalStateException("Unreadable dated learning configuration", broken);
        }
    }

    LocalDate nextLearningWeek() { return mondayOf(HifzClock.today()).plusWeeks(1); }

    boolean setUniversalLearningWeekdays(int mask) {
        synchronized (V6_STATE_LOCK) {
            int reserved = (universalDeepEnabled() ? 1 : 0) + (universalMaintenanceEnabled() ? 1 : 0);
            if (!universalProfile() || mask < 0 || mask > 63 || Integer.bitCount(mask) > 6 - reserved)
                return false;
            try {
                var weeks = WeeklyProgramPolicy.decodeDatedMasks(
                    p.getString(UNIVERSAL_LEARNING_WEEKS,"[]"), "days", 63, true);
                weeks.put(nextLearningWeek(),mask);
                JSONArray schedule = new JSONArray();
                for (var entry : weeks.entrySet())
                    schedule.put(new JSONObject().put("from",entry.getKey().toString()).put("days",entry.getValue()));
                return p.edit().putString(UNIVERSAL_LEARNING_WEEKS,schedule.toString()).commit();
            } catch (org.json.JSONException broken) {
                return false;
            }
        }
    }

    /** Optional programme, stored independently of all schema-6 progression keys. */
    public enum WeeklyProgram { CLASSIC, RECOMMENDED, MANUAL_SEVEN }
    private static final String WEEKLY_PROGRAM_HISTORY = "weeklyProgramTransitionsV1";

    /** A programme change affects its effective date forward, never a historical week. */
    public WeeklyProgram weeklyProgramFor(LocalDate date) {
        if(date==null)throw new IllegalArgumentException("calendar date required");
        WeeklyProgram selected=WeeklyProgram.CLASSIC;
        try {
            JSONArray history=new JSONArray(p.getString(WEEKLY_PROGRAM_HISTORY,"[]"));
            for(int i=0;i<history.length();i++) {
                JSONObject transition=history.optJSONObject(i);
                if(transition==null)continue;
                LocalDate from=LocalDate.parse(transition.getString("from"));
                WeeklyProgram mode=WeeklyProgram.valueOf(transition.getString("mode"));
                if(!from.isAfter(date))selected=mode;
            }
        } catch(Exception corrupt) {
            // Corrupt optional user settings must not damage or reset Hifz progress.
            return WeeklyProgram.CLASSIC;
        }
        return selected;
    }

    public WeeklyProgram weeklyProgramMode() { return weeklyProgramFor(HifzClock.today()); }

    public boolean setWeeklyProgramMode(WeeklyProgram mode) {
        if(mode==null)throw new IllegalArgumentException("programme required");
        LocalDate today=HifzClock.today();
        if(weeklyProgramMode()==mode)return true;
        try {
            JSONArray old=new JSONArray(p.getString(WEEKLY_PROGRAM_HISTORY,"[]"));
            JSONArray next=new JSONArray();
            for(int i=0;i<old.length();i++) {
                JSONObject item=old.optJSONObject(i);
                if(item==null)throw new IllegalStateException("Corrupt programme transition");
                LocalDate from=LocalDate.parse(item.getString("from"));
                // Preserve past choices verbatim; replace same-day changes atomically.
                if(from.isBefore(today))next.put(item);
            }
            next.put(new JSONObject().put("from",today.toString()).put("mode",mode.name()));
            return p.edit().putString(WEEKLY_PROGRAM_HISTORY,next.toString()).commit();
        } catch(Exception invalid) {
            // A damaged optional setting cannot justify erasing the user’s learning history.
            throw new IllegalStateException("Unable to save weekly programme safely",invalid);
        }
    }

    /** Sunday is reserved for finales; this setting counts Mon–Sat ordinary days only. */
    /** Suggested times are reminders for the learner, never session locks. */
    public String suggestedMorningTime() {
        return suggestedTime("hifzSuggestedMorningHHmmV1","05:30");
    }
    public String suggestedEveningTime() {
        return suggestedTime("hifzSuggestedEveningHHmmV1","20:00");
    }
    private String suggestedTime(String key,String fallback) {
        String raw=p.getString(key,fallback);
        return validSuggestedTime(raw)?raw:fallback;
    }
    private static boolean validSuggestedTime(String value) {
        if(value==null||!value.matches("[0-2][0-9]:[0-5][0-9]"))return false;
        return Integer.parseInt(value.substring(0,2))<24;
    }
    public boolean setSuggestedMorningTime(String hhmm) {
        if(!validSuggestedTime(hhmm))throw new IllegalArgumentException("invalid morning hour");
        return p.edit().putString("hifzSuggestedMorningHHmmV1",hhmm).commit();
    }
    public boolean setSuggestedEveningTime(String hhmm) {
        if(!validSuggestedTime(hhmm))throw new IllegalArgumentException("invalid evening hour");
        return p.edit().putString("hifzSuggestedEveningHHmmV1",hhmm).commit();
    }

    public int itqanDaysPerWeek() {
        WeeklyProgram mode=weeklyProgramMode();
        return 6-learningDaysPerWeek(); // six ordinary days; no Sunday Itqān lesson
    }

    /**
     * One-time safe calendar migration: old dates remain CLASSIC, while a fresh
     * install starts the seven-day cadence immediately. An existing installation
     * starts at the next Monday to avoid reclassifying this week's snowball.
     * Only a dated optional setting is written: no V6 corpus, counters or cursors.
     */
    void ensureSevenDayProgramme(LocalDate today,boolean firstInstall) {
        if(today==null)throw new IllegalArgumentException("date required");
        if(p.getBoolean("sevenDayProgrammeMigratedV1",false))return;
        synchronized(V6_STATE_LOCK) {
            if(p.getBoolean("sevenDayProgrammeMigratedV1",false))return;
            if(weeklyProgramFor(today)!=WeeklyProgram.CLASSIC) {
                if(!p.edit().putBoolean("sevenDayProgrammeMigratedV1",true).commit())
                    throw new IllegalStateException("Cannot record seven-day calendar migration");
                return;
            }
            LocalDate start=firstInstall?today:today.plusDays((8-today.getDayOfWeek().getValue())%7);
            WeeklyProgram desired=learningDaysPerWeek()==3
                ?WeeklyProgram.RECOMMENDED:WeeklyProgram.MANUAL_SEVEN;
            try {
                JSONArray previous=new JSONArray(p.getString(WEEKLY_PROGRAM_HISTORY,"[]"));
                JSONArray updated=new JSONArray();
                for(int i=0;i<previous.length();i++)updated.put(previous.getJSONObject(i));
                updated.put(new JSONObject().put("from",start.toString())
                    .put("mode",desired.name()));
                if(!p.edit().putString(WEEKLY_PROGRAM_HISTORY,updated.toString())
                        .putBoolean("sevenDayProgrammeMigratedV1",true).commit())
                    throw new IllegalStateException("Cannot save seven-day dated transition");
            }catch(Exception invalid) {
                throw new IllegalStateException("Seven-day transition refused, historical data intact",invalid);
            }
        }
    }

    public boolean setLearningDaysPerWeek(int days) {
        if (days < HifzSchedule.MIN_LEARNING_DAYS_PER_WEEK || days > HifzSchedule.MAX_LEARNING_DAYS_PER_WEEK) {
            throw new IllegalArgumentException("Learning days per week must be "
                + HifzSchedule.MIN_LEARNING_DAYS_PER_WEEK + ".." + HifzSchedule.MAX_LEARNING_DAYS_PER_WEEK);
        }
        if (universalProfile() && days > 6 - (universalDeepEnabled() ? 1 : 0)
                - (universalMaintenanceEnabled() ? 1 : 0)) return false;
        return p.edit().putInt("learningDaysPerWeek", days).commit();
    }

    public List<RecentSabqi> recentSabqi() {
        ArrayList<RecentSabqi> out = new ArrayList<>();
        boolean needsRewrite = false;
        LocalDate fallback = HifzClock.today();
        try {
            JSONArray array = new JSONArray(p.getString("recentSabqi", "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.getJSONObject(i);
                String addedText = o.optString("addedOn", "");
                LocalDate addedOn = safeDate(addedText, fallback);
                if (addedText == null || addedText.isEmpty() || !o.has("reviewStreak")) needsRewrite = true;
                out.add(new RecentSabqi(o.getInt("start"), o.getInt("end"), addedOn,
                    o.optInt("reviewStreak", 0)));
            }
        } catch (Exception error) {
            throw new IllegalStateException("Corrupt recent Sabqi queue", error);
        }
        if (needsRewrite) p.edit().putString("recentSabqi", recentJson(out)).apply();
        return out;
    }

    static List<RecentSabqi> markReviewed(List<RecentSabqi> source, int index) {
        ArrayList<RecentSabqi> out = new ArrayList<>(source == null ? Collections.emptyList() : source);
        if (out.isEmpty()) return out;
        int at = Math.floorMod(index, out.size());
        RecentSabqi item = out.get(at);
        out.set(at, new RecentSabqi(item.startLine, item.endLine, item.addedOn, item.reviewStreak + 1));
        return out;
    }

    static List<RecentSabqi> deferRecent(List<RecentSabqi> source, int index) {
        ArrayList<RecentSabqi> out = new ArrayList<>(source == null ? Collections.emptyList() : source);
        if (out.isEmpty()) return out;
        int at = Math.floorMod(index, out.size());
        RecentSabqi item = out.remove(at);
        out.add(new RecentSabqi(item.startLine, item.endLine, item.addedOn, 0));
        return out;
    }

    static List<RecentSabqi> canonicalRecentOrder(List<RecentSabqi> source) {
    ArrayList<RecentSabqi> out = new ArrayList<>(source == null ? Collections.emptyList() : source);
    out.sort(Comparator.comparingInt((RecentSabqi item) -> item.startLine)
        .thenComparingInt(item -> item.endLine));
    return out;
}

private static boolean sameRecentBlock(RecentSabqi left, RecentSabqi right) {
    return left.startLine == right.startLine && left.endLine == right.endLine;
}

static List<RecentSabqi> withoutRecentBlocks(List<RecentSabqi> source, List<RecentSabqi> removed) {
    ArrayList<RecentSabqi> out = new ArrayList<>();
    List<RecentSabqi> safeRemoved = removed == null ? Collections.emptyList() : removed;
    for (RecentSabqi item : source == null ? Collections.<RecentSabqi>emptyList() : source) {
        boolean drop = false;
        for (RecentSabqi candidate : safeRemoved) {
            if (sameRecentBlock(item, candidate)) { drop = true; break; }
        }
        if (!drop) out.add(item);
    }
    return out;
}

    /**
     * New Sunday page units may combine or split the historic five-line Sabqi queue.
     * Exact-range equality would leave acquired units behind (or lose a partial
     * unfinished block). Subtract ONLY credited physical line indices and preserve
     * original addedOn, streak and ordering for each remaining contiguous segment.
     */
    static List<RecentSabqi> withoutCreditedRecentLines(
            List<RecentSabqi> source, java.util.Set<Integer> creditedIndexes) {
        if (creditedIndexes == null) throw new IllegalArgumentException("Credited line set required");
        ArrayList<RecentSabqi> remaining = new ArrayList<>();
        if (source == null) return remaining;
        for (RecentSabqi block : source) {
            if (block == null || block.startLine < 0 || block.endLine < block.startLine)
                throw new IllegalStateException("Invalid recent Sabqi interval");
            int open = -1;
            for (int index = block.startLine; index <= block.endLine; index++) {
                if (!creditedIndexes.contains(index)) {
                    if (open < 0) open = index;
                } else if (open >= 0) {
                    remaining.add(new RecentSabqi(open, index - 1, block.addedOn, block.reviewStreak));
                    open = -1;
                }
            }
            if (open >= 0)
                remaining.add(new RecentSabqi(open, block.endLine, block.addedOn, block.reviewStreak));
        }
        return remaining;
    }

    static int indexAfterDeferral(int index, int size) {
        if (size <= 0) return 0;
        int at = Math.floorMod(index, size);
        return at >= size - 1 ? 0 : at;
    }

    /**
     * Idempotently grows the Itqan snowball. Forced overflow promotion is retained separately so
     * the user can see why that material entered Ancrage.
     */
    public boolean addPromotedVerses(List<VerseRef> verses) {
        return addPromotedVerses(verses, false);
    }

    public boolean addPromotedVerses(List<VerseRef> verses, boolean forcedPromotion) {
        if (verses == null || verses.isEmpty()) return true;
        ArrayList<VerseRef> fresh = new ArrayList<>();
        for (VerseRef verse : verses) if (!isPromoted(verse)) fresh.add(verse);
        if (fresh.isEmpty()) return true;
        fresh.sort(Comparator.comparingInt(GeometryRepository::ordinal));
        List<VerseRange> additions = rangesFromVerses(fresh);

        ArrayList<VerseRange> all = new ArrayList<>(promotedRanges());
        all.addAll(additions);
        ArrayList<VerseRange> pending = new ArrayList<>(unconsolidatedPromotedRanges());
        pending.addAll(additions);
        ArrayList<VerseRange> forced = new ArrayList<>(forcedPromotedRanges());
        if (forcedPromotion) forced.addAll(additions);
        return p.edit()
            .putString("promotedRanges", rangesJson(sortRangesPreservingBoundaries(all)))
            .putString("unconsolidatedPromotedRanges", rangesJson(sortRangesPreservingBoundaries(pending)))
            .putString("forcedPromotedRanges", rangesJson(sortRangesPreservingBoundaries(forced)))
            .putBoolean("anchoringQueueInitialized", false)
            .commit();
    }

    public boolean isPromoted(VerseRef verse) {
        for (VerseRange range : promotedRanges()) if (range.contains(verse)) return true;
        return false;
    }

    public boolean isUnconsolidatedPromoted(VerseRef verse) {
        for (VerseRange range : unconsolidatedPromotedRanges()) if (range.contains(verse)) return true;
        return false;
    }

    private String recentJson(List<RecentSabqi> queue) {
        JSONArray array = new JSONArray();
        try {
            for (RecentSabqi item : queue) {
                JSONObject o = new JSONObject();
                o.put("start", item.startLine);
                o.put("end", item.endLine);
                o.put("addedOn", item.addedOn.toString());
                o.put("reviewStreak", item.reviewStreak);
                array.put(o);
            }
        } catch (Exception error) {
            throw new IllegalStateException(error);
        }
        return array.toString();
    }

    private static String normalizeRecentJson(String raw, LocalDate fallback) {
        JSONArray out = new JSONArray();
        try {
            JSONArray source = new JSONArray(raw == null ? "[]" : raw);
            for (int i = 0; i < source.length(); i++) {
                JSONObject item = source.getJSONObject(i);
                JSONObject normalized = new JSONObject();
                normalized.put("start", item.getInt("start"));
                normalized.put("end", item.getInt("end"));
                normalized.put("addedOn", safeDate(item.optString("addedOn", ""), fallback).toString());
                normalized.put("reviewStreak", Math.max(0, item.optInt("reviewStreak", 0)));
                out.put(normalized);
            }
        } catch (Exception error) {
            throw new IllegalStateException("Corrupt recent Sabqi queue", error);
        }
        return out.toString();
    }

    private List<VerseRange> parseRanges(String key) {
        List<VerseRange> ranges = parseRangesAllowEmpty(key);
        if (ranges.isEmpty()) throw new IllegalStateException("No Itqan range configured");
        return ranges;
    }

    private List<VerseRange> parseRangesAllowEmpty(String key) {
        try {
            List<VerseRange> out = decodeRanges(p.getString(key, "[]"));
            return UNIVERSAL_LEARNING.equals(key) ? out : sortRangesPreservingBoundaries(out);
        } catch (Exception error) {
            throw new IllegalStateException("Corrupt range list: " + key, error);
        }
    }

    static List<VerseRange> decodeRanges(String raw) throws org.json.JSONException {
        ArrayList<VerseRange> out = new ArrayList<>();
        JSONArray array = new JSONArray(raw);
        for (int i = 0; i < array.length(); i++) {
            JSONObject o = array.getJSONObject(i);
            out.add(new VerseRange(GeometryRepository.parseVerse(o.getString("start")), GeometryRepository.parseVerse(o.getString("end"))));
        }
        return out;
    }

    private static List<VerseRange> normalizeRanges(List<VerseRange> ranges) {
        if (ranges == null || ranges.isEmpty()) return new ArrayList<>();
        return new ArrayList<>(EligibleCorpus.Companion.of(ranges).getRanges());
    }

    /** Sorts ranges, merges overlap, and merges adjacency only inside the same surah. */
    private static List<VerseRange> sortRangesPreservingBoundaries(List<VerseRange> ranges) {
        ArrayList<VerseRange> sorted = new ArrayList<>();
        if (ranges == null) return sorted;
        for (VerseRange range : ranges) {
            if (range == null) continue;
            if (GeometryRepository.ordinal(range.getEndInclusive()) < GeometryRepository.ordinal(range.getStart()))
                throw new IllegalArgumentException("Reversed range");
            sorted.add(range);
        }
        sorted.sort(Comparator.comparingInt(range -> GeometryRepository.ordinal(range.getStart())));
        ArrayList<VerseRange> out = new ArrayList<>();
        for (VerseRange range : sorted) {
            if (out.isEmpty()) {
                out.add(range);
                continue;
            }
            VerseRange previous = out.get(out.size() - 1);
            int previousEnd = GeometryRepository.ordinal(previous.getEndInclusive());
            int currentStart = GeometryRepository.ordinal(range.getStart());
            boolean overlaps = currentStart <= previousEnd;
            boolean sameSurahAdjacent = currentStart == previousEnd + 1
                && previous.getEndInclusive().getSurah() == range.getStart().getSurah();
            if (overlaps || sameSurahAdjacent) {
                VerseRef mergedEnd = GeometryRepository.ordinal(range.getEndInclusive()) > previousEnd
                    ? range.getEndInclusive() : previous.getEndInclusive();
                out.set(out.size() - 1, new VerseRange(previous.getStart(), mergedEnd));
            } else {
                out.add(range);
            }
        }
        return out;
    }

    static List<VerseRange> rangesFromVerses(List<VerseRef> orderedVerses) {
        ArrayList<VerseRange> additions = new ArrayList<>();
        if (orderedVerses.isEmpty()) return additions;
        VerseRef start = orderedVerses.get(0);
        VerseRef previous = start;
        for (int i = 1; i < orderedVerses.size(); i++) {
            VerseRef current = orderedVerses.get(i);
            if (current.getSurah() == previous.getSurah()
                    && GeometryRepository.ordinal(current) == GeometryRepository.ordinal(previous) + 1) {
                previous = current;
            } else {
                additions.add(new VerseRange(start, previous));
                start = previous = current;
            }
        }
        additions.add(new VerseRange(start, previous));
        return additions;
    }

    private static List<VerseRange> subtractCoverage(List<VerseRange> source, VerseRef cutStart, VerseRef cutEndInclusive) {
        int cutA = GeometryRepository.ordinal(cutStart);
        int cutB = GeometryRepository.ordinal(cutEndInclusive);
        if (cutB < cutA) { int swap = cutA; cutA = cutB; cutB = swap; }
        ArrayList<VerseRange> out = new ArrayList<>();
        for (VerseRange range : source) {
            int a = GeometryRepository.ordinal(range.getStart());
            int b = GeometryRepository.ordinal(range.getEndInclusive());
            if (cutB < a || cutA > b) {
                out.add(range);
                continue;
            }
            if (a < cutA) {
                out.add(new VerseRange(range.getStart(), QuranCanon.INSTANCE.fromOrdinal(cutA - 1)));
            }
            if (cutB < b) {
                out.add(new VerseRange(QuranCanon.INSTANCE.fromOrdinal(cutB + 1), range.getEndInclusive()));
            }
        }
        return sortRangesPreservingBoundaries(out);
    }

    private static String defaultItqanRangesJson() {
        return rangesJson(defaultItqanRanges());
    }

    private static List<VerseRange> defaultItqanRanges() {
        ArrayList<VerseRange> ranges = new ArrayList<>();
        ranges.add(new VerseRange(new VerseRef(2,1), new VerseRef(2,74)));
        return ranges;
    }

    private static String bootstrapReconstructionJson() {
        return rangesJson(Collections.singletonList(
            new VerseRange(new VerseRef(49,1), new VerseRef(114,6))));
    }

    private static boolean ordinalBetween(VerseRef value, VerseRef start, VerseRef endInclusive) {
        int ordinal = GeometryRepository.ordinal(value);
        return ordinal >= GeometryRepository.ordinal(start) && ordinal <= GeometryRepository.ordinal(endInclusive);
    }

    private static String rangesJson(List<VerseRange> ranges) {
        JSONArray array = new JSONArray();
        try {
            for (VerseRange range : ranges) {
                JSONObject o = new JSONObject();
                o.put("start", range.getStart().toString());
                o.put("end", range.getEndInclusive().toString());
                array.put(o);
            }
        } catch (Exception error) {
            throw new IllegalStateException(error);
        }
        return array.toString();
    }

    private static int findAnchoringEntry(List<AnchoringQueue.Entry> queue,
                                          VerseRef start, VerseRef endInclusive) {
        String wanted = anchoringKey(start.toString(), endInclusive.toString());
        for (int i = 0; i < queue.size(); i++) {
            AnchoringQueue.Entry entry = queue.get(i);
            if (wanted.equals(anchoringKey(entry.start, entry.end))) return i;
        }
        return -1;
    }

    private static String anchoringKey(String start, String end) { return start + "|" + end; }

    private static String anchoringQueueJson(List<AnchoringQueue.Entry> entries) {
        JSONArray array = new JSONArray();
        try {
            for (AnchoringQueue.Entry entry : entries) {
                JSONObject o = new JSONObject();
                o.put("start", entry.start);
                o.put("end", entry.end);
                o.put("origin", entry.origin.name());
                o.put("protocol", entry.protocol.name());
                o.put("failures", entry.failures);
                array.put(o);
            }
        } catch (Exception error) {
            throw new IllegalStateException(error);
        }
        return array.toString();
    }

    public void resetPreviewState() {
        boolean universal = universalProfile();
        if (!p.edit().clear().commit()) throw new IllegalStateException("Unable to reset Hifz preferences");
        ensureSchema(null, universal);
    }

    private VerseRef ref(String key) { return GeometryRepository.parseVerse(required(key)); }
    private VerseRef optionalRef(String key) {
        String value = p.getString(key, "");
        return value == null || value.isEmpty() ? null : GeometryRepository.parseVerse(value);
    }
    private void putRef(String key, VerseRef value) { p.edit().putString(key, value.toString()).apply(); }
    private String required(String key) {
        String value = p.getString(key, null);
        if (value == null) throw new IllegalStateException("Missing Hifz state key: " + key);
        return value;
    }
    private static VerseRef safeRef(String value, VerseRef fallback) {
        try { return value == null || value.isEmpty() ? fallback : GeometryRepository.parseVerse(value); }
        catch (RuntimeException error) { return fallback; }
    }
    private static LocalDate safeDate(String value, LocalDate fallback) {
        try { return value == null || value.isEmpty() ? fallback : LocalDate.parse(value); }
        catch (RuntimeException error) { return fallback; }
    }
}
