package com.quransafeguard.hifz.preview;

import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

/**
 * Display coordinate lookup, not acoustic scoring. References and observed
 * completed words contain the official SDK token IDs. Never fill a gap,
 * infer a fault, change a threshold, or search a different folio.
 *
 * Each observed word is located by its longest exact contiguous suffix
 * within this folio. Ambiguity stays unresolved. Rebuild the projection
 * when the SDK replaces its decoded prefix.
 */
final class TajweedExactWordLocation {
    private TajweedExactWordLocation() {}

    static BitSet visible(List<int[]> reference, List<int[]> observed) {
        BitSet result = new BitSet(reference.size());
        for (int end = 0; end < observed.size(); end++) {
            int bestLength = 0, bestEnd = -1;
            boolean ambiguous = false;
            for (int at = 0; at < reference.size(); at++) {
                int length = 0;
                while (at-length >= 0 && end-length >= 0 &&
                        Arrays.equals(reference.get(at-length), observed.get(end-length)))
                    length++;
                if (length > bestLength) {
                    bestLength = length; bestEnd = at; ambiguous = false;
                } else if (length > 0 && length == bestLength) {
                    ambiguous = true;
                }
            }
            if (bestLength > 0 && !ambiguous)
                result.set(bestEnd-bestLength+1, bestEnd+1);
        }
        return result;
    }
}
