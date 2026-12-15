package com.quarry.rank;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ReciprocalRankFusionTest {

    private static List<ScoredDoc> ranking(int... docs) {
        return Arrays.stream(docs).mapToObj(d -> new ScoredDoc(d, 100.0 - d)).toList();
    }

    private static List<Integer> ids(List<ScoredDoc> r) {
        return r.stream().map(ScoredDoc::docId).toList();
    }

    @Test
    void scoresByHand() {
        // doc 1: ranks 1 and 2 -> 1/61 + 1/62; doc 2: rank 2 only -> 1/62; doc 3: rank 1 only -> 1/61
        List<ScoredDoc> fused = ReciprocalRankFusion.fuse(List.of(ranking(1, 2), ranking(3, 1)), 60, 10);
        assertEquals(List.of(1, 3, 2), ids(fused));
        assertEquals(1.0 / 61 + 1.0 / 62, fused.get(0).score(), 1e-12);
        assertEquals(1.0 / 61, fused.get(1).score(), 1e-12);
        assertEquals(1.0 / 62, fused.get(2).score(), 1e-12);
    }

    @Test
    void ignoresRawScores() {
        List<ScoredDoc> a = List.of(new ScoredDoc(1, 1e9), new ScoredDoc(2, 1e8));
        List<ScoredDoc> b = List.of(new ScoredDoc(2, 0.01), new ScoredDoc(1, 0.001));
        List<ScoredDoc> fused = ReciprocalRankFusion.fuse(List.of(a, b), 60, 10);
        assertEquals(fused.get(0).score(), fused.get(1).score(), 1e-15);
        assertEquals(List.of(1, 2), ids(fused)); // tie -> lower id first
    }

    @Test
    void singleRankingKeepsItsOrder() {
        assertEquals(List.of(5, 3, 9), ids(ReciprocalRankFusion.fuse(List.of(ranking(5, 3, 9)), 60, 10)));
    }

    @Test
    void emptyInputsGiveEmptyOutput() {
        assertEquals(List.of(), ReciprocalRankFusion.fuse(List.of(), 60, 10));
        assertEquals(List.of(), ReciprocalRankFusion.fuse(List.of(List.of(), List.of()), 60, 10));
    }

    @Test
    void oneEmptyRankingFallsBackToTheOther() {
        assertEquals(List.of(4, 2), ids(ReciprocalRankFusion.fuse(List.of(List.of(), ranking(4, 2)), 60, 10)));
    }

    @Test
    void topKCuts() {
        assertEquals(2, ReciprocalRankFusion.fuse(List.of(ranking(1, 2, 3, 4)), 60, 2).size());
    }

    @Test
    void negativeKIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> ReciprocalRankFusion.fuse(List.of(), -1, 10));
    }
}
