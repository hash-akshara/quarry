package com.quarry.data;

import java.util.Objects;

/** A test query from the dataset. */
public record Query(String id, String text) {

    public Query {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(text, "text");
    }
}
