package com.quransafeguard.hifz.preview;

import com.quransafeguard.hifz.core.VerseRef;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import org.junit.BeforeClass;
import org.junit.Test;
import static org.junit.Assert.*;

/** Physical evidence, positive canonical path and adversarial scalar/foreign payload. */
public final class ItqanPhysicalProof11711Test {
    private static GeometryRepository geometry;
    @BeforeClass public static void loadGeometry() throws Exception {
        Path p=Paths.get("app/src/main/assets/reader109/geometry.json");
        if(!Files.exists(p))p=Paths.get("../app/src/main/assets/reader109/geometry.json");
        geometry=GeometryRepository.fromJson(new String(Files.readAllBytes(p),StandardCharsets.UTF_8));
    }
    private static InMemoryPrefs disk(){
        InMemoryPrefs d=new InMemoryPrefs();
        d.disk.put("schema",6);
        for(String k:Arrays.asList("v6LearnedLineIds","v6StabilizedLineIds",
                "v6AcquiredCreditLineIds","v6QuarantineLineIds",
                "v6LegacyPartialAcquiredLineIds"))
            d.disk.put(k,"[]");
        d.disk.put("itqanRanges","[{\"start\":\"52:1\",\"end\":\"52:10\"}]");
        d.disk.put("promotedRanges","[]");
        d.disk.put("itqanRotationStart","52:1");
        d.disk.put("itqanCursor","52:1");
        return d;
    }
    private static AnchoringQueue.Entry entry(){
        return new AnchoringQueue.Entry("52:1","52:10",
            AnchoringQueue.Origin.PROMOTED,AnchoringQueue.ItqanProtocol.FULL,0);
    }
    private static List<StabilizationHalfPagePolicy.Unit> blocks(){
        List<String> ids=CorpusLinePolicy.ownedLineIdsForRangeOnPage(
            new VerseRef(52,1),new VerseRef(52,10),geometry);
        return StabilizationHalfPagePolicy.planPage(geometry.linesForExactIds(ids));
    }
    @Test public void canonicalCompleteAndSameBlockReplayAreStrict(){
        InMemoryPrefs d=disk();
        HifzPrefs h=new HifzPrefs(d);
        VerseRef start=new VerseRef(52,1),end=new VerseRef(52,10);
        AnchoringQueue.Entry e=entry();
        assertTrue(h.setItqanProgress(0,0,start,end));
        ItqanRegimeStore.UnitPlan plan=h.itqanUnitPlan(e);
        assertTrue(h.stampItqanUnitPlan(e,plan));
        List<StabilizationHalfPagePolicy.Unit> blocks=blocks();
        List<String> expected=blocks.get(0).lineIds;
        assertTrue("real geometry and exact protocol required",
            h.ensureItqanBlockProofV7(geometry,expected,start,end,plan,"2026-11-06"));
        String token=h.itqanBlockProofTokenV7();
        assertFalse(token.isEmpty());
        Map<String,Object> frozen=new LinkedHashMap<>(d.disk);
        assertFalse("stale window cannot reset a frozen Itqan session",
            h.restartItqanBlockV7("stale-token",start,end));
        assertFalse("legacy scalar reset cannot clear a verified physical proof",
            h.setItqanProgress(0,0,start,end));
        assertEquals("both rejected writes must leave persisted proof untouched",frozen,d.disk);
        int quota=ItqanMaintenancePolicy.totalReps(plan);
        assertFalse("scalar counter cannot enter a verified session",
            h.setItqanProgress(quota,0,start,end));
        assertFalse("counter-only attempt did not advance",h.itqanRep()>0);
        assertFalse(h.recordItqanRepV7("stale",0,false,plan));
        for(int n=0;n<quota;n++){
            assertTrue("earned repetition "+n,
                h.recordItqanRepV7(token,n,false,plan));
            assertFalse("a repeated tap cannot double-credit",
                h.recordItqanRepV7(token,n,false,plan));
        }
        VerseRef next=h.itqanWorkCorpus().nextAnchored(end,h.repairedItqanRotationStart());
        boolean isFinal=blocks.size()==1;
        int sizeBefore=d.disk.size();
        assertFalse(h.completeStabilizationBlockV6(Arrays.asList("604:0","604:1"),
            1,true,start,end,new VerseRef(114,6),"2026-11-06",
            "foreign",Collections.emptyList()));
        assertEquals(sizeBefore,d.disk.size());
        Map<String, Object> beforeDateMismatch = new LinkedHashMap<>(d.disk);
        assertFalse("a proof cannot close under a different lesson date",
            h.completeStabilizationBlockV6(expected,1,isFinal,start,end,next,
                "2026-11-07","wrong date",Collections.emptyList()));
        assertEquals(beforeDateMismatch,d.disk);
        assertEquals("2026-11-06",h.itqanBlockProofDateV7());
        assertTrue("a real complete physical block is accepted",
            h.completeStabilizationBlockV6(expected,1,isFinal,start,end,next,
                "2026-11-06","canonical",Collections.emptyList()));
        assertEquals("",h.itqanBlockProofTokenV7());
        assertFalse("duplicate payload cannot close twice",
            h.completeStabilizationBlockV6(expected,1,isFinal,start,end,next,
                "2026-11-06","duplicate",Collections.emptyList()));
    }
    @Test public void verifiedLegacy39RebindsWithoutBackdating() {
        InMemoryPrefs d=disk();
        HifzPrefs h=new HifzPrefs(d);
        VerseRef start=new VerseRef(52,1),end=new VerseRef(52,10);
        AnchoringQueue.Entry entry=entry();
        assertTrue(h.setItqanProgress(0,0,start,end));
        ItqanRegimeStore.UnitPlan plan=new ItqanRegimeStore.UnitPlan(
            ItqanMaintenancePolicy.Regime.DEEP_FIRST_PASS, AnchoringQueue.ItqanProtocol.FULL,
            ItqanRegimeStore.MaskProfile.BALANCED_20_5_5_5_5);
        assertTrue(h.stampItqanUnitPlan(entry,plan));
        List<String> lines=blocks().get(0).lineIds;
        String old="2026-11-10", today="2026-11-12";
        HifzClock.setClockForTests(java.time.Clock.fixed(
            java.time.Instant.parse(today+"T12:00:00Z"),java.time.ZoneOffset.UTC));
        try {
            assertTrue(h.ensureItqanBlockProofV7(geometry,lines,start,end,plan,old));
            String token=h.itqanBlockProofTokenV7();
            for(int n=0;n<39;n++)assertTrue(h.recordItqanRepV7(token,n,false,plan));
            assertTrue(h.ensureItqanBlockProofV7(geometry,lines,start,end,plan,today));
            assertEquals(39,h.itqanRep());
            assertEquals(token,h.itqanBlockProofTokenV7());
            assertEquals(today,h.itqanBlockProofDateV7());
            assertTrue(h.recordItqanRepV7(token,39,false,plan));
            VerseRef next=h.itqanWorkCorpus().nextAnchored(end,h.repairedItqanRotationStart());
            boolean finalBlock=blocks().size()==1;
            assertFalse(h.completeStabilizationBlockV6(lines,1,finalBlock,start,end,next,old,
                "old",Collections.emptyList()));
            assertTrue(h.completeStabilizationBlockV6(lines,1,finalBlock,start,end,next,today,
                "today",Collections.emptyList()));
        } finally {
            HifzClock.resetClockForTests();
        }
    }

