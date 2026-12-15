package com.quarry.search;

import com.quarry.rank.Bm25Scorer;
import com.quarry.rank.ReciprocalRankFusion;
import com.quarry.rank.ScoredDoc;
import com.quarry.text.Tokenizer;
import com.quarry.vector.Embedder;
import com.quarry.vector.VectorSearch;

import java.util.List;
import java.util.Objects;

/**
 * The three retrieval modes over one corpus. Internal doc ids are shared by the
 * inverted index and the vector store, so results from both can be fused.
 * <p>
 * Hybrid takes the top {@code fusionDepth} from BM25 and from vector search and
 * fuses them with RRF (k = 60). Thread-safe if its parts are.
 */
public final class Retriever {

    public static final int DEFAULT_FUSION_DEPTH = 100;

    private final Tokenizer tokenizer;
    private final Bm25Scorer bm25;
    private final Embedder embedder;      // null when vector search is off
    private final VectorSearch vectors;   // null when vector search is off
    private final int fusionDepth;
    private final int rrfK;

    public Retriever(Tokenizer tokenizer, Bm25Scorer bm25, Embedder embedder, VectorSearch vectors,
                     int fusionDepth, int rrfK) {
        this.tokenizer = Objects.requireNonNull(tokenizer, "tokenizer");
        this.bm25 = Objects.requireNonNull(bm25, "bm25");
        if ((embedder == null) != (vectors == null)) {
            throw new IllegalArgumentException("embedder and vector search must both be set or both be null");
        }
        this.embedder = embedder;
        this.vectors = vectors;
        this.fusionDepth = fusionDepth;
        this.rrfK = rrfK;
    }

    public boolean vectorsEnabled() {
        return vectors != null;
    }

    public List<ScoredDoc> search(SearchMode mode, String query, int k) {
        return switch (mode) {
            case KEYWORD -> keyword(query, k);
            case VECTOR -> vector(query, k);
            case HYBRID -> ReciprocalRankFusion.fuse(
                    List.of(keyword(query, Math.max(k, fusionDepth)), vector(query, Math.max(k, fusionDepth))),
                    rrfK, k);
        };
    }

    public List<ScoredDoc> keyword(String query, int k) {
        return bm25.topK(tokenizer.tokenize(query), k);
    }

    public List<ScoredDoc> vector(String query, int k) {
        if (vectors == null) {
            throw new IllegalStateException("vector search is not enabled");
        }
        if (query == null || query.isBlank()) {
            return List.of();
        }
        return vectors.search(embedder.embed(query), k);
    }
}
