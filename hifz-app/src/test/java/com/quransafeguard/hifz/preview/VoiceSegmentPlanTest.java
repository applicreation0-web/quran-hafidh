package com.quransafeguard.hifz.preview;
import com.quransafeguard.hifz.core.VerseRef;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
public final class VoiceSegmentPlanTest{
    @Test public void keepsTwoSurahsOnSamePageAndRouteGaps(){
        List<VerseRef> r=Arrays.asList(new VerseRef(112,3),new VerseRef(112,4),new VerseRef(113,1),new VerseRef(113,2),new VerseRef(113,5),new VerseRef(114,1));
        VoiceSegmentPlan a=VoiceSegmentPlan.at(r,0);assertEquals(1,a.last);assertEquals(2,a.next(r));
        VoiceSegmentPlan b=VoiceSegmentPlan.at(r,a.next(r));assertEquals(3,b.last);assertEquals(4,b.next(r));
        VoiceSegmentPlan c=VoiceSegmentPlan.at(r,b.next(r));assertEquals(4,c.last);assertEquals(5,c.next(r));
        assertEquals(-1,VoiceSegmentPlan.at(r,5).next(r));
    }
    @Test public void physicalPageRangeIncludesSurahTransitionsButNotOtherPagesOrGaps()throws Exception{
        java.nio.file.Path p=java.nio.file.Path.of("app/src/main/assets/reader109/geometry.json");
        if(!java.nio.file.Files.isRegularFile(p))p=java.nio.file.Path.of("..").resolve(p);
        GeometryRepository geometry=GeometryRepository.fromJson(java.nio.file.Files.readString(p));
        List<VerseRef> route=geometry.allVersesInOrder();
        int multi=0,first=0;
        for(int page=1;page<=604;page++){
            VoiceSegmentPlan range=VoiceSegmentPlan.atPage(route,first,page,geometry::pageForVerse);
            List<VerseRef> expected=ActiveVoicePassage.completeVerses(geometry,geometry.lineIdsOnPage(page));
            assertEquals("Native physical page "+page,expected,range.verses);
            if(range.verses.stream().map(VerseRef::getSurah).distinct().count()>1)multi++;
            first=range.last+1;
        }
        assertEquals(6236,first);assertEquals(54,multi);
        List<VerseRef> gap=Arrays.asList(new VerseRef(113,1),new VerseRef(113,3));
        assertEquals(0,VoiceSegmentPlan.atPage(gap,0,604,geometry::pageForVerse).last);
    }
    @Test public void circularRouteDoesNotReverseOrFillMissingVerses(){
        List<VerseRef> r=Arrays.asList(new VerseRef(114,5),new VerseRef(114,6),new VerseRef(49,1));
        VoiceSegmentPlan a=VoiceSegmentPlan.at(r,0);assertEquals(2,a.next(r));assertEquals(new VerseRef(49,1),VoiceSegmentPlan.at(r,2).verses.get(0));
    }
    @Test public void physicalPageScopesNeverClaimPartialBoundaryVerses()throws Exception{
        java.nio.file.Path p=java.nio.file.Path.of("app/src/main/assets/reader109/geometry.json");
        if(!java.nio.file.Files.isRegularFile(p))p=java.nio.file.Path.of("..").resolve(p);
        GeometryRepository geometry=GeometryRepository.fromJson(java.nio.file.Files.readString(p));
        int partial=0,complete=0;
        for(int page=1;page<=604;page++){
            List<String> lines=geometry.lineIdsOnPage(page);
            List<VerseRef> touching=geometry.versesOnLines(lines);
            List<VerseRef> exact=ActiveVoicePassage.completeVerses(geometry,lines);
            for(VerseRef verse:touching){
                boolean onPage=geometry.line(geometry.firstLineIndex(verse)).page==page
                    &&geometry.line(geometry.lastLineIndex(verse)).page==page;
                assertEquals("Physical verse ownership "+verse+" page "+page,onPage,exact.contains(verse));
                if(onPage)complete++;else partial++;
            }
        }
        // Canonical QCF folios in this fixture end at verse boundaries. Do not
        // require invented cross-page verses. Real five-line lesson boundaries,
        // however, can cut a verse; exercise those separately.
        assertEquals("Physical QCF page must never cut an ayah",0,partial);
        assertEquals(6236,complete);
        int cut=0;
        for(int i=0;i<geometry.lineCount();i++){
            GeometryRepository.LineMeta line=geometry.line(i);
            if(line.verses.isEmpty())continue;
            List<String> owned=Collections.singletonList(line.id);
            List<VerseRef> exact=ActiveVoicePassage.completeVerses(geometry,owned);
            for(VerseRef verse:line.verses){
                boolean fullyOwned=geometry.firstLineIndex(verse)==i&&geometry.lastLineIndex(verse)==i;
                assertEquals("Single-line verse ownership "+verse,fullyOwned,exact.contains(verse));
                if(!fullyOwned)cut++;
            }
            if(cut>0)break;
        }
        assertTrue("Exercise real partial lesson boundary",cut>0);
    }
}
