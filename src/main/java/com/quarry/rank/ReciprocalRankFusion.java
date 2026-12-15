package com.quarry.rank;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reciprocal rank fusion (Cormack, Clarke and Büttcher, 2009).
 * <pre>
 *   fused(d) = sum over rankings r that contain d of 1 / (k + rank_r(d))     (rank starts at 1)
 * </pre>
 * Only ranks are used, never raw scores, so BM25 scores (unbounded) and cosine
 * similarities (-1..1) can be combined without normalizing either. k dampens
 * the advantage of the very top ranks; 60 is the value from the paper.
 * Results are ordered by fused score, ties by lower doc id.
 */
public final class ReciprocalRankFusion {

    public static final int DEFAULT_K = 60;

    private ReciprocalRankFusion() {
    }

    public static List<ScoredDoc> fuse(List<List<ScoredDoc>> rankings, int k, int topK) {
        if (k < 0) {
            throw new IllegalArgumentException("k must be >= 0, got " + k);
        }
        Map<Integer, Double> fused = new HashMap<>();
        for (List<ScoredDoc> ranking : rankings) {
            for (int i = 0; i < ranking.size(); i++) {
                fused.merge(ranking.get(i).docId(), 1.0 / (k + i + 1), Double::sum);
            }
        }
        TopK top = new TopK(topK);
        fused.forEach(top::offer);
        return top.drainSorted();
    }
}
