package com.quransafeguard.hifz.preview;

import com.quransafeguard.hifz.core.CadenceAction;
import com.quransafeguard.hifz.core.EligibleCorpus;
import com.quransafeguard.hifz.core.VerseRef;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collections;
import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;
import static org.junit.Assert.*;

public final class UniversalLearningRouteTest {
    private static GeometryRepository geometry;

    @BeforeClass public static void loadGeometry() throws Exception {
        Path file = Path.of("app/src/main/assets/reader109/geometry.json");
        if (!Files.isRegularFile(file)) file = Path.of("..").resolve(file);
        geometry = GeometryRepository.fromJson(Files.readString(file));
    }

    @After public void restoreClock() { HifzClock.resetClockForTests(); }

    @Test public void routeSkipsGapsAndHandlesBothEndsOfTheMushaf() {
        var route = UniversalLearningRoute.of(
            UniversalLearningRoute.parse("114:1-114:6, 1:1-1:7"), geometry);
        var first = route.at(0);
        var last = route.at(1);
        assertEquals(0, last.first);
        assertEquals(geometry.lineCount()-1, first.last);
        assertTrue(first.first > last.last + 1);
        assertEquals(first.last-first.first+1 + last.last-last.first+1, route.remaining(0, -1));
        assertNull(route.at(2));
        assertEquals(0, route.remaining(2, last.last+1));
    }

    @Test public void rejectsOverlappingRangesAndCutsThroughACompositeLine() {
        assertThrows(IllegalArgumentException.class, () -> UniversalLearningRoute.of(
            UniversalLearningRoute.parse("1:1-1:7,1:1-1:7"), geometry));
        GeometryRepository.LineMeta composite = null;
        for (int i = 0; i < geometry.lineCount(); i++) {
            if (geometry.line(i).verses.size() > 1) { composite = geometry.line(i); break; }
        }
        assertNotNull(composite);
        var partial = UniversalLearningRoute.parse(composite.verses.get(0).toString());
        assertThrows(IllegalArgumentException.class, () -> UniversalLearningRoute.of(partial, geometry));
    }

    @Test public void physicalAndCanonicalUnitsResolveToExplicitVerseRanges() {
        var pages = UniversalLearningRoute.parse("p604, P1", geometry);
        var route = UniversalLearningRoute.of(pages, geometry);
        assertEquals(604, geometry.line(route.at(0).first).page);
        assertEquals(geometry.lineCount() - 1, route.at(0).last);
        assertEquals(0, route.at(1).first);
        assertEquals(pages.get(1), UniversalLearningRoute.parse("l1–" + (route.at(1).last + 1), geometry).get(0));
        var juz = UniversalLearningRoute.parse("j1-30", geometry);
        assertEquals(UniversalLearningRoute.parse("1:1-114:6"), juz);
        assertEquals(new VerseRef(114,6), UniversalLearningRoute.parse("H60", geometry).get(0).getEndInclusive());
        assertThrows(IllegalArgumentException.class, () -> UniversalLearningRoute.parse("p605", geometry));
        assertThrows(IllegalArgumentException.class, () -> UniversalLearningRoute.parse("h2-1", geometry));
        for (int line = 0; line < geometry.lineCount()-1; line++) {
            var verses = geometry.line(line).verses;
            if (!geometry.line(line+1).verses.contains(verses.get(verses.size()-1))) continue;
            String split = "l1-" + (line+1);
            assertThrows(IllegalArgumentException.class, () -> UniversalLearningRoute.parse(split, geometry));
            return;
        }
        fail("Fixture must contain at least one verse that spans two physical lines");
    }

    @Test public void explicitFirstRunDeclarationNeverManufacturesEarnedLines() {
        InMemoryPrefs raw = new InMemoryPrefs();
        raw.edit().putInt("schema", 6).putString("programStartDate", "2026-11-27")
            .putString("v6AcquiredCreditLineIds", "[]").putString("v6StabilizedLineIds", "[]")
            .putString("v6LearnedLineIds", "[]").putBoolean("universalSetupPendingV1", true).commit();
        HifzPrefs prefs = new HifzPrefs(raw, geometry);
        assertTrue(prefs.configureNewProfile(UniversalLearningRoute.parse("114:1-114:6"),
            UniversalLearningRoute.parse("1:1-1:7"), Collections.emptyList(), false, false, 3, geometry));
        assertFalse(prefs.universalSetupPending());
        assertEquals("[]", raw.getString("v6AcquiredCreditLineIds", ""));
        assertEquals("[]", raw.getString("v6StabilizedLineIds", ""));
        assertEquals("[]", raw.getString("v6LearnedLineIds", ""));
        assertFalse(raw.contains(ItqanRegimeStore.INITIAL_TAIL_COMPLETED));
        assertTrue(prefs.activeMurajaahCorpus().contains(new VerseRef(1,1)));
        assertFalse(prefs.activeMurajaahCorpus().contains(new VerseRef(114,1)));
        var saved = raw.getAll();
        assertFalse(prefs.configureNewProfile(Collections.emptyList(), Collections.emptyList(),
            Collections.emptyList(), false, false, 0, geometry));
        assertEquals(saved, raw.getAll());
    }

    @Test public void realSabqiCommitAdvancesToNextConfiguredRangeWithoutCreditingTheGap() {
        InMemoryPrefs raw = new InMemoryPrefs();
        raw.edit().putInt("schema", 6).putString("programStartDate", "2026-11-27")
            .putString("v6AcquiredCreditLineIds", "[]").putString("v6StabilizedLineIds", "[]")
            .putString("v6LearnedLineIds", "[]").putString("v6QuarantineLineIds", "[]")
            .putString("v6LegacyPartialAcquiredLineIds", "[]").putBoolean("universalSetupPendingV1", true)
            .putInt("sabqiLineCursor", -1).commit();
        HifzPrefs prefs = new HifzPrefs(raw, geometry);
        assertTrue(prefs.configureNewProfile(UniversalLearningRoute.parse("114:1-114:6, 1:1-1:7"),
            Collections.emptyList(), Collections.emptyList(), false, false, 3, geometry));
        var route = prefs.universalLearningRoute(geometry);
        var first = route.at(0);
        assertTrue(first.first > route.at(1).first);
        int ordinal = 0;
        for (int cursor = first.first; cursor <= first.last;) {
            var block = geometry.fiveLineBlock(cursor, first.last);
            assertTrue(MorningProtocolFixture.completeSabqi(prefs, cursor, block.endLineIndex,
                block.endLineIndex + 1, block.lineIds, LocalDate.of(2026,11,27).plusDays(ordinal++).toString(), "test"));
            cursor = block.endLineIndex+1;
        }
        assertEquals(1, prefs.universalLearningRangeIndex());
        assertEquals(route.at(1).first, prefs.sabqiLineCursor());
        assertEquals(first.last-first.first+1, prefs.progressionSnapshotV6().learned.size());
        assertTrue(prefs.progressionSnapshotV6().acquired.isEmpty());
    }

