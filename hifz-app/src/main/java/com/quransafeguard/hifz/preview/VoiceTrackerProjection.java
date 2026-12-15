package com.quransafeguard.hifz.preview;

import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.quransafeguard.hifz.preview.RecitationJournal.Word;

/** Native projection of the archived Voice Lab 0.7.1 tracker-view.mjs contract.
 * No confidence thresholds, span interpolation or fabricated correct verdicts.
 */
final class VoiceTrackerProjection {
    private final VoiceWordScope scope;
    private final Set<Word> terminal=new HashSet<>(), visible=new LinkedHashSet<>();
    private Word previous,current;
    private long revision;
    private final Set<Word> visibleView=Collections.unmodifiableSet(visible);

    VoiceTrackerProjection(VoiceWordScope scope){
        this.scope=scope;
        List<Word> words=scope.words();
        for(int i=0;i<words.size();i++){
            Word w=words.get(i),next=i+1<words.size()?words.get(i+1):null;
            if(next==null||w.surah!=next.surah||w.ayah!=next.ayah)terminal.add(w);
        }
    }

    private Word word(JSONObject o){
        if(o==null)return null;
        return scope.resolve(o.optInt("surah",-1),o.optInt("ayah",-1),o.optInt("word",-1));
    }

    private static boolean truthy(Object o){
        return o!=null&&o!=JSONObject.NULL&&!Boolean.FALSE.equals(o)&&!"".equals(o)
            &&(!(o instanceof Number)||((Number)o).doubleValue()!=0);
    }

    /** Returns a locked observed word, not evidence of correctness. */
    Word accept(JSONObject event){
        if(!"position".equals(event.optString("type")))return null;
        Set<Word> withdrawn=new HashSet<>();
        JSONArray w=event.optJSONArray("withdrawn");
        if(w!=null)for(int i=0;i<w.length();i++){
            Word item=word(w.optJSONObject(i));if(item!=null)withdrawn.add(item);
        }
        if(visible.removeAll(withdrawn))revision++;
        JSONArray observed=event.optJSONArray("observed");
        JSONObject candidate=observed==null?null:observed.optJSONObject(0);
        Word key=candidate==null?null:word(candidate.optJSONObject("word"));
        if(!"locked".equals(event.optString("state"))||truthy(event.opt("hold"))
                ||truthy(event.opt("spanHold"))||key==null||withdrawn.contains(key)){
            previous=null;current=null;return null;
        }
        JSONObject span=candidate.optJSONObject("span");
        int start=span==null?-1:scope.indexOf(word(span.optJSONObject("start")));
        JSONObject moved=event.optJSONObject("relocated");
        boolean relocated=moved!=null&&!Objects.equals(word(moved.optJSONObject("from")),word(moved.optJSONObject("to")));
        if(previous!=null&&scope.indexOf(key)>scope.indexOf(previous)&&start>=0
                &&start<=scope.indexOf(previous)&&!relocated&&!withdrawn.contains(previous))
            if(visible.add(previous))revision++;
        if((event.optBoolean("completedWord")||terminal.contains(key))&&visible.add(key))revision++;
        previous=key;current=key;return key;
    }

    /** V4 display snapshot: only exact, observed canonical locations.
     * This is neither a correctness verdict nor evidence of evaluation.
     * Reject a mismatched scope instead of partially applying it.
     */
    boolean acceptV4Snapshot(JSONObject event) {
        if(!"v4_observed".equals(event.optString("type")))return false;
        JSONArray locations=event.optJSONArray("words");
        if(locations==null)throw new IllegalArgumentException("V4 locations missing");
        Set<Word> next=new LinkedHashSet<>();
        for(int i=0;i<locations.length();i++){
            Word at=word(locations.optJSONObject(i));
            if(at==null)throw new IllegalArgumentException("V4 anchor outside scope");
            next.add(at);
        }
        if(!visible.equals(next)){visible.clear();visible.addAll(next);revision++;}
        previous=null;current=null;
        return true;
    }

    Set<Word> visible(){return Collections.unmodifiableSet(new LinkedHashSet<>(visible));}
    // Main-thread-only view for immediate rendering; callers must not retain it as a snapshot.
    Set<Word> visibleForRender(){return visibleView;}
    long revision(){return revision;}
    Word current(){return current;}
}
