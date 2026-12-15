package com.quarry.index;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable inverted index: term -> {@link PostingList} of (doc id, term frequency),
 * plus the per-document statistics BM25 needs (document lengths, average length).
 * <p>
 * Documents get dense internal ids 0..N-1 in the order they were added, so
 * per-document data lives in plain arrays indexed by that id. The dataset's own
 * string ids are kept for display and evaluation.
 * <p>
 * Safe to share between threads once built.
 */
public final class InvertedIndex {

    private final String analyzerSignature;
    private final List<String> externalIds;
    private final Map<String, Integer> internalIds;
    private final int[] docLengths;
    private final long totalTokens;
    private final Map<String, PostingList> postings;

    InvertedIndex(String analyzerSignature, List<String> externalIds, int[] docLengths,
                  Map<String, PostingList> postings) {
        this.analyzerSignature = Objects.requireNonNull(analyzerSignature, "analyzerSignature");
        this.externalIds = List.copyOf(externalIds);
        if (docLengths.length != externalIds.size()) {
            throw new IllegalArgumentException("docLengths and externalIds differ in length");
        }
        this.docLengths = docLengths;
        Map<String, Integer> ids = new HashMap<>(externalIds.size() * 2);
        for (int i = 0; i < externalIds.size(); i++) {
            if (ids.put(externalIds.get(i), i) != null) {
                throw new IllegalArgumentException("duplicate document id '" + externalIds.get(i) + "'");
            }
        }
        this.internalIds = Collections.unmodifiableMap(ids);
        long total = 0;
        for (int len : docLengths) {
            total += len;
        }
        this.totalTokens = total;
        this.postings = Collections.unmodifiableMap(postings);
    }

    /** The tokenizer this index was built with; queries must use the same one. */
    public String analyzerSignature() {
        return analyzerSignature;
    }

    public int numDocs() {
        return docLengths.length;
    }

    /** Number of distinct terms. */
    public int vocabularySize() {
        return postings.size();
    }

    /** Sum of all document lengths, in tokens. */
    public long totalTokens() {
        return totalTokens;
    }

    /** Total number of (term, doc) pairs across all posting lists. */
    public long totalPostings() {
        long n = 0;
        for (PostingList p : postings.values()) {
            n += p.size();
        }
        return n;
    }

    /** Average document length in tokens; 0 for an empty index. */
    public double avgDocLength() {
        return docLengths.length == 0 ? 0.0 : (double) totalTokens / docLengths.length;
    }

    /** Postings for an already-normalized term; never null. O(1) expected. */
    public PostingList postings(String term) {
        return postings.getOrDefault(term, PostingList.EMPTY);
    }

    /** Number of documents that contain the term. */
    public int docFreq(String term) {
        return postings(term).size();
    }

    /** Length (in tokens, after stop word removal) of the document with this internal id. */
    public int docLength(int docId) {
        return docLengths[docId];
    }

    /** The dataset's id for an internal doc id. */
    public String externalId(int docId) {
        return externalIds.get(docId);
    }

    /** Internal id for a dataset id, or -1 if absent. */
    public int internalId(String externalId) {
        Integer id = internalIds.get(externalId);
        return id == null ? -1 : id;
    }

    public Set<String> terms() {
        return postings.keySet();
    }

    // Package-private raw access for IndexIO.
    List<String> externalIds() {
        return externalIds;
    }

    int[] docLengthsArray() {
        return docLengths;
    }

    Map<String, PostingList> postingsMap() {
        return postings;
    }
}
