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
    static String marker(JSONObject detail) {
        if (detail == null) return "·";
        if (detail.optBoolean("isWordRepeat")) return "↻";
        switch (detail.optString("kind")) {
            case "normal":
                switch (detail.optString("operation")) {
                    case "delete": return "−";
                    case "insert": return "+";
                    case "replace": return "⇄";
                    default: return "·";
                }
            case "tashkeel": return vowelMarker(detail);
            case "tajweed":
                Set<String> names = rules(detail);
                if (names.size() > 1) return "·";
                if (names.isEmpty()) return "ج";
                switch (names.iterator().next()) {
                    case "Shadda": return "◌ّ";
                    case "Madd": return "مد";
                    case "Ghunnah": return "غ";
                    case "Ikhfāʾ": return "خ";
                    case "Qalqalah": return "ق";
                    default: return "ج";
                }
            default: return "·";
        }
    }

    /** Use only explicit Arabic diacritics supplied by the native lexicon or
     * its original symbol. No inferred vowels from the reference word.
     * Insertion describes the extra detected vowel; other operations the expected one.
     * An undecodable or ambiguous native signal gets its own neutral marker. */
    private static String vowelMarker(JSONObject detail) {
        boolean inserted="insert".equals(detail.optString("operation"));
        JSONObject u=detail.optJSONObject(inserted?"detectedUnit":"expectedUnit");
        String mark="";
        if(u!=null){
            mark=explicitVowel(u.optBoolean("harakaOnly")?u.optString("letter",""):u.optString("haraka",""));
        }
        if(mark.isEmpty())mark=explicitVowel(detail.optString(inserted?"predictedSymbol":"expectedSymbol",""));
        return mark.isEmpty()?"◌?":"◌"+mark;
    }
    private static String explicitVowel(String value){
        String found="";
        for(int i=0;i<value.length();i++){
            char c=value.charAt(i);
            if(c=='َ'||c=='ِ'||c=='ُ'||c=='ْ'||c=='ً'||c=='ٍ'||c=='ٌ'){
                if(!found.isEmpty()&&!found.equals(String.valueOf(c)))return "";
                found=String.valueOf(c);
            }
        }
        return found;
    }

    enum Priority { MAJOR, SECONDARY, UNSPECIFIED }

    static Priority priority(JSONObject detail) {
        if (detail == null) return Priority.UNSPECIFIED;
        if (detail.optBoolean("isWordRepeat")) return Priority.UNSPECIFIED;
        String kind = detail.optString("kind");
        if ("normal".equals(kind) || "tashkeel".equals(kind)) return Priority.MAJOR;
        if ("tajweed".equals(kind)) return rules(detail).contains("Shadda") ? Priority.MAJOR : Priority.SECONDARY;
        return Priority.UNSPECIFIED;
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
    /** Carryover reports raw aligned phoneme spans, not a recording or a word transcript.
     * Only render a pair when the pinned engine's category agrees with two simple tokens. */
    static String[] carryoverSoundPair(JSONObject d){
        if(!isCarryoverSoundSubstitution(d))return null;
        String kind=d.optString("kind");
        String e=d.optString("expectedPh",""),a=d.optString("predictedPh","");
        if(e.isEmpty()||a.isEmpty()||e.length()>2||a.length()>2)return null;
        char expectedBase=carryoverBase(e),actualBase=carryoverBase(a);
        char expectedVowel=carryoverVowel(e,expectedBase),actualVowel=carryoverVowel(a,actualBase);
        if(expectedVowel=='?'||actualVowel=='?')return null;
        if("normal".equals(kind)){
            if(expectedBase==0||actualBase==0||expectedBase==actualBase)return null;
        }else if(expectedBase!=actualBase||expectedVowel==0||actualVowel==0||expectedVowel==actualVowel){
            return null;
        }
        return new String[]{carryoverUnit(expectedBase,expectedVowel),carryoverUnit(actualBase,actualVowel)};
    }

    static boolean isCarryoverSoundSubstitution(JSONObject d){
        return d!=null&&"quran_tarteel".equals(d.optString("source"))&&"replace".equals(d.optString("operation"))
            &&("normal".equals(d.optString("kind"))||"tashkeel".equals(d.optString("kind")));
    }

    private static char carryoverBase(String span){
        char first=span.charAt(0);
        return "ءبتثجحخدذرزسشصضطظعغفقكلمنهوي".indexOf(first)>=0?first:0;
    }

    private static char carryoverVowel(String span,char base){
        int start=base==0?0:1;
        if(span.length()==start)return 0;
        if(span.length()!=start+1)return '?';
        switch(span.charAt(start)){
            case 'a': return 'َ';
            case 'i': return 'ِ';
            case 'u': return 'ُ';
            default: return '?';
        }
    }

    private static String carryoverUnit(char consonant,char vowel){
        return (consonant==0?"◌":String.valueOf(consonant))+(vowel==0?"":String.valueOf(vowel));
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
