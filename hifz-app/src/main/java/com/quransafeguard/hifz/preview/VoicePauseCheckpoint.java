package com.quransafeguard.hifz.preview;

import org.json.*;
import com.quransafeguard.hifz.core.VerseRef;
import java.util.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.Word;

/** A durable display checkpoint, NOT a serialized Tilawa model or learning receipt.
 * Exact revealed words only; an interrupted capture cannot be called evaluated.
 */
final class VoicePauseCheckpoint {
    final List<Word> revealed;
    final Word last;
    private VoicePauseCheckpoint(List<Word> revealed){
        this.revealed=Collections.unmodifiableList(new ArrayList<>(revealed));
        this.last=revealed.isEmpty()?null:revealed.get(revealed.size()-1);
    }
    static VoicePauseCheckpoint capture(VoiceWordScope scope,Collection<Word> visible){
        Set<Word> selected=new HashSet<>(visible);
        List<Word> ordered=new ArrayList<>();
        for(Word w:scope.words())if(selected.contains(w))ordered.add(w);
        if(ordered.size()!=selected.size())throw new IllegalArgumentException("Out of scope");
        return new VoicePauseCheckpoint(ordered);
    }
    JSONObject encode()throws JSONException{
        JSONArray a=new JSONArray();
        for(Word w:revealed)a.put(new JSONArray().put(w.page).put(w.surah).put(w.ayah).put(w.index));
        return new JSONObject().put("version",1).put("revealed",a);
    }
    static VoicePauseCheckpoint decode(JSONObject doc)throws JSONException{
        if(doc.getInt("version")!=1)throw new JSONException("Unknown checkpoint");
        JSONArray a=doc.getJSONArray("revealed");
        if(a.length()>80000)throw new JSONException("Oversized checkpoint");
        List<Word> words=new ArrayList<>();
        Word prior=null;
        for(int i=0;i<a.length();i++){
            JSONArray row=a.getJSONArray(i);
            if(row.length()!=4)throw new JSONException("Invalid word");
            Word w=new Word(row.getInt(0),row.getInt(1),row.getInt(2),row.getInt(3));
            if(prior!=null&&(w.page<prior.page||w.surah<prior.surah
                    ||w.surah==prior.surah&&(w.ayah<prior.ayah||w.ayah==prior.ayah&&w.index<=prior.index)))
                throw new JSONException("Noncanonical checkpoint");
            words.add(w);prior=w;
        }
        return new VoicePauseCheckpoint(words);
    }
    /** The official engine accepts whole verses. Restart the containing verse,
     * never infer the next word or extend the authorized exercise route. */
    int resumeIndex(List<VerseRef> route,int folio){
        if(last==null||last.page!=folio||route==null)return -1;
        return route.indexOf(new VerseRef(last.surah,last.ayah));
    }
    boolean matchesGeometry(WordGeometryRepository geometry){
        if(geometry==null)return false;
        try{
        Map<Integer,Set<Word>> actual=new HashMap<>();
        for(Word w:revealed){
            Set<Word> words=actual.get(w.page);
            if(words==null){
                words=new HashSet<>();
                for(WordGeometryRepository.WordBox b:geometry.wordsForPage(w.page))
                    words.add(new Word(w.page,b.surah,b.ayah,b.word));
                actual.put(w.page,words);
            }
            if(!words.contains(w))return false;
        }
        return true;
        }catch(RuntimeException invalid){return false;}
    }
}
