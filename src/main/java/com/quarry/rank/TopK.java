package com.quarry.rank;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Keeps the best k (docId, score) pairs seen so far using a bounded binary min-heap.
 * <p>
 * The root of the heap is the <em>worst</em> of the current top k. A new candidate
 * only gets in if it beats the root; then it replaces the root and sifts down.
 * So each offer costs O(log k), and selecting from n candidates costs
 * O(n log k) time and O(k) memory, instead of O(n log n) for sorting everything.
 * With k = 10 and n = 5,000 that is ~3.3 comparisons per candidate versus ~12.
 * <p>
 * "Better" means a higher score, and for equal scores a lower doc id, so the
 * output never depends on the order candidates are offered in.
 * <p>
 * Implemented from scratch on parallel arrays to avoid boxing. Not thread-safe.
 */
public final class TopK {

    private final int k;
    private final int[] docs;
    private final double[] scores;
    private int size;

    public TopK(int k) {
        if (k < 0) {
            throw new IllegalArgumentException("k must be >= 0, got " + k);
        }
        this.k = k;
        this.docs = new int[k];
        this.scores = new double[k];
    }

    /** Offers a candidate. NaN scores are rejected because they cannot be ordered. */
    public void offer(int docId, double score) {
        if (Double.isNaN(score)) {
            throw new IllegalArgumentException("score is NaN for doc " + docId);
        }
        if (k == 0) {
            return;
        }
        if (size < k) {
            docs[size] = docId;
            scores[size] = score;
            siftUp(size++);
        } else if (isBetter(docId, score, docs[0], scores[0])) {
            docs[0] = docId;
            scores[0] = score;
            siftDown(0);
        }
    }

    public int size() {
        return size;
    }

    /**
     * The kept results, best first. O(k log k). Leaves the heap empty, so call it once.
     */
    public List<ScoredDoc> drainSorted() {
        ScoredDoc[] out = new ScoredDoc[size];
        for (int i = size - 1; i >= 0; i--) {
            out[i] = new ScoredDoc(docs[0], scores[0]); // the worst remaining goes last
            size--;
            if (size > 0) {
                docs[0] = docs[size];
                scores[0] = scores[size];
                siftDown(0);
            }
        }
        return new ArrayList<>(Arrays.asList(out));
    }

    private static boolean isBetter(int docA, double scoreA, int docB, double scoreB) {
        return ScoredDoc.compareByRank(docA, scoreA, docB, scoreB) < 0;
    }

    /** True if slot i should sit above slot j in a min-heap, i.e. i is worse. */
    private boolean worse(int i, int j) {
        return isBetter(docs[j], scores[j], docs[i], scores[i]);
    }

    private void siftUp(int i) {
        while (i > 0) {
            int parent = (i - 1) >>> 1;
            if (!worse(i, parent)) {
                return;
            }
            swap(i, parent);
            i = parent;
        }
    }

    private void siftDown(int i) {
        while (true) {
            int left = 2 * i + 1;
            if (left >= size) {
                return;
            }
            int right = left + 1;
            int worst = right < size && worse(right, left) ? right : left;
            if (!worse(worst, i)) {
                return;
            }
            swap(i, worst);
            i = worst;
        }
    }

    private void swap(int i, int j) {
        int d = docs[i];
        docs[i] = docs[j];
        docs[j] = d;
        double s = scores[i];
        scores[i] = scores[j];
        scores[j] = s;
    }
}
