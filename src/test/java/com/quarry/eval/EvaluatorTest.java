package com.quarry.eval;

import com.quarry.data.Query;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EvaluatorTest {

    private final Map<String, Query> queries = Map.of(
            "q1", new Query("q1", "first"),
            "q2", new Query("q2", "second"),
            "q3", new Query("q3", "unjudged"));
    private final Map<String, Map<String, Integer>> qrels = Map.of(
            "q1", Map.of("a", 1),
            "q2", Map.of("b", 1));

    @Test
    void averagesOverEveryJudgedQueryIncludingFailures() {
        Evaluator e = new Evaluator(queries, qrels);
        // q1 finds its document at rank 1, q2 finds nothing
        Evaluator.Report r = e.evaluate((text, k) -> text.equals("first") ? List.of("a") : List.of());
        assertEquals(2, r.numQueries());
        assertEquals(0.5, r.meanNdcg10(), 1e-12);
        assertEquals(0.5, r.meanRecall100(), 1e-12);
    }

    @Test
    void asksForDepth100() {
        new Evaluator(queries, qrels).evaluate((text, k) -> {
            assertEquals(100, k);
            return List.of();
        });
    }

    @Test
    void qrelsForUnknownQueryAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new Evaluator(Map.of(), Map.of("q9", Map.of("a", 1))));
    }

    @Test
    void noJudgedQueriesGivesZeroNotNaN() {
        Evaluator.Report r = new Evaluator(queries, Map.of()).evaluate((t, k) -> List.of());
        assertEquals(0, r.numQueries());
        assertEquals(0.0, r.meanNdcg10());
    }
}
