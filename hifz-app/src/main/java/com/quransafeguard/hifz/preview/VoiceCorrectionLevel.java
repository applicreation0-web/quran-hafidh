package com.quransafeguard.hifz.preview;

import android.content.Context;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;

/** Single presentation policy: confirmed omission, consonant substitution, short vowel substitution. Never changes native inference, journal, masking or Hifz credit. Legacy level keys are retained only for source/backup compatibility. */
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

    static boolean nativeDashboard(){
        return BuildConfig.AL_HEEKMA_ENABLED||BuildConfig.TAJWEEDFORMER_CARRYOVER;
    }

    boolean includes(Event event){ return diagnosticFor(event)!=null; }

    /** The same qualifying evidence drives the counter, rail, highlight and detail. */
    static JSONObject diagnosticFor(Event event){
        if(event==null||event.type!=Type.REPORT||event.origin!=Origin.VOICE
                ||event.verdict!=Verdict.SIGNALLED||event.nativeDiagnostics==null
                )return null;
        if(CARRYOVER_ENGINE.equals(event.engine)){
            try{
                JSONObject d=new JSONArray(event.nativeDiagnostics).getJSONObject(0);
                return "quran_tarteel".equals(d.optString("source"))&&atEventWord(d,event)
                    &&CarryoverReview.category(d)==event.category?d:null;
            }catch(JSONException invalid){return null;}
        }
        if(!HEEKMA_ENGINE.equals(event.engine))return null;
        switch(event.category){
            case OMITTED_WORD: case SKIPPED_PASSAGE:
                return locatedOmission(event);
            case NATIVE_PRONUNCIATION: case NATIVE_VOWEL: break;
            default: return null;
        }
        try{
            JSONArray details=new JSONArray(event.nativeDiagnostics);
            for(int i=0;i<details.length();i++){
                JSONObject d=details.optJSONObject(i);
                if(d!=null&&atEventWord(d,event)&&ESSENTIAL.includesDiagnostic(d)
                        &&(event.category==Category.NATIVE_PRONUNCIATION&&"normal".equals(d.optString("kind"))
                        ||event.category==Category.NATIVE_VOWEL&&"tashkeel".equals(d.optString("kind"))))return d;
            }
        }catch(JSONException malformed){return null;}
        return null;
    }

    boolean includesDiagnostic(JSONObject detail){
        if(detail==null)return false;
        // A final localized replacement is the detailed evidence. The live tracker
        // is only a word-level corroboration/conflict check: it keeps one priority
        // mistake per word, not a second phoneme-by-phoneme diagnostic.
        if(detail.optBoolean("isWordRepeat")||!finalLocated(detail,true)||!compatibleLiveReplacement(detail))return false;
        String kind=detail.optString("kind");
        if(!"normal".equals(kind)&&!"tashkeel".equals(kind))return false;
        if(!"replace".equals(detail.optString("operation"))||!NativeDiagnosticPedagogy.wordSupportsExpected(detail))return false;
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
    private static boolean compatibleLiveReplacement(JSONObject detail){
        JSONObject live=detail.optJSONObject("liveVerdict");
        if(live==null){
            // A final-only word may be recovered by official reconciliation.
            // Require the native final word's own category to corroborate it.
            JSONObject verdict=detail.optJSONObject("nativeVerdict");
            return verdict!=null&&detail.optString("kind").equals(verdict.optString("kind"));
        }
        // A live correct completion or uncovered word conflicts with a final
        // phonetic substitution. Verified clean Husary audio demonstrates these
        // are real false-positive paths. Do not silently relax these safeguards.
        return liveCoverage(detail,true)&&detail.optString("kind").equals(live.optString("kind"))
            &&"replace".equals(live.optString("operation"));
    }
    private static boolean compatibleLiveOmission(JSONObject detail){
        JSONObject live=detail.optJSONObject("liveVerdict");
        // Lexical omission already has independently verified preceding/following
        // bounds and final deleted units. Do not require a second identical
        // phoneme deletion from the live tracker. A covered word conflicts.
        return live==null||liveCoverage(detail,false)&&!"correct".equals(live.optString("kind"));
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
                    &&"delete".equals(d.optString("operation"))&&finalLocated(d,false)&&compatibleLiveOmission(d)
                    &&atEventWord(d,event))return d;
            }
        }catch(JSONException malformed){return null;}
        return null;
    }
    /** A neutral verification is a located display state, never a native fault. */
    static boolean neutral(Event e){
        if(e==null||e.type!=Type.REPORT||e.origin!=Origin.VOICE||e.verdict!=Verdict.UNCERTAIN
                ||!e.sessionOnly||(!HEEKMA_ENGINE.equals(e.engine)&&!CARRYOVER_ENGINE.equals(e.engine))||e.nativeDiagnostics==null)return false;
        try{JSONObject d=new JSONArray(e.nativeDiagnostics).optJSONObject(0);
            return d!=null&&"unverified_recognition".equals(d.optString("reviewState"))&&atEventWord(d,e);
        }catch(JSONException malformed){return false;}
    }
    static boolean skipped(Event event){
        if(!neutral(event)||!CARRYOVER_ENGINE.equals(event.engine))return false;
        try{return "skipped".equals(new JSONArray(event.nativeDiagnostics).getJSONObject(0).optString("nativeState"));}
        catch(JSONException invalid){return false;}
    }
    static List<Event> actionable(Context context,List<Event> reports){
        List<Event> result=new ArrayList<>(displayed(context,reports));
        if(nativeDashboard())for(Event e:reports)if(neutral(e)&&(!BuildConfig.TAJWEEDFORMER_CARRYOVER||CARRYOVER_ENGINE.equals(e.engine)))result.add(e);
        return result;
    }
    static List<Event> displayed(Context context,List<Event> reports){
        if(BuildConfig.TAJWEEDFORMER_CARRYOVER){
            List<Event> visible=new ArrayList<>();
            boolean full=read(context)==FULL;
            for(Event e:reports){
                if(!CARRYOVER_ENGINE.equals(e.engine))continue;
                JSONObject d=diagnosticFor(e);
                if(d!=null&&CarryoverReview.selected(d,full))visible.add(e);
            }
            return visible;
        }
        if(!BuildConfig.AL_HEEKMA_ENABLED)return reports;
        List<Event> visible=new ArrayList<>();
        int mask=VoiceFaultProfile.read(context);
        for(Event e:reports)if(ESSENTIAL.includes(e)&&VoiceFaultProfile.allows(mask,e))visible.add(e);
        return visible;
    }
    static boolean showUnlocated(Context context){
        return !nativeDashboard();
    }
}
