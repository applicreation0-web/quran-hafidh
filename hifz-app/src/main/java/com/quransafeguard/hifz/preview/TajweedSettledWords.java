package com.quransafeguard.hifz.preview;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Mechanical projection of the SDK decoded prefix, not a recognizer,
 * scorer or Quran aligner. Rebuild from every snapshot: the SDK may
 * replace settled tokens after a backend change. Never reveal a word
 * just because the expected text contains it.
 */
final class TajweedSettledWords {
    private TajweedSettledWords() {}

    static List<int[]> completed(int[] tokens, int settled, boolean finalChunk, int wordBar) {
        if (tokens == null || settled < 0 || settled > tokens.length ||
                wordBar < 0 || finalChunk && settled != tokens.length)
            throw new IllegalArgumentException("Invalid SDK decoded prefix");
        List<int[]> words = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < settled; i++) {
            if (tokens[i] == wordBar) {
                if (i > start) words.add(Arrays.copyOfRange(tokens, start, i));
                start = i + 1;
            }
        }
        // The last word has no trailing delimiter on a normal final chunk.
        if (finalChunk && settled > start)
            words.add(Arrays.copyOfRange(tokens, start, settled));
        return Collections.unmodifiableList(words);
    }
}
