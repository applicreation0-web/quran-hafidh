package com.quransafeguard.hifz.preview;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;
public final class RecitationJournalTest {
    private final Instant at=Instant.parse("2026-12-07T06:00:00Z");
    private final Word word=new Word(2,2,1,1);
    private Instant later(int days){return at.plus(days,ChronoUnit.DAYS);}
    private Event signal(String id,String session,boolean uncertain){
        return Event.voice(id,session,"ACTIVE_REVIEW",at,word,Category.WRONG_WORD,uncertain,false);
    }
    @Test public void automaticVerdictsCannotPolluteFragility(){
        Snapshot s=project(Arrays.asList(signal("a","s1",false),signal("b","s1",true)),at);
        assertEquals(2,s.unverified);assertTrue(s.recentPages.isEmpty());
        assertTrue(s.assistance.isEmpty());assertTrue(s.categories.isEmpty());
    }
    @Test public void explicitValidationAndThreeDistinctCoveredSessions(){
        Event a=signal("a","s1",false);
        Event valid=Event.decision("b","s1","ACTIVE_REVIEW",at.plusSeconds(1),"a",Verdict.RETAINED);
        Event one=Event.exposure("c","s2",later(1),word);
        Event repeated=Event.exposure("d","s2",later(1).plusSeconds(1),word);
        Event other=Event.exposure("e","s3",later(2),new Word(2,2,2,1));
        Event two=Event.exposure("f","s4",later(3),word);
        Event three=Event.exposure("g","s5",later(4),word);
        List<Event> events=new ArrayList<>(Arrays.asList(a,valid,one,repeated,other));
        assertEquals(Integer.valueOf(2),project(events,later(2)).assistance.get(word));
        events.add(two);assertEquals(Integer.valueOf(1),project(events,later(3)).assistance.get(word));
        events.add(three);assertFalse(project(events,later(4)).assistance.containsKey(word));
    }
    @Test public void rejectionRepairsOnlyItsOwnIncident(){
        Event first=Event.manual("a","s1","ACTIVE_REVIEW",at,word,Category.WRONG_WORD);
        Event second=Event.manual("b","s2","ACTIVE_REVIEW",later(1),word,Category.OMITTED_WORD);
        Event reject=Event.decision("c","s3","ACTIVE_REVIEW",later(2),"b",Verdict.REJECTED);
        Snapshot s=project(Arrays.asList(first,second,reject),later(2));
        assertEquals(Integer.valueOf(3),s.assistance.get(word));
        assertFalse(s.categories.containsKey(Category.OMITTED_WORD));
        assertEquals(Integer.valueOf(1),s.categories.get(Category.WRONG_WORD));
    }
    @Test public void recentWindowExpiresWithoutErasingHistory(){
        Event a=Event.manual("a","s1","ACTIVE_REVIEW",at,word,Category.WRONG_WORD);
        Snapshot s=project(Collections.singletonList(a),later(15));
        assertTrue(s.recentPages.isEmpty());assertEquals(1,s.reports.size());
        assertEquals(Integer.valueOf(1),s.categories.get(Category.WRONG_WORD));
        assertEquals(Integer.valueOf(3),s.assistance.get(word));
    }
    @Test public void duplicatesAndAdditionsDoNotInflateAssistance(){
        Event a=Event.manual("a","s1","ACTIVE_REVIEW",at,word,Category.ADDED_WORD);
        Snapshot s=project(Arrays.asList(a,a),at);
        assertEquals(1,s.reports.size());assertTrue(s.assistance.isEmpty());
        assertEquals(Integer.valueOf(1),s.categories.get(Category.ADDED_WORD));
    }
    @Test(expected=IllegalArgumentException.class) public void conflictingDuplicateRejected(){
        project(Arrays.asList(signal("a","s1",false),signal("a","s2",false)),at);
    }
    @Test public void autoCorrectionNotCounted(){
        Event a=signal("a","s1",false);
        Event c=Event.decision("c","s1","ACTIVE_REVIEW",at.plusSeconds(1),"a",Verdict.AUTOCORRECTED);
        Snapshot s=project(Arrays.asList(a,c),at.plusSeconds(2));
        assertTrue(s.assistance.isEmpty());assertTrue(s.categories.isEmpty());assertEquals(0,s.unverified);
    }
}
