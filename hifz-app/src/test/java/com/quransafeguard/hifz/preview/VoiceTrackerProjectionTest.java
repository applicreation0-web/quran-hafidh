package com.quransafeguard.hifz.preview;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.Word;

public final class VoiceTrackerProjectionTest {
    private static WordGeometryRepository.WordBox box(String key,double x){
        return new WordGeometryRepository.WordBox(key,x,10,x+10,20);
    }
    private final Word first=new Word(2,2,1,1),second=new Word(2,2,1,2),third=new Word(3,2,2,1);
    private VoiceTrackerProjection tracker(){
        Map<Integer,List<WordGeometryRepository.WordBox>> pages=new HashMap<>();
        pages.put(2,Arrays.asList(box("2:1:1",290),box("2:1:2",30)));
        pages.put(3,Collections.singletonList(box("2:2:1",290)));
        return new VoiceTrackerProjection(VoiceWordScope.freeze(pages,Arrays.asList("2:1:1","2:1:2","2:2:1")));
    }
    private JSONObject loc(Word w)throws JSONException{
        return new JSONObject().put("surah",w.surah).put("ayah",w.ayah).put("word",w.index);
    }
    private JSONObject lock(Word w,Word start)throws JSONException{
        return new JSONObject().put("type","position").put("state","locked")
            .put("observed",new JSONArray().put(new JSONObject().put("word",loc(w))
                .put("span",new JSONObject().put("start",loc(start)))));
    }
    @Test public void v4SnapshotUsesOnlyObservedScopeAndCanWithdraw()throws Exception{
        VoiceTrackerProjection t=tracker();
        assertTrue(t.acceptV4Snapshot(new JSONObject().put("type","v4_observed")
            .put("words",new JSONArray().put(loc(first)).put(loc(third)))));
        assertEquals(new HashSet<>(Arrays.asList(first,third)),t.visible());
        long revision=t.revision();
        t.acceptV4Snapshot(new JSONObject().put("type","v4_observed")
            .put("words",new JSONArray().put(loc(first)).put(loc(third))));
        assertEquals(revision,t.revision());
        t.acceptV4Snapshot(new JSONObject().put("type","v4_observed")
            .put("words",new JSONArray().put(loc(first))));
        assertEquals(Collections.singleton(first),t.visible());
        try {
            t.acceptV4Snapshot(new JSONObject().put("type","v4_observed")
                .put("words",new JSONArray().put(loc(second)).put(loc(new Word(4,2,3,1)))));
            fail("Out of scope snapshot must be rejected");
        } catch(IllegalArgumentException expected) {
            assertEquals(Collections.singleton(first),t.visible());
        }
    }
    @Test public void terminalAndPreviousObservedWordOnly()throws Exception{
        VoiceTrackerProjection t=tracker();
        assertEquals(first,t.accept(lock(first,first)));assertTrue(t.visible().isEmpty());
        t.accept(lock(second,first));assertEquals(new HashSet<>(Arrays.asList(first,second)),t.visible());
        t.accept(lock(third,third));assertTrue(t.visible().contains(third));
    }
    @Test public void jumpDoesNotFillUnobservedWordsAndWithdrawalWorks()throws Exception{
        VoiceTrackerProjection t=tracker();
        t.accept(lock(third,first));
        assertEquals(Collections.singleton(third),t.visible());
        t.accept(lock(third,first).put("withdrawn",new JSONArray().put(loc(third))));
        assertTrue(t.visible().isEmpty());
    }
    @Test public void heldCandidateDoesNotRevealTerminal()throws Exception{
        VoiceTrackerProjection t=tracker();
        assertNull(t.accept(lock(second,first).put("hold","start")));
        assertTrue(t.visible().isEmpty());
    }
    @Test public void unchangedPositionsDoNotTriggerAnotherRenderingRevision()throws Exception{
        VoiceTrackerProjection t=tracker();
        assertEquals(0L,t.revision());
        t.accept(lock(first,first));assertEquals(0L,t.revision());
        t.accept(lock(second,first));long revision=t.revision();
        assertTrue(revision>0);
        Set<Word> render=t.visibleForRender();
        assertEquals(t.visible(),render);
        t.accept(lock(second,first));assertEquals(revision,t.revision());
        t.accept(lock(third,third));assertTrue(t.revision()>revision);
        revision=t.revision();
        t.accept(lock(third,third).put("withdrawn",new JSONArray().put(loc(third))));
        assertTrue(t.revision()>revision);assertFalse(render.contains(third));
        assertEquals(t.visible(),render);
    }
}
