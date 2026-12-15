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
        // Longest exact suffix ending at each reference word. Walk backwards
        // so each predecessor still belongs to the previous observed word.
        int[] suffixLengths = new int[reference.size()];
        for (int[] heard : observed) {
            int bestLength = 0, bestEnd = -1;
            boolean ambiguous = false;
            for (int at = reference.size() - 1; at >= 0; at--) {
                int length = Arrays.equals(reference.get(at), heard)
                    ? (at == 0 ? 1 : suffixLengths[at - 1] + 1)
                    : 0;
                suffixLengths[at] = length;
                if (length > bestLength) {
                    bestLength = length; bestEnd = at; ambiguous = false;
                } else if (length > 0 && length == bestLength) {
                    ambiguous = true;
                }
            }
            if (bestLength > 0 && !ambiguous)
                result.set(bestEnd - bestLength + 1, bestEnd + 1);
        }
        return result;
    }
}
