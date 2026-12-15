package com.quarry.rank;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TopKTest {

    private static final Comparator<ScoredDoc> RANK =
            (a, b) -> ScoredDoc.compareByRank(a.docId(), a.score(), b.docId(), b.score());

    /** Reference answer: sort everything, take the first k. */
    private static List<ScoredDoc> fullSort(List<ScoredDoc> all, int k) {
        List<ScoredDoc> copy = new ArrayList<>(all);
        copy.sort(RANK);
        return copy.subList(0, Math.min(k, copy.size()));
    }

    private static List<ScoredDoc> heap(List<ScoredDoc> all, int k) {
        TopK top = new TopK(k);
        for (ScoredDoc d : all) {
            top.offer(d.docId(), d.score());
        }
        return top.drainSorted();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 10, 100, 999, 1000, 5000})
    void equalsFullSortOnRandomInput(int k) {
        Random rnd = new Random(k);
        for (int trial = 0; trial < 50; trial++) {
            int n = rnd.nextInt(1000);
            List<ScoredDoc> all = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                all.add(new ScoredDoc(i, rnd.nextDouble() * 10));
            }
            Collections.shuffle(all, rnd);
            assertEquals(fullSort(all, k), heap(all, k), "n=" + n + " k=" + k);
        }
    }

    @Test
    void equalsFullSortWithManyTies() {
        Random rnd = new Random(7);
        for (int trial = 0; trial < 200; trial++) {
            List<ScoredDoc> all = new ArrayList<>();
            for (int i = 0; i < 300; i++) {
                all.add(new ScoredDoc(i, rnd.nextInt(4))); // only 4 distinct scores
            }
            Collections.shuffle(all, rnd);
            int k = 1 + rnd.nextInt(50);
            assertEquals(fullSort(all, k), heap(all, k));
        }
    }

    @Test
    void resultDoesNotDependOnInsertionOrder() {
        List<ScoredDoc> all = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            all.add(new ScoredDoc(i, i % 5));
        }
        List<ScoredDoc> expected = heap(all, 10);
        Random rnd = new Random(1);
        for (int t = 0; t < 20; t++) {
            Collections.shuffle(all, rnd);
            assertEquals(expected, heap(all, 10));
        }
    }

    @Test
    void kLargerThanInputReturnsAllSorted() {
        List<ScoredDoc> all = List.of(new ScoredDoc(5, 1.0), new ScoredDoc(3, 2.0), new ScoredDoc(4, 2.0));
        assertEquals(List.of(new ScoredDoc(3, 2.0), new ScoredDoc(4, 2.0), new ScoredDoc(5, 1.0)), heap(all, 10));
    }

    @Test
    void emptyInputGivesEmptyResult() {
        assertEquals(List.of(), heap(List.of(), 10));
    }

    @Test
    void kZeroKeepsNothing() {
        assertEquals(List.of(), heap(List.of(new ScoredDoc(1, 1.0)), 0));
    }

    @Test
    void negativeAndInfiniteScoresAreOrdered() {
        List<ScoredDoc> all = List.of(new ScoredDoc(0, -1.0), new ScoredDoc(1, Double.POSITIVE_INFINITY),
                new ScoredDoc(2, Double.NEGATIVE_INFINITY), new ScoredDoc(3, 0.0));
        assertEquals(List.of(1, 3, 0), heap(all, 3).stream().map(ScoredDoc::docId).toList());
    }

    @Test
    void negativeKAndNanScoresAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new TopK(-1));
        TopK top = new TopK(3);
        assertThrows(IllegalArgumentException.class, () -> top.offer(1, Double.NaN));
    }

    @Test
    void sizeNeverExceedsK() {
        TopK top = new TopK(3);
        for (int i = 0; i < 100; i++) {
            top.offer(i, i);
            assertEquals(Math.min(i + 1, 3), top.size());
        }
    }
}
