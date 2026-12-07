package com.quransafeguard.hifz.preview;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.Word;

public final class VoiceWordScopeTest {
    private static WordGeometryRepository.WordBox box(String key,double x,double y){
        return new WordGeometryRepository.WordBox(key,x,y,x+10,y+10);
    }
    private Map<Integer,List<WordGeometryRepository.WordBox>> pages(){
        Map<Integer,List<WordGeometryRepository.WordBox>> p=new LinkedHashMap<>();
        // Deliberately insert page 3 before page 2. A line wrap increases x.
        p.put(3,Arrays.asList(box("2:6:1",290,10),box("2:6:2",230,10)));
        p.put(2,Arrays.asList(box("2:5:1",280,450),box("2:5:2",25,450),box("2:5:3",280,470)));
        return p;
    }
    @Test public void canonicalOrderAcrossLineAndPageNeverUsesX() throws Exception{
        VoiceWordScope scope=VoiceWordScope.freeze(pages(),Arrays.asList("2:5:1","2:5:2","2:5:3","2:6:1","2:6:2"));
        assertEquals(0,scope.indexOf(new Word(2,2,5,1)));
        assertEquals(2,scope.indexOf(new Word(2,2,5,3)));
        assertEquals(3,scope.indexOf(new Word(3,2,6,1)));
        assertEquals(280.0,scope.visibleBoxes(2,scope.words()).getJSONArray(0).getDouble(0),0.0);
        assertEquals(25.0,scope.visibleBoxes(2,scope.words()).getJSONArray(1).getDouble(0),0.0);
        assertEquals(280.0,scope.visibleBoxes(2,scope.words()).getJSONArray(2).getDouble(0),0.0);
        assertEquals(2,scope.visibleBoxes(3,scope.words()).length());
    }
    @Test public void scopeRestrictsPartialPageAndNeverRevealsExcludedWord(){
        VoiceWordScope scope=VoiceWordScope.freeze(pages(),Arrays.asList("2:5:2","2:5:3"));
        assertNull(scope.resolve(2,5,1));
        assertEquals(2,scope.visibleBoxes(2,scope.words()).length());
        assertEquals(0,scope.visibleBoxes(3,scope.words()).length());
    }
    @Test(expected=IllegalArgumentException.class) public void skippedWordNotSilentlyIncluded(){
        VoiceWordScope.freeze(pages(),Arrays.asList("2:5:1","2:5:3"));
    }
    @Test(expected=IllegalArgumentException.class) public void missingGeometryRejected(){
        VoiceWordScope.freeze(pages(),Arrays.asList("2:5:1","2:5:9"));
    }
}
