package com.quransafeguard.hifz.preview;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.Locale;

/** Presentation only. Never changes the native verdict or asserts acoustic certainty. */
final class NativeDiagnosticPedagogy {
    private NativeDiagnosticPedagogy(){}
    static Set<String> rules(JSONObject d){
        Set<String> result=new LinkedHashSet<>();
        if(d==null)return result;
        for(String key:new String[]{"refRules","insertedRules","replacedRules","missingRules"}){
            JSONArray array=d.optJSONArray(key);
            if(array==null)continue;
            for(int i=0;i<array.length();i++){
                JSONObject r=array.optJSONObject(i);
                if(r==null)continue;
                String name=r.optString("nameEn","").trim();
                if(name.isEmpty())name=r.optString("nameAr","");
                switch(name.toLowerCase(Locale.ROOT)){
                    case "shaddah": case "shadda": case "الشدة":result.add("Shadda");break;
                    case "madd":case "المد":result.add("Madd");break;
                    case "ghunnah":case "الغنّة":case "الغنة":result.add("Ghunnah");break;
                    case "qalqalah":case "القلقلة":result.add("Qalqalah");break;
                    case "ikhfaa":case "الإخفاء":result.add("Ikhfāʾ");break;
                    default:if(!name.isEmpty())result.add(name);
                }
            }
        }
        return result;
    }
    enum Priority { MAJOR, SECONDARY, UNSPECIFIED }

    static Priority priority(JSONObject detail) {
        if (detail == null) return Priority.UNSPECIFIED;
        String operation = detail.optString("operation");
        Set<String> names = rules(detail);
        if (detail.optBoolean("isWordRepeat")
                || "tashkeel".equals(detail.optString("kind")) && isShortVowel(detail)
                || "replace".equals(operation) && consonantSubstitution(detail)
                || names.contains("Shadda") && (hasRule(detail, "insertedRules", "Shadda")
                    || hasRule(detail, "missingRules", "Shadda") || shaddaDiffers(detail)))
            return Priority.MAJOR;
        if (names.contains("Madd") || names.contains("Ghunnah")
                || names.contains("Ikhfāʾ") || names.contains("Qalqalah")) return Priority.SECONDARY;
        return Priority.UNSPECIFIED;
    }

    private static boolean hasRule(JSONObject detail, String key, String name) {
        try {
            return rules(new JSONObject().put(key, detail.optJSONArray(key))).contains(name);
        } catch (org.json.JSONException invalid) {
            return false;
        }
    }

    private static boolean shaddaDiffers(JSONObject detail) {
        JSONObject expected = detail.optJSONObject("expectedUnit");
        JSONObject detected = detail.optJSONObject("detectedUnit");
        return expected != null && detected != null
            && !expected.optString("letter").isEmpty()
            && expected.optString("letter").equals(detected.optString("letter"))
            && expected.optBoolean("shadda") != detected.optBoolean("shadda");
    }

    private static boolean isShortVowel(JSONObject detail) {
        String expected = unit(detail, "expectedUnit");
        String detected = unit(detail, "detectedUnit");
        return !expected.equals(detected) && (hasShortVowel(expected) || hasShortVowel(detected));
    }

    private static boolean hasShortVowel(String unit) {
        return unit.indexOf('َ') >= 0 || unit.indexOf('ِ') >= 0 || unit.indexOf('ُ') >= 0;
    }

    static String unit(JSONObject d,String key){
        JSONObject u=d==null?null:d.optJSONObject(key);
        if(u==null)return "";
        String letter=u.optString("letter","");
        if(letter.isEmpty()||"null".equals(letter))return "";
        if(u.optBoolean("harakaOnly"))return "\u25cc"+letter;
        String haraka=u.optString("haraka","");
        if("null".equals(haraka))haraka="";
        return letter+(u.optBoolean("shadda")?"\u0651":"")+haraka;
    }
    /** A decoded label is safe only if the two distinct base letters are known. */
    static boolean consonantSubstitution(JSONObject d){
        if(d==null)return false;
        JSONObject a=d.optJSONObject("expectedUnit"),b=d.optJSONObject("detectedUnit");
        if(a==null||b==null||a.optBoolean("harakaOnly")||b.optBoolean("harakaOnly"))return false;
        String x=a.optString("letter",""),y=b.optString("letter","");
        return !x.isEmpty()&&!y.isEmpty()&&!"null".equals(x)&&!"null".equals(y)&&!x.equals(y);
    }
    /** For a lossily decoded rule (e.g. nasalisation), keep the raw distinction.
     * Do not display two identical values for different native tokens. */
    static String displayedUnit(JSONObject d,boolean expected){
        if(d==null)return "";
        String k=expected?"expectedUnit":"detectedUnit";
        String raw=d.optString(expected?"expectedSymbol":"predictedSymbol","");
        if("null".equals(raw))raw="";
        String decoded=unit(d,k);
        String other=unit(d,expected?"detectedUnit":"expectedUnit");
        String otherRaw=d.optString(expected?"predictedSymbol":"expectedSymbol","");
        if(decoded.isEmpty()||decoded.equals(other)&&!raw.equals(otherRaw))return raw;
        return decoded;
    }
    static boolean wordSupportsExpected(JSONObject d){
        JSONObject r=d==null?null:d.optJSONObject("referenceEvidence");
        return r!=null&&r.optBoolean("expectedUnitInWord")&&!r.optString("word","").isEmpty();
    }
    static String referenceWord(JSONObject d){
        JSONObject r=d==null?null:d.optJSONObject("referenceEvidence");
        return r==null?"":r.optString("word","");
    }
}
