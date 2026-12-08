package com.quransafeguard.hifz.preview;

import java.time.Instant;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;

/** Synthetic engine-event stress, not acoustic or physical-device qualification. */
public final class VoiceAdversarialStressTest {
    private static VoiceWordScope scope() {
        Map<Integer,List<WordGeometryRepository.WordBox>> pages=new HashMap<>();
        List<String> keys=new ArrayList<>();
        for(int p=2;p<=21;p++){
            List<WordGeometryRepository.WordBox> boxes=new ArrayList<>();
            for(int i=1;i<=15;i++){
                String key="2:"+(p-1)+":"+i;
                double x=300-i*15;
                boxes.add(new WordGeometryRepository.WordBox(key,x,10,x+10,20));
                keys.add(key);
            }
            pages.put(p,boxes);
        }
        return VoiceWordScope.freeze(pages,keys);
    }
    private static JSONObject loc(Word w)throws JSONException{
        return new JSONObject().put("surah",w.surah).put("ayah",w.ayah).put("word",w.index);
    }
    private static JSONObject lock(Word w,Word start,Word end)throws JSONException{
        return new JSONObject().put("type","position").put("state","locked")
            .put("observed",new JSONArray().put(new JSONObject().put("word",loc(w))
            .put("span",new JSONObject().put("start",loc(start)).put("end",loc(end)))));
    }
    @Test public void twentyPagesWithRepeatsSilenceRelockAndWithdrawal()throws Exception{
        VoiceWordScope s=scope();
        VoiceObservationWindow coverage=new VoiceObservationWindow(s);
        VoiceTrackerProjection tracker=new VoiceTrackerProjection(s);
        List<Word> words=s.words();
        Word end=words.get(words.size()-1);
        JSONObject held=lock(end,end,end).put("hold",true);
        for(int i=0;i<1000;i++){coverage.accept(held);tracker.accept(held);}
        assertFalse(coverage.hasEvidence());
        assertTrue(tracker.visible().isEmpty());
        JSONObject lastOnly=lock(end,end,end);
        coverage.accept(lastOnly);tracker.accept(lastOnly);
        assertEquals(Collections.singleton(21),coverage.observedPages());
        assertFalse("Jump to final page is not completion",coverage.complete());
        assertEquals(Collections.singleton(end),tracker.visible());
        for(Word w:words){
            JSONObject event=lock(w,w,w);
            coverage.accept(event);tracker.accept(event);
            long revision=tracker.revision();
            for(int retry=0;retry<20;retry++){coverage.accept(event);tracker.accept(event);}
            assertEquals("Repeated event must not repaint",revision,tracker.revision());
        }
        assertTrue(coverage.complete());
        assertEquals(20,coverage.observedPages().size());
        assertEquals(21,coverage.lastReachedPage());
        for(int page=2;page<=21;page++){
            assertEquals(1,s.visibleBoxes(page,tracker.visible()).length());
        }
        assertEquals(0,s.visibleBoxes(1,tracker.visible()).length());
        JSONObject retract=lock(end,end,end).put("withdrawn",new JSONArray().put(loc(end)));
        coverage.accept(retract);tracker.accept(retract);
        assertFalse(coverage.complete());assertFalse(coverage.contains(end));
        assertFalse(tracker.visible().contains(end));
        coverage.accept(lastOnly);tracker.accept(lastOnly);
        assertTrue(coverage.complete());
    }

    @Test public void thousandsOfUnconfirmedReportsNeverPolluteFragilities(){
        List<Event> events=new ArrayList<>();
        Instant now=Instant.parse("2026-12-08T12:00:00Z");
        List<Word> words=scope().words();
        for(int i=0;i<5000;i++){
            Event report=Event.voice("r"+i,"s"+(i/300),"ACTIVE_REVIEW",now.minusSeconds(2),
                words.get(i%words.size()),Category.WRONG_WORD,i%2==0,false);
            events.add(report);events.add(report);
            if(i%4==0)events.add(Event.decision("d"+i,report.session,"ACTIVE_REVIEW",
                now.minusSeconds(1),report.id,Verdict.REJECTED));
        }
        Snapshot projected=project(events,now);
        assertEquals(5000,projected.reports.size());
        assertEquals(3750,projected.unverified);
        assertTrue(projected.categories.isEmpty());
        assertTrue(projected.assistance.isEmpty());
        assertTrue(projected.recentPages.isEmpty());
        Event confirmed=events.get(0);
        events.add(Event.decision("retain",confirmed.session,"ACTIVE_REVIEW",now,
            confirmed.id,Verdict.RETAINED));
        projected=project(events,now);
        assertEquals(Integer.valueOf(1),projected.categories.get(Category.WRONG_WORD));
        assertEquals(Integer.valueOf(3),projected.assistance.get(confirmed.word));
        assertEquals(Collections.singleton(confirmed.word.page),projected.recentPages);
    }
}
