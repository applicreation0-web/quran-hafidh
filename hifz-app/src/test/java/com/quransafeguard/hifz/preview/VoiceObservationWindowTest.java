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
    @Test public void officialOmissionOnObservedPageIsReviewableButNotAutomaticallyRetained()throws Exception{
        VoiceObservationWindow w=window();w.accept(lock(a,a,a));
        RecitationJournal.Event raw=RecitationJournal.Event.voice("test","session","ACTIVE_REVIEW",
            java.time.Instant.EPOCH,b,RecitationJournal.Category.OMITTED_WORD,false,false);
        RecitationJournal.Event accepted=TilawaEvidenceAdapter.reviewable(raw,w);
        assertNotNull(accepted);assertEquals(RecitationJournal.Verdict.UNCERTAIN,accepted.verdict);
        assertFalse(w.contains(b));
        assertTrue(RecitationJournal.project(Collections.singletonList(accepted),java.time.Instant.EPOCH).assistance.isEmpty());
        assertNull(TilawaEvidenceAdapter.reviewable(raw,window()));
        RecitationJournal.Event future=RecitationJournal.Event.voice("future","session","ACTIVE_REVIEW",
            java.time.Instant.EPOCH,d,RecitationJournal.Category.OMITTED_WORD,false,false);
        assertNull(TilawaEvidenceAdapter.reviewable(future,w));
    }
    @Test public void heekmaSubstitutionAtUnobservedFolioBoundaryKeepsItsUncertainty()throws Exception{
        org.junit.Assume.assumeTrue(BuildConfig.AL_HEEKMA_ENABLED);
        // Isolate an entirely unobserved middle folio.
        Map<Integer,List<WordGeometryRepository.WordBox>> pages=new TreeMap<>();
        pages.put(2,Collections.singletonList(box("2:1:2")));
        pages.put(3,Collections.singletonList(box("2:1:3")));
        pages.put(4,Collections.singletonList(box("2:2:1")));
        Word right=new Word(4,2,2,1);
        VoiceObservationWindow w=new VoiceObservationWindow(VoiceWordScope.freeze(pages,Arrays.asList("2:1:2","2:1:3","2:2:1")));
        w.accept(lock(b,b,b));w.accept(lock(right,right,right));
        TilawaEvidenceAdapter adapter=new TilawaEvidenceAdapter("s","ACTIVE_REVIEW",java.time.Instant.EPOCH,
            Arrays.asList(b,c,right),Collections.emptyList());
        JSONObject issue=new JSONObject().put("type","checker").put("id","sub").put("state","uncertain")
            .put("errorClass","wrong_word").put("location",loc(c)).put("before",loc(b)).put("after",loc(right));
        RecitationJournal.Event e=adapter.finalReports(new JSONArray().put(issue),new JSONArray()).get(0);
        assertFalse(w.observedPages().contains(3));
        assertNull(TilawaEvidenceAdapter.reviewable(e,w));
        assertEquals(RecitationJournal.Verdict.UNCERTAIN,adapter.reviewableForTake(e,w).verdict);
        issue.put("before",loc(right)).put("after",loc(b));
        e=adapter.finalReports(new JSONArray().put(issue),new JSONArray()).get(0);
        assertNull(adapter.reviewableForTake(e,w));
    }
    @Test public void heekmaOmissionCannotBeConfirmedByAnchorAlone()throws Exception{
        org.junit.Assume.assumeTrue(BuildConfig.AL_HEEKMA_ENABLED);
        VoiceObservationWindow w=window();w.accept(lock(b,b,b));
        TilawaEvidenceAdapter adapter=new TilawaEvidenceAdapter("s","ACTIVE_REVIEW",java.time.Instant.EPOCH,
            Arrays.asList(a,b,c,d),Collections.emptyList());
        JSONObject issue=new JSONObject().put("type","checker").put("id","omit").put("state","confirmed")
            .put("errorClass","omitted_word").put("location",loc(b)).put("before",loc(a)).put("after",loc(c));
        RecitationJournal.Event e=adapter.finalReports(new JSONArray().put(issue),new JSONArray()).get(0);
        assertEquals(RecitationJournal.Verdict.UNCERTAIN,adapter.reviewableForTake(e,w).verdict);
        w.accept(lock(a,a,a));w.accept(lock(c,c,c));
        assertEquals(RecitationJournal.Verdict.SIGNALLED,adapter.reviewableForTake(e,w).verdict);
        issue.put("before",loc(c)).put("after",loc(a));
        e=adapter.finalReports(new JSONArray().put(issue),new JSONArray()).get(0);
        assertEquals(RecitationJournal.Verdict.UNCERTAIN,adapter.reviewableForTake(e,w).verdict);
    }
    @Test public void silenceAndHeldPositionAreNotEvaluation()throws Exception{
        VoiceObservationWindow w=window();w.accept(lock(d,a,d).put("hold",true));
        assertFalse(w.hasEvidence());assertFalse(w.complete());assertFalse(w.contains(d));
    }
    @Test public void supportedSpanAcrossFoliosCountsEveryActuallyCoveredPage()throws Exception{
        VoiceObservationWindow w=window();
        w.accept(lock(d,a,d));
        assertEquals(new TreeSet<>(Arrays.asList(2,3)),w.observedPages());
        assertTrue(w.complete());
        w.accept(new JSONObject().put("type","position").put("state","searching")
            .put("withdrawn",new JSONArray().put(loc(d))));
        assertFalse(w.hasEvidence());assertTrue(w.observedPages().isEmpty());
    }
    @Test public void fiveTenAndTwentyPageStressWithGapsWithdrawalsAndRelock()throws Exception{
        for(int count:new int[]{5,10,20}){
            Map<Integer,List<WordGeometryRepository.WordBox>> pages=new TreeMap<>();
            List<String> keys=new ArrayList<>();
            List<Word> expected=new ArrayList<>();
            for(int p=0;p<count;p++){
                List<WordGeometryRepository.WordBox> boxes=new ArrayList<>();
                for(int k=1;k<=30;k++){
                    int ayah=p*30+k;
                    // Keep valid canonical verse numbers with 20 words per verse.
                    int verse=(ayah-1)/20+1,word=(ayah-1)%20+1;
                    String key="2:"+verse+":"+word;
                    keys.add(key);boxes.add(box(key));expected.add(new Word(p+2,2,verse,word));
                }
                pages.put(p+2,boxes);
            }
            VoiceObservationWindow w=new VoiceObservationWindow(VoiceWordScope.freeze(pages,keys));
            int gap=count/2;
            for(int p=0;p<count;p++){
                if(p==gap)continue;
                Word first=expected.get(p*30),last=expected.get(p*30+29);
                w.accept(lock(last,first,last));
            }
            assertEquals(count-1,w.observedPages().size());
            assertFalse(w.complete());
            for(int k=0;k<expected.size();k++)assertEquals(k/30!=gap,w.contains(expected.get(k)));
            Word first=expected.get(gap*30),last=expected.get(gap*30+29);
            w.accept(lock(last,first,last));
            assertEquals(count,w.observedPages().size());assertTrue(w.complete());
            for(int repeat=0;repeat<30;repeat++){
                w.accept(new JSONObject().put("type","position").put("state","searching")
                    .put("withdrawn",new JSONArray().put(loc(last))));
                assertFalse(w.complete());assertFalse(w.contains(first));
                w.accept(lock(last,first,last));assertTrue(w.complete());
            }
        }
    }
}
