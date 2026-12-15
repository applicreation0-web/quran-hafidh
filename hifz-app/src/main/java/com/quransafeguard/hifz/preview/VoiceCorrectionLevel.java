package com.quransafeguard.hifz.preview;

import android.content.Context;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;

/** Presentation only: never changes native inference, journal, masking or Hifz credit. */
enum VoiceCorrectionLevel {
    ESSENTIAL("essential", R.string.voice_correction_essential),
    TAJWEED("tajweed", R.string.voice_correction_tajweed),
    FULL("full", R.string.voice_correction_full);

    final String key;
    final int label;
    private static final String FILE="haafidh-voice";
    private static final String KEY="correction-display-level-v1";

    VoiceCorrectionLevel(String key,int label){this.key=key;this.label=label;}
    static VoiceCorrectionLevel read(Context context){
        String key=context.getSharedPreferences(FILE,Context.MODE_PRIVATE).getString(KEY,ESSENTIAL.key);
        for(VoiceCorrectionLevel level:values())if(level.key.equals(key))return level;
        return ESSENTIAL;
    }
    boolean save(Context context){
        return context.getSharedPreferences(FILE,Context.MODE_PRIVATE).edit().putString(KEY,key).commit();
    }
    static CharSequence[] labels(Context context){
        CharSequence[] labels=new CharSequence[values().length];
        for(VoiceCorrectionLevel level:values())labels[level.ordinal()]=context.getText(level.label);
        return labels;
    }

    boolean includes(Event event){
        if(event==null||event.type!=Type.REPORT||event.origin!=Origin.VOICE)return false;
        if(FULL==this)return true;
        if(event.verdict!=Verdict.SIGNALLED)return false;
        switch(event.category){
            // A whole-word substitution/addition currently has no confirmed
            // native lexical evidence. Never promote a phoneme into a word.
            case WRONG_WORD: case ADDED_WORD:
                return false;
            case OMITTED_WORD: case SKIPPED_PASSAGE:
                // NativeRecitation attaches constituents only to a signalled
                // omission with verified observations on both sides.
                return hasLocatedOmission(event);
            default: break;
        }
        if(event.nativeDiagnostics==null)return false;
        try{
            JSONArray details=new JSONArray(event.nativeDiagnostics);
            for(int i=0;i<details.length();i++){
                JSONObject d=details.optJSONObject(i);
                if(d!=null&&atEventWord(d,event)&&includesDiagnostic(d))return true;
            }
        }catch(JSONException malformed){return false;}
        return false;
    }

