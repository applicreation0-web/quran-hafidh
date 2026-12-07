package com.quransafeguard.hifz.preview;

import com.quransafeguard.hifz.core.VerseRef;
import java.util.*;
import org.json.JSONObject;
import org.json.JSONException;

/** A single native, contiguous same-surah passage; never fill route gaps.
 * The SDK 0.7.1 passage API accepts a surah with fromAyah/toAyah.
 * The next surah requires its own recognition segment without modifying the Hifz route.
 */
final class ActiveVoicePassage {
    final VoiceWordScope scope;
    final JSONObject request;

    private ActiveVoicePassage(VoiceWordScope scope,JSONObject request){this.scope=scope;this.request=request;}

    static ActiveVoicePassage create(GeometryRepository geometry,WordGeometryRepository words,
            List<VerseRef> traversal,int currentPage)throws JSONException{
        List<VerseRef> eligible=new ArrayList<>();
        for(VerseRef verse:traversal){
            int first=geometry.pageForVerse(verse);
            if(eligible.isEmpty()){
                if(first<currentPage)continue;
                if(first>currentPage)break;
            }else{
                VerseRef previous=eligible.get(eligible.size()-1);
                if(verse.getSurah()!=previous.getSurah()||verse.getAyah()!=previous.getAyah()+1)break;
            }
            eligible.add(verse);
        }
        if(eligible.isEmpty())throw new IllegalArgumentException("No complete eligible verse on current page");
        VerseRef first=eligible.get(0),last=eligible.get(eligible.size()-1);
        int lastPage=geometry.line(geometry.lastLineIndex(last)).page;
        Set<VerseRef> allowed=new HashSet<>(eligible);
        Map<Integer,List<WordGeometryRepository.WordBox>> pages=new TreeMap<>();
        List<String> keys=new ArrayList<>();
        Set<VerseRef> found=new HashSet<>();
        for(int page=currentPage;page<=lastPage;page++){
            List<WordGeometryRepository.WordBox> pageWords=words.wordsForPage(page);
            if(pageWords.isEmpty())throw new IllegalArgumentException("Word geometry unavailable");
            pages.put(page,pageWords);
            for(WordGeometryRepository.WordBox w:pageWords){
                VerseRef verse=new VerseRef(w.surah,w.ayah);
                if(allowed.contains(verse)){keys.add(w.key);found.add(verse);}
            }
        }
        if(!found.equals(allowed))throw new IllegalArgumentException("Incomplete verse geometry");
        VoiceWordScope scope=VoiceWordScope.freeze(pages,keys);
        JSONObject request=new JSONObject().put("surah",first.getSurah())
            .put("fromAyah",first.getAyah()).put("toAyah",last.getAyah());
        return new ActiveVoicePassage(scope,request);
    }
}
