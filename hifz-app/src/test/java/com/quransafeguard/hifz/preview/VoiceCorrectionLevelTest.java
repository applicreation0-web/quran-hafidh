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
    private static JSONObject unit(String letter,String haraka,boolean shadda)throws Exception{
        return new JSONObject().put("letter",letter).put("haraka",haraka)
            .put("shadda",shadda).put("harakaOnly",false);
    }
    private static JSONObject diagnostic(String kind,String operation,String rule)throws Exception{
        JSONObject loc=new JSONObject().put("surah",2).put("ayah",94).put("word",1);
        JSONObject d=new JSONObject().put("kind",kind).put("operation",operation)
            .put("phase","final").put("covered",true).put("location",loc)
            .put("nativeVerdict",new JSONObject().put("location",loc).put("correct",false).put("covered",true))
            .put("referenceEvidence",new JSONObject().put("word","ب").put("expectedUnitInWord",true));
        if(rule!=null)d.put("refRules",new JSONArray().put(new JSONObject().put("nameEn",rule)));
        d.put("expectedSymbol","بَ").put("predictedSymbol","بِ");
        return withLive(d);
    }
    private static JSONObject withLive(JSONObject d)throws Exception{
        return d.put("liveVerdict",new JSONObject().put("event","completed")
            .put("location",new JSONObject(d.getJSONObject("location").toString())).put("covered",true)
            .put("kind",d.getString("kind")).put("operation",d.getString("operation"))
            .put("expectedSymbol",d.getString("expectedSymbol")).put("predictedSymbol",d.getString("predictedSymbol")));
    }
    private static JSONObject replacement(String kind,String rule,String a,String av,boolean as,String b,String bv,boolean bs)throws Exception{
        return withLive(diagnostic(kind,"replace",rule).put("expectedUnit",unit(a,av,as))
            .put("detectedUnit",unit(b,bv,bs)).put("expectedSymbol",a+(as?"ّ":"")+av)
            .put("predictedSymbol",b+(bs?"ّ":"")+bv));
    }
    @Test public void onlyExplicitLocatedMajorSignalsSurvive()throws Exception{
        JSONObject consonant=replacement("normal",null,"ي","َ",false,"ت","َ",false);
        JSONObject vowel=replacement("tashkeel",null,"ب","َ",false,"ب","ِ",false);
        JSONObject shadda=replacement("tajweed","Shaddah","ن","َ",true,"ن","َ",false);
        assertFalse(ESSENTIAL.includesDiagnostic(shadda));
        assertTrue(TAJWEED.includesDiagnostic(shadda));assertTrue(FULL.includesDiagnostic(shadda));
        for(JSONObject d:new JSONObject[]{consonant,vowel}){
            assertTrue(ESSENTIAL.includesDiagnostic(d));assertTrue(TAJWEED.includesDiagnostic(d));
            assertTrue(FULL.includesDiagnostic(d));
            for(String op:new String[]{"insert","delete","unknown"}){
                JSONObject bad=new JSONObject(d.toString()).put("operation",op);
                assertFalse(ESSENTIAL.includesDiagnostic(bad));
            }
            for(String key:new String[]{"phase","location","expectedUnit","detectedUnit","expectedSymbol","predictedSymbol"}){
                JSONObject bad=new JSONObject(d.toString());bad.remove(key);
                assertFalse("Missing "+key,ESSENTIAL.includesDiagnostic(bad));
            }
            JSONObject live=new JSONObject(d.toString()).put("phase","live");
            assertFalse(ESSENTIAL.includesDiagnostic(live));
            JSONObject contradicted=new JSONObject(d.toString());
            contradicted.getJSONObject("nativeVerdict").put("correct",true);
            assertTrue(ESSENTIAL.includesDiagnostic(contradicted));
            JSONObject wrongLocation=new JSONObject(d.toString());
            wrongLocation.getJSONObject("nativeVerdict").getJSONObject("location").put("word",2);
            assertTrue(ESSENTIAL.includesDiagnostic(wrongLocation));
            for(String key:new String[]{"kind","operation"}){
                JSONObject disagrees=new JSONObject(d.toString());
                disagrees.getJSONObject("liveVerdict").put(key,"different");
                assertTrue("Different live "+key,ESSENTIAL.includesDiagnostic(disagrees));
            }
            // Native live state is a word-level verdict: it does not have to
            // select the same phoneme as the full final analysis.
            for(String key:new String[]{"expectedSymbol","predictedSymbol"}){
                JSONObject otherUnit=new JSONObject(d.toString());
                otherUnit.getJSONObject("liveVerdict").put(key,"different");
                assertTrue("Different live unit "+key,ESSENTIAL.includesDiagnostic(otherUnit));
            }
            JSONObject finalOnly=new JSONObject(d.toString());
            finalOnly.remove("liveVerdict");
            finalOnly.getJSONObject("nativeVerdict").put("kind",d.getString("kind"));
            assertTrue(ESSENTIAL.includesDiagnostic(finalOnly));
            finalOnly.getJSONObject("nativeVerdict").put("kind","tajweed");
            assertTrue(ESSENTIAL.includesDiagnostic(finalOnly));
            JSONObject liveCorrect=new JSONObject(d.toString());
            liveCorrect.getJSONObject("liveVerdict").put("kind","correct");
            assertTrue(ESSENTIAL.includesDiagnostic(liveCorrect));
            JSONObject skipped=new JSONObject(d.toString());
            skipped.getJSONObject("liveVerdict").put("covered",false);
            assertTrue(ESSENTIAL.includesDiagnostic(skipped));
            JSONObject wrongLiveLocation=new JSONObject(d.toString());
            wrongLiveLocation.getJSONObject("liveVerdict").getJSONObject("location").put("word",2);
            assertTrue(ESSENTIAL.includesDiagnostic(wrongLiveLocation));
            JSONObject repeat=new JSONObject(d.toString()).put("isWordRepeat",true);
            assertFalse(ESSENTIAL.includesDiagnostic(repeat));
            assertFalse(ESSENTIAL.includes(event(Category.NATIVE_PRONUNCIATION,true,d)));
        }
        JSONObject longVowel=replacement("tashkeel",null,"ي","َ",false,"ي","ِ",false);
        longVowel.getJSONObject("detectedUnit").put("madd",true);
        assertFalse(ESSENTIAL.includesDiagnostic(longVowel));
        assertFalse(ESSENTIAL.includesDiagnostic(replacement("normal",null,"ب","َ",false,"ب","ِ",false)));
        assertFalse(ESSENTIAL.includesDiagnostic(replacement("tashkeel",null,"ب","َ",false,"ت","ِ",false)));
        assertFalse(ESSENTIAL.includesDiagnostic(replacement("tashkeel",null,"ب","َ",false,"ب","",false)));
        assertFalse(ESSENTIAL.includesDiagnostic(replacement("tajweed","Shaddah","ن","َ",true,"ن","ِ",false)));
        assertFalse(ESSENTIAL.includesDiagnostic(diagnostic("normal","replace",null)));
    }
    @Test public void nativeFinalClassificationDoesNotRequireOptionalEnrichment()throws Exception{
        JSONObject d=replacement("normal",null,"ي","َ",false,"ت","َ",false);
        for(String key:new String[]{"covered","nativeVerdict","liveVerdict","referenceEvidence"})d.remove(key);
        assertTrue(ESSENTIAL.includes(event(Category.NATIVE_PRONUNCIATION,false,d)));
        d.getJSONObject("location").put("word",2);
        assertFalse(ESSENTIAL.includes(event(Category.NATIVE_PRONUNCIATION,false,d)));
    }
    @Test public void onlyBoundedNativeOmissionsCanAppearAsCritical()throws Exception{
        JSONObject d=diagnostic("normal","delete",null).put("covered",false);
        d.getJSONObject("nativeVerdict").put("covered",false);
        d.getJSONObject("liveVerdict").put("covered",false);
        for(Category c:new Category[]{Category.OMITTED_WORD,Category.SKIPPED_PASSAGE}){
            assertTrue(ESSENTIAL.includes(event(c,false,d)));
            assertFalse(ESSENTIAL.includes(event(c,true,d)));
            assertFalse(ESSENTIAL.includes(event(c,false,null)));
            JSONObject contradict=new JSONObject(d.toString());
            contradict.getJSONObject("liveVerdict").put("covered",true);
            assertTrue(ESSENTIAL.includes(event(c,false,contradict)));
            JSONObject finalOnly=new JSONObject(d.toString());
            finalOnly.remove("liveVerdict");
            assertTrue(ESSENTIAL.includes(event(c,false,finalOnly)));
            JSONObject otherUnit=new JSONObject(d.toString());
            otherUnit.getJSONObject("liveVerdict").put("kind","tajweed").put("operation","replace");
            assertTrue(ESSENTIAL.includes(event(c,false,otherUnit)));
            JSONObject corrected=new JSONObject(d.toString());
            corrected.getJSONObject("nativeVerdict").put("correct",true).put("covered",true);
            assertFalse(ESSENTIAL.includes(event(c,false,corrected)));
            assertFalse(ESSENTIAL.includes(event(c,false,diagnostic("normal","delete",null))));
        }
        for(Category c:new Category[]{Category.WRONG_WORD,Category.ADDED_WORD}){
            assertFalse(ESSENTIAL.includes(event(c,false,d)));
            assertFalse(FULL.includes(event(c,false,d)));
        }
    }
    @Test public void nativeTajweedIsOptionalAndUnknownNeverInflatesEssential()throws Exception{
        for(String name:new String[]{"Madd","Ghunnah","Qalqalah","Ikhfaa"}){
            JSONObject d=diagnostic("tajweed","replace",name);
            assertFalse(ESSENTIAL.includesDiagnostic(d));
            assertTrue(TAJWEED.includesDiagnostic(d));
            assertTrue(FULL.includesDiagnostic(d));
        }
        JSONObject unknown=diagnostic("unknown","replace",null);
        for(VoiceCorrectionLevel level:VoiceCorrectionLevel.values())assertFalse(level.includesDiagnostic(unknown));
        for(JSONObject d:new JSONObject[]{diagnostic("normal","insert",null),
                diagnostic("normal","delete",null),diagnostic("tashkeel","insert",null),
                diagnostic("normal","insert",null).put("isWordRepeat",true)}){
            assertFalse(ESSENTIAL.includesDiagnostic(d));
            assertTrue(TAJWEED.includesDiagnostic(d));
            assertTrue(FULL.includesDiagnostic(d));
        }
    }
    @Test public void filteringIsReversibleAndNeverMutatesNativeEvidence()throws Exception{
        Event e=event(Category.NATIVE_TAJWEED,false,diagnostic("tajweed","replace","Madd"));
        String exact=e.nativeDiagnostics;
        assertFalse(ESSENTIAL.includes(e));
        assertTrue(TAJWEED.includes(e));
        assertTrue(FULL.includes(e));
        assertFalse(VoiceFaultProfile.allows(VoiceFaultProfile.DEFAULT,e));
        assertTrue(VoiceFaultProfile.allows(VoiceFaultProfile.supportedMask(),e));
        assertEquals(exact,e.nativeDiagnostics);
        assertEquals(Verdict.SIGNALLED,e.verdict);
        assertFalse(ESSENTIAL.includes(event(Category.NATIVE_PRONUNCIATION,false,null)));
        assertFalse(FULL.includes(event(Category.NATIVE_PRONUNCIATION,false,null)));
    }
    @Test public void nativeCompleteProfilePreservesExtraVowelDiagnostics()throws Exception{
        JSONObject consonant=replacement("normal",null,"ه","ِ",false,"ح","ِ",false);
        JSONObject vowel=replacement("tashkeel",null,"ب","َ",false,"ب","ُ",false);
        JSONObject sukun=replacement("tashkeel",null,"ب","َ",false,"ب","ْ",false);
        JSONObject tanwin=replacement("tashkeel",null,"ب","َ",false,"ب","ً",false);
        Event c=event(Category.NATIVE_PRONUNCIATION,false,consonant);
        Event v=event(Category.NATIVE_VOWEL,false,vowel);
        for(VoiceCorrectionLevel level:VoiceCorrectionLevel.values()){
            assertTrue(level.includes(c));assertTrue(level.includes(v));
            assertFalse(level.includes(event(Category.NATIVE_VOWEL,false,consonant)));
            assertFalse(level.includes(event(Category.NATIVE_PRONUNCIATION,false,vowel)));
            assertEquals(level!=ESSENTIAL,level.includesDiagnostic(sukun));
            assertEquals(level!=ESSENTIAL,level.includesDiagnostic(tanwin));
            assertFalse(level.includes(event(Category.NATIVE_PRONUNCIATION,true,consonant)));
            assertFalse(level.includes(event(Category.NATIVE_TAJWEED,false,consonant)));
        }
        Event extra=event(Category.NATIVE_PRONUNCIATION,false,diagnostic("normal","insert",null));
        assertFalse(ESSENTIAL.includes(extra));assertTrue(FULL.includes(extra));
        Event deletedLetter=event(Category.NATIVE_PRONUNCIATION,false,diagnostic("normal","delete",null));
        assertFalse(ESSENTIAL.includes(deletedLetter));assertTrue(FULL.includes(deletedLetter));
        assertEquals("⇄",NativeDiagnosticPedagogy.marker(VoiceCorrectionLevel.diagnosticFor(c)));
        assertEquals("◌َ",NativeDiagnosticPedagogy.marker(VoiceCorrectionLevel.diagnosticFor(v)));
    }
}
