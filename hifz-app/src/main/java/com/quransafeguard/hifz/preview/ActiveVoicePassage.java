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
    final int firstRouteIndex,lastRouteIndex;
    final int reviewPage;

    private ActiveVoicePassage(VoiceWordScope scope,JSONObject request,int firstRouteIndex,int lastRouteIndex,int reviewPage){
        this.scope=scope;this.request=request;this.firstRouteIndex=firstRouteIndex;this.lastRouteIndex=lastRouteIndex;this.reviewPage=reviewPage;
    }

    /** Native line ownership, not merely a verse touching a selected line.
     * The official API cannot evaluate half a verse as a full verse. Exclude any
     * verse crossing a boundary of the real lesson before building its scope.
     */
    static List<VerseRef> completeVerses(GeometryRepository geometry,List<String> ownedLines){
        if(ownedLines.isEmpty())return Collections.emptyList();
        Set<String> owned=new HashSet<>(ownedLines);
        List<VerseRef> result=new ArrayList<>();
        for(VerseRef verse:geometry.versesOnLines(ownedLines)){
            boolean complete=true;
            for(int i=geometry.firstLineIndex(verse);i<=geometry.lastLineIndex(verse);i++){
                if(!owned.contains(geometry.line(i).id)){complete=false;break;}
            }
            if(complete)result.add(verse);
        }
        return Collections.unmodifiableList(result);
    }

    static List<VerseRef> readingRoute(GeometryRepository geometry,int folio){
        List<VerseRef> starts=new ArrayList<>();
        for(VerseRef v:geometry.versesOnLines(geometry.lineIdsOnPage(folio)))
            if(geometry.pageForVerse(v)==folio)starts.add(v);
        if(starts.isEmpty())return Collections.emptyList();
        List<VerseRef> route=new ArrayList<>(starts);
        VerseRef last=starts.get(starts.size()-1);
        for(VerseRef v:geometry.allVersesInOrder()){
            if(v.getSurah()==last.getSurah()&&v.getAyah()>last.getAyah())route.add(v);
        }
        return Collections.unmodifiableList(route);
    }

    static ActiveVoicePassage create(GeometryRepository geometry,WordGeometryRepository words,
            List<VerseRef> traversal,int currentPage)throws JSONException{
        for(int i=0;i<traversal.size();i++){
            VerseRef verse=traversal.get(i);
            if(geometry.pageForVerse(verse)==currentPage)return createAt(geometry,words,traversal,i);
        }
        throw new IllegalArgumentException("No complete eligible verse on current page");
    }

    static ActiveVoicePassage createAt(GeometryRepository geometry,WordGeometryRepository words,
            List<VerseRef> traversal,int index)throws JSONException{
        return createRange(geometry,words,traversal,index,-1);
    }
    static ActiveVoicePassage createPageAt(GeometryRepository geometry,WordGeometryRepository words,
            List<VerseRef> traversal,int index,int page)throws JSONException{
        if(geometry.pageForVerse(traversal.get(index))!=page)throw new IllegalArgumentException("Wrong active page");
        return createRange(geometry,words,traversal,index,page);
    }
    private static ActiveVoicePassage createRange(GeometryRepository geometry,WordGeometryRepository words,
            List<VerseRef> traversal,int index,int reviewPage)throws JSONException{
        VoiceSegmentPlan segment=VoiceSegmentPlan.at(traversal,index);
        int end=segment.last;
        if(reviewPage>0){
            end=index;
            while(end<segment.last&&geometry.pageForVerse(traversal.get(end+1))==reviewPage)end++;
        }
        List<VerseRef> eligible=traversal.subList(index,end+1);
        int currentPage=geometry.pageForVerse(eligible.get(0));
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
        return new ActiveVoicePassage(scope,request,index,end,reviewPage);
    }
}
