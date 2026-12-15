package com.quarry.vector;

import java.util.List;

/** Turns text into a unit-length vector, so cosine similarity is a dot product. */
public interface Embedder extends AutoCloseable {

    int dimension();

    /** Identifies the model and settings; stored with saved vectors to catch mismatches. */
    String signature();

    float[] embed(String text);

    List<float[]> embedBatch(List<String> texts);

    @Override
    void close();
}
