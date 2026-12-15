package com.quarry.eval;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Ranking metrics, defined the way trec_eval / pytrec_eval (used by BEIR) define them.
 * A document is relevant when its judged grade is > 0; unjudged documents count as 0.
 */
public final class Metrics {

    private Metrics() {
    }

    /**
     * nDCG@k = DCG@k / IDCG@k, with DCG@k = sum_{i=1..k} rel_i / log2(i + 1).
     * The gain is the grade itself (linear), as in trec_eval. IDCG is the DCG of
     * the judged relevant documents sorted by grade. Returns 0 if nothing is relevant.
     */
    public static double ndcgAtK(List<String> ranked, Map<String, Integer> judgements, int k) {
        double dcg = 0;
        int limit = Math.min(k, ranked.size());
        for (int i = 0; i < limit; i++) {
            int rel = Math.max(0, judgements.getOrDefault(ranked.get(i), 0));
            if (rel > 0) {
                dcg += rel / log2(i + 2);
            }
        }
        List<Integer> ideal = new ArrayList<>();
        for (int g : judgements.values()) {
            if (g > 0) {
                ideal.add(g);
            }
        }
        ideal.sort((a, b) -> Integer.compare(b, a));
        double idcg = 0;
        for (int i = 0; i < Math.min(k, ideal.size()); i++) {
            idcg += ideal.get(i) / log2(i + 2);
        }
        return idcg == 0 ? 0.0 : dcg / idcg;
    }

    /** Recall@k = (relevant documents in the top k) / (all relevant documents). 0 if none are relevant. */
    public static double recallAtK(List<String> ranked, Map<String, Integer> judgements, int k) {
        long relevant = judgements.values().stream().filter(g -> g > 0).count();
        if (relevant == 0) {
            return 0.0;
        }
        int found = 0;
        int limit = Math.min(k, ranked.size());
        for (int i = 0; i < limit; i++) {
            if (judgements.getOrDefault(ranked.get(i), 0) > 0) {
                found++;
            }
        }
        return (double) found / relevant;
    }

    private static double log2(double x) {
        return Math.log(x) / Math.log(2);
    }
}
