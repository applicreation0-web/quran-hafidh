package com.quransafeguard.hifz.preview;
import java.time.*;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;

public final class VoiceStatisticsTest {
    @Test public void reportsAndLocalCoverageNeverBecomeAnAccuracyScore(){
        Instant now=Instant.parse("2026-12-07T18:00:00Z"), at=now.minusSeconds(60);
        Word word=new Word(2,2,1,1);
        List<Event> events=new ArrayList<>();
        for(int i=0;i<5;i++)events.add(Event.voice("r"+i,"s","ACTIVE_REVIEW",at,word,Category.WRONG_WORD,i==1,false));
        events.add(Event.decision("d2","s","ACTIVE_REVIEW",now,"r2",Verdict.RETAINED));
        events.add(Event.decision("d3","s","ACTIVE_REVIEW",now,"r3",Verdict.REJECTED));
        events.add(Event.decision("d4","s","ACTIVE_REVIEW",now,"r4",Verdict.AUTOCORRECTED));
        events.add(Event.voice("scoped","s","ACTIVE_REVIEW",at,word,Category.WRONG_WORD,false,false).sessionOnlyVoice());
        events.add(Event.decision("ack","s","ACTIVE_REVIEW",now,"scoped",Verdict.ACKNOWLEDGED));
        events.add(Event.manual("manual","s","MANUAL",at,word,Category.WRONG_WORD));
        events.add(Event.voice("old","old","ACTIVE_REVIEW",now.minus(Duration.ofDays(40)),word,Category.WRONG_WORD,false,false));
        VoiceTakeStore.Take a=take("a",at,true,true,2,3);
        VoiceTakeStore.Take b=take("b",at,true,false,3,4);
        VoiceTakeStore.Take c=take("c",at,false,false,5);
        VoiceTakeStore.Take legacy=take("legacy",at,true,true);
        VoiceStatistics stats=VoiceStatistics.build(project(events,now),Arrays.asList(a,b,c,legacy,a),now,14);
        assertEquals(6,stats.automatic);assertEquals(1,stats.manual);
        for(Verdict v:Verdict.values())assertEquals(v.name(),1,stats.count(v));
        assertEquals(1,stats.complete);assertEquals(1,stats.partial);assertEquals(2,stats.unevaluated);
        assertEquals(new TreeSet<>(Arrays.asList(2,3,4)),stats.observedPages);
        VoiceStatistics empty=VoiceStatistics.build(project(Collections.emptyList(),now),Collections.emptyList(),now,14);
        assertEquals(0,empty.automatic);assertTrue(empty.observedPages.isEmpty());
    }
    private VoiceTakeStore.Take take(String id,Instant at,boolean evaluated,boolean complete,Integer... pages){
        return new VoiceTakeStore.Take(id,"s",at.toEpochMilli(),evaluated,complete,Collections.emptySet(),new HashSet<>(Arrays.asList(pages)));
    }
}
