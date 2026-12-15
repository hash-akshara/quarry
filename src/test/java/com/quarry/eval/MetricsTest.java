package com.quarry.eval;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MetricsTest {

    private static final double EPS = 1e-9;
    private static double log2(double x) {
        return Math.log(x) / Math.log(2);
    }

    @Test
    void perfectRankingHasNdcgOne() {
        assertEquals(1.0, Metrics.ndcgAtK(List.of("a", "b", "x"), Map.of("a", 1, "b", 1), 10), EPS);
    }

    @Test
    void ndcgByHand() {
        // relevant: a, b. Ranked: x a y b  -> DCG = 1/log2(3) + 1/log2(5); IDCG = 1 + 1/log2(3)
        double expected = (1 / log2(3) + 1 / log2(5)) / (1 + 1 / log2(3));
        assertEquals(expected, Metrics.ndcgAtK(List.of("x", "a", "y", "b"), Map.of("a", 1, "b", 1), 10), EPS);
    }

    @Test
    void gradedGainIsLinear() {
        // grades a=2, b=1, ranked b a -> DCG = 1 + 2/log2(3), IDCG = 2 + 1/log2(3)
        double expected = (1 + 2 / log2(3)) / (2 + 1 / log2(3));
        assertEquals(expected, Metrics.ndcgAtK(List.of("b", "a"), Map.of("a", 2, "b", 1), 10), EPS);
    }

    @Test
    void ndcgIgnoresResultsPastK() {
        assertEquals(0.0, Metrics.ndcgAtK(List.of("x", "y", "a"), Map.of("a", 1), 2), EPS);
    }

    @Test
    void idealIsCutAtKToo() {
        // 3 relevant, k=1, first result relevant -> 1.0, not 1/3
        assertEquals(1.0, Metrics.ndcgAtK(List.of("a"), Map.of("a", 1, "b", 1, "c", 1), 1), EPS);
    }

    @Test
    void zeroGradeJudgementsAreNotRelevant() {
        assertEquals(0.0, Metrics.ndcgAtK(List.of("z"), Map.of("z", 0, "a", 1), 10), EPS);
        assertEquals(0.5, Metrics.recallAtK(List.of("z", "a"), Map.of("z", 0, "a", 1, "b", 1), 100), EPS);
    }

    @Test
    void emptyRankingScoresZero() {
        assertEquals(0.0, Metrics.ndcgAtK(List.of(), Map.of("a", 1), 10), EPS);
        assertEquals(0.0, Metrics.recallAtK(List.of(), Map.of("a", 1), 100), EPS);
    }

    @Test
    void noRelevantDocumentsScoresZeroNotNaN() {
        assertEquals(0.0, Metrics.ndcgAtK(List.of("a"), Map.of(), 10), EPS);
        assertEquals(0.0, Metrics.recallAtK(List.of("a"), Map.of("a", 0), 100), EPS);
    }

    @Test
    void recallByHand() {
        assertEquals(2.0 / 3, Metrics.recallAtK(List.of("a", "x", "c"), Map.of("a", 1, "b", 1, "c", 1), 100), EPS);
        assertEquals(1.0 / 3, Metrics.recallAtK(List.of("a", "x", "c"), Map.of("a", 1, "b", 1, "c", 1), 2), EPS);
    }
}