    @Test public void absentRotationStartUsesReadOnlyCanonicalFallbackAndEarnsRealBlock(){
        InMemoryPrefs d=disk();
        d.disk.remove("itqanRotationStart");
        HifzPrefs h=new HifzPrefs(d);
        VerseRef start=new VerseRef(52,1),end=new VerseRef(52,10);
        AnchoringQueue.Entry e=entry();
        assertTrue(h.setItqanProgress(0,0,start,end));
        ItqanRegimeStore.UnitPlan plan=h.itqanUnitPlan(e);
        assertTrue(h.stampItqanUnitPlan(e,plan));
        assertFalse(d.disk.containsKey("itqanRotationStart"));
        assertTrue("Missing optional rotation start must not reject a genuine QCF block",
            h.ensureItqanBlockProofV7(geometry,blocks().get(0).lineIds,start,end,plan,"2026-11-06"));
        assertFalse("Proof opening must not manufacture a rotation preference",
            d.disk.containsKey("itqanRotationStart"));
        String token=h.itqanBlockProofTokenV7();
        assertFalse(token.isEmpty());
        assertTrue(h.recordItqanRepV7(token,0,false,plan));
        assertEquals(1,h.itqanRep());
    }
    @Test public void invalidRotationStartIsNotSilentlyRepairedByProofOpening(){
        InMemoryPrefs d=disk();
        d.disk.put("itqanRotationStart","49:1");
        HifzPrefs h=new HifzPrefs(d);
        VerseRef start=new VerseRef(52,1),end=new VerseRef(52,10);
        AnchoringQueue.Entry e=entry();
        ItqanRegimeStore.UnitPlan plan=h.itqanUnitPlan(e);
        assertTrue(h.stampItqanUnitPlan(e,plan));
        Map<String,Object> before=new LinkedHashMap<>(d.disk);
        assertTrue(h.ensureItqanBlockProofV7(geometry,blocks().get(0).lineIds,
            start,end,plan,"2026-11-06"));
        assertEquals("The invalid persisted rotation must not be repaired behind the user's back",
            before.get("itqanRotationStart"),d.disk.get("itqanRotationStart"));
        assertFalse(h.itqanBlockProofTokenV7().isEmpty());
    }
    @Test public void foreignPhysicalLinesCannotEvenOpenAProof(){
        InMemoryPrefs d=disk();
        HifzPrefs h=new HifzPrefs(d);
        VerseRef start=new VerseRef(52,1),end=new VerseRef(52,10);
        AnchoringQueue.Entry e=entry();
        ItqanRegimeStore.UnitPlan plan=h.itqanUnitPlan(e);
        assertTrue(h.stampItqanUnitPlan(e,plan));
        Map<String,Object> before=new LinkedHashMap<>(d.disk);
        assertFalse(h.ensureItqanBlockProofV7(geometry,Arrays.asList("604:0","604:1"),
            start,end,plan,"2026-11-06"));
        assertEquals(before,d.disk);
    }

