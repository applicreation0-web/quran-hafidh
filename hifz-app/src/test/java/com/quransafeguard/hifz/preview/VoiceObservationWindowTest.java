package com.quransafeguard.hifz.preview;
import org.junit.Test;
import org.json.*;
import java.util.*;
import static org.junit.Assert.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.Word;

public final class VoiceObservationWindowTest {
    private final Word a=new Word(2,2,1,1),b=new Word(2,2,1,2),c=new Word(3,2,1,3),d=new Word(3,2,2,1);
    private VoiceObservationWindow window(){
        Map<Integer,List<WordGeometryRepository.WordBox>> pages=new TreeMap<>();
        pages.put(2,Arrays.asList(box("2:1:1"),box("2:1:2")));
        pages.put(3,Arrays.asList(box("2:1:3"),box("2:2:1")));
        return new VoiceObservationWindow(VoiceWordScope.freeze(pages,Arrays.asList("2:1:1","2:1:2","2:1:3","2:2:1")));
    }
    private WordGeometryRepository.WordBox box(String key){return new WordGeometryRepository.WordBox(key,10,10,20,20);}
    private JSONObject loc(Word w)throws Exception{return new JSONObject().put("surah",w.surah).put("ayah",w.ayah).put("word",w.index);}
    private JSONObject lock(Word at,Word start,Word end)throws Exception{
        return new JSONObject().put("type","position").put("state","locked")
          .put("observed",new JSONArray().put(new JSONObject().put("word",loc(at))
          .put("span",new JSONObject().put("start",loc(start)).put("end",loc(end)))));
    }
    @Test public void stopMidVerseDoesNotEvaluateNextPage()throws Exception{
        VoiceObservationWindow w=window();
        w.accept(lock(a,a,a));w.accept(lock(b,a,b));
        assertTrue(w.contains(b));assertFalse(w.contains(c));assertFalse(w.contains(d));
        assertEquals(2,w.lastReachedPage());assertFalse(w.complete());
    }
    @Test public void aJumpDoesNotClaimObservationOfIntermediatePagesOrWords()throws Exception{
        VoiceObservationWindow w=window();w.accept(lock(d,d,d));
        assertFalse(w.contains(a));assertFalse(w.complete());assertEquals(Collections.singleton(3),w.observedPages());
    }
    @Test public void terminalWithdrawalPreventsCompleteAssessment()throws Exception{
        VoiceObservationWindow w=window();w.accept(lock(b,a,b));w.accept(lock(d,c,d));assertTrue(w.complete());
        w.accept(new JSONObject().put("type","position").put("state","searching").put("withdrawn",new JSONArray().put(loc(d))));
        assertFalse(w.complete());assertFalse(w.contains(d));assertFalse(w.contains(c));
        assertEquals(2,w.lastReachedPage());
        w.accept(lock(d,c,d));assertTrue(w.complete());
    }
    @Test public void separatedSpansNeverFillAnUnobservedGap()throws Exception{
        VoiceObservationWindow w=window();
        w.accept(lock(a,a,a));w.accept(lock(d,c,d));
        assertTrue(w.contains(a));assertFalse(w.contains(b));assertTrue(w.contains(c));
        assertTrue(w.contains(d));assertFalse(w.complete());
        w.accept(lock(b,b,b));assertTrue(w.complete());
    }
    @Test public void withdrawingAnInteriorAnchorCannotLeaveStaleCoverage()throws Exception{
        VoiceObservationWindow w=window();
        w.accept(lock(b,a,b));w.accept(lock(d,c,d));assertTrue(w.complete());
        w.accept(new JSONObject().put("type","position").put("state","searching").put("withdrawn",new JSONArray().put(loc(b))));
        assertFalse(w.contains(a));assertFalse(w.contains(b));assertTrue(w.contains(c));assertFalse(w.complete());
    }
    @Test public void overlappingSupportedSpansRemainAfterWithdrawal()throws Exception{
        VoiceObservationWindow w=window();
        w.accept(lock(b,a,b));w.accept(lock(c,b,c));w.accept(lock(d,d,d));
        w.accept(new JSONObject().put("type","position").put("state","searching").put("withdrawn",new JSONArray().put(loc(b))));
        assertFalse(w.contains(a));assertFalse(w.contains(b));assertTrue(w.contains(c));assertTrue(w.contains(d));assertFalse(w.complete());
        w.accept(lock(b,a,b));assertTrue(w.complete());
    }
    @Test public void silenceAndHeldPositionAreNotEvaluation()throws Exception{
        VoiceObservationWindow w=window();w.accept(lock(d,a,d).put("hold",true));
        assertFalse(w.hasEvidence());assertFalse(w.complete());assertFalse(w.contains(d));
    }
}