    @Test public void editingFutureRangesPreservesCompletedPrefixAndOpenLesson() {
        InMemoryPrefs raw = LongHorizonHifzPersistenceStressTest.freshV6Disk();
        LocalDate day = LocalDate.of(2026, 11, 27);
        raw.edit().putString("programStartDate", day.toString())
            .putBoolean(HifzPrefs.UNIVERSAL_SETUP, true)
            .putInt("sabqiLineCursor", -1).commit();
        HifzPrefs prefs = new HifzPrefs(raw, geometry);
        var initial = UniversalLearningRoute.parse("114:1-114:6,1:1-1:7");
        assertTrue(prefs.configureNewProfile(initial, Collections.emptyList(),
            Collections.emptyList(), false, false, 3, geometry));
        var first = prefs.universalLearningRoute(geometry).at(0);
        int lesson = 0;
        for (int cursor = first.first; cursor <= first.last;) {
            var block = geometry.fiveLineBlock(cursor, first.last);
            assertTrue(MorningProtocolFixture.completeSabqi(prefs, cursor, block.endLineIndex,
                block.endLineIndex + 1, block.lineIds, day.plusDays(lesson++).toString(), "synthetic"));
            cursor = block.endLineIndex + 1;
        }
        assertEquals(1, prefs.universalLearningRangeIndex());
        var beforeReject = raw.getAll();
        assertFalse(prefs.updateUniversalLearning(UniversalLearningRoute.parse("1:1-1:7"), geometry));
        assertEquals("Rejected edit must be atomic", beforeReject, raw.getAll());

        var learned = new java.util.HashSet<>(prefs.progressionSnapshotV6().learned);
        var acquired = new java.util.HashSet<>(prefs.progressionSnapshotV6().acquired);
        var revised = UniversalLearningRoute.parse("114:1-114:6,2:84-2:88");
        assertTrue(prefs.updateUniversalLearning(revised, geometry));
        HifzPrefs reopened = new HifzPrefs(raw, geometry);
        assertEquals(revised, reopened.configuredUniversalLearningRanges());
        assertEquals(1, reopened.universalLearningRangeIndex());
        assertEquals(geometry.firstLineIndex(new VerseRef(2,84)), reopened.sabqiLineCursor());
        assertEquals(learned, reopened.progressionSnapshotV6().learned);
        assertEquals(acquired, reopened.progressionSnapshotV6().acquired);
        LocalDate next = day.plusDays(lesson);
        assertEquals(next, reopened.openSabqiLesson(geometry, next));
        String token = reopened.sabqiLessonToken();
        var frozen = raw.getAll();
        assertFalse(reopened.updateUniversalLearning(initial, geometry));
        assertEquals("Open session and all receipts must be unchanged", frozen, raw.getAll());
        assertEquals(token, reopened.sabqiLessonToken());
        assertEquals(learned, reopened.progressionSnapshotV6().learned);
        assertEquals(acquired, reopened.progressionSnapshotV6().acquired);
    }

    @Test public void shorterLearningVolumeDoesNotResizeTheOpenPhysicalLesson() {
        InMemoryPrefs raw = LongHorizonHifzPersistenceStressTest.freshV6Disk();
        raw.edit().putString("programStartDate","2026-11-27").putBoolean(HifzPrefs.UNIVERSAL_SETUP,true)
            .putInt("sabqiLineCursor",-1).commit();
        HifzPrefs prefs = new HifzPrefs(raw,geometry);
        assertEquals(5,prefs.learningLinesPerSession());
        assertFalse(prefs.setUniversalLearningLines(1));
        assertTrue(prefs.configureNewProfile(UniversalLearningRoute.parse("2:84-2:88"),
            Collections.emptyList(),Collections.emptyList(),false,false,3,3,geometry));
        var range = prefs.universalLearningRoute(geometry).at(0);
        prefs.setSabqiLineCursor(range.first);
        LocalDate date=LocalDate.of(2026,11,27);
        assertEquals(3,prefs.forecastUniversalSabqiBlock(geometry,range.first,range.last).lineIds.size());
        assertEquals(5,prefs.forecastUniversalSabqiLessons(geometry));
        assertEquals(date,prefs.openSabqiLesson(geometry,date));
        var token = prefs.sabqiLessonToken();
        assertTrue(prefs.setUniversalLearningLines(1));
        assertEquals(token,prefs.sabqiLessonToken());
        assertEquals(3,prefs.forecastUniversalSabqiBlock(geometry,range.first,range.last).lineIds.size());
        assertEquals(13,prefs.forecastUniversalSabqiLessons(geometry));
        var opened=prefs.frozenSabqiBlock(geometry,range.last);
        assertTrue(MorningProtocolFixture.completeSabqi(prefs,opened.startLineIndex,opened.endLineIndex,
            opened.endLineIndex+1,opened.lineIds,date.toString(),"synthetic"));
        assertEquals(3,prefs.progressionSnapshotV6().learned.size());
        assertEquals(1,prefs.forecastUniversalSabqiBlock(geometry,prefs.sabqiLineCursor(),range.last).lineIds.size());
        assertFalse(prefs.setUniversalLearningLines(0));
    }

