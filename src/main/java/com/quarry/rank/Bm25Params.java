package com.quarry.rank;

/**
 * BM25 tuning knobs.
 *
 * @param k1 term-frequency saturation. 0 means "only presence counts"; larger
 *           values let repeated terms keep adding score for longer. Must be >= 0.
 * @param b  length normalization. 0 ignores document length; 1 fully divides by
 *           length relative to the average. Must be in [0, 1].
 */
public record Bm25Params(double k1, double b) {

    /** The usual defaults, also used by the Anserini/Lucene baselines. */
    public static final Bm25Params DEFAULT = new Bm25Params(1.2, 0.75);

    public Bm25Params {
        if (!(k1 >= 0) || Double.isInfinite(k1)) {
            throw new IllegalArgumentException("k1 must be a finite number >= 0, got " + k1);
        }
        if (!(b >= 0 && b <= 1)) {
            throw new IllegalArgumentException("b must be in [0, 1], got " + b);
        }
    }
}
