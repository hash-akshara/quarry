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
        @DefaultValue Cache cache) {

    public record Bm25(@DefaultValue("1.2") double k1, @DefaultValue("0.75") double b) {
    }

    /** capacity 0 or enabled=false turns the result cache off. */
    public record Cache(@DefaultValue("true") boolean enabled, @DefaultValue("10000") int capacity) {
    }

    public record Limits(@DefaultValue("100") int maxK, @DefaultValue("500") int maxQueryLength) {
    }
}
