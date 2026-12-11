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
    private VoicePauseCheckpoint(List<Word> revealed,Word anchor){
        this.revealed=Collections.unmodifiableList(new ArrayList<>(revealed));
        this.last=anchor;
    }
    static VoicePauseCheckpoint capture(VoiceWordScope scope,Collection<Word> visible){
        return capture(scope,visible,null);
    }
    static VoicePauseCheckpoint capture(VoiceWordScope scope,Collection<Word> visible,Word anchor){
        if(anchor!=null&&scope.indexOf(anchor)<0)throw new IllegalArgumentException("Anchor out of scope");
        Set<Word> selected=new HashSet<>(visible);
        List<Word> ordered=new ArrayList<>();
        for(Word w:scope.words())if(selected.contains(w))ordered.add(w);
        if(ordered.size()!=selected.size())throw new IllegalArgumentException("Out of scope");
        return new VoicePauseCheckpoint(ordered,anchor);
    }
    /** Restore exact earlier display evidence, not new recognition credit. */
    VoicePauseCheckpoint beforeResume(List<VerseRef> route,int index){
        if(last==null||route==null||index<0||index>=route.size()
                ||!route.get(index).equals(new VerseRef(last.surah,last.ayah)))return null;
        Set<VerseRef> prefix=new HashSet<>(route.subList(0,index));
        List<Word> earlier=new ArrayList<>();
        for(Word w:revealed)if(prefix.contains(new VerseRef(w.surah,w.ayah))
                &&(w.surah<last.surah||w.surah==last.surah&&w.ayah<last.ayah))earlier.add(w);
        return new VoicePauseCheckpoint(earlier,last);
    }
    static VoicePauseCheckpoint captureResumed(VoiceWordScope scope,Collection<Word> visible,
            Word anchor,VoicePauseCheckpoint prior){
        VoicePauseCheckpoint current=capture(scope,visible,anchor);
        if(prior==null||prior.revealed.isEmpty())return current;
        Word first=scope.words().get(0);
        List<Word> merged=new ArrayList<>();
        for(Word w:prior.revealed)
            if(w.surah<first.surah||w.surah==first.surah&&w.ayah<first.ayah)merged.add(w);
        merged.addAll(current.revealed);
        return new VoicePauseCheckpoint(merged,anchor);
    }
    JSONArray boxesOnPage(int page,WordGeometryRepository geometry){
        JSONArray boxes=new JSONArray();
        Set<Word> exact=new HashSet<>(revealed);
        for(WordGeometryRepository.WordBox b:geometry.wordsForPage(page))
            if(exact.contains(new Word(page,b.surah,b.ayah,b.word)))boxes.put(b.boxJson());
        return boxes;
    }
    JSONObject encode()throws JSONException{
        JSONArray a=new JSONArray();
        for(Word w:revealed)a.put(new JSONArray().put(w.page).put(w.surah).put(w.ayah).put(w.index));
        return new JSONObject().put("version",2).put("revealed",a).put("anchor",last==null?JSONObject.NULL:
            new JSONArray().put(last.page).put(last.surah).put(last.ayah).put(last.index));
    }
    static VoicePauseCheckpoint decode(JSONObject doc)throws JSONException{
        int version=doc.getInt("version");
        if(version!=1&&version!=2)throw new JSONException("Unknown checkpoint");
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
        Word anchor=null;
        // Legacy v1 display snapshots contain no reliable recognition anchor.
        if(version==2&&!doc.isNull("anchor")){
            JSONArray row=doc.getJSONArray("anchor");
            if(row.length()!=4)throw new JSONException("Invalid anchor");
            anchor=new Word(row.getInt(0),row.getInt(1),row.getInt(2),row.getInt(3));
        }
        return new VoicePauseCheckpoint(words,anchor);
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
        List<Word> verify=new ArrayList<>(revealed);
        if(last!=null)verify.add(last);
        for(Word w:verify){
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
