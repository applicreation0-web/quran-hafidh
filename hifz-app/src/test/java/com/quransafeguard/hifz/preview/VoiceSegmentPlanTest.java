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
    @Test public void circularRouteDoesNotReverseOrFillMissingVerses(){
        List<VerseRef> r=Arrays.asList(new VerseRef(114,5),new VerseRef(114,6),new VerseRef(49,1));
        VoiceSegmentPlan a=VoiceSegmentPlan.at(r,0);assertEquals(2,a.next(r));assertEquals(new VerseRef(49,1),VoiceSegmentPlan.at(r,2).verses.get(0));
    }
}
