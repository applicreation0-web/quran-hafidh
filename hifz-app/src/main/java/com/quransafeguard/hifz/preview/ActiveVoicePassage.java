package com.quransafeguard.hifz.preview;

import com.quransafeguard.hifz.core.VerseRef;
import java.util.*;
import org.json.JSONObject;
import org.json.JSONArray;
import org.json.JSONException;

/** Exact contiguous native passage. Legacy callers use one surah; active page review
 * passes the official ordered verse list for the current physical folio. No route gap filling. */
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
        VoiceSegmentPlan segment=reviewPage>0
            ?VoiceSegmentPlan.atPage(traversal,index,reviewPage,geometry::pageForVerse)
            :VoiceSegmentPlan.at(traversal,index);
        int end=segment.last;
        List<VerseRef> eligible=traversal.subList(index,end+1);
        int currentPage=geometry.pageForVerse(eligible.get(0));
        VerseRef first=eligible.get(0),last=eligible.get(eligible.size()-1);
        int lastPage=geometry.line(geometry.lastLineIndex(last)).page;
        if(reviewPage>0){
            // QCF v2's checked corpus has no cross-folio ayah. Fail explicitly if a
            // different corpus ever breaks that invariant; do not invent phonemes.
            for(VerseRef v:eligible)if(geometry.pageForVerse(v)!=reviewPage
                    ||geometry.line(geometry.lastLineIndex(v)).page!=reviewPage)
                throw new IllegalArgumentException("Verse crosses the active folio");
        }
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
            .put("fromAyah",first.getAyah())
            .put("toAyah",reviewPage>0&&first.getSurah()!=last.getSurah()?first.getAyah():last.getAyah());
        if(reviewPage>0){
            JSONArray exact=new JSONArray();
            for(VerseRef v:eligible)exact.put(new JSONObject().put("surah",v.getSurah()).put("ayah",v.getAyah()));
            request.put("pageVerses",exact);
        }
        if(BuildConfig.TAJWEEDFORMER_ENABLED){
            JSONArray referenceVerses=new JSONArray();
            for(VerseRef v:eligible){
                int count=0;
                for(RecitationJournal.Word w:scope.words())
                    if(w.surah==v.getSurah()&&w.ayah==v.getAyah())count++;
                referenceVerses.put(new JSONObject().put("surah",v.getSurah())
                    .put("ayah",v.getAyah()).put("words",count));
            }
            request.put("v4ReferenceVerses",referenceVerses);
        }
        return new ActiveVoicePassage(scope,request,index,end,reviewPage);
    }
}