    @Test public void configurableSabqiFreezesTheMaskAndEnforcesRecoveryBeforeCredit() throws Exception {
        LocalDate day = LocalDate.of(2026, 11, 27);
        InMemoryPrefs raw = LongHorizonHifzPersistenceStressTest.freshV6Disk();
        raw.edit().putString("programStartDate",day.toString()).putBoolean(HifzPrefs.UNIVERSAL_SETUP,true)
            .putInt("sabqiLineCursor",-1).commit();
        HifzPrefs prefs = new HifzPrefs(raw,geometry);
        assertFalse(prefs.setConfiguredSabqiReps(10));
        assertTrue(prefs.configureNewProfile(UniversalLearningRoute.parse("2:84-2:88"),
            Collections.emptyList(),Collections.emptyList(),false,false,3,geometry));
        var range = prefs.universalLearningRoute(geometry).at(0);
        prefs.setSabqiLineCursor(range.first);
        assertFalse(prefs.setConfiguredSabqiReps(7));
        assertTrue(prefs.setConfiguredSabqiReps(10));
        assertEquals(day,prefs.openSabqiLesson(geometry,day));
        String token = prefs.sabqiLessonToken();
        assertTrue(prefs.setConfiguredSabqiReps(30));
        assertEquals(10,prefs.sabqiLessonTargetReps());
        assertEquals(100,prefs.sabqiLessonMaskForNextRep(9));
        assertFalse(prefs.markSabqiReveal(token,0));
        for (int rep = 0; rep < 9; rep++) assertTrue(prefs.recordSabqiRepetition(token,rep,false));
        assertFalse(prefs.markSabqiReveal("stale",9));
        assertTrue(prefs.markSabqiReveal(token,9));
        assertTrue(prefs.markSabqiReveal(token,9));
        HifzPrefs afterRecreation = new HifzPrefs(raw,geometry);
        assertTrue(afterRecreation.recordSabqiRepetition(token,9,false));
        assertEquals(1,prefs.sabqiAssisted());
        assertEquals(20,prefs.sabqiLessonTargetReps());
        assertFalse(prefs.sabqiLessonReadyForCredit());
        assertTrue(prefs.progressionSnapshotV6().learned.isEmpty());
        HifzPrefs reopened = new HifzPrefs(raw,geometry);
        assertEquals(day,reopened.openSabqiLesson(geometry,day.plusDays(1)));
        assertEquals(token,reopened.sabqiLessonToken());
        assertEquals(100,reopened.sabqiLessonMaskForNextRep(19));
        for (int rep = 10; rep < 20; rep++) assertTrue(reopened.recordSabqiRepetition(token,rep,false));
        assertTrue(reopened.sabqiLessonReadyForCredit());
        var block = reopened.frozenSabqiBlock(geometry,range.last);
        assertTrue(reopened.completeSabqiBlockV6(block.startLineIndex,block.endLineIndex,
            block.endLineIndex+1,block.lineIds,day.toString(),"synthetic"));
        assertFalse(reopened.completeSabqiBlockV6(block.startLineIndex,block.endLineIndex,
            block.endLineIndex+1,block.lineIds,day.toString(),"synthetic duplicate"));
        assertEquals(day.plusDays(1),reopened.openSabqiLesson(geometry,day.plusDays(1)));
        assertEquals(30,reopened.sabqiLessonTargetReps());
    }

    @Test public void disjointSingleLinesEachRequireTheirOwnForecastLesson() {
        InMemoryPrefs raw = LongHorizonHifzPersistenceStressTest.freshV6Disk();
        raw.edit().putString("programStartDate","2026-11-27").putBoolean(HifzPrefs.UNIVERSAL_SETUP,true)
            .putInt("sabqiLineCursor",-1).commit();
        HifzPrefs prefs = new HifzPrefs(raw,geometry);
        assertTrue(prefs.configureNewProfile(UniversalLearningRoute.parse("1:1; 1:3-1:4; 2:45; 2:52"),
            Collections.emptyList(),Collections.emptyList(),false,false,1,5,geometry));
        assertEquals(4,prefs.sabqiLinesRemaining(geometry));
        assertEquals(4,prefs.forecastUniversalSabqiLessons(geometry));
    }

    @Test public void configuredMaintenanceCanOpenAndResumeWithoutAnyAnNasLatch() {
        LocalDate day = LocalDate.of(2026, 11, 28);
        HifzClock.setClockForTests(Clock.fixed(day.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));
        InMemoryPrefs raw = new InMemoryPrefs();
        raw.edit().putString(HifzPrefs.UNIVERSAL_LEARNING, "[]")
            .putString("programStartDate", day.toString()).commit();
        HifzPrefs prefs = new HifzPrefs(raw, geometry);
        EligibleCorpus acquired = EligibleCorpus.Companion.of(UniversalLearningRoute.parse("1:1-114:6"));
        JuzMaintenanceStore store = prefs.juzMaintenance();
        assertNull(store.open(day, geometry, acquired));
        assertTrue(prefs.setUniversalItqanDisciplines(true, false));
        assertNull(store.open(day, geometry, acquired));
        assertTrue(prefs.setUniversalItqanDisciplines(false, true));
        JuzMaintenanceStore.Draft first = store.open(day, geometry, acquired);
        assertNotNull(first);
        assertFalse(ItqanRegimeStore.postNasMaintenance(raw));
        assertTrue(prefs.setUniversalItqanDisciplines(false, false));
        assertNull(store.open(day, geometry, acquired));
        assertTrue(prefs.setUniversalItqanDisciplines(true, true));
        assertEquals(first.raw, store.open(day, geometry, acquired).raw);
        var plan = JuzMaintenanceStore.plan(first.juz, geometry, acquired);
        for (int step = 0; step < plan.pages.size() * 2; step++)
            assertTrue(store.advance(store.read(), plan, day));
        assertNull(store.read());
        assertTrue(prefs.universalMaintenanceReviewDue(day));
        var units = prefs.stabilizedConsolidationUnits(day);
        assertEquals(1, units.size());
        assertEquals(ConsolidationCycleEngine.Protocol.POST_NAS_WEEKLY_MASKED, units.get(0).protocol());
        assertFalse(ItqanRegimeStore.postNasMaintenance(raw));
    }

    @Test public void openMaintenanceReviewRetainsItsEvidenceWhenTheNextWeekStarts() {
        LocalDate weekOne = LocalDate.of(2026,11,28);
        LocalDate weekTwo = weekOne.plusWeeks(1);
        InMemoryPrefs raw = LongHorizonHifzPersistenceStressTest.freshV6Disk();
        raw.edit().putString("programStartDate", "2026-11-27").putBoolean(HifzPrefs.UNIVERSAL_SETUP,true).commit();
        HifzPrefs prefs = new HifzPrefs(raw, geometry);
        assertTrue(prefs.configureNewProfile(Collections.emptyList(),
            UniversalLearningRoute.parse("1:1-114:6"), Collections.emptyList(), false, true, 0, geometry));
        var first = raw.edit();
        HifzPrefs.appendPostNasMaintainedUnit(raw, first, weekOne, geometry.lineIdsOnPage(1));
        assertTrue(first.commit());
        var units = prefs.stabilizedConsolidationUnits(weekOne);
        assertEquals(1, units.size());
        var family = ConsolidationCycleEngine.Family.STABILIZATION;
        var engine = new ConsolidationCycleEngine();
        String cycleId = "stabilization-" + weekOne;
        var open = engine.openSession(engine.startCycle(cycleId, family, units.get(0)), "synthetic");
        assertTrue(prefs.persistConsolidationSession(open));
        var second = raw.edit();
        HifzPrefs.appendPostNasMaintainedUnit(raw, second, weekTwo, geometry.lineIdsOnPage(2));
        assertTrue(second.commit());
        assertTrue(prefs.universalMaintenanceReviewDue(weekOne));
        var resumed = prefs.restoreConsolidationSession(engine,family,cycleId);
        assertEquals(open.unitIds(),resumed.unitIds());
        var completed = engine.recordRepetition(resumed);
        assertTrue(prefs.persistConsolidationSession(completed));
        assertTrue(prefs.completeSnowballEvening(family,weekOne.toString(),completed));
        assertFalse(prefs.completeSnowballEvening(family,weekOne.toString(),completed));
        assertTrue(prefs.universalMaintenanceReviewDue(weekTwo));
        assertTrue(prefs.progressionSnapshotV6().acquired.isEmpty());
        assertFalse(ItqanRegimeStore.postNasMaintenance(raw));
    }

