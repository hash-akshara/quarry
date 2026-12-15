package com.quarry.vector;

import java.util.List;
import java.util.Objects;

/**
 * N unit vectors of one dimension in a single row-major float[] (about 7.6 MB
 * for 5,183 x 384), indexed by the same internal doc ids as the inverted index.
 * Immutable after construction.
 */
public final class VectorStore {

    private final String signature;
    private final List<String> docIds;
    private final int dimension;
    private final float[] data;

    public VectorStore(String signature, List<String> docIds, int dimension, float[] data) {
        this.signature = Objects.requireNonNull(signature, "signature");
        this.docIds = List.copyOf(docIds);
        if (dimension <= 0) {
            throw new IllegalArgumentException("dimension must be > 0");
        }
        if ((long) docIds.size() * dimension != data.length) {
            throw new IllegalArgumentException("data has " + data.length + " floats, expected "
                    + docIds.size() + " x " + dimension);
        }
        this.dimension = dimension;
        this.data = data;
    }

    public String signature() {
        return signature;
    }

    public int size() {
        return docIds.size();
    }

    public int dimension() {
        return dimension;
    }

    public String docId(int i) {
        return docIds.get(i);
    }

    public List<String> docIds() {
        return docIds;
    }

    /** A copy of vector i. */
    public float[] vector(int i) {
        float[] v = new float[dimension];
        System.arraycopy(data, i * dimension, v, 0, dimension);
        return v;
    }

    public float dot(float[] query, int i) {
        return VectorMath.dot(query, data, i);
    }

    /** Dot product of stored vectors i and j, without copying. */
    public float dotRows(int i, int j) {
        int a = i * dimension;
        int b = j * dimension;
        float s = 0;
        for (int d = 0; d < dimension; d++) {
            s += data[a + d] * data[b + d];
        }
        return s;
    }

    float[] raw() {
        return data;
    }
}
