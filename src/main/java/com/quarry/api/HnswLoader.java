package com.quarry.api;

import com.quarry.index.IndexFormatException;
import com.quarry.vector.HnswIO;
import com.quarry.vector.HnswIndex;
import com.quarry.vector.VectorSearch;
import com.quarry.vector.VectorStore;

import java.io.IOException;
import java.nio.file.Files;
import java.util.logging.Logger;

/** Loads the saved HNSW graph if it matches the vectors and parameters, otherwise builds and saves it. */
final class HnswLoader {

    private static final Logger LOG = Logger.getLogger(HnswLoader.class.getName());

    private HnswLoader() {
    }

    static VectorSearch loadOrBuild(QuarryProperties.Hnsw cfg, VectorStore store) throws IOException {
        if (Files.exists(cfg.file())) {
            try {
                return HnswIO.load(cfg.file(), store, cfg.m(), cfg.efConstruction(), cfg.efSearch());
            } catch (IndexFormatException e) {
                LOG.warning("cannot use " + cfg.file() + " (" + e.getMessage() + "); rebuilding");
            }
        }
        HnswIndex h = HnswIndex.build(store, cfg.m(), cfg.efConstruction(), cfg.efSearch(), 42);
        HnswIO.save(h, cfg.file());
        return h;
    }
}
