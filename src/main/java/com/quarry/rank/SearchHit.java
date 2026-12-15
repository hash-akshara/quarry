package com.quarry.rank;

/** One result as shown to users: the dataset's id, the title and the score. */
public record SearchHit(int rank, String docId, String title, double score) {
}
