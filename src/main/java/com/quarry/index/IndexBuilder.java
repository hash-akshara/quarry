package com.quarry.index;

import com.quarry.data.Document;
import com.quarry.text.Tokenizer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Builds an {@link InvertedIndex} one document at a time.
 * <p>
 * For each document we count term frequencies in a small hash map, then append
 * one (docId, tf) pair to each term's growable posting buffer. Because doc ids
 * are handed out in increasing order, every posting list comes out already
 * sorted, so no sort is needed. Total cost is O(T) expected for T tokens.
 * <p>
 * Not thread-safe: use one builder per thread. A builder can build once.
 */
public final class IndexBuilder {

    private final Tokenizer tokenizer;
    private final List<String> externalIds = new ArrayList<>();
    private final Set<String> seenIds = new HashSet<>();
    private int[] docLengths = new int[1024];
    private final Map<String, GrowablePostings> postings = new HashMap<>();
    private boolean built;

    public IndexBuilder(Tokenizer tokenizer) {
        this.tokenizer = Objects.requireNonNull(tokenizer, "tokenizer");
    }

    /** Tokenizes and adds a document. Returns its internal id. */
    public int add(Document doc) {
        return addTerms(doc.id(), tokenizer.tokenize(doc.searchableText()));
    }

    /**
     * Adds a document whose terms were already produced by this builder's tokenizer.
     * A document with no terms is still added (length 0), so ids stay aligned with the corpus.
     */
    public int addTerms(String externalId, List<String> terms) {
        if (built) {
            throw new IllegalStateException("build() was already called");
        }
        Objects.requireNonNull(externalId, "externalId");
        Objects.requireNonNull(terms, "terms");
        if (!seenIds.add(externalId)) {
            throw new IllegalArgumentException("duplicate document id '" + externalId + "'");
        }
        int docId = externalIds.size();
        externalIds.add(externalId);
        if (docId == docLengths.length) {
            docLengths = Arrays.copyOf(docLengths, docLengths.length * 2);
        }
        docLengths[docId] = terms.size();

        Map<String, Integer> tf = new HashMap<>();
        for (String term : terms) {
            tf.merge(term, 1, Integer::sum);
        }
        for (Map.Entry<String, Integer> e : tf.entrySet()) {
            postings.computeIfAbsent(e.getKey(), k -> new GrowablePostings()).add(docId, e.getValue());
        }
        return docId;
    }

    public int size() {
        return externalIds.size();
    }

    public InvertedIndex build() {
        if (built) {
            throw new IllegalStateException("build() was already called");
        }
        built = true;
        Map<String, PostingList> frozen = new HashMap<>(postings.size() * 2);
        for (Map.Entry<String, GrowablePostings> e : postings.entrySet()) {
            frozen.put(e.getKey(), e.getValue().freeze());
        }
        postings.clear();
        return new InvertedIndex(tokenizer.signature(), externalIds,
                Arrays.copyOf(docLengths, externalIds.size()), frozen);
    }

    /** Amortized O(1) append buffer of (docId, tf) pairs. */
    private static final class GrowablePostings {
        private int[] docIds = new int[4];
        private int[] freqs = new int[4];
        private int size;

        void add(int docId, int freq) {
            if (size == docIds.length) {
                docIds = Arrays.copyOf(docIds, size * 2);
                freqs = Arrays.copyOf(freqs, size * 2);
            }
            docIds[size] = docId;
            freqs[size] = freq;
            size++;
        }

        PostingList freeze() {
            return new PostingList(Arrays.copyOf(docIds, size), Arrays.copyOf(freqs, size));
        }
    }
}
