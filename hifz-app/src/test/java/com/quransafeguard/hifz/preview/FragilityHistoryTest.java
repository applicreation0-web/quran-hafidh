package com.quransafeguard.hifz.preview;
import org.junit.Test;
import java.time.*;
import java.util.*;
import static org.junit.Assert.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;
public final class FragilityHistoryTest{
    private final Instant now=Instant.parse("2026-12-07T18:00:00Z");
    private final Word word=new Word(17,2,110,1);
    private Instant ago(int d){return now.minus(Duration.ofDays(d));}
    private FragilityHistory history(List<Event> e,int days){return FragilityHistory.build(project(e,now),now,days,ZoneOffset.UTC);}
    @Test public void pendingSignalsRemainDiscoverableWithoutCreditingFragility(){
        Event uncertain=Event.voice("a","s1","ACTIVE_REVIEW",ago(1),word,Category.WRONG_WORD,true,false);
        Event signal=Event.voice("b","s2","ACTIVE_REVIEW",ago(2),word,Category.OMITTED_WORD,false,false);
        List<Event> rows=new ArrayList<>(Arrays.asList(uncertain,signal));
        Snapshot before=project(rows,now);
        assertEquals(Arrays.asList(uncertain,signal),FragilityHistory.pending(before));
        assertTrue(before.assistance.isEmpty());
        assertTrue(history(rows,14).retained.isEmpty());
        rows.add(Event.decision("c","s1","ACTIVE_REVIEW",now,"a",Verdict.RETAINED));
        rows.add(Event.decision("d","s2","ACTIVE_REVIEW",now,"b",Verdict.REJECTED));
        assertTrue(FragilityHistory.pending(project(rows,now)).isEmpty());
        assertEquals(Collections.singletonList(uncertain),history(rows,14).retained);
    }
    @Test public void fourteenDaysFromRetentionNotSignalAndPermanentArchive(){
        Event a=Event.voice("a","s1","ACTIVE_REVIEW",ago(60),word,Category.WRONG_WORD,false,false);
        Event b=Event.decision("b","s1","ACTIVE_REVIEW",ago(1),"a",Verdict.RETAINED);
        Event old=Event.manual("c","s0","ACTIVE_REVIEW",ago(20),new Word(18,2,115,1),Category.OMITTED_WORD);
        FragilityHistory h=history(Arrays.asList(a,b,old),14);
        assertEquals(Collections.singleton(17),h.recentPages.keySet());assertEquals(2,h.retained.size());assertEquals(1,h.events);
    }
    @Test public void unreviewedAndRejectedExcludedAndNoAnchorInflation(){
        Event a=Event.voice("a","s1","ACTIVE_REVIEW",ago(1),word,Category.WRONG_WORD,false,false);
        Event b=Event.manual("b","s2","ACTIVE_REVIEW",ago(1),word,Category.ADDED_WORD);
        Event c=Event.manual("c","s2","ACTIVE_REVIEW",ago(1),word,Category.OMITTED_WORD);
        Event d=Event.decision("d","s2","ACTIVE_REVIEW",now,"c",Verdict.REJECTED);
        FragilityHistory h=history(Arrays.asList(a,b,c,d),14);
        assertEquals(1,h.events);assertEquals(0,h.distinctWords);assertEquals(1,h.retained.size());
    }
    @Test public void repeatAcrossSessionsNotDuplicateWordAndIntervals(){
        Event a=Event.manual("a","s0","ACTIVE_REVIEW",ago(40),word,Category.WRONG_WORD);
        Event b=Event.manual("b","s1","ACTIVE_REVIEW",ago(5),word,Category.WRONG_WORD);
        Event c=Event.manual("c","s1","ACTIVE_REVIEW",ago(4),word,Category.OMITTED_WORD);
        Event d=Event.manual("d","s2","ACTIVE_REVIEW",ago(3),new Word(17,2,110,2),Category.WRONG_WORD);
        FragilityHistory h=history(Arrays.asList(a,b,c,d),14);
        assertEquals(3,h.events);assertEquals(2,h.distinctWords);assertEquals(1,h.recurringWords);assertEquals(1,h.newWords);
        assertEquals(4,history(Arrays.asList(a,b,c,d),90).events);
    }
    @Test public void retainedRetriesCountOnceButRemainIndividuallyInspectable(){
        Event a=Event.manual("a","s1","ACTIVE_REVIEW",ago(5),word,Category.WRONG_WORD);
        Event b=Event.manual("b","s1","ACTIVE_REVIEW",ago(4),word,Category.WRONG_WORD);
        Event c=Event.manual("c","s2","ACTIVE_REVIEW",ago(3),word,Category.WRONG_WORD);
        List<Event> rows=Arrays.asList(a,b,c);
        FragilityHistory h=history(rows,14);
        assertEquals(3,h.retained.size());
        assertEquals(2,h.events);
        assertEquals(2,FragilityHistory.incidentCount(h.recentPages.get(17)));
        assertEquals(project(rows,now).categories,h.categories);
        assertEquals(Integer.valueOf(2),h.categories.get(Category.WRONG_WORD));
        assertEquals(1,h.recurringWords);
    }
    @Test public void retryConditionsRemainVisibleWithoutCountingTheSameIncidentTwice(){
        Event a=Event.voice("a","s1","ACTIVE_REVIEW",ago(3),word,Category.WRONG_WORD,false,true);
        Event b=Event.voice("b","s1","ACTIVE_REVIEW",ago(2),word,Category.WRONG_WORD,false,false);
        Event c=Event.decision("c","s1","ACTIVE_REVIEW",ago(3).plusSeconds(1),"a",Verdict.RETAINED);
        Event d=Event.decision("d","s1","ACTIVE_REVIEW",ago(2).plusSeconds(1),"b",Verdict.RETAINED);
        FragilityHistory h=history(Arrays.asList(a,b,c,d),14);
        assertEquals(1,h.events);assertEquals(1,h.distinctWords);
        assertEquals(1,h.assistedWords);assertEquals(1,h.autonomousWords);
        assertEquals(0,h.recurringWords);
    }
}
