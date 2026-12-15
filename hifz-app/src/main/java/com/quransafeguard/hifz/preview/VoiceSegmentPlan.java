package com.quransafeguard.hifz.preview;

import com.quransafeguard.hifz.core.VerseRef;
import java.util.*;

/** Separate official same-surah sessions while retaining the existing review route.
 * No gap filling, no reordering and no automatic pedagogical validation.
 */
final class VoiceSegmentPlan {
    final int first,last;
    final List<VerseRef> verses;
    private VoiceSegmentPlan(int first,int last,List<VerseRef> route){
        this.first=first;this.last=last;
        verses=Collections.unmodifiableList(new ArrayList<>(route.subList(first,last+1)));
    }
    static VoiceSegmentPlan at(List<VerseRef> route,int first){
        if(first<0||first>=route.size())throw new IllegalArgumentException("Outside review route");
        int last=first;
        while(last+1<route.size()){
            VerseRef a=route.get(last),b=route.get(last+1);
            if(a.getSurah()!=b.getSurah()||b.getAyah()!=a.getAyah()+1)break;
            last++;
        }
        return new VoiceSegmentPlan(first,last,route);
    }
    /** Official page range: include consecutive Quran verses across surah boundaries,
     * but never cross a physical folio, fill a route gap or wrap the Quran. */
    static VoiceSegmentPlan atPage(List<VerseRef> route,int first,int page,
            java.util.function.ToIntFunction<VerseRef> folio){
        if(first<0||first>=route.size()||folio.applyAsInt(route.get(first))!=page)
            throw new IllegalArgumentException("Outside active page");
        int last=first;
        while(last+1<route.size()){
            VerseRef a=route.get(last),b=route.get(last+1);
            if(folio.applyAsInt(b)!=page||GeometryRepository.ordinal(b)!=GeometryRepository.ordinal(a)+1)break;
            last++;
        }
        return new VoiceSegmentPlan(first,last,route);
    }
    int next(List<VerseRef> route){return last+1<route.size()?last+1:-1;}
}
