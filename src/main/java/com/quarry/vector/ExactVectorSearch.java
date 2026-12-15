package com.quarry.vector;

import com.quarry.rank.ScoredDoc;
import com.quarry.rank.TopK;

import java.util.List;
import java.util.Objects;

/**
 * Brute-force nearest neighbours: cosine similarity (a dot product, since all
 * vectors are unit length) against every stored vector, best k kept in a
 * bounded heap. O(N * d) per query; exact, so it is the ground truth for HNSW.
 */
public final class ExactVectorSearch implements VectorSearch {

    private final VectorStore store;

    public ExactVectorSearch(VectorStore store) {
        this.store = Objects.requireNonNull(store, "store");
    }

    @Override
    public List<ScoredDoc> search(float[] query, int k) {
        if (query.length != store.dimension()) {
            throw new IllegalArgumentException("query has dimension " + query.length + ", store has " + store.dimension());
        }
        TopK top = new TopK(k);
        for (int i = 0; i < store.size(); i++) {
            top.offer(i, store.dot(query, i));
        }
        return top.drainSorted();
    }
}
