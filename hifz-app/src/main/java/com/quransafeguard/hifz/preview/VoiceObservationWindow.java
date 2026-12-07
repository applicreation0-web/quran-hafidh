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
    // A bounding interval is not evidence: a re-lock can jump over an entire page.
    // Keep the last supported span per anchor and exclude explicitly withdrawn words.
    private final Map<Word,int[]> observed=new HashMap<>();
    private final BitSet withdrawn=new BitSet();
    private BitSet cachedCoverage;
    private BitSet covered(){
        if(cachedCoverage==null){
            BitSet result=new BitSet(scope.words().size());
            for(int[] span:observed.values())result.set(span[0],span[1]+1);
            result.andNot(withdrawn);
            cachedCoverage=result;
        }
        return cachedCoverage;
    }
    VoiceObservationWindow(VoiceWordScope scope){this.scope=scope;}
    private Word word(JSONObject o){
        return o==null?null:scope.resolve(o.optInt("surah",-1),o.optInt("ayah",-1),o.optInt("word",-1));
    }
    void accept(JSONObject e){
        if(!"position".equals(e.optString("type")))return;
        JSONArray removed=e.optJSONArray("withdrawn");
        if(removed!=null)for(int i=0;i<removed.length();i++){
            Word at=word(removed.optJSONObject(i));
            int index=scope.indexOf(at);
            if(index<0)continue;
            observed.remove(at);withdrawn.set(index);cachedCoverage=null;
        }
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
            int[] prior=observed.get(at);
            if(prior==null||prior[0]!=start||prior[1]!=end||this.withdrawn.get(position)){
                observed.put(at,new int[]{start,end});
                this.withdrawn.clear(position);cachedCoverage=null;
            }
        }
    }
    private static boolean truthy(Object o){
        return o!=null&&o!=JSONObject.NULL&&!Boolean.FALSE.equals(o)&&!"".equals(o)
            &&(!(o instanceof Number)||((Number)o).doubleValue()!=0);
    }
    boolean contains(Word w){int i=scope.indexOf(w);return i>=0&&covered().get(i);}
    boolean hasEvidence(){return !covered().isEmpty();}
    boolean complete(){
        List<Word> words=scope.words();
        return covered().nextClearBit(0)>=words.size()&&observed.containsKey(words.get(words.size()-1));
    }
    int lastReachedPage(){int last=covered().length()-1;return last<0?0:scope.words().get(last).page;}
    Set<Integer> observedPages(){
        Set<Integer> pages=new TreeSet<>();
        BitSet evidence=covered();
        for(int i=evidence.nextSetBit(0);i>=0;i=evidence.nextSetBit(i+1))
            pages.add(scope.words().get(i).page);
        return pages;
    }
}
