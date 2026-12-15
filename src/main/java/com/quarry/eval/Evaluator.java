package com.quarry.eval;

import com.quarry.data.Query;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;

/**
 * Runs every judged query through a retrieval function and averages the metrics.
 * Every query in the qrels is evaluated, including ones that retrieve nothing
 * (they score 0), so a retrieval bug can never improve the mean by dropping queries.
 */
public final class Evaluator {

    /** Per-query metrics. */
    public record QueryResult(String queryId, double ndcg10, double recall100, int numRelevant, int numRetrieved) {
    }

    /** Means over all judged queries plus the per-query rows. */
    public record Report(int numQueries, double meanNdcg10, double meanRecall100, List<QueryResult> perQuery) {
    }

    private final Map<String, Query> queries;
    private final Map<String, Map<String, Integer>> qrels;

    public Evaluator(Map<String, Query> queries, Map<String, Map<String, Integer>> qrels) {
        this.queries = Objects.requireNonNull(queries, "queries");
        this.qrels = Objects.requireNonNull(qrels, "qrels");
        for (String qid : qrels.keySet()) {
            if (!queries.containsKey(qid)) {
                throw new IllegalArgumentException("qrels mention query '" + qid + "' that is not in the queries file");
            }
        }
    }

    /**
     * @param retrieve (query text, depth) -> ranked dataset doc ids, best first
     */
    public Report evaluate(BiFunction<String, Integer, List<String>> retrieve) {
        List<QueryResult> rows = new ArrayList<>(qrels.size());
        double sumNdcg = 0;
        double sumRecall = 0;
        for (Map.Entry<String, Map<String, Integer>> e : qrels.entrySet()) {
            Query q = queries.get(e.getKey());
            List<String> ranked = retrieve.apply(q.text(), 100);
            double ndcg = Metrics.ndcgAtK(ranked, e.getValue(), 10);
            double recall = Metrics.recallAtK(ranked, e.getValue(), 100);
            int numRel = (int) e.getValue().values().stream().filter(g -> g > 0).count();
            rows.add(new QueryResult(q.id(), ndcg, recall, numRel, ranked.size()));
            sumNdcg += ndcg;
            sumRecall += recall;
        }
        int n = rows.size();
        return new Report(n, n == 0 ? 0 : sumNdcg / n, n == 0 ? 0 : sumRecall / n, rows);
    }
}
