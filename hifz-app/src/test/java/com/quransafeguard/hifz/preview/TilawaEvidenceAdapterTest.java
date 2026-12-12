package com.quransafeguard.hifz.preview;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import java.time.Instant;
import java.util.*;
import static org.junit.Assert.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;

public final class TilawaEvidenceAdapterTest {
    private final Instant t=Instant.parse("2026-12-07T06:00:00Z");
    private final Word a=new Word(2,2,1,1),b=new Word(3,2,6,1);
    private JSONObject event(String id,String state,String kind,int ayah)throws Exception{
        return new JSONObject().put("type","checker").put("id",id).put("state",state)
            .put("errorClass",kind).put("location",new JSONObject().put("surah",2).put("ayah",ayah).put("word",1));
    }
    private TilawaEvidenceAdapter adapter(){
        return new TilawaEvidenceAdapter("s1","ACTIVE_REVIEW",t,Arrays.asList(a,b),Collections.singletonList(b));
    }
    @Test public void reportsAreNotValidatedAndCanCrossPages()throws Exception{
        JSONArray finalMistakes=new JSONArray().put(event("1","confirmed","wrong_word",1))
            .put(event("2","confirmed","omitted_word",6));
        List<Event> reports=adapter().finalReports(finalMistakes,new JSONArray());
        assertEquals(2,reports.size());assertEquals(a,reports.get(0).word);
        assertEquals(b,reports.get(1).word);assertTrue(reports.get(1).assisted);
        assertEquals(Verdict.SIGNALLED,reports.get(0).verdict);
        assertEquals(2,project(reports,t).unverified);assertTrue(project(reports,t).recentPages.isEmpty());
        assertEquals(reports.get(0).id,adapter().finalReports(finalMistakes,new JSONArray()).get(0).id);
    }
    @Test public void resolvedAndUncertainOverrideStaleConfirmed()throws Exception{
        JSONArray finalMistakes=new JSONArray().put(event("1","confirmed","wrong_word",1))
            .put(event("2","confirmed","omitted_word",6));
        JSONArray observed=new JSONArray().put(event("1","resolved","wrong_word",1))
            .put(event("2","uncertain","omitted_word",6));
        List<Event> reports=adapter().finalReports(finalMistakes,observed);
        assertEquals(1,reports.size());assertEquals(Verdict.UNCERTAIN,reports.get(0).verdict);
        assertTrue(project(reports,t).assistance.isEmpty());
    }
    @Test public void alHeekmaFinalOnlyUncertaintySurvivesOnceAndCanBeRetracted()throws Exception{
        org.junit.Assume.assumeTrue(BuildConfig.AL_HEEKMA_ENABLED);
        JSONObject uncertain=event("skip","uncertain","skipped_passage",6);
        JSONArray finals=new JSONArray().put(uncertain).put(uncertain);
        List<Event> reports=adapter().finalReports(finals,new JSONArray());
        assertEquals(1,reports.size());
        assertEquals(Verdict.UNCERTAIN,reports.get(0).verdict);
        assertEquals(HEEKMA_ENGINE,reports.get(0).engine);
        assertEquals(reports.get(0).id,adapter().finalReports(finals,new JSONArray().put(uncertain)).get(0).id);
        assertTrue(adapter().finalReports(finals,new JSONArray().put(event("skip","resolved","skipped_passage",6))).isEmpty());
    }
    @Test public void repeatedSdkIdKeepsDistinctOccurrences()throws Exception{
        JSONObject first=event("1","confirmed","wrong_word",1).put("occurrence",1);
        JSONObject second=event("1","confirmed","omitted_word",6).put("occurrence",2);
        JSONArray mistakes=new JSONArray().put(first).put(second);
        List<Event> reports=adapter().finalReports(mistakes,new JSONArray());
        assertEquals(2,reports.size());
        assertNotEquals(reports.get(0).id,reports.get(1).id);
        JSONArray last=new JSONArray().put(event("1","resolved","wrong_word",1).put("occurrence",1));
        reports=adapter().finalReports(mistakes,last);
        assertEquals(1,reports.size());assertEquals(b,reports.get(0).word);
    }

    @Test public void unsupportedAndOutOfScopeNeverEnterJournal()throws Exception{
        JSONArray mistakes=new JSONArray().put(event("1","confirmed","short_vowel",1))
            .put(event("2","confirmed","wrong_word",99)).put(event("3","suspected","wrong_word",1));
        assertTrue(adapter().finalReports(mistakes,new JSONArray()).isEmpty());
    }
    @Test public void laterPaintedHintsStayInsideFrozenNativeScope()throws Exception{
        TilawaEvidenceAdapter adapter=new TilawaEvidenceAdapter("s","ACTIVE_REVIEW",t,
            Arrays.asList(a,b),Collections.emptyList());
        adapter.noteVisible(Arrays.asList(b,new Word(4,2,6,1),new Word(4,2,99,1)));
        JSONArray mistakes=new JSONArray().put(event("1","confirmed","wrong_word",1))
            .put(event("2","confirmed","omitted_word",6)).put(event("3","confirmed","wrong_word",99));
        List<Event> reports=adapter.finalReports(mistakes,new JSONArray());
        assertEquals(2,reports.size());
        assertFalse(reports.get(0).assisted);
        assertTrue(reports.get(1).assisted);
    }
}
