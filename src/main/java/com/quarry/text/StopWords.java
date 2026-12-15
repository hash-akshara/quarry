package com.quarry.text;

import java.util.Set;

/** Stop word lists. */
public final class StopWords {

    /**
     * The 33-word English list used by Lucene's EnglishAnalyzer (and so by the
     * Anserini BM25 baselines that BEIR reports). A short list removes the most
     * frequent function words without throwing away content words. Note that
     * "not" and "no" are on it; we keep them to match the baseline we compare
     * against, even though negation can matter for scientific claims.
     */
    public static final Set<String> ENGLISH = Set.of(
            "a", "an", "and", "are", "as", "at", "be", "but", "by",
            "for", "if", "in", "into", "is", "it",
            "no", "not", "of", "on", "or", "such",
            "that", "the", "their", "then", "there", "these",
            "they", "this", "to", "was", "will", "with");

    private StopWords() {
    }
}
