package com.quransafeguard.hifz.preview;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class TajweedSettledWordsTest {
    @Test public void tentativeBoundaryDoesNotCompleteWord() {
        assertTrue(TajweedSettledWords.completed(new int[]{3,4,1,5},2,false,1).isEmpty());
        List<int[]> words=TajweedSettledWords.completed(new int[]{3,4,1,5},3,false,1);
        assertEquals(1,words.size());assertArrayEquals(new int[]{3,4},words.get(0));
    }
    @Test public void finalWordWithoutTrailingBoundaryIsIncluded() {
        List<int[]> words=TajweedSettledWords.completed(new int[]{3,4,1,5},4,true,1);
        assertEquals(2,words.size());assertArrayEquals(new int[]{5},words.get(1));
    }
    @Test public void replacedSnapshotCannotRetainStaleWord() {
        int[] first={3,4,1};int[] replaced={6,4,1};
        assertArrayEquals(new int[]{3,4},TajweedSettledWords.completed(first,3,false,1).get(0));
        assertArrayEquals(new int[]{6,4},TajweedSettledWords.completed(replaced,3,false,1).get(0));
    }
    @Test public void emptyAndRepeatedBoundariesAreNotWords() {
        assertTrue(TajweedSettledWords.completed(new int[]{1,1},2,true,1).isEmpty());
        assertTrue(TajweedSettledWords.completed(new int[0],0,true,1).isEmpty());
    }
    @Test(expected=IllegalArgumentException.class) public void invalidFinalTailRejected() {
        TajweedSettledWords.completed(new int[]{3,1,4},2,true,1);
    }
}
