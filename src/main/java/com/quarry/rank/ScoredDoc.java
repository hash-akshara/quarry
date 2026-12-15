package com.quarry.rank;

/** An internal document id with its score. */
public record ScoredDoc(int docId, double score) {

    /**
     * Ranking order: higher score first, then lower doc id first. Using the doc id
     * as a tie-break makes results identical on every run and every machine.
     */
    public static int compareByRank(int docA, double scoreA, int docB, double scoreB) {
        int c = Double.compare(scoreB, scoreA);
        return c != 0 ? c : Integer.compare(docA, docB);
    }
}
