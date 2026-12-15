package com.quransafeguard.hifz.preview;

import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.Test;
import static org.junit.Assert.*;

public class TajweedExactWordLocationTest {
    private static List<int[]> words(int... ids) {
        return Arrays.stream(ids).mapToObj(id -> new int[]{id}).collect(Collectors.toList());
    }
    private static BitSet at(int... positions) {
        BitSet b = new BitSet();
        for (int p : positions) b.set(p);
        return b;
    }
    @Test public void exactWordsOnlyNoGapFilling() {
        assertEquals(at(0,2),TajweedExactWordLocation.visible(words(3,4,5),words(3,5)));
        assertEquals(at(0),TajweedExactWordLocation.visible(words(3,4,5),words(3,9)));
    }
    @Test public void localRepetitionDoesNotRevealUnheardTail() {
        assertEquals(at(0,1,2),TajweedExactWordLocation.visible(words(3,4,5,6),words(3,4,5,3,4)));
        assertEquals(at(0,1,2,3),TajweedExactWordLocation.visible(words(3,4,5,6),words(3,4,5,3,4,5,6)));
    }
    @Test public void repeatedWordWaitsForUnambiguousContext() {
        assertEquals(at(),TajweedExactWordLocation.visible(words(3,4,3,5),words(3)));
        assertEquals(at(0,1),TajweedExactWordLocation.visible(words(3,4,3,5),words(3,4)));
    }
    @Test public void repeatedPassageWaitsForDistinguishingWord() {
        assertEquals(at(),TajweedExactWordLocation.visible(words(3,4,5,3,4,6),words(3,4)));
        assertEquals(at(3,4,5),TajweedExactWordLocation.visible(words(3,4,5,3,4,6),words(3,4,6)));
    }
    @Test public void revisedSnapshotWithdrawsOldDisplayEvidence() {
        assertEquals(at(0,1),TajweedExactWordLocation.visible(words(3,4,5),words(3,4)));
        assertEquals(at(0),TajweedExactWordLocation.visible(words(3,4,5),words(3,9)));
    }
}
