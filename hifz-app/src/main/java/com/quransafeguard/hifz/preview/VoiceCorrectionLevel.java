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
        if(event.verdict==Verdict.UNCERTAIN)return false;
        switch(event.category){
            case WRONG_WORD: case OMITTED_WORD: case ADDED_WORD: case SKIPPED_PASSAGE:
                return true;
            default: break;
        }
        if(event.nativeDiagnostics==null)return false;
        try{
            JSONArray details=new JSONArray(event.nativeDiagnostics);
            for(int i=0;i<details.length();i++)if(includesDiagnostic(details.optJSONObject(i)))return true;
        }catch(JSONException malformed){return false;}
        return false;
    }

    boolean includesDiagnostic(JSONObject detail){
        if(detail==null)return false;
        if(FULL==this)return true;
        if(detail.optBoolean("isWordRepeat"))return false;
        String kind=detail.optString("kind");
        String op=detail.optString("operation");
        boolean explicit="insert".equals(op)||"delete".equals(op)||"replace".equals(op);
        if("normal".equals(kind)||"tashkeel".equals(kind))return explicit;
        if(!"tajweed".equals(kind))return false;
        Set<String> rules=NativeDiagnosticPedagogy.rules(detail);
        if(rules.contains("Shadda"))return true;
        return this==TAJWEED&&(rules.contains("Madd")||rules.contains("Ghunnah")
            ||rules.contains("Qalqalah")||rules.contains("Ikhfāʾ"));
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