    @Test public void declaredAcquisCanAlsoBeAssignedToDeepConsolidationWithoutEarningCredit() {
        InMemoryPrefs raw = LongHorizonHifzPersistenceStressTest.freshV6Disk();
        raw.edit().putInt("schema", 6).putString("programStartDate", "2026-11-27")
            .putBoolean("universalSetupPendingV1", true).commit();
        HifzPrefs prefs = new HifzPrefs(raw, geometry);
        assertTrue(prefs.configureNewProfile(Collections.emptyList(),
            UniversalLearningRoute.parse("1:1-114:6"), UniversalLearningRoute.parse("1:1-1:7"),
            true, true, 0, geometry));
        assertTrue(prefs.activeMurajaahCorpus().contains(new VerseRef(1,1)));
        assertNotNull(prefs.currentAnchoringEntry(geometry));
        assertTrue(prefs.progressionSnapshotV6().acquired.isEmpty());
        assertFalse(ItqanRegimeStore.postNasMaintenance(raw));
    }

    @Test public void deepConsolidationOutsideHistoricRangesRequiresPhysicalProof() {
        LocalDate date = LocalDate.of(2026,11,28);
        HifzClock.setClockForTests(Clock.fixed(date.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));
        InMemoryPrefs raw = LongHorizonHifzPersistenceStressTest.freshV6Disk();
        raw.edit().putString("programStartDate", "2026-11-26").putBoolean(HifzPrefs.UNIVERSAL_SETUP,true).commit();
        HifzPrefs prefs = new HifzPrefs(raw, geometry);
        var selected = UniversalLearningRoute.parse("1:1-1:7");
        assertTrue(prefs.configureNewProfile(Collections.emptyList(), Collections.emptyList(), selected,
            true, false, 0, geometry));
        var entry = prefs.currentAnchoringEntry(geometry);
        assertNotNull(entry);
        var start = GeometryRepository.parseVerse(entry.start);
        var end = GeometryRepository.parseVerse(entry.end);
        assertEquals(new VerseRef(1,1), start);
        var plan = StabilizationHalfPagePolicy.planPage(geometry.linesForExactIds(
            prefs.ordinaryItqanLineIds(start,end,geometry)));
        var block = plan.get(0);
        var next = prefs.itqanWorkCorpus().nextAnchored(end, prefs.repairedItqanRotationStart());
        boolean finalBlock = plan.size() == 1;
        assertFalse(prefs.completeStabilizationBlockV6(block.lineIds, 1, finalBlock,
            start, end, next, date.toString(), "synthetic", Collections.emptyList()));
        assertTrue(MorningProtocolFixture.completeItqan(prefs, block.lineIds, 1, finalBlock,
            start, end, next, date.toString(), "synthetic", Collections.emptyList()));
        assertEquals(new java.util.LinkedHashSet<>(block.lineIds), prefs.progressionSnapshotV6().stabilized);
        assertTrue(prefs.progressionSnapshotV6().acquired.isEmpty());
        assertFalse(ItqanRegimeStore.postNasMaintenance(raw));
    }

    @Test public void legacyRangeEditorsCannotAssignFutureLearningToAnotherDiscipline() {
        InMemoryPrefs raw = new InMemoryPrefs();
        raw.edit().putInt("schema", 6).putString("programStartDate", "2026-11-27")
            .putBoolean("universalSetupPendingV1", true).commit();
        HifzPrefs prefs = new HifzPrefs(raw, geometry);
        var future = UniversalLearningRoute.parse("114:1-114:6");
        assertTrue(prefs.configureNewProfile(future, Collections.emptyList(),
            Collections.emptyList(), false, false, 2, geometry));
        var before = raw.getAll();
        assertThrows(IllegalArgumentException.class, () -> prefs.setV6AcquiredRanges(future, geometry));
        assertThrows(IllegalArgumentException.class, () -> prefs.setV6StabilizationRanges(future, geometry));
        assertEquals(before, raw.getAll());
    }

    @Test public void explicitWeekdaysApplyNextMondayAndKeepPastWeeksReadable() {
        LocalDate saturday = LocalDate.of(2026, 11, 28);
        HifzClock.setClockForTests(Clock.fixed(saturday.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));
        InMemoryPrefs raw = new InMemoryPrefs();
        raw.edit().putInt("schema", 6).putString("programStartDate", "2026-11-23")
            .putBoolean("universalSetupPendingV1", true).commit();
        HifzPrefs prefs = new HifzPrefs(raw, geometry);
        var declared = UniversalLearningRoute.parse("1:1-1:7");
        assertTrue(prefs.configureNewProfile(UniversalLearningRoute.parse("114:1-114:6"),
            declared, declared, true, true, 3, geometry));
        var original = new java.util.HashMap<>(raw.getAll());
        LocalDate monday = saturday.plusDays(2);
        assertEquals(monday, prefs.nextLearningWeek());
        assertFalse(prefs.setUniversalLearningWeekdays(31));
        assertTrue(prefs.setUniversalLearningWeekdays((1 << 1) | (1 << 5)));
        var saved = new java.util.HashMap<>(raw.getAll());
        saved.remove(HifzPrefs.UNIVERSAL_LEARNING_WEEKS);
        assertEquals(original, saved);
        assertEquals(3, prefs.learningDaysPerWeek());
        assertEquals(CadenceAction.STABILIZATION, WeeklyProgramPolicy.actionFor(prefs, saturday, 3));
        assertEquals(CadenceAction.REVISION, WeeklyProgramPolicy.actionFor(prefs, saturday.plusDays(1), 3));
        assertEquals(CadenceAction.STABILIZATION, WeeklyProgramPolicy.actionFor(prefs, monday, 3));
        assertEquals(CadenceAction.LEARNING, WeeklyProgramPolicy.actionFor(prefs, monday.plusDays(1), 3));
        assertTrue(prefs.universalMaintenanceDue(monday.plusDays(4)));
        assertFalse(prefs.universalMaintenanceDue(monday.plusDays(5)));

        HifzClock.setClockForTests(Clock.fixed(monday.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));
        HifzPrefs reopened = new HifzPrefs(raw, geometry);
        assertEquals(2, reopened.learningDaysPerWeek());
        assertTrue(reopened.setUniversalLearningWeekdays(1));
        assertEquals(CadenceAction.LEARNING, WeeklyProgramPolicy.actionFor(reopened, monday.plusDays(1), 2));
        assertEquals(CadenceAction.LEARNING, WeeklyProgramPolicy.actionFor(reopened, monday.plusWeeks(1), 2));
        assertEquals(CadenceAction.STABILIZATION, WeeklyProgramPolicy.actionFor(reopened, saturday, 2));
    }

