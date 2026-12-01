package com.quransafeguard.hifz.preview;

import org.junit.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.DayOfWeek;
import static org.junit.Assert.*;

/** J4: no Sabqi engine/Quiz change; only Itqan stabilization consolidation x7. */
public final class ConsolidationSevenAndSundayFinalTest {
    @Test public void newlyStabilizedSevenAndPreviousContinuousOnce() {
        assertArrayEquals(new int[]{7,0,0,0,0},
            ConsolidationCycleEngine.stageVector(
                ConsolidationCycleEngine.Protocol.SNOWBALL_STABILIZATION_SEVEN,2,1));
        assertArrayEquals(new int[]{1,0,0,0,0},
            ConsolidationCycleEngine.stageVector(
                ConsolidationCycleEngine.Protocol.SNOWBALL_CONTINUOUS,2,0));
        assertArrayEquals(new int[]{10,0,0,0,0},
            ConsolidationCycleEngine.stageVector(
                ConsolidationCycleEngine.Protocol.SNOWBALL,2,0));
        assertArrayEquals(new int[]{3,0,0,0,0},
            ConsolidationCycleEngine.stageVector(
                ConsolidationCycleEngine.Protocol.SNOWBALL_EXTENDED,2,0));
        ConsolidationCycleEngine engine=new ConsolidationCycleEngine();
        ConsolidationCycleEngine.Cycle cycle=engine.startCycle("itqan-week",
            ConsolidationCycleEngine.Family.STABILIZATION,
            new ConsolidationCycleEngine.Unit("old-continuous",
                ConsolidationCycleEngine.Protocol.SNOWBALL_CONTINUOUS));
        cycle=engine.addUnit(cycle,new ConsolidationCycleEngine.Unit("today-new",
            ConsolidationCycleEngine.Protocol.SNOWBALL_STABILIZATION_SEVEN));
        ConsolidationCycleEngine.Session session=engine.openSession(cycle,"evening");
        assertEquals(1,session.quotaAt(0));
        assertEquals(7,session.quotaAt(1));
        session=engine.recordRepetition(session);
        assertEquals(1,session.nextUnitIndex());
        for(int i=0;i<7;i++)session=engine.recordRepetition(session);
        assertTrue(session.readyToClose());
        assertEquals(8,1+7);
    }

    @Test public void alreadyOpenLegacyCycleStillRequiresTenEach() {
        ConsolidationCycleEngine engine=new ConsolidationCycleEngine();
        ConsolidationCycleEngine.Cycle cycle=engine.startCycle("old-itqan",
            ConsolidationCycleEngine.Family.STABILIZATION,
            new ConsolidationCycleEngine.Unit("old-unmodified",
                ConsolidationCycleEngine.Protocol.SNOWBALL));
        ConsolidationCycleEngine.Session old=engine.openSession(cycle,"legacy");
        for(int i=0;i<5;i++)old=engine.recordRepetition(old);
        ConsolidationCycleEngine.Session resume=engine.restoreOpenSession(cycle,"legacy",1,
            old.stage(),old.nextUnitIndex(),old.donePerStage());
        assertEquals(5,resume.donePerStage());
        assertEquals(10,resume.quotaAt(0));
        for(int i=0;i<5;i++)resume=engine.recordRepetition(resume);
        assertTrue(resume.readyToClose());
    }

    @Test public void newStabilizationProtocolsNeverApplyToRenforcement() {
        ConsolidationCycleEngine engine=new ConsolidationCycleEngine();
        try {
            engine.startCycle("bad",ConsolidationCycleEngine.Family.LEARNING,
                new ConsolidationCycleEngine.Unit("abc",
                    ConsolidationCycleEngine.Protocol.SNOWBALL_STABILIZATION_SEVEN));
            fail("Seven-times protocol erroneously applied to Sabqi");
        } catch(IllegalArgumentException expected){}
        try {
            engine.startCycle("bad",ConsolidationCycleEngine.Family.LEARNING,
                new ConsolidationCycleEngine.Unit("abc",
                    ConsolidationCycleEngine.Protocol.SNOWBALL_CONTINUOUS));
            fail("Continuous stabilization protocol erroneously applied to Sabqi");
        } catch(IllegalArgumentException expected){}
    }

