package com.quarry.data;

import java.util.Objects;

/**
 * One searchable document from the corpus.
 *
 * @param id    external id from the dataset (BEIR "_id"); never blank
 * @param title title, possibly empty but never null
 * @param text  body text (the abstract), possibly empty but never null
 */
public record Document(String id, String title, String text) {

    public Document {
        Objects.requireNonNull(id, "id");
        if (id.isBlank()) {
            throw new IllegalArgumentException("document id must not be blank");
        }
        title = title == null ? "" : title;
        text = text == null ? "" : text;
    }

    /** The text that gets indexed: title and body, as BEIR baselines do. */
    public String searchableText() {
        if (title.isEmpty()) {
            return text;
        }
        if (text.isEmpty()) {
            return title;
        }
        return title + " " + text;
    }
}