    boolean includesDiagnostic(JSONObject detail){
        if(detail==null)return false;
        if(FULL==this)return true;
        // Dashboard only: keep identical, located live and final native signals.
        // No confidence score, acoustic threshold or reconstructed verdict.
        if(detail.optBoolean("isWordRepeat")||!finalLocated(detail,true)||!sameLiveSignal(detail))return false;
        String kind=detail.optString("kind");
        String op=detail.optString("operation");
        boolean explicit="insert".equals(op)||"delete".equals(op)||"replace".equals(op);
        if(!explicit)return false;
        Set<String> rules=NativeDiagnosticPedagogy.rules(detail);
        if("normal".equals(kind)||"tashkeel".equals(kind)||
                ("tajweed".equals(kind)&&rules.contains("Shadda"))){
            // Insertions can be repetitions (upstream may lose that flag);
            // isolated deletions may be recognition/stop-boundary artifacts.
            // Keep only an explicit, decodable replacement in Essentials.
            if(!"replace".equals(op)||!NativeDiagnosticPedagogy.wordSupportsExpected(detail))return false;
            JSONObject a=detail.optJSONObject("expectedUnit"),b=detail.optJSONObject("detectedUnit");
            if(a==null||b==null||a.optBoolean("harakaOnly")||b.optBoolean("harakaOnly"))return false;
            String x=letter(a),y=letter(b);
            String expected=detail.optString("expectedSymbol",""),actual=detail.optString("predictedSymbol","");
            if(x.isEmpty()||y.isEmpty()||expected.isEmpty()||actual.isEmpty()||
                    "null".equals(expected)||"null".equals(actual)||expected.equals(actual))return false;
            if("normal".equals(kind))return !x.equals(y);
            if(!x.equals(y))return false;
            if("tashkeel".equals(kind)){
                String v=vowel(a),w=vowel(b);
                return !v.isEmpty()&&!w.isEmpty()&&!v.equals(w)&&
                    a.optBoolean("shadda")==b.optBoolean("shadda");
            }
            return rules.size()==1&&a.has("shadda")&&b.has("shadda")&&
                a.optBoolean("shadda")!=b.optBoolean("shadda")&&vowel(a).equals(vowel(b));
        }
        return this==TAJWEED&&"tajweed".equals(kind)&&rules.size()==1&&
            (rules.contains("Madd")||rules.contains("Ghunnah")||
             rules.contains("Qalqalah")||rules.contains("Ikhfāʾ"));
    }
    private static boolean sameLiveSignal(JSONObject detail){
        JSONObject live=detail.optJSONObject("liveVerdict");
        if(!liveCoverage(detail,true))return false;
        // Exact native category, operation and symbols; no score, acoustic reanalysis or Waqf rules.
        for(String key:new String[]{"kind","operation","expectedSymbol","predictedSymbol"}){
            String expected=detail.optString(key,"");
            if(expected.isEmpty()||"null".equals(expected)||!expected.equals(live.optString(key,"")))return false;
        }
        return true;
    }
    private static boolean liveCoverage(JSONObject detail,boolean covered){
        JSONObject live=detail.optJSONObject("liveVerdict");
        if(live==null||!"completed".equals(live.optString("event"))||
                !Boolean.valueOf(covered).equals(live.opt("covered")))return false;
        JSONObject loc=detail.optJSONObject("location"),anchor=live.optJSONObject("location");
        return loc!=null&&anchor!=null&&loc.optInt("surah")==anchor.optInt("surah")&&
            loc.optInt("ayah")==anchor.optInt("ayah")&&loc.optInt("word")==anchor.optInt("word");
    }
    private static String letter(JSONObject unit){
        String value=unit.optString("letter","");
        // Native lexicon supplies a single Arabic base letter, not a label.
        return value.length()==1&&value.charAt(0)>='\u0621'&&value.charAt(0)<='\u064A'
            ?value:"";
    }
    private static String vowel(JSONObject unit){
        String v=unit.optString("haraka","");
        return v.length()==1&&"ًٌٍَُِْ".contains(v)?v:"";
    }
    private static boolean finalLocated(JSONObject d,boolean covered){
        if(!"final".equals(d.optString("phase"))||
                !Boolean.valueOf(covered).equals(d.opt("covered")))return false;
        JSONObject loc=d.optJSONObject("location"),verdict=d.optJSONObject("nativeVerdict");
        if(loc==null||loc.optInt("surah")<1||loc.optInt("surah")>114||
                loc.optInt("ayah")<1||loc.optInt("word")<1||verdict==null||
                !Boolean.FALSE.equals(verdict.opt("correct"))||
                !Boolean.valueOf(covered).equals(verdict.opt("covered")))return false;
        JSONObject anchor=verdict.optJSONObject("location");
        return anchor!=null&&loc.optInt("surah")==anchor.optInt("surah")&&
            loc.optInt("ayah")==anchor.optInt("ayah")&&loc.optInt("word")==anchor.optInt("word");
    }
    private static boolean atEventWord(JSONObject d,Event event){
        JSONObject loc=d.optJSONObject("location");
        return loc!=null&&event.word!=null&&loc.optInt("surah")==event.word.surah&&
            loc.optInt("ayah")==event.word.ayah&&loc.optInt("word")==event.word.index;
    }
    private static boolean hasLocatedOmission(Event event){
        if(event.nativeDiagnostics==null||!HEEKMA_ENGINE.equals(event.engine))return false;
        try{
            JSONArray details=new JSONArray(event.nativeDiagnostics);
            for(int i=0;i<details.length();i++){
                JSONObject d=details.optJSONObject(i);
                if(d!=null&&!d.optBoolean("isWordRepeat")&&"delete".equals(d.optString("operation"))&&
                    finalLocated(d,false)&&liveCoverage(d,false)&&atEventWord(d,event)&&
                    "delete".equals(d.optJSONObject("liveVerdict").optString("operation")))return true;
            }
        }catch(JSONException malformed){return false;}
        return false;
    }
    static List<Event> displayed(Context context,List<Event> reports){
        if(!BuildConfig.AL_HEEKMA_ENABLED)return reports;
        VoiceCorrectionLevel level=read(context);
        List<Event> visible=new ArrayList<>();
        for(Event e:reports)if(level.includes(e))visible.add(e);
        return visible;
    }
    static boolean showUnlocated(Context context){
        return !BuildConfig.AL_HEEKMA_ENABLED||read(context)==FULL;
    }
}