    @Test public void newItqanAdditionMustDoOldOnceNewSevenAndWholeFive() {
        ConsolidationCycleEngine engine=new ConsolidationCycleEngine();
        ConsolidationCycleEngine.Cycle cycle=engine.startCycle("stabilization-2026-11-05",
            ConsolidationCycleEngine.Family.STABILIZATION,
            new ConsolidationCycleEngine.Unit("p525-l01",ConsolidationCycleEngine.Protocol.SNOWBALL_CONTINUOUS));
        cycle=engine.addUnit(cycle,new ConsolidationCycleEngine.Unit("p525-l02",
            ConsolidationCycleEngine.Protocol.SNOWBALL_STABILIZATION_SEVEN));
        cycle=engine.addUnit(cycle,new ConsolidationCycleEngine.Unit("p525-l01,p525-l02",
            ConsolidationCycleEngine.Protocol.SNOWBALL_ALL_PARTS_FIVE));
        ConsolidationCycleEngine.Session session=engine.openSession(cycle,"fresh-five");
        assertEquals(1,session.quotaAt(0));
        assertEquals(7,session.quotaAt(1));
        assertEquals("A+B must now be a real ×5 and never an extra ×7 receipt",5,session.quotaAt(2));
        for(int i=0;i<12;i++)session=engine.recordRepetition(session);
        assertFalse("Four of five cumulative repetitions must not close the evening",session.readyToClose());
        session=engine.recordRepetition(session);
        assertTrue(session.readyToClose());
    }

    @Test public void missedItqanEveningAddsTwoRealSevenReceiptsAndOnlyOneNewWholeFive() {
        ConsolidationCycleEngine engine=new ConsolidationCycleEngine();
        ConsolidationCycleEngine.Cycle cycle=engine.startCycle("stabilization-2026-11-05",
            ConsolidationCycleEngine.Family.STABILIZATION,
            new ConsolidationCycleEngine.Unit("p525-l01",ConsolidationCycleEngine.Protocol.SNOWBALL_STABILIZATION_SEVEN));
        cycle=engine.addUnit(cycle,new ConsolidationCycleEngine.Unit("p525-l02",
            ConsolidationCycleEngine.Protocol.SNOWBALL_STABILIZATION_SEVEN));
        cycle=engine.addUnit(cycle,new ConsolidationCycleEngine.Unit("p525-l01,p525-l02",
            ConsolidationCycleEngine.Protocol.SNOWBALL_ALL_PARTS_FIVE));
        ConsolidationCycleEngine.Session session=engine.openSession(cycle,"missed-evening");
        assertEquals(7+7+5,session.quotaAt(0)+session.quotaAt(1)+session.quotaAt(2));
        for(int i=0;i<18;i++)session=engine.recordRepetition(session);
        assertFalse(session.readyToClose());
        session=engine.recordRepetition(session);
        assertTrue(session.readyToClose());
    }

    @Test public void historicalOpenWholeRemainsOneAndNewWholeNeedsFive() {
        ConsolidationCycleEngine engine=new ConsolidationCycleEngine();
        ConsolidationCycleEngine.Cycle old=engine.startCycle("stabilization-2026-11-03",
            ConsolidationCycleEngine.Family.STABILIZATION,
            new ConsolidationCycleEngine.Unit("p525-l01",ConsolidationCycleEngine.Protocol.SNOWBALL_STABILIZATION_SEVEN));
        old=engine.addUnit(old,new ConsolidationCycleEngine.Unit("p525-l01,p525-l02",
            ConsolidationCycleEngine.Protocol.SNOWBALL_ALL_PARTS));
        ConsolidationCycleEngine.Session session=engine.openSession(old,"frozen-one");
        assertEquals(1,session.quotaAt(1));
        for(int i=0;i<7;i++)session=engine.recordRepetition(session);
        assertFalse(session.readyToClose());
        ConsolidationCycleEngine.Session restored=engine.restoreOpenSession(old,"frozen-one",
            session.sessionGroupSize(),session.stage(),session.nextUnitIndex(),session.donePerStage());
        assertEquals("Already OPEN ×1 cannot silently turn into ×5",1,restored.quotaAt(1));
        restored=engine.recordRepetition(restored);
        assertTrue(restored.readyToClose());
        assertEquals(5,ConsolidationCycleEngine.quota(
            ConsolidationCycleEngine.Protocol.SNOWBALL_ALL_PARTS_FIVE,2,1));
        assertEquals(10,ConsolidationCycleEngine.quota(
            ConsolidationCycleEngine.Protocol.SNOWBALL,2,1));
    }