    @Test public void absentItqanDisciplinesProduceNoDebtAndChangesDoNotRewritePastDates() {
        LocalDate monday = LocalDate.of(2026, 11, 23);
        LocalDate tuesday = monday.plusDays(1);
        HifzClock.setClockForTests(Clock.fixed(tuesday.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));
        InMemoryPrefs raw = new InMemoryPrefs();
        raw.edit().putInt("schema", 6).putString("programStartDate", monday.toString())
            .putBoolean(HifzPrefs.UNIVERSAL_SETUP, true).commit();
        HifzPrefs prefs = new HifzPrefs(raw, geometry);
        assertTrue(prefs.configureNewProfile(Collections.emptyList(), UniversalLearningRoute.parse("j1", geometry),
            Collections.emptyList(), false, false, 0, geometry));
        HifzBacklog.ActionForDate calendar = date -> WeeklyProgramPolicy.lessonActionFor(prefs, date, 0);
        assertTrue(HifzBacklog.calculate(monday, monday, tuesday, Collections.emptySet(),
            Collections.emptySet(), calendar).isEmpty());

        assertTrue(prefs.setUniversalItqanDisciplines(false, true));
        LocalDate wednesday = tuesday.plusDays(1);
        HifzClock.setClockForTests(Clock.fixed(wednesday.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));
        assertTrue(prefs.setUniversalItqanDisciplines(false, false));
        var late = HifzBacklog.calculate(monday, monday, wednesday, Collections.emptySet(),
            Collections.emptySet(), calendar);
        assertEquals(1, late.size());
        assertEquals(tuesday, late.get(0).date);
    }

    @Test public void maintenanceReceiptStaysOnItsOriginalSlotWhenFinishedAfterMidnight() {
        LocalDate saturday = LocalDate.of(2026, 11, 28);
        HifzClock.setClockForTests(Clock.fixed(saturday.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));
        InMemoryPrefs raw = LongHorizonHifzPersistenceStressTest.freshV6Disk();
        raw.edit().putInt("schema", 6).putString("programStartDate", saturday.toString())
            .putBoolean(HifzPrefs.UNIVERSAL_SETUP, true).commit();
        HifzPrefs prefs = new HifzPrefs(raw, geometry);
        var declared = UniversalLearningRoute.parse("j1", geometry);
        assertTrue(prefs.configureNewProfile(Collections.emptyList(), declared, Collections.emptyList(),
            false, true, 0, geometry));
        EligibleCorpus acquired = EligibleCorpus.Companion.of(declared);
        JuzMaintenanceStore store = prefs.juzMaintenance();
        var opened = store.open(saturday, geometry, acquired);
        assertNotNull(opened);
        var plan = JuzMaintenanceStore.plan(opened.juz, geometry, acquired);
        for (int i = 0; i < 2 * plan.pages.size() - 1; i++)
            assertTrue(store.advance(store.read(), plan, saturday));
        var finalPage = store.read();
        LocalDate sunday = saturday.plusDays(1);
        HifzClock.setClockForTests(Clock.fixed(sunday.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));
        assertEquals(finalPage.raw, store.open(sunday, geometry, acquired).raw);
        assertTrue(store.advance(finalPage, plan, sunday));
        assertEquals(saturday.toString(), prefs.lastItqanDate());
        assertTrue(raw.contains("itqanJuzMaintenanceReceiptV1|" + saturday));
        assertFalse(raw.contains("itqanJuzMaintenanceReceiptV1|" + sunday));
        assertNull(store.open(sunday, geometry, acquired));
        assertFalse(store.advance(finalPage, plan, sunday));
        assertTrue(prefs.progressionSnapshotV6().acquired.isEmpty());
    }

    @Test public void maintenanceSelectionUsesOnlyCompleteJuzAndNeverDiscardsAnOpenDraft() throws Exception {
        LocalDate saturday = LocalDate.of(2026, 12, 5);
        HifzClock.setClockForTests(Clock.fixed(saturday.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));
        InMemoryPrefs raw = LongHorizonHifzPersistenceStressTest.freshV6Disk();
        raw.edit().putString("programStartDate", saturday.toString())
            .putBoolean(HifzPrefs.UNIVERSAL_SETUP, true).commit();
        HifzPrefs prefs = new HifzPrefs(raw, geometry);
        var acquired = UniversalLearningRoute.parse("j1,j3,5:1-5:2", geometry);
        assertTrue(prefs.configureNewProfile(Collections.emptyList(), acquired, Collections.emptyList(),
            false, true, 0, geometry));
        JuzMaintenanceStore store = prefs.juzMaintenance();
        assertEquals(0, store.selection());
        assertFalse(store.setSelection(1 << 1, geometry, prefs.activeMurajaahCorpus()));
        assertFalse(store.setSelection(-1, geometry, prefs.activeMurajaahCorpus()));
        assertTrue(store.setSelection(1 << 2, geometry, prefs.activeMurajaahCorpus()));
        var draft = store.open(saturday, geometry, prefs.activeMurajaahCorpus());
        assertNotNull(draft);
        assertEquals(3, draft.juz);
        assertFalse(store.setSelection(1, geometry, prefs.activeMurajaahCorpus()));
        assertEquals(draft.raw, store.read().raw);
        assertEquals(1 << 2, store.selection());

        org.json.JSONObject values = new org.json.JSONObject();
        for (java.util.Map.Entry<String, ?> setting : raw.getAll().entrySet()) {
            Object value = setting.getValue();
            if (value instanceof String || value instanceof Integer || value instanceof Boolean)
                values.put(setting.getKey(), new org.json.JSONObject().put("v", value)
                    .put("t", value instanceof String ? "s" : value instanceof Integer ? "i" : "b"));
        }
        HifzBackup.validateUniversalProfile(values, geometry);
        values.getJSONObject(JuzMaintenanceStore.SELECTION).put("v", 1);
        assertThrows(org.json.JSONException.class, () -> HifzBackup.validateUniversalProfile(values, geometry));
        assertTrue(store.setSelection(0, geometry, prefs.activeMurajaahCorpus()));
        assertEquals(draft.raw, store.read().raw);
        assertTrue(prefs.progressionSnapshotV6().acquired.isEmpty());
    }

