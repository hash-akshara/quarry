package com.quarry.rank;

import com.quarry.index.InvertedIndex;
import com.quarry.index.PostingList;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Okapi BM25, written from scratch over an {@link InvertedIndex}.
 * <pre>
 * score(q, d) = sum over distinct query terms t of
 *               qtf(t) * idf(t) * tf(t,d) * (k1 + 1) / (tf(t,d) + k1 * (1 - b + b * |d| / avgdl))
 *
 * idf(t) = ln(1 + (N - df(t) + 0.5) / (df(t) + 0.5))
 * </pre>
 * qtf(t) is how many times t occurs in the query, so "cell cell" weighs "cell"
 * twice, as a bag-of-words query does in Lucene/Anserini. The "1 +" inside the
 * log keeps idf positive even for terms in more than half the documents.
 * <p>
 * Scoring is term-at-a-time: for each query term, walk its posting list and
 * add to a per-document accumulator. Only documents containing at least one
 * query term are ever touched, so cost is O(sum of the query terms' posting
 * list lengths), not O(N). The length part of the denominator depends only on
 * the document, so it is precomputed once per document when the scorer is built.
 * <p>
 * Immutable and thread-safe; each call uses its own accumulator.
 */
public final class Bm25Scorer {

    private final InvertedIndex index;
    private final Bm25Params params;
    /** k1 * (1 - b + b * |d| / avgdl), per internal doc id. */
    private final double[] lengthNorm;

    public Bm25Scorer(InvertedIndex index, Bm25Params params) {
        this.index = Objects.requireNonNull(index, "index");
        this.params = Objects.requireNonNull(params, "params");
        int n = index.numDocs();
        double avgdl = index.avgDocLength();
        lengthNorm = new double[n];
        for (int d = 0; d < n; d++) {
            double relLen = avgdl > 0 ? index.docLength(d) / avgdl : 0.0;
            lengthNorm[d] = params.k1() * (1 - params.b() + params.b() * relLen);
        }
    }

    public Bm25Params params() {
        return params;
    }

    public InvertedIndex index() {
        return index;
    }

    /** idf as defined above. df must be in [0, N]. */
    public static double idf(int numDocs, int docFreq) {
        return Math.log(1 + (numDocs - docFreq + 0.5) / (docFreq + 0.5));
    }

    /**
     * Scores all matching documents and returns the top k, best first, ties by doc id.
     * Query terms must already be tokenized with the index's tokenizer. Terms that
     * are not in the index contribute nothing. An empty term list gives no results.
     */
    public List<ScoredDoc> topK(List<String> queryTerms, int k) {
        if (k < 0) {
            throw new IllegalArgumentException("k must be >= 0, got " + k);
        }
        Map<String, Integer> qtf = new LinkedHashMap<>();
        for (String t : queryTerms) {
            qtf.merge(t, 1, Integer::sum);
        }

        double[] acc = new double[index.numDocs()];
        boolean[] touched = new boolean[index.numDocs()];
        int[] touchedList = new int[16];
        int touchedCount = 0;

        double k1 = params.k1();
        int n = index.numDocs();
        for (Map.Entry<String, Integer> e : qtf.entrySet()) {
            PostingList postings = index.postings(e.getKey());
            if (postings.isEmpty()) {
                continue;
            }
            double weight = e.getValue() * idf(n, postings.size());
            for (int i = 0; i < postings.size(); i++) {
                int doc = postings.docId(i);
                int tf = postings.freq(i);
                acc[doc] += weight * tf * (k1 + 1) / (tf + lengthNorm[doc]);
                if (!touched[doc]) {
                    touched[doc] = true;
                    if (touchedCount == touchedList.length) {
                        touchedList = Arrays.copyOf(touchedList, touchedCount * 2);
                    }
                    touchedList[touchedCount++] = doc;
                }
            }
        }

        TopK heap = new TopK(k);
        for (int i = 0; i < touchedCount; i++) {
            int doc = touchedList[i];
            heap.offer(doc, acc[doc]);
        }
        return heap.drainSorted();
    }

    /** Score of one document for the query, for tests and explanations. O(query terms). */
    public double score(List<String> queryTerms, int docId) {
        Map<String, Integer> qtf = new LinkedHashMap<>();
        for (String t : queryTerms) {
            qtf.merge(t, 1, Integer::sum);
        }
        double k1 = params.k1();
        double total = 0;
        for (Map.Entry<String, Integer> e : qtf.entrySet()) {
            PostingList p = index.postings(e.getKey());
            for (int i = 0; i < p.size(); i++) {
                if (p.docId(i) == docId) {
                    int tf = p.freq(i);
                    total += e.getValue() * idf(index.numDocs(), p.size()) * tf * (k1 + 1) / (tf + lengthNorm[docId]);
                    break;
                }
            }
        }
        return total;
    }
}
