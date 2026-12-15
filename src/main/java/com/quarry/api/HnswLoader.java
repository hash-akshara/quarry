package com.quarry.api;

import com.quarry.vector.VectorSearch;
import com.quarry.vector.VectorStore;

/** Placeholder until the HNSW index exists. */
final class HnswLoader {

    private HnswLoader() {
    }

    static VectorSearch loadOrBuild(QuarryProperties.Hnsw cfg, VectorStore store) {
        throw new UnsupportedOperationException("HNSW is not implemented yet");
    }
}