    @Test public void maskedDeepItqanRevealSurvivesRecreationAndCannotEarnCleanCredit() {
        LocalDate date = LocalDate.of(2026, 12, 7);
        HifzClock.setClockForTests(Clock.fixed(date.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));
        InMemoryPrefs raw = LongHorizonHifzPersistenceStressTest.freshV6Disk();
        raw.edit().putString("programStartDate", date.toString())
            .putBoolean(HifzPrefs.UNIVERSAL_SETUP, true).commit();
        HifzPrefs prefs = new HifzPrefs(raw, geometry);
        var range = UniversalLearningRoute.parse("1:1-1:1");
        assertTrue(prefs.configureNewProfile(Collections.emptyList(), range, range, true, false, 0, geometry));
        VerseRef verse = new VerseRef(1, 1);
        AnchoringQueue.Entry entry = new AnchoringQueue.Entry(verse.toString(), verse.toString(),
            AnchoringQueue.Origin.PROMOTED, AnchoringQueue.ItqanProtocol.FULL, 0);
        var plan = prefs.itqanUnitPlan(entry);
        assertTrue(ItqanThirtyRecoveryPolicy.eligible(plan));
        assertTrue(prefs.stampItqanUnitPlan(entry, plan));
        var blocks = StabilizationHalfPagePolicy.planPage(geometry.linesForExactIds(
            prefs.ordinaryItqanLineIds(verse, verse, geometry)));
        assertTrue(prefs.ensureItqanBlockProofV7(geometry, blocks.get(0).lineIds, verse, verse, plan, date.toString()));
        String token = prefs.itqanBlockProofTokenV7();
        assertFalse(prefs.markUniversalItqanReveal(token, 0, plan));
        for (int rep = 0; rep < 29; rep++) assertTrue(prefs.recordItqanRepV7(token, rep, false, plan));
        assertFalse(prefs.markUniversalItqanReveal("obsolete", 29, plan));
        assertTrue(prefs.markUniversalItqanReveal(token, 29, plan));
        String pending = raw.getString(ItqanPhysicalProof11711.KEY, "");
        assertTrue(prefs.markUniversalItqanReveal(token, 29, plan));
        assertEquals(pending, raw.getString(ItqanPhysicalProof11711.KEY, ""));
        HifzPrefs reopened = new HifzPrefs(raw, geometry);
        assertTrue(reopened.recordItqanRepV7(token, 29, false, plan));
        assertFalse(reopened.recordItqanRepV7(token, 29, true, plan));
        assertEquals(1, reopened.itqanAssisted());
        assertEquals(40, reopened.itqanBlockProofTargetV7(plan));
        assertFalse(reopened.itqanBlockProofReadyV7(plan));
        assertTrue(reopened.progressionSnapshotV6().acquired.isEmpty());
        assertTrue(reopened.recordItqanRepV7(token, 30, false, plan));
        assertEquals(1, reopened.itqanAssisted());
    }

    @Test public void suspendedMaintenanceFinishesAfterNewerDeepCreditAndRetainsWeeklyProof() {
        LocalDate saturday = LocalDate.of(2026, 12, 5);
        LocalDate monday = saturday.plusDays(2);
        LocalDate tuesday = monday.plusDays(1);
        HifzClock.setClockForTests(Clock.fixed(saturday.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));
        InMemoryPrefs raw = LongHorizonHifzPersistenceStressTest.freshV6Disk();
        raw.edit().putString("programStartDate", saturday.toString())
            .putBoolean(HifzPrefs.UNIVERSAL_SETUP, true).commit();
        HifzPrefs prefs = new HifzPrefs(raw, geometry);
        var declared = UniversalLearningRoute.parse("j1", geometry);
        var deep = UniversalLearningRoute.parse("1:1-1:1");
        assertTrue(prefs.configureNewProfile(Collections.emptyList(), declared, deep, true, true, 0, geometry));
        var store = prefs.juzMaintenance();
        var opened = store.open(saturday, geometry, prefs.activeMurajaahCorpus());
        assertNotNull(opened);
        var plan = JuzMaintenanceStore.plan(opened.juz, geometry, prefs.activeMurajaahCorpus());
        assertTrue(store.advance(opened, plan, saturday));
        assertTrue(prefs.setUniversalItqanDisciplines(true, false));
        HifzClock.setClockForTests(Clock.fixed(monday.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));
        assertNull(store.open(monday, geometry, prefs.activeMurajaahCorpus()));
        VerseRef start = deep.get(0).getStart();
        VerseRef end = deep.get(0).getEndInclusive();
        var blocks = StabilizationHalfPagePolicy.planPage(geometry.linesForExactIds(
            prefs.ordinaryItqanLineIds(start,end,geometry)));
        assertEquals(1,blocks.size());
        var block = blocks.get(0);
        assertTrue(MorningProtocolFixture.completeItqan(prefs,block.lineIds,1,true,
            start,end,start,monday.toString(),"synthetic deep",Collections.emptyList()));

        HifzClock.setClockForTests(Clock.fixed(tuesday.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));
        assertTrue(prefs.setUniversalItqanDisciplines(true, true));
        assertEquals(1,store.open(tuesday,geometry,prefs.activeMurajaahCorpus()).index);
        for (int step = 1; step < 2 * plan.pages.size(); step++)
            assertTrue(store.advance(store.read(),plan,tuesday));
        assertEquals(monday.toString(),prefs.lastItqanDate());
        assertEquals("synthetic deep",prefs.lastItqanLabel());
        assertEquals(saturday,store.receipts().get(0).date);

        LocalDate followingSaturday = saturday.plusWeeks(3);
        assertTrue(prefs.universalMaintenanceReviewDue(followingSaturday));
        var units = prefs.stabilizedConsolidationUnits(followingSaturday);
        assertEquals(1,units.size());
        var family = ConsolidationCycleEngine.Family.STABILIZATION;
        var engine = new ConsolidationCycleEngine();
        var session = engine.openSession(engine.startCycle("stabilization-"+followingSaturday,family,units.get(0)),"synthetic");
        assertTrue(prefs.persistConsolidationSession(session));
        session = engine.recordRepetition(session);
        assertTrue(prefs.persistConsolidationSession(session));
        assertTrue(prefs.completeSnowballEvening(family,followingSaturday.toString(),session));
        assertFalse(prefs.universalMaintenanceReviewDue(followingSaturday.plusWeeks(1)));
        assertEquals(1,store.receipts().size());
        assertTrue(prefs.progressionSnapshotV6().acquired.isEmpty());
    }

    @Test public void declaredRangesCanBeEditedWithoutCreditsAndCannotStrandOpenMaintenance() {
        LocalDate saturday = LocalDate.of(2026, 11, 28);
        HifzClock.setClockForTests(Clock.fixed(saturday.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));
        InMemoryPrefs raw = LongHorizonHifzPersistenceStressTest.freshV6Disk();
        raw.edit().putString("programStartDate", saturday.toString())
            .putBoolean(HifzPrefs.UNIVERSAL_SETUP, true).commit();
        HifzPrefs prefs = new HifzPrefs(raw, geometry);
        assertTrue(prefs.configureNewProfile(UniversalLearningRoute.parse("114:1-114:6"),
            Collections.emptyList(), Collections.emptyList(), false, false, 1, geometry));
        var j1 = UniversalLearningRoute.parse("j1", geometry);
        assertTrue(prefs.setV6AcquiredRanges(j1, geometry));
        assertEquals(j1, prefs.itqanRanges());
        assertTrue(prefs.progressionSnapshotV6().acquired.isEmpty());
        assertTrue(prefs.setUniversalItqanDisciplines(false, true));
        var open = prefs.juzMaintenance().open(saturday, geometry, prefs.activeMurajaahCorpus());
        assertNotNull(open);
        var original = new java.util.HashMap<>(raw.getAll());
        assertThrows(IllegalStateException.class, () -> prefs.setV6AcquiredRanges(Collections.emptyList(), geometry));
        assertEquals(original, raw.getAll());
        assertTrue(prefs.setV6AcquiredRanges(UniversalLearningRoute.parse("j1, j3", geometry), geometry));
        assertEquals(open.raw, prefs.juzMaintenance().read().raw);
        assertTrue(prefs.progressionSnapshotV6().acquired.isEmpty());
    }

