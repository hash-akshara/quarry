package com.quarry.search;

import java.util.Locale;

/** How to retrieve: BM25 only, embeddings only, or both fused with RRF. */
public enum SearchMode {
    KEYWORD, VECTOR, HYBRID;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Parses "keyword" / "vector" / "hybrid" (any case); throws IllegalArgumentException otherwise. */
    public static SearchMode parse(String s) {
        if (s != null) {
            for (SearchMode m : values()) {
                if (m.id().equalsIgnoreCase(s.strip())) {
                    return m;
                }
            }
        }
        throw new IllegalArgumentException("mode must be one of keyword, vector, hybrid");
    }
}
