package com.quransafeguard.hifz.preview;

import org.json.JSONObject;
import org.json.JSONArray;
import org.junit.Test;
import static org.junit.Assert.*;

public final class NativeDiagnosticPedagogyTest {
    @Test public void explicitNativeRulesAndReadableUnits()throws Exception{
        JSONObject d=new JSONObject().put("refRules",new JSONArray().put(new JSONObject().put("nameEn","Shaddah")))
            .put("expectedUnit",new JSONObject().put("letter","ر").put("shadda",true).put("haraka","َ"))
            .put("detectedUnit",new JSONObject().put("letter","ر"));
        assertTrue(NativeDiagnosticPedagogy.rules(d).contains("Shadda"));
        assertEquals("رَّ",NativeDiagnosticPedagogy.unit(d,"expectedUnit"));
        assertEquals("ر",NativeDiagnosticPedagogy.unit(d,"detectedUnit"));
    }
    @Test public void lossyDecodingKeepsOriginalDistinctionAndNoFalseConsonantLabel()throws Exception{
        JSONObject d=new JSONObject().put("expectedSymbol","نۜ").put("predictedSymbol","ن")
            .put("expectedUnit",new JSONObject().put("letter","ن").put("ikhfaa",true))
            .put("detectedUnit",new JSONObject().put("letter","ن"));
        assertFalse(NativeDiagnosticPedagogy.consonantSubstitution(d));
        assertEquals("نۜ",NativeDiagnosticPedagogy.displayedUnit(d,true));
        assertEquals("ن",NativeDiagnosticPedagogy.displayedUnit(d,false));
        d.put("detectedUnit",new JSONObject().put("letter","ت"));
        assertTrue(NativeDiagnosticPedagogy.consonantSubstitution(d));
    }
    @Test public void unknownSymbolsAndUnverifiedReferenceStayUnqualified()throws Exception{
        JSONObject d=new JSONObject().put("expectedSymbol","unknown")
            .put("referenceEvidence",new JSONObject().put("word","الرحمن").put("expectedUnitInWord",false));
        assertTrue(NativeDiagnosticPedagogy.rules(d).isEmpty());
        assertEquals("",NativeDiagnosticPedagogy.unit(d,"expectedUnit"));
        assertFalse(NativeDiagnosticPedagogy.wordSupportsExpected(d));
        assertEquals("الرحمن",NativeDiagnosticPedagogy.referenceWord(d));
    }
    @Test public void explicitShaddaHasPedagogicalPriorityWithoutAConfidenceClaim()throws Exception{
        JSONObject d=rule("Shaddah");
        assertEquals(NativeDiagnosticPedagogy.Priority.MAJOR,NativeDiagnosticPedagogy.priority(d));
        d.put("expectedUnit",new JSONObject().put("letter","ر").put("shadda",true))
         .put("detectedUnit",new JSONObject().put("letter","ر").put("shadda",false));
        assertEquals(NativeDiagnosticPedagogy.Priority.MAJOR,NativeDiagnosticPedagogy.priority(d));
    }

    @Test public void maddAndArticulationRulesRemainSecondary()throws Exception{
        for(String name:new String[]{"Madd","Ghunnah","Ikhfaa","Qalqalah"}){
            assertEquals(NativeDiagnosticPedagogy.Priority.SECONDARY,NativeDiagnosticPedagogy.priority(rule(name)));
        }
    }

    @Test public void shortVowelSubstitutionIsMajorRegardlessOfMachineVerdict()throws Exception{
        JSONObject d=new JSONObject().put("kind","tashkeel").put("operation","replace")
            .put("expectedUnit",new JSONObject().put("letter","ب").put("haraka","ُ"))
            .put("detectedUnit",new JSONObject().put("letter","ب").put("haraka","َ"));
        assertEquals(NativeDiagnosticPedagogy.Priority.MAJOR,NativeDiagnosticPedagogy.priority(d));
    }

    @Test public void vowelMarkerUsesExplicitExpectedOrInsertedVowelOnly()throws Exception{
        for(String mark:new String[]{"َ","ِ","ُ","ْ","ً","ٍ","ٌ"}){
            JSONObject unit=new JSONObject().put("letter","ب").put("haraka",mark);
            JSONObject d=new JSONObject().put("kind","tashkeel").put("operation","replace")
                .put("expectedUnit",unit).put("detectedUnit",new JSONObject().put("haraka","َ"));
            assertEquals("◌"+mark,NativeDiagnosticPedagogy.marker(d));
            assertEquals("◌"+mark,NativeDiagnosticPedagogy.marker(d.put("operation","delete")));
            assertEquals("◌َ",NativeDiagnosticPedagogy.marker(d.put("operation","insert")));
            assertEquals("◌"+mark,NativeDiagnosticPedagogy.marker(new JSONObject()
                .put("kind","tashkeel").put("expectedUnit",new JSONObject().put("harakaOnly",true).put("letter",mark))));
            assertEquals("◌"+mark,NativeDiagnosticPedagogy.marker(new JSONObject()
                .put("kind","tashkeel").put("expectedSymbol","ب"+mark)));
        }
        JSONObject unknown=new JSONObject().put("kind","tashkeel")
            .put("expectedSymbol","undecoded").put("referenceEvidence",new JSONObject().put("word","بَ"));
        assertEquals("◌?",NativeDiagnosticPedagogy.marker(unknown));
        assertEquals("◌?",NativeDiagnosticPedagogy.marker(unknown.put("expectedSymbol","بَِ")));
        assertEquals("◌?",NativeDiagnosticPedagogy.marker(unknown.put("operation","insert").put("expectedSymbol","بَ")));
    }

    @Test public void markersUseNativeKindOperationAndRule()throws Exception{
        String[] operations={"delete","insert","replace"};
        String[] soundMarkers={"−","+","⇄"};
        for(int i=0;i<operations.length;i++){
            JSONObject signal=new JSONObject().put("kind","normal").put("operation",operations[i]);
            assertEquals(soundMarkers[i],NativeDiagnosticPedagogy.marker(signal));
            assertEquals("◌?",NativeDiagnosticPedagogy.marker(signal.put("kind","tashkeel")));
        }
        String[] rules={"Shaddah","Madd","Ghunnah","Ikhfaa","Qalqalah"};
        String[] symbols={"◌ّ","مد","غ","خ","ق"};
        for(int i=0;i<rules.length;i++)assertEquals(symbols[i],NativeDiagnosticPedagogy.marker(rule(rules[i])));
        assertEquals("ج",NativeDiagnosticPedagogy.marker(new JSONObject().put("kind","tajweed")));
        JSONObject mixed=rule("Madd").put("missingRules",new JSONArray().put(new JSONObject().put("nameEn","Ghunnah")));
        assertEquals("·",NativeDiagnosticPedagogy.marker(mixed));
        assertEquals("↻",NativeDiagnosticPedagogy.marker(mixed.put("isWordRepeat",true)));
        assertEquals("·",NativeDiagnosticPedagogy.marker(new JSONObject().put("kind","future")));
    }

    private static JSONObject rule(String name)throws Exception{
        return new JSONObject().put("kind","tajweed").put("operation","replace")
            .put("refRules",new JSONArray().put(new JSONObject().put("nameEn",name)));
    }
}
