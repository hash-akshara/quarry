package com.quarry.vector;

/** Small dense-vector helpers. */
public final class VectorMath {

    private VectorMath() {
    }

    public static float dot(float[] a, float[] b) {
        if (a.length != b.length) {
            throw new IllegalArgumentException("dimension mismatch: " + a.length + " vs " + b.length);
        }
        float s = 0;
        for (int i = 0; i < a.length; i++) {
            s += a[i] * b[i];
        }
        return s;
    }

    /** Dot product of a with row `row` of a flat row-major matrix. */
    public static float dot(float[] a, float[] matrix, int row) {
        int off = row * a.length;
        float s = 0;
        for (int i = 0; i < a.length; i++) {
            s += a[i] * matrix[off + i];
        }
        return s;
    }

    public static float norm(float[] a) {
        return (float) Math.sqrt(dot(a, a));
    }

    /** Cosine similarity; 0 if either vector is all zeros. */
    public static float cosine(float[] a, float[] b) {
        float na = norm(a);
        float nb = norm(b);
        return na == 0 || nb == 0 ? 0f : dot(a, b) / (na * nb);
    }

    /** Scales v to unit length in place and returns it. A zero vector is left as zeros. */
    public static float[] normalize(float[] v) {
        float n = norm(v);
        if (n > 0) {
            for (int i = 0; i < v.length; i++) {
                v[i] /= n;
            }
        }
        return v;
    }
}
