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
    @Test public void decodedShaddaDifferenceIsMajorButANameAloneIsInsufficient()throws Exception{
        JSONObject d=rule("Shaddah");
        assertEquals(NativeDiagnosticPedagogy.Priority.UNSPECIFIED,NativeDiagnosticPedagogy.priority(d));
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

    private static JSONObject rule(String name)throws Exception{
        return new JSONObject().put("kind","tajweed").put("operation","replace")
            .put("refRules",new JSONArray().put(new JSONObject().put("nameEn",name)));
    }
}
