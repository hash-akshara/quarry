package com.quarry.api;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.nio.file.Path;

/**
 * Settings under "quarry." in application.properties, overridable by environment
 * variables (QUARRY_DATA_DIR, QUARRY_INDEX_FILE, QUARRY_BM25_K1, ...).
 */
@ConfigurationProperties("quarry")
public record QuarryProperties(
        @DefaultValue("data/scifact") Path dataDir,
        @DefaultValue("index/scifact.idx") Path indexFile,
        @DefaultValue Bm25 bm25,
        @DefaultValue Limits limits,
        @DefaultValue Cache cache,
        @DefaultValue Vector vector) {

    public record Bm25(@DefaultValue("1.2") double k1, @DefaultValue("0.75") double b) {
    }

    /**
     * Vector search settings. If the vectors file is missing it is computed at startup
     * (about 2 minutes for SciFact on 4 cores) and saved. search = exact | hnsw.
     */
    public record Vector(@DefaultValue("true") boolean enabled,
                         @DefaultValue("models/all-minilm-l6-v2") Path modelDir,
                         @DefaultValue("index/scifact.vec") Path vectorsFile,
                         @DefaultValue("exact") String search,
                         @DefaultValue("60") int rrfK,
                         @DefaultValue("100") int fusionDepth,
                         @DefaultValue Hnsw hnsw) {
    }

    public record Hnsw(@DefaultValue("16") int m, @DefaultValue("200") int efConstruction,
                       @DefaultValue("100") int efSearch, @DefaultValue("index/scifact.hnsw") Path file) {
    }

    /** capacity 0 or enabled=false turns the result cache off. */
    public record Cache(@DefaultValue("true") boolean enabled, @DefaultValue("10000") int capacity) {
    }

    public record Limits(@DefaultValue("100") int maxK, @DefaultValue("500") int maxQueryLength) {
    }
}
