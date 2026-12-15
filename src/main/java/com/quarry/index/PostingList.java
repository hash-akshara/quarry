package com.quarry.index;

import java.util.Arrays;
import java.util.Objects;

/**
 * The postings for one term: which documents contain it and how often.
 * Stored as two parallel primitive arrays sorted by internal doc id, which is
 * about 8 bytes per posting in memory instead of ~40 for a List of objects,
 * and lets later stages walk postings in doc-id order.
 * Immutable.
 */
public final class PostingList {

    public static final PostingList EMPTY = new PostingList(new int[0], new int[0]);

    private final int[] docIds;
    private final int[] freqs;

    /** Takes ownership of the arrays; callers must not modify them afterwards. */
    PostingList(int[] docIds, int[] freqs) {
        Objects.requireNonNull(docIds, "docIds");
        Objects.requireNonNull(freqs, "freqs");
        if (docIds.length != freqs.length) {
            throw new IllegalArgumentException("docIds and freqs differ in length");
        }
        this.docIds = docIds;
        this.freqs = freqs;
    }

    /** Number of documents containing the term (document frequency). */
    public int size() {
        return docIds.length;
    }

    public boolean isEmpty() {
        return docIds.length == 0;
    }

    /** Internal doc id of the i-th posting, ascending in i. */
    public int docId(int i) {
        return docIds[i];
    }

    /** Term frequency in the i-th posting's document, always >= 1. */
    public int freq(int i) {
        return freqs[i];
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof PostingList p && Arrays.equals(docIds, p.docIds) && Arrays.equals(freqs, p.freqs);
    }

    @Override
    public int hashCode() {
        return 31 * Arrays.hashCode(docIds) + Arrays.hashCode(freqs);
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < docIds.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append('(').append(docIds[i]).append(',').append(freqs[i]).append(')');
        }
        return sb.append(']').toString();
    }
}
