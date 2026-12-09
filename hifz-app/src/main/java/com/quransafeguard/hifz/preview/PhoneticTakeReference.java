package com.quransafeguard.hifz.preview;

import org.json.*;
import java.util.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.Word;

/** Frozen canonical audio range. Never infer a page cut from a live event.
 * Analyse the complete sealed take, then attribute each returned word to its exact folio.
 * Version 1 sidecars remain readable. Version 2 stores each word's actual page.
 */
final class PhoneticTakeReference {
    final int page;
    final List<Word> words;
    final Set<Integer> pages;
    private final Map<String,Word> byKey;
    private PhoneticTakeReference(int page,List<Word> words){
        this.page=page;this.words=Collections.unmodifiableList(new ArrayList<>(words));
        Set<Integer> folios=new TreeSet<>();
        Map<String,Word> index=new HashMap<>();
        for(Word w:words){
            folios.add(w.page);
            if(index.put(key(w.surah,w.ayah,w.index),w)!=null)throw new IllegalArgumentException("Duplicate word");
        }
        pages=Collections.unmodifiableSet(folios);byKey=Collections.unmodifiableMap(index);
    }
    static PhoneticTakeReference fromCompleted(VoiceWordScope scope,VoiceObservationWindow coverage){
        if(scope==null||coverage==null||!coverage.complete())return null;
        List<Word> words=scope.words();
        if(words.isEmpty())return null;
        for(Word word:words)if(!coverage.contains(word))return null;
        try{PhoneticTakeReference r=checked(words.get(0).page,words);
            return r.pages.equals(coverage.observedPages())?r:null;}
        catch(IllegalArgumentException invalid){return null;}
    }
    /** Allow explicit partial-take diagnostics only for the contiguous observed
     * prefix made of complete verses. An incomplete verse and all later words
     * are excluded. The sealed PCM is not cut at an invented timestamp.
     * This does not certify the unobserved tail or make a pedagogical receipt.
     */
    static PhoneticTakeReference fromObservedPrefix(VoiceWordScope scope,VoiceObservationWindow coverage){
        PhoneticTakeReference complete=fromCompleted(scope,coverage);
        if(complete!=null)return complete;
        if(scope==null||coverage==null||!coverage.hasEvidence())return null;
        List<Word> all=scope.words();
        int covered=0,verseEnd=0;
        for(int i=0;i<all.size();i++){
            Word w=all.get(i);
            if(!coverage.contains(w))break;
            covered=i+1;
            if(i+1<all.size()){
                Word next=all.get(i+1);
                if(w.surah!=next.surah||w.ayah!=next.ayah)verseEnd=covered;
            }
        }
        // Reject noncontiguous observations after a gap: no reliable audio reference.
        for(int i=covered;i<all.size();i++)if(coverage.contains(all.get(i)))return null;
        if(verseEnd==0)return null;
        try{return checked(all.get(0).page,all.subList(0,verseEnd));}
        catch(IllegalArgumentException invalid){return null;}
    }
    private static PhoneticTakeReference checked(int page,List<Word> words){
        if(words.isEmpty()||words.size()>3000||page<1||page>604)throw new IllegalArgumentException("Invalid reference");
        Word prior=null;
        int verseCount=0;
        for(Word w:words){
            if(prior==null){
                if(w.page!=page||w.index!=1)throw new IllegalArgumentException("Partial first verse");
                verseCount=1;
            }
            else {
            if(w.page<prior.page||w.page>prior.page+1)throw new IllegalArgumentException("Page gap or inversion");
            if(w.surah==prior.surah&&w.ayah==prior.ayah){
                if(w.index!=prior.index+1)throw new IllegalArgumentException("Word gap");
            }else if(w.index!=1||!((w.surah==prior.surah&&w.ayah==prior.ayah+1)
                    ||(w.surah==prior.surah+1&&w.ayah==1)))throw new IllegalArgumentException("Verse gap");
            }
            if(prior!=null&&(w.surah!=prior.surah||w.ayah!=prior.ayah))verseCount++;
            if(verseCount>100)throw new IllegalArgumentException("Reference exceeds official transport limit");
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
        for(int p=Math.max(1,page-1);p<=Math.min(604,words.get(words.size()-1).page+1);p++)
            for(WordGeometryRepository.WordBox b:geometry.wordsForPage(p))
                if(verses.contains(b.surah+":"+b.ayah))all.add(new Word(p,b.surah,b.ayah,b.word));
        return all.equals(new HashSet<>(words));
    }
    /** Automatic review is restricted to a genuinely complete physical folio.
     * A partial lesson or a verse crossing onto another folio stays manual.
     */
    boolean coversWholePage(int folio,Collection<Word> canonical){
        if(canonical==null||canonical.isEmpty()||page!=folio||pages.size()!=1)return false;
        Set<Word> exact=new HashSet<>(canonical);
        if(exact.size()!=canonical.size()||exact.size()!=words.size())return false;
        for(Word w:exact)if(w==null||w.page!=folio)return false;
        return exact.equals(new HashSet<>(words));
    }

    JSONObject encode()throws JSONException{
        JSONArray a=new JSONArray();
        boolean multi=pages.size()>1;
        for(Word w:words){
            JSONArray item=new JSONArray();
            if(multi)item.put(w.page);
            a.put(item.put(w.surah).put(w.ayah).put(w.index));
        }
        return new JSONObject().put("version",multi?2:1).put("page",page).put("words",a);
    }
    static PhoneticTakeReference decode(JSONObject doc)throws JSONException{
        int version=doc.getInt("version");
        if(version!=1&&version!=2)throw new JSONException("Unknown phonetic reference");
        int page=doc.getInt("page");JSONArray a=doc.getJSONArray("words");
        if(a.length()>3000)throw new JSONException("Oversized reference");
        List<Word> words=new ArrayList<>();
        for(int i=0;i<a.length();i++){
            JSONArray w=a.getJSONArray(i);
            if(w.length()!=(version==1?3:4))throw new JSONException("Invalid word");
            int offset=version==1?0:1;
            words.add(new Word(version==1?page:w.getInt(0),w.getInt(offset),w.getInt(offset+1),w.getInt(offset+2)));
        }
        return checked(page,words);
    }
    private static String key(int s,int a,int w){return s+":"+a+":"+w;}
    Word resolve(int s,int a,int w){return byKey.get(key(s,a,w));}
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
