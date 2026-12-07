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
    private String source(String name)throws Exception{
        java.nio.file.Path p=java.nio.file.Paths.get("src/main/java/com/quransafeguard/hifz/preview/"+name);
        if(!java.nio.file.Files.exists(p))p=java.nio.file.Paths.get("hifz-app").resolve(p);
        return java.nio.file.Files.readString(p);
    }
    @Test public void arabicPageAndVerseButtonsUseMatchingPhysicalGlyphs()throws Exception{
        String free=source("FreeMemActivity.java");
        String left="R.drawable.ic_ui_previous,getString(R.string.fragility_next),v->go(1)";
        String right="R.drawable.ic_ui_next,getString(R.string.fragility_previous),v->go(-1)";
        assertTrue(free.contains("nav.setLayoutDirection(View.LAYOUT_DIRECTION_LTR)"));
        assertTrue(free.contains(left));assertTrue(free.contains(right));
        assertTrue(free.indexOf(left)<free.indexOf(right));
        String reading=source("StudyReaderActivity.java");
        assertTrue(reading.contains("R.drawable.ic_ui_previous, getString(R.string.reading_next)"));
        assertTrue(reading.contains("R.drawable.ic_ui_next, getString(R.string.reading_previous)"));
        assertTrue(reading.contains("row.addView(next);\n        row.addView(previous);"));
        String tafsir=source("MapJalalaynDialog.java");
        assertTrue(tafsir.contains("R.drawable.ic_ui_previous,activity.getString(R.string.reading_next),v->move(1)"));
        assertTrue(tafsir.contains("R.drawable.ic_ui_next,activity.getString(R.string.reading_previous),v->move(-1)"));
    }
}
