package com.quransafeguard.hifz.preview;

import java.util.*;
import org.json.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.Word;

/** Coverage bounds from the official locked observed spans only.
 * Not a proof of every intermediate word's correctness. In particular, never
 * treat a stopped/partial capture as a completed evaluation of its whole scope.
 */
final class VoiceObservationWindow {
    private final VoiceWordScope scope;
    private int first=Integer.MAX_VALUE,last=-1;
    private final Set<Word> observed=new HashSet<>();
    VoiceObservationWindow(VoiceWordScope scope){this.scope=scope;}
    private Word word(JSONObject o){
        return o==null?null:scope.resolve(o.optInt("surah",-1),o.optInt("ayah",-1),o.optInt("word",-1));
    }
    void accept(JSONObject e){
        if(!"position".equals(e.optString("type")))return;
        JSONArray removed=e.optJSONArray("withdrawn");
        if(removed!=null)for(int i=0;i<removed.length();i++)observed.remove(word(removed.optJSONObject(i)));
        if(!"locked".equals(e.optString("state"))||truthy(e.opt("hold"))||truthy(e.opt("spanHold")))return;
        JSONArray items=e.optJSONArray("observed");
        if(items==null)return;
        for(int i=0;i<items.length();i++){
            JSONObject candidate=items.optJSONObject(i);
            if(candidate==null)continue;
            Word at=word(candidate.optJSONObject("word"));
            JSONObject span=candidate.optJSONObject("span");
            if(at==null||span==null)continue;
            int start=scope.indexOf(word(span.optJSONObject("start")));
            int end=scope.indexOf(word(span.optJSONObject("end")));
            int position=scope.indexOf(at);
            if(start<0||end<start||position<start||position>end)continue;
            boolean withdrawn=false;
            if(removed!=null)for(int j=0;j<removed.length();j++)
                if(at.equals(word(removed.optJSONObject(j))))withdrawn=true;
            if(withdrawn)continue;
            first=Math.min(first,start);last=Math.max(last,end);
            observed.add(at);
        }
    }
    private static boolean truthy(Object o){
        return o!=null&&o!=JSONObject.NULL&&!Boolean.FALSE.equals(o)&&!"".equals(o)
            &&(!(o instanceof Number)||((Number)o).doubleValue()!=0);
    }
    boolean contains(Word w){int i=scope.indexOf(w);return i>=0&&i>=first&&i<=last;}
    boolean hasEvidence(){return !observed.isEmpty();}
    boolean complete(){
        List<Word> words=scope.words();
        return first==0&&last==words.size()-1&&observed.contains(words.get(words.size()-1));
    }
    int lastReachedPage(){return last<0?0:scope.words().get(last).page;}
    Set<Integer> observedPages(){
        Set<Integer> pages=new TreeSet<>();for(Word w:observed)pages.add(w.page);return pages;
    }
}