    @Test public void backupValidatesDatedWeekdaysBeforeApplyingThem() throws Exception {
        var values = new org.json.JSONObject()
            .put(HifzPrefs.UNIVERSAL_LEARNING, new org.json.JSONObject().put("t","s").put("v","[]"));
        var weeks = new org.json.JSONObject().put("t","s");
        values.put(HifzPrefs.UNIVERSAL_LEARNING_WEEKS, weeks);
        for (String invalid : java.util.List.of(
                "[{\"from\":\"2026-12-01\",\"days\":11}]",
                "[{\"from\":\"2026-11-30\",\"days\":64}]",
                "[{\"from\":\"2026-11-30\",\"days\":\"10\"}]",
                "[{\"from\":\"2026-11-30\",\"days\":10},{\"from\":\"2026-11-30\",\"days\":12}]")) {
            weeks.put("v", invalid);
            assertThrows(org.json.JSONException.class, () -> HifzBackup.validateUniversalProfile(values, geometry));
        }
        weeks.put("v", "[{\"from\":\"2026-11-30\",\"days\":47}]");
        HifzBackup.validateUniversalProfile(values, geometry);
        HifzClock.setClockForTests(Clock.fixed(
            LocalDate.of(2026, 11, 28).atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));
        values.put(HifzPrefs.UNIVERSAL_DEEP, new org.json.JSONObject().put("t","b").put("v",true));
        values.put(HifzPrefs.UNIVERSAL_MAINTENANCE, new org.json.JSONObject().put("t","b").put("v",true));
        assertThrows(org.json.JSONException.class, () -> HifzBackup.validateUniversalProfile(values, geometry));
        weeks.put("v", "[{\"from\":\"2026-11-16\",\"days\":63},"
            + "{\"from\":\"2026-11-23\",\"days\":7},{\"from\":\"2026-11-30\",\"days\":10}]");
        HifzBackup.validateUniversalProfile(values, geometry);
    }

    @Test public void backupRejectsMalformedUniversalRangesAndOutOfBoundsCheckpoint() throws Exception {
        var values = new org.json.JSONObject();
        var route = new org.json.JSONObject().put("t", "s").put("v", "not json");
        values.put(HifzPrefs.UNIVERSAL_LEARNING, route);
        assertThrows(org.json.JSONException.class, () -> HifzBackup.validateUniversalProfile(values, geometry));
        route.put("v", "[{\"start\":\"114:1\",\"end\":\"114:6\"}]");
        HifzBackup.validateUniversalProfile(values, geometry);
        var index = new org.json.JSONObject().put("t", "i").put("v", 2);
        values.put(HifzPrefs.UNIVERSAL_LEARNING_INDEX, index);
        assertThrows(org.json.JSONException.class, () -> HifzBackup.validateUniversalProfile(values, geometry));
        index.put("v", "0");
        assertThrows(org.json.JSONException.class, () -> HifzBackup.validateUniversalProfile(values, geometry));
        index.put("v", 0);
        values.put("sabqiLineCursor", new org.json.JSONObject().put("t", "i").put("v", 0));
        assertThrows(org.json.JSONException.class, () -> HifzBackup.validateUniversalProfile(values, geometry));
        values.remove(HifzPrefs.UNIVERSAL_LEARNING);
        assertThrows(org.json.JSONException.class, () -> HifzBackup.validateUniversalProfile(values, geometry));
    }

    @Test public void backupRejectsBadCorporaAndMaintenanceBeforeApplyingThem() throws Exception {
        var values = new org.json.JSONObject()
            .put(HifzPrefs.UNIVERSAL_LEARNING, new org.json.JSONObject().put("t","s").put("v","[]"));
        for (String key : new String[]{"itqanRanges", "promotedRanges", "unconsolidatedPromotedRanges"}) {
            values.put(key, new org.json.JSONObject().put("t","s").put("v","not json"));
            assertThrows(org.json.JSONException.class, () -> HifzBackup.validateUniversalProfile(values, geometry));
            values.remove(key);
        }
        var draft = new org.json.JSONObject().put("t","s").put("v","not json");
        values.put(JuzMaintenanceStore.DRAFT, draft);
        assertThrows(org.json.JSONException.class, () -> HifzBackup.validateUniversalProfile(values, geometry));
        var valid = new org.json.JSONObject().put("juz",1).put("opened","2026-11-27")
            .put("phase","READ").put("index",0).put("revealed",new org.json.JSONArray())
            .put("correctionAssisted",false);
        draft.put("v",valid.toString());
        assertThrows(org.json.JSONException.class, () -> HifzBackup.validateUniversalProfile(values, geometry));
        values.put("itqanRanges", new org.json.JSONObject().put("t","s")
            .put("v","[{\"start\":\"1:1\",\"end\":\"114:6\"}]"));
        HifzBackup.validateUniversalProfile(values, geometry);
        draft.put("v",valid.put("index",604).toString());
        assertThrows(org.json.JSONException.class, () -> HifzBackup.validateUniversalProfile(values, geometry));
    }

    @Test public void generatedIndependentRoutesValidateTheirJsonCheckpoints() throws Exception {
        java.util.Random random = new java.util.Random(640206L);
        java.util.List<com.quransafeguard.hifz.core.VerseRange> pages = new java.util.ArrayList<>();
        for (int page=1; page<=604; page++) {
            try {
                var range = UniversalLearningRoute.parse("p"+page,geometry);
                UniversalLearningRoute.of(range,geometry);
                pages.addAll(range);
            } catch (IllegalArgumentException splitVerse) {
                // A valid physical range must not cut a verse or composite line.
            }
        }
        assertTrue(pages.size() > 50);
        for (int sample=0; sample<120; sample++) {
            var shuffled = new java.util.ArrayList<>(pages);
            java.util.Collections.shuffle(shuffled,random);
            var ranges = shuffled.subList(0,1+random.nextInt(6));
            var route = UniversalLearningRoute.of(ranges,geometry);
            int index=random.nextInt(ranges.size());
            var span=route.at(index);
            int cursor=span.first+random.nextInt(span.last-span.first+1);
            var array=new org.json.JSONArray();
            for (var range:ranges)
                array.put(new org.json.JSONObject().put("start",range.getStart().toString())
                    .put("end",range.getEndInclusive().toString()));
            var values=new org.json.JSONObject()
                .put(HifzPrefs.UNIVERSAL_LEARNING,new org.json.JSONObject().put("t","s").put("v",array.toString()))
                .put(HifzPrefs.UNIVERSAL_LEARNING_INDEX,new org.json.JSONObject().put("t","i").put("v",index))
                .put("sabqiLineCursor",new org.json.JSONObject().put("t","i").put("v",cursor));
            HifzBackup.validateUniversalProfile(new org.json.JSONObject(values.toString()),geometry);
            values.getJSONObject("sabqiLineCursor").put("v",span.last+1);
            assertThrows(org.json.JSONException.class,()->HifzBackup.validateUniversalProfile(values,geometry));
        }
    }

