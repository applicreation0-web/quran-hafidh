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
    @Test public void endOfReviewSelectionNeverPromotesUncheckedOrUncertainReports(){
        List<Event> events=new ArrayList<>();
        for(int i=0;i<100;i++){
            Word w=new Word(2+i/10,2,1+i/10,1+i%10);
            events.add(Event.voice("report-"+i,"review-1","ACTIVE_REVIEW",at,w,
                Category.OMITTED_WORD,i%5==0,false));
        }
        Snapshot before=project(events,at);
        assertEquals(100,before.unverified);
        assertTrue(before.assistance.isEmpty());
        assertTrue(before.recentPages.isEmpty());
        Instant confirmed=at.plusSeconds(30);
        Set<Word> selected=new HashSet<>();
        for(int i=0;i<100;i++){
            if(i%5==1){
                selected.add(events.get(i).word);
                events.add(Event.decision("retain-"+i,"review-1","ACTIVE_REVIEW",confirmed,
                    "report-"+i,Verdict.RETAINED));
            }else if(i%5==2){
                events.add(Event.decision("reject-"+i,"review-1","ACTIVE_REVIEW",confirmed,
                    "report-"+i,Verdict.REJECTED));
            }
        }
        Snapshot after=project(events,confirmed);
        assertEquals(60,after.unverified);
        assertEquals(Integer.valueOf(20),after.categories.get(Category.OMITTED_WORD));
        assertEquals(selected,after.assistance.keySet());
        for(int left:after.assistance.values())assertEquals(3,left);
        for(int i=0;i<100;i+=5)assertEquals(Verdict.UNCERTAIN,after.verdicts.get("report-"+i));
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
    @Test public void twoYearAssistanceStressAgainstIndependentReplayOracle(){
        Random random=new Random(210);
        List<Event> events=new ArrayList<>();
        List<Event> errors=new ArrayList<>();
        Map<String,Event> lastDecision=new HashMap<>();
        for(int day=0;day<730;day++){
            Instant time=later(day);
            String session="active-"+day;
            for(int k=0;k<8;k++){
                Word w=new Word(2,2,1,k+1);
                if(random.nextInt(3)==0){
                    Event exposure=Event.exposure("ex-"+day+"-"+k,session,time,w);
                    events.add(exposure);events.add(exposure);
                    events.add(Event.exposure("retry-"+day+"-"+k,session,time.plusSeconds(1),w));
                }
                if(random.nextInt(8)==0){
                    Event report=Event.manual("err-"+day+"-"+k,session,"ACTIVE_REVIEW",time.plusSeconds(2),w,Category.WRONG_WORD);
                    events.add(report);errors.add(report);
                }
            }
            if(!errors.isEmpty()&&random.nextInt(3)==0){
                Event report=errors.get(random.nextInt(errors.size()));
                Event prior=lastDecision.get(report.id);
                Verdict verdict=prior==null||prior.verdict==Verdict.RETAINED?Verdict.REJECTED:Verdict.RETAINED;
                Event decision=Event.decision("decision-"+day,session,"ACTIVE_REVIEW",time.plusSeconds(3),report.id,verdict);
                events.add(decision);lastDecision.put(report.id,decision);
            }
            if(day==29||day==179||day==364||day==729){
                Map<Word,Integer> oracle=new HashMap<>();
                for(Event report:errors){
                    Event decision=lastDecision.get(report.id);
                    if(decision!=null&&decision.verdict!=Verdict.RETAINED)continue;
                    Instant activated=decision==null?report.at:decision.at;
                    String decisionSession=decision==null?report.session:decision.session;
                    Set<String> consumed=new HashSet<>();
                    for(Event exposure:events){
                        if(exposure.type==Type.ASSISTED_EXPOSURE&&report.word.equals(exposure.word)
                                &&exposure.at.isAfter(activated)&&!exposure.session.equals(report.session)
                                &&!exposure.session.equals(decisionSession))consumed.add(exposure.session);
                    }
                    int remaining=Math.max(0,3-consumed.size());
                    if(remaining>0)oracle.merge(report.word,remaining,Math::max);
                }
                Instant now=time.plusSeconds(10);
                Snapshot actual=project(events,now);
                assertEquals("Day "+day,oracle,actual.assistance);
                assertEquals("Roundtrip day "+day,oracle,
                    project(RecitationJournalStore.decode(RecitationJournalStore.encode(events)),now).assistance);
            }
        }
    }
}
