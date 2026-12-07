package com.quransafeguard.hifz.preview;

import org.junit.Test;
import static org.junit.Assert.*;

public final class MushafNavigationPolicyTest {
    @Test public void arabicBookSwipesAreNotWesternSwipes(){
        assertEquals(1,MushafNavigationPolicy.swipeDelta(100,0,60));
        assertEquals(-1,MushafNavigationPolicy.swipeDelta(-100,0,60));
        assertEquals(0,MushafNavigationPolicy.swipeDelta(100,100,60));
        assertEquals(0,MushafNavigationPolicy.swipeDelta(59,0,60));
    }
    @Test public void canonicalNumbersAndBothMushafEnds(){
        for(int page=1;page<=604;page++){
            assertEquals(Math.min(604,page+1),MushafNavigationPolicy.boundedPage(page,1,1,604));
            assertEquals(Math.max(1,page-1),MushafNavigationPolicy.boundedPage(page,-1,1,604));
        }
        assertEquals(22,MushafNavigationPolicy.boundedPage(21,1,17,22));
        assertEquals(22,MushafNavigationPolicy.boundedPage(22,1,17,22));
        assertEquals(17,MushafNavigationPolicy.boundedPage(17,-1,17,22));
    }
}
