package com.quarry.rank;

import java.util.List;

/** Results for one query plus how long the search took (tokenize + score + top-k). */
public record SearchResponse(String query, List<SearchHit> hits, long tookNanos) {

    public double tookMillis() {
        return tookNanos / 1e6;
    }
}
