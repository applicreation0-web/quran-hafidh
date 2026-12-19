package com.quransafeguard.hifz.preview;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/** A navigation stop is one word, not one diagnostic. */
final class ReviewWordNavigation {
    private ReviewWordNavigation() {}
    static <T,K> List<T> stops(List<T> values, Predicate<T> included, Function<T,K> word,
            Comparator<T> order) {
        List<T> filtered = new ArrayList<>();
        for (T value : values) if (included.test(value)) filtered.add(value);
        filtered.sort(order);
        HashSet<K> seen = new HashSet<>();
        filtered.removeIf(value -> !seen.add(word.apply(value)));
        return filtered;
    }
    static int step(int current, int direction, int count) {
        if (direction != -1 && direction != 1) throw new IllegalArgumentException("Direction");
        int next = current + direction;
        return next >= 0 && next < count ? next : -1;
    }
}
