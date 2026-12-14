package com.quransafeguard.hifz.preview;

import org.junit.Test;
import org.json.JSONObject;
import org.json.JSONArray;
import java.time.Instant;
import static org.junit.Assert.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;
import static com.quransafeguard.hifz.preview.VoiceCorrectionLevel.*;

public final class VoiceCorrectionLevelTest {
    private static Event event(Category category,boolean uncertain,JSONObject d){
        Event e=Event.voice("fixture","reading|2026-12-14|15","READING",Instant.EPOCH,
            new Word(15,2,94,1),category,uncertain,false).sessionOnlyVoice();
        return d==null?e:e.withVoiceEngine(HEEKMA_ENGINE).sessionOnlyVoice()
            .withNativeDiagnostics(new JSONArray().put(d).toString(),0);
    }
    private static JSONObject diagnostic(String kind,String operation,String rule)throws Exception{
        JSONObject d=new JSONObject().put("kind",kind).put("operation",operation);
        if(rule!=null)d.put("refRules",new JSONArray().put(new JSONObject().put("nameEn",rule)));
        return d;
    }
    @Test public void essentialKeepsLexicalVowelsConsonantsAndShadda()throws Exception{
        for(Category c:new Category[]{Category.OMITTED_WORD,Category.ADDED_WORD,Category.WRONG_WORD,Category.SKIPPED_PASSAGE}){
            assertTrue(ESSENTIAL.includes(event(c,false,null)));
            assertFalse(ESSENTIAL.includes(event(c,true,null)));
            assertTrue(FULL.includes(event(c,true,null)));
        }
        for(String operation:new String[]{"insert","delete","replace"}){
            assertTrue(ESSENTIAL.includesDiagnostic(diagnostic("normal",operation,null)));
            assertTrue(ESSENTIAL.includesDiagnostic(diagnostic("tashkeel",operation,null)));
        }
        assertTrue(ESSENTIAL.includesDiagnostic(diagnostic("tajweed","replace","Shaddah")));
    }
    @Test public void namedRulesAreOptionalAndUnknownNeverInflatesEssential()throws Exception{
        for(String name:new String[]{"Madd","Ghunnah","Qalqalah","Ikhfaa"}){
            JSONObject d=diagnostic("tajweed","replace",name);
            assertFalse(ESSENTIAL.includesDiagnostic(d));
            assertTrue(TAJWEED.includesDiagnostic(d));
            assertTrue(FULL.includesDiagnostic(d));
        }
        for(JSONObject d:new JSONObject[]{diagnostic("tajweed","delete",null),
                diagnostic("tajweed","replace","Unspecified"),diagnostic("unknown","replace",null),
                diagnostic("normal","unknown",null),diagnostic("normal","insert",null).put("isWordRepeat",true)}){
            assertFalse(ESSENTIAL.includesDiagnostic(d));
            assertFalse(TAJWEED.includesDiagnostic(d));
            assertTrue(FULL.includesDiagnostic(d));
        }
    }
    @Test public void filteringIsReversibleAndNeverMutatesNativeEvidence()throws Exception{
        Event e=event(Category.NATIVE_TAJWEED,false,diagnostic("tajweed","replace","Madd"));
        String exact=e.nativeDiagnostics;
        assertFalse(ESSENTIAL.includes(e));
        assertTrue(TAJWEED.includes(e));
        assertTrue(FULL.includes(e));
        assertEquals(exact,e.nativeDiagnostics);
        assertEquals(Verdict.SIGNALLED,e.verdict);
        assertFalse(ESSENTIAL.includes(event(Category.NATIVE_PRONUNCIATION,false,null)));
        assertTrue(FULL.includes(event(Category.NATIVE_PRONUNCIATION,false,null)));
    }
}
