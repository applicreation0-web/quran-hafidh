package com.quransafeguard.hifz.preview;

import org.json.JSONArray;
import java.util.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.Word;

/** Frozen native page geometry for one contiguous recognition passage.
 * Reading sequence comes from canonical Quran keys, not x/y, UI locale or swipe.
 * A discontinuous review route must start another scope rather than span gaps.
 */
final class VoiceWordScope {
    private final List<Word> ordered;
    private final Map<Word,WordGeometryRepository.WordBox> boxes;
    private final Map<String,Word> keys;
    private final Map<Word,Integer> indices;
    private final Map<Integer,List<Word>> byPage;

    private VoiceWordScope(List<Word> ordered,Map<Word,WordGeometryRepository.WordBox> boxes) {
        if(ordered.isEmpty())throw new IllegalArgumentException("Empty voice scope");
        this.ordered=Collections.unmodifiableList(new ArrayList<>(ordered));
        this.boxes=Collections.unmodifiableMap(new LinkedHashMap<>(boxes));
        this.keys=new HashMap<>();
        this.indices=new HashMap<>();
        this.byPage=new HashMap<>();
        for(int i=0;i<ordered.size();i++){
            Word word=ordered.get(i);
            if(keys.putIfAbsent(key(word.surah,word.ayah,word.index),word)!=null)
                throw new IllegalArgumentException("Duplicate canonical word");
            indices.put(word,i);
            byPage.computeIfAbsent(word.page,k->new ArrayList<>()).add(word);
        }
    }

    /** The exact allowed keys must be established by the existing session engine.
     * Empty selection is not permission to include the whole page.
     */
    static VoiceWordScope freeze(Map<Integer,List<WordGeometryRepository.WordBox>> pages,
                                 Collection<String> allowedKeys) {
        Set<String> allowed=new HashSet<>(allowedKeys);
        if(allowed.isEmpty()||allowed.size()!=allowedKeys.size())throw new IllegalArgumentException("Invalid allowed word set");
        List<Word> ordered=new ArrayList<>();
        Map<Word,WordGeometryRepository.WordBox> boxes=new LinkedHashMap<>();
        Set<String> found=new HashSet<>();
        Word previous=null;
        for(Map.Entry<Integer,List<WordGeometryRepository.WordBox>> row:new TreeMap<>(pages).entrySet()){
            for(WordGeometryRepository.WordBox box:row.getValue()){
                if(!allowed.contains(box.key))continue;
                Word word=new Word(row.getKey(),box.surah,box.ayah,box.word);
                if(!found.add(box.key))throw new IllegalArgumentException("Ambiguous word geometry");
                if(previous!=null){
                    if(word.page<previous.page || word.page>previous.page+1 || compare(previous,word)>=0)
                        throw new IllegalArgumentException("Noncanonical Quran scope");
                    if(word.surah==previous.surah && word.ayah==previous.ayah && word.index!=previous.index+1)
                        throw new IllegalArgumentException("Gap inside verse");
                    if(word.surah==previous.surah && word.ayah>previous.ayah+1)
                        throw new IllegalArgumentException("Gap between verses");
                    if((word.surah!=previous.surah || word.ayah!=previous.ayah) && word.index!=1)
                        throw new IllegalArgumentException("Gap at start of verse");
                    if(word.surah>previous.surah+1 || (word.surah!=previous.surah && word.ayah!=1))
                        throw new IllegalArgumentException("Gap between surahs");
                }
                ordered.add(word);boxes.put(word,box);previous=word;
            }
        }
        if(!found.equals(allowed))throw new IllegalArgumentException("Missing exact Quran word boxes");
        return new VoiceWordScope(ordered,boxes);
    }

    private static int compare(Word a,Word b){
        int n=Integer.compare(a.surah,b.surah);
        if(n==0)n=Integer.compare(a.ayah,b.ayah);
        return n==0?Integer.compare(a.index,b.index):n;
    }
    private static String key(int s,int a,int w){return s+":"+a+":"+w;}
    List<Word> words(){return ordered;}
    List<Word> wordsOnPage(int page){return Collections.unmodifiableList(byPage.getOrDefault(page,Collections.emptyList()));}
    JSONArray boxFor(Word word){WordGeometryRepository.WordBox box=boxes.get(word);return box==null?null:box.boxJson();}
    Word resolve(int s,int a,int w){return keys.get(key(s,a,w));}
    int indexOf(Word word){return indices.getOrDefault(word,-1);}

    /** Do not mirror coordinates or leak words on a different displayed page. */
    JSONArray visibleBoxes(int displayedPage,Collection<Word> visible){
        Collection<Word> selected=visible instanceof Set?visible:new HashSet<>(visible);
        JSONArray result=new JSONArray();
        // Only inspect the displayed folio, even for a long multi-page capture.
        for(Word w:byPage.getOrDefault(displayedPage,Collections.emptyList()))
            if(selected.contains(w))result.put(boxes.get(w).boxJson());
        return result;
    }
}
