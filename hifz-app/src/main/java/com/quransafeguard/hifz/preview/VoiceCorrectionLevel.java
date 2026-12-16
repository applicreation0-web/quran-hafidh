package com.quransafeguard.hifz.preview;

import android.content.Context;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;

/** Two display profiles: Haafidh's three-family selection or all located native Hikma diagnostics. Native retry strictness is independent. */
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

    boolean includes(Event event){ return diagnosticFor(event,this)!=null; }

    /** The same qualifying evidence drives the counter, rail, highlight and detail. */
    static JSONObject diagnosticFor(Event event){return diagnosticFor(event,FULL);}
    private static JSONObject diagnosticFor(Event event,VoiceCorrectionLevel level){
        if(event==null||event.type!=Type.REPORT||event.origin!=Origin.VOICE
                ||event.verdict!=Verdict.SIGNALLED||event.nativeDiagnostics==null
                ||!HEEKMA_ENGINE.equals(event.engine))return null;
        switch(event.category){
            case OMITTED_WORD: case SKIPPED_PASSAGE:
                return locatedOmission(event);
            case NATIVE_PRONUNCIATION: case NATIVE_VOWEL: case NATIVE_TAJWEED: break;
            default: return null;
        }
        try{
            JSONArray details=new JSONArray(event.nativeDiagnostics);
            for(int i=0;i<details.length();i++){
                JSONObject d=details.optJSONObject(i);
                if(d!=null&&atEventWord(d,event)&&level.includesDiagnostic(d)
                        &&(event.category==Category.NATIVE_PRONUNCIATION&&"normal".equals(d.optString("kind"))
                        ||event.category==Category.NATIVE_VOWEL&&"tashkeel".equals(d.optString("kind"))
                        ||event.category==Category.NATIVE_TAJWEED&&"tajweed".equals(d.optString("kind"))))return d;
            }
        }catch(JSONException malformed){return null;}
        return null;
    }

    boolean includesDiagnostic(JSONObject detail){
        if(detail==null)return false;
        // Select the native final diagnostic, not the provisional word callback.
        // Final-word coverage remains a separate native display fact. A provisional
        // word verdict must never veto a localized final diagnostic.
        if(!finalDiagnosticLocation(detail))return false;
        String kind=detail.optString("kind");
        // Native complete profile preserves the upstream result categories, including
        // insertions/deletions and all vowel/tajweed diagnostics. No new verdict.
        if(this!=ESSENTIAL)return "normal".equals(kind)||"tashkeel".equals(kind)||"tajweed".equals(kind);
        if(detail.optBoolean("isWordRepeat"))return false;
        if(!"normal".equals(kind)&&!"tashkeel".equals(kind))return false;
        if(!"replace".equals(detail.optString("operation")))return false;
        JSONObject a=detail.optJSONObject("expectedUnit"),b=detail.optJSONObject("detectedUnit");
        if(a==null||b==null||a.optBoolean("harakaOnly")||b.optBoolean("harakaOnly")
                ||a.optBoolean("madd")||b.optBoolean("madd"))return false;
        String x=letter(a),y=letter(b);
        String expected=detail.optString("expectedSymbol",""),actual=detail.optString("predictedSymbol","");
        if(x.isEmpty()||y.isEmpty()||expected.isEmpty()||actual.isEmpty()
                ||"null".equals(expected)||"null".equals(actual)||expected.equals(actual))return false;
        if("normal".equals(kind)){
            String cx=ConsonantPedagogy.canonical(x),cy=ConsonantPedagogy.canonical(y);
            // Do not mistake orthographic variants or undecoded long-vowel units for consonants.
            return !cx.isEmpty()&&!cy.isEmpty()&&!cx.equals(cy);
        }
        String v=vowel(a),w=vowel(b);
        return x.equals(y)&&!v.isEmpty()&&!w.isEmpty()&&!v.equals(w)
                &&a.optBoolean("shadda")==b.optBoolean("shadda");
    }
    private static boolean finalDiagnosticLocation(JSONObject d){
        if(!"final".equals(d.optString("phase")))return false;
        JSONObject loc=d.optJSONObject("location");
        return loc!=null&&loc.optInt("surah")>=1&&loc.optInt("surah")<=114
            &&loc.optInt("ayah")>=1&&loc.optInt("word")>=1;
    }
    private static String letter(JSONObject unit){
        String value=unit.optString("letter","");
        // Native lexicon supplies a single Arabic base letter, not a label.
        return value.length()==1&&value.charAt(0)>='\u0621'&&value.charAt(0)<='\u064A'
            ?value:"";
    }
    private static String vowel(JSONObject unit){
        String v=unit.optString("haraka","");
        return v.length()==1&&"َُِ".contains(v)?v:"";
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
    private static JSONObject locatedOmission(Event event){
        try{
            JSONArray details=new JSONArray(event.nativeDiagnostics);
            for(int i=0;i<details.length();i++){
                JSONObject d=details.optJSONObject(i);
                if(d!=null&&!d.optBoolean("isWordRepeat")&&"normal".equals(d.optString("kind"))
                    &&"delete".equals(d.optString("operation"))&&finalLocated(d,false)
                    &&atEventWord(d,event))return d;
            }
        }catch(JSONException malformed){return null;}
        return null;
    }
    /** A neutral verification is a located display state, never a native fault. */
    static boolean neutral(Event e){
        if(e==null||e.type!=Type.REPORT||e.origin!=Origin.VOICE||e.verdict!=Verdict.UNCERTAIN
                ||!e.sessionOnly||!HEEKMA_ENGINE.equals(e.engine)||e.nativeDiagnostics==null)return false;
        try{JSONObject d=new JSONArray(e.nativeDiagnostics).optJSONObject(0);
            return d!=null&&"unverified_recognition".equals(d.optString("reviewState"))&&atEventWord(d,e);
        }catch(JSONException malformed){return false;}
    }
    static List<Event> actionable(Context context,List<Event> reports){
        // A missing native verdict needs a separate review action, not a fault.
        List<Event> result=new ArrayList<>(displayed(context,reports));
        if(BuildConfig.AL_HEEKMA_ENABLED)for(Event e:reports)if(neutral(e))result.add(e);
        return result;
    }
    static List<Event> displayed(Context context,List<Event> reports){
        if(!BuildConfig.AL_HEEKMA_ENABLED)return reports;
        List<Event> visible=new ArrayList<>();
        int mask=VoiceFaultProfile.read(context);
        VoiceCorrectionLevel profile=(mask&VoiceFaultProfile.Family.TAJWEED.bit)!=0?FULL:ESSENTIAL;
        for(Event e:reports)if(profile.includes(e)&&VoiceFaultProfile.allows(mask,e))visible.add(e);
        return visible;
    }
    static boolean showUnlocated(Context context){
        return !BuildConfig.AL_HEEKMA_ENABLED;
    }
}
