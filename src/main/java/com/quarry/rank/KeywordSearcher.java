package com.quarry.rank;

import com.quarry.data.Document;
import com.quarry.text.Tokenizer;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Text query in, ranked hits out: tokenizes the query with the index's tokenizer,
 * scores with BM25 and keeps the top k. Thread-safe.
 */
public final class KeywordSearcher {

    private final Tokenizer tokenizer;
    private final Bm25Scorer scorer;
    private final List<Document> docs;

    /**
     * @param docs the corpus in the same order it was indexed, so docs.get(internalId)
     *             is that document; used only to show titles
     */
    public KeywordSearcher(Tokenizer tokenizer, Bm25Scorer scorer, List<Document> docs) {
        this.tokenizer = Objects.requireNonNull(tokenizer, "tokenizer");
        this.scorer = Objects.requireNonNull(scorer, "scorer");
        this.docs = List.copyOf(docs);
        if (!tokenizer.signature().equals(scorer.index().analyzerSignature())) {
            throw new IllegalArgumentException("tokenizer does not match the one the index was built with");
        }
        if (docs.size() != scorer.index().numDocs()) {
            throw new IllegalArgumentException("corpus has " + docs.size() + " docs but index has "
                    + scorer.index().numDocs());
        }
        for (int i = 0; i < docs.size(); i++) {
            if (!docs.get(i).id().equals(scorer.index().externalId(i))) {
                throw new IllegalArgumentException("corpus order differs from index order at position " + i);
            }
        }
    }

    public SearchResponse search(String query, int k) {
        long start = System.nanoTime();
        List<ScoredDoc> top = scorer.topK(tokenizer.tokenize(query), k);
        long took = System.nanoTime() - start;
        List<SearchHit> hits = new ArrayList<>(top.size());
        for (int i = 0; i < top.size(); i++) {
            Document d = docs.get(top.get(i).docId());
            hits.add(new SearchHit(i + 1, d.id(), d.title(), top.get(i).score()));
        }
        return new SearchResponse(query, hits, took);
    }

    /** Ranked dataset ids only, for evaluation. */
    public List<String> rankedIds(String query, int k) {
        List<ScoredDoc> top = scorer.topK(tokenizer.tokenize(query), k);
        List<String> ids = new ArrayList<>(top.size());
        for (ScoredDoc s : top) {
            ids.add(scorer.index().externalId(s.docId()));
        }
        return ids;
    }
}