    @Test public void declaredJuzRequiresNextCanonicalCursorEvenForSingleVerseDeepUnit() {
        InMemoryPrefs d = disk();
        d.disk.put("itqanRanges", "[{\"start\":\"1:1\",\"end\":\"2:141\"}]");
        d.disk.put("promotedRanges", "[{\"start\":\"1:1\",\"end\":\"1:1\"}]");
        d.disk.put("itqanRotationStart", "1:1");
        d.disk.put("itqanCursor", "1:1");
        HifzPrefs h = new HifzPrefs(d);
        VerseRef start = new VerseRef(1, 1);
        AnchoringQueue.Entry e = new AnchoringQueue.Entry("1:1", "1:1",
            AnchoringQueue.Origin.PROMOTED, AnchoringQueue.ItqanProtocol.FULL, 0);
        String date = "2026-12-07";
        HifzClock.setClockForTests(java.time.Clock.fixed(
            java.time.Instant.parse(date + "T06:00:00Z"), java.time.ZoneOffset.UTC));
        try {
            assertTrue(h.setItqanProgress(0, 0, start, start));
            ItqanRegimeStore.UnitPlan plan = h.itqanUnitPlan(e);
            assertTrue(h.stampItqanUnitPlan(e, plan));
            List<StabilizationHalfPagePolicy.Unit> units = StabilizationHalfPagePolicy.planPage(
                geometry.linesForExactIds(h.ordinaryItqanLineIds(start, start, geometry)));
            assertEquals(1, units.size());
            List<String> lines = units.get(0).lineIds;
            assertTrue(h.ensureItqanBlockProofV7(geometry, lines, start, start, plan, date));
            String token = h.itqanBlockProofTokenV7();
            for (int rep = 0; rep < ItqanMaintenancePolicy.totalReps(plan); rep++)
                assertTrue(h.recordItqanRepV7(token, rep, false, plan));
            assertTrue(h.itqanBlockProofReadyV7(plan));
            VerseRef next = h.itqanWorkCorpus().nextAnchored(start, h.repairedItqanRotationStart());
            assertEquals(new VerseRef(1, 2), next);
            assertEquals("1:2", ItqanPhysicalProof11711.read(d).optString("cursor"));
            Map<String, Object> before = new LinkedHashMap<>(d.disk);
            assertFalse(h.completeStabilizationBlockV6(lines, 1, true, start, start, start,
                date, "invalid cursor", Collections.emptyList()));
            assertEquals(before, d.disk);
            assertTrue(h.completeStabilizationBlockV6(lines, 1, true, start, start, next,
                date, "canonical cursor", Collections.emptyList()));
            assertEquals("canonical cursor", h.lastItqanLabel());
            assertFalse(h.completeStabilizationBlockV6(lines, 1, true, start, start, next,
                date, "duplicate", Collections.emptyList()));
        } finally {
            HifzClock.resetClockForTests();
        }
    }
}