    @Test public void historicalBoundsRejectCancelledMovesAndProtectFrozenLessons() {
        InMemoryPrefs raw = LongHorizonHifzPersistenceStressTest.freshV6Disk();
        raw.edit().putString("sabqiStart","1:1").putString("sabqiEnd","114:6")
            .putInt("sabqiLineCursor",geometry.firstLineIndex(new VerseRef(1,1)))
            .putInt("sabqiRep",0).putInt("sabqiAssisted",0).commit();
        HifzPrefs prefs = new HifzPrefs(raw, geometry);
        VerseRef start = new VerseRef(114,1), end = new VerseRef(114,6);
        var original = raw.getAll();
        assertFalse(prefs.updateHistoricalLearningBounds(start,end,false,geometry));
        assertEquals(original,raw.getAll());
        raw.edit().putString(HifzPrefs.SABQI_LESSON_SNAPSHOT,"frozen").commit();
        var frozen = raw.getAll();
        assertFalse(prefs.updateHistoricalLearningBounds(start,end,true,geometry));
        assertEquals(frozen,raw.getAll());
        raw.edit().remove(HifzPrefs.SABQI_LESSON_SNAPSHOT).putInt("sabqiRep",1).commit();
        var partial = raw.getAll();
        assertFalse(prefs.updateHistoricalLearningBounds(start,end,true,geometry));
        assertEquals(partial,raw.getAll());
        raw.edit().putInt("sabqiRep",0).commit();
        assertTrue(prefs.updateHistoricalLearningBounds(start,end,true,geometry));
        HifzPrefs reopened = new HifzPrefs(raw,geometry);
        assertEquals(start,reopened.sabqiStart());
        assertEquals(end,reopened.sabqiEnd());
        assertEquals(geometry.firstLineIndex(start),reopened.sabqiLineCursor());
        var saved = raw.getAll();
        for (String key : original.keySet()) {
            if (!java.util.Set.of("sabqiStart","sabqiEnd","sabqiLineCursor").contains(key))
                assertEquals(key,original.get(key),saved.get(key));
        }
    }

    @Test public void reviewSettingsHandleAnEmptyOrPartiallyCreditedCorpus() {
        InMemoryPrefs raw = LongHorizonHifzPersistenceStressTest.freshV6Disk();
        raw.edit().putString("itqanRanges", "[]").putString("legacyMurajaahPromotedRanges", "[]")
            .putString("promotedRanges", "[]").putString("unconsolidatedPromotedRanges", "[]").commit();
        HifzPrefs prefs = new HifzPrefs(raw, geometry);
        assertEquals(40, prefs.activeReviewMinutes(geometry));
        assertNull(prefs.activeCoverageSummary());
        assertFalse(prefs.hasUniversalReviewMaterial());

        GeometryRepository.LineMeta partialLine = null;
        for (int i = 0; i < geometry.lineCount(); i++) {
            var candidate = geometry.line(i);
            if (!candidate.verses.isEmpty() && candidate.verses.stream().allMatch(verse ->
                    geometry.firstLineIndex(verse) != geometry.lastLineIndex(verse))) {
                partialLine = candidate;
                break;
            }
        }
        assertNotNull("Fixture needs a physical line with no complete verse", partialLine);
        raw.edit().putString(HifzPrefs.UNIVERSAL_LEARNING, "[]")
            .putString("v6AcquiredCreditLineIds", new org.json.JSONArray().put(partialLine.id).toString())
            .commit();
        var before = raw.getAll();
        assertFalse(prefs.hasUniversalReviewMaterial());
        assertEquals(40, prefs.activeReviewMinutes(geometry));
        assertNull(prefs.activeCoverageSummary());
        assertThrows(IllegalArgumentException.class, prefs::activeMurajaahCorpus);
        assertEquals(before,raw.getAll());
    }

    @Test public void reviewBudgetChangesOnlyFutureSessionsAndKeepsHistoricDefaults() {
        InMemoryPrefs raw = LongHorizonHifzPersistenceStressTest.freshV6Disk();
        raw.edit().putString("itqanRanges", "[{\"start\":\"1:1\",\"end\":\"1:7\"}]")
            .putString("programStartDate", "2026-11-27").commit();
        HifzPrefs prefs = new HifzPrefs(raw, geometry);
        assertEquals(40, prefs.activeReviewMinutes(geometry));
        assertTrue(prefs.setUniversalActiveReviewMinutes(30));
        assertEquals(30, new HifzPrefs(raw, geometry).activeReviewMinutes(geometry));
        assertFalse(prefs.universalProfile());
        assertTrue(prefs.setUniversalActiveReviewMinutes(0));
        assertEquals(40, prefs.activeReviewMinutes(geometry));
        raw.edit().putBoolean(HifzPrefs.UNIVERSAL_SETUP, true).commit();
        assertTrue(prefs.configureNewProfile(Collections.emptyList(), UniversalLearningRoute.parse("1:1-1:7"),
            Collections.emptyList(), false, false, 0, geometry));
        assertFalse(prefs.setUniversalActiveReviewMinutes(13));
        assertTrue(prefs.setUniversalActiveReviewMinutes(30));
        var date = LocalDate.of(2026,11,28);
        HifzClock.setClockForTests(Clock.fixed(date.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));
        var slots = prefs.activeReviewSlots();
        var first = new VerseRef(1,1);
        assertTrue(slots.checkpoint(date, ActiveReviewSlots.Slot.MORNING, first, first, 1, 1_000,
            false, prefs.activeReviewMinutes(geometry)));
        assertTrue(prefs.setUniversalActiveReviewMinutes(45));
        assertEquals(30, slots.targetMinutes(date, ActiveReviewSlots.Slot.MORNING, prefs.activeReviewMinutes(geometry)));
        assertEquals(45, slots.targetMinutes(date, ActiveReviewSlots.Slot.EVENING, prefs.activeReviewMinutes(geometry)));
    }
}
