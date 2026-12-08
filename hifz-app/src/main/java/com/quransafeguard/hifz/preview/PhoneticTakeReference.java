package com.quransafeguard.hifz.preview;

import org.json.*;
import java.util.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.Word;

/** Frozen single-folio audio reference, separate from progress and live tracking.
 * No page boundary is guessed from an audio timestamp. Legacy and multipage takes
 * without a verified single-folio reference remain replayable but ineligible.
 */
final class PhoneticTakeReference {
    final int page;
    final List<Word> words;
    private PhoneticTakeReference(int page,List<Word> words){
        this.page=page;this.words=Collections.unmodifiableList(new ArrayList<>(words));
    }
    static PhoneticTakeReference fromCompleted(VoiceWordScope scope,VoiceObservationWindow coverage){
        if(scope==null||coverage==null||!coverage.complete())return null;
        List<Word> words=scope.words();
        if(words.isEmpty()||coverage.observedPages().size()!=1)return null;
        for(Word word:words)if(!coverage.contains(word))return null;
        try{return checked(words.get(0).page,words);}
        catch(IllegalArgumentException invalid){return null;}
    }
    private static PhoneticTakeReference checked(int page,List<Word> words){
        if(words.isEmpty()||words.size()>3000||page<1||page>604)throw new IllegalArgumentException("Invalid reference");
        Word prior=null;
        for(Word w:words){
            if(w.page!=page)throw new IllegalArgumentException("Multipage capture");
            if(prior==null){if(w.index!=1)throw new IllegalArgumentException("Partial first verse");}
            else if(w.surah==prior.surah&&w.ayah==prior.ayah){
                if(w.index!=prior.index+1)throw new IllegalArgumentException("Word gap");
            }else if(w.index!=1||!((w.surah==prior.surah&&w.ayah==prior.ayah+1)
                    ||(w.surah==prior.surah+1&&w.ayah==1)))throw new IllegalArgumentException("Verse gap");
            prior=w;
        }
        return new PhoneticTakeReference(page,words);
    }
    /** Verify complete verse ownership against the actual 604-page geometry on load.
     * Never assume that a contiguous word prefix covers the entire final verse.
     */
    boolean matchesGeometry(WordGeometryRepository geometry){
        Set<Word> all=new HashSet<>();
        Set<String> verses=new HashSet<>();
        for(Word w:words)verses.add(w.surah+":"+w.ayah);
        for(int p=Math.max(1,page-1);p<=Math.min(604,page+1);p++)
            for(WordGeometryRepository.WordBox b:geometry.wordsForPage(p))
                if(verses.contains(b.surah+":"+b.ayah))all.add(new Word(p,b.surah,b.ayah,b.word));
        return all.equals(new HashSet<>(words));
    }
    JSONObject encode()throws JSONException{
        JSONArray a=new JSONArray();
        for(Word w:words)a.put(new JSONArray().put(w.surah).put(w.ayah).put(w.index));
        return new JSONObject().put("version",1).put("page",page).put("words",a);
    }
    static PhoneticTakeReference decode(JSONObject doc)throws JSONException{
        if(doc.getInt("version")!=1)throw new JSONException("Unknown phonetic reference");
        int page=doc.getInt("page");JSONArray a=doc.getJSONArray("words");
        if(a.length()>3000)throw new JSONException("Oversized reference");
        List<Word> words=new ArrayList<>();
        for(int i=0;i<a.length();i++){
            JSONArray w=a.getJSONArray(i);
            if(w.length()!=3)throw new JSONException("Invalid word");
            words.add(new Word(page,w.getInt(0),w.getInt(1),w.getInt(2)));
        }
        return checked(page,words);
    }
    List<List<Integer>> verses(){
        List<List<Integer>> result=new ArrayList<>();
        List<Integer> prior=null;
        for(Word w:words){
            List<Integer> pair=Arrays.asList(w.surah,w.ayah);
            if(!pair.equals(prior)){result.add(pair);prior=pair;}
        }
        return result;
    }
}