    @Test public void fiveTimesItqanFinalPassIsNeverValidOnSabqi() {
        ConsolidationCycleEngine engine=new ConsolidationCycleEngine();
        try {
            engine.startCycle("wrong-family",ConsolidationCycleEngine.Family.LEARNING,
                new ConsolidationCycleEngine.Unit("p525-l01,p525-l02",
                    ConsolidationCycleEngine.Protocol.SNOWBALL_ALL_PARTS_FIVE));
            fail("Five-times Itqan protocol must not contaminate Sabqi ×10");
        } catch(IllegalArgumentException expected) {}
    }

    @Test public void booxItqanAdditionLabelsAndCountsTheActualFiveRepetitions() throws Exception {
        String session=read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzSessionActivity.java");
        assertTrue(session.contains("protocol == ConsolidationCycleEngine.Protocol.SNOWBALL_ALL_PARTS_FIVE;"));
        assertTrue("The whole-page Itqan header must be concise but frozen ×5 remains in the counter",
            session.contains("genuineCumul ? getString(R.string.session_feedback_cumulative, displayName) : displayName")
                && !session.contains("\"passage final ×5\""));
        assertTrue("The visible repetition counter must read the frozen physical cycle quota",
            session.contains("consolidationSession.stageVectorAt(position)")
                && session.contains("getString(R.string.session_feedback_repetition_counter,")
                && session.contains("consolidationSession.donePerStage(), target)"));
        assertTrue("Older OPEN cycles still display their historical final pass",
            session.contains("protocol == ConsolidationCycleEngine.Protocol.SNOWBALL_ALL_PARTS"));
    }

    @Test public void sundayRecommendedOffersFinalsAndActiveReviewWithoutOrdinaryItqan() throws Exception {
        assertEquals(com.quransafeguard.hifz.core.CadenceAction.REVISION,
            WeeklyProgramPolicy.actionFor(DayOfWeek.SUNDAY,
                HifzPrefs.WeeklyProgram.RECOMMENDED,3));
        String main=read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/MainActivity.java");
        String dashboard=read("hifz-app/src/main/java/com/quransafeguard/hifz/preview/WeeklyDashboardPlanner.java");
        assertTrue(main.contains("if(recommendedSunday(date))"));
        assertTrue(main.contains("if(!learningFinalResolved(today))return HifzSessionActivity.LEARNING_FINAL;"));
        assertTrue(main.contains("!consolidationFinalResolved(today)"));
        int sunday=main.indexOf("if (recommendedSunday(date) || action==CadenceAction.REVISION)",
            main.indexOf("private String nextCadenceMode("));
        int next=main.indexOf("switch(action)",sunday);
        assertTrue(sunday>=0&&next>sunday);
        assertFalse("Sunday must not route an ordinary Itqan lesson",
            main.substring(sunday,next).contains("return HifzSessionActivity.ITQAN;"));
        assertTrue(main.contains("if(recommendedSunday(today)){"));
        assertTrue(main.contains("addActiveReviewToday(out,today,ActiveReviewSlots.Slot.EVENING,reviews,nextMode);"));
        assertTrue(dashboard.contains("Finale Sabqi"));
        assertTrue(dashboard.contains("Finale Itqān"));
    }

    private static String read(String repoPath) throws Exception {
        Path p=Paths.get(repoPath);
        if(!Files.exists(p))p=Paths.get("..",repoPath);
        return new String(Files.readAllBytes(p),StandardCharsets.UTF_8);
    }
}
