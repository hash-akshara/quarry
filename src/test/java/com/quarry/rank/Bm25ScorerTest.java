package com.quarry.rank;

import com.quarry.index.IndexBuilder;
import com.quarry.index.InvertedIndex;
import com.quarry.text.Stemmer;
import com.quarry.text.Tokenizer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Hand-worked example. N = 3 documents, average length 3 tokens.
 * <pre>
 *   d0: "apple banana"               length 2
 *   d1: "apple apple cherry"         length 3
 *   d2: "banana cherry cherry date"  length 4
 *
 * df: apple 2, banana 2, cherry 2, date 1
 * idf(df=2) = ln(1 + (3 - 2 + 0.5) / (2 + 0.5)) = ln(1.6)  = 0.470004
 * idf(df=1) = ln(1 + (3 - 1 + 0.5) / (1 + 0.5)) = ln(8/3)  = 0.980829
 *
 * With k1 = 1.2, b = 0.75 the length part K(d) = 1.2 * (0.25 + 0.75 * |d| / 3):
 *   K(d0) = 0.9, K(d1) = 1.2, K(d2) = 1.5
 *
 * Query "apple date":
 *   d0: apple tf=1 -> 0.470004 * 1 * 2.2 / (1 + 0.9) = 0.544215
 *   d1: apple tf=2 -> 0.470004 * 2 * 2.2 / (2 + 1.2) = 0.646255
 *   d2: date  tf=1 -> 0.980829 * 1 * 2.2 / (1 + 1.5) = 0.863130
 *   ranking: d2, d1, d0
 * </pre>
 */
class Bm25ScorerTest {

    private static final double EPS = 1e-6;
    private final Tokenizer plain = new Tokenizer(Set.of(), Stemmer.NONE, "plain");

    private InvertedIndex threeDocs() {
        IndexBuilder b = new IndexBuilder(plain);
        b.addTerms("d0", plain.tokenize("apple banana"));
        b.addTerms("d1", plain.tokenize("apple apple cherry"));
        b.addTerms("d2", plain.tokenize("banana cherry cherry date"));
        return b.build();
    }

    private final Bm25Scorer scorer = new Bm25Scorer(threeDocs(), Bm25Params.DEFAULT);

    @Test
    void idfMatchesHandValues() {
        assertEquals(0.470004, Bm25Scorer.idf(3, 2), EPS);
        assertEquals(0.980829, Bm25Scorer.idf(3, 1), EPS);
    }

    @Test
    void idfStaysPositiveForTermsInEveryDocument() {
        assertTrue(Bm25Scorer.idf(3, 3) > 0);
        assertTrue(Bm25Scorer.idf(1_000_000, 1_000_000) > 0);
    }

    @Test
    void scoresMatchHandWorkedExample() {
        List<String> q = List.of("apple", "date");
        assertEquals(0.544215, scorer.score(q, 0), EPS);
        assertEquals(0.646255, scorer.score(q, 1), EPS);
        assertEquals(0.863130, scorer.score(q, 2), EPS);
    }

    @Test
    void topKRanksByHandWorkedScores() {
        List<ScoredDoc> top = scorer.topK(List.of("apple", "date"), 10);
        assertEquals(List.of(2, 1, 0), top.stream().map(ScoredDoc::docId).toList());
        assertEquals(0.863130, top.get(0).score(), EPS);
        assertEquals(0.646255, top.get(1).score(), EPS);
        assertEquals(0.544215, top.get(2).score(), EPS);
    }

    @Test
    void repeatedQueryTermCountsTwice() {
        // "cherry cherry": d1 tf=1 -> 2 * 0.470004 * 2.2 / (1 + 1.2) = 0.940007
        //                  d2 tf=2 -> 2 * 0.470004 * 4.4 / (2 + 1.5) = 1.181723
        List<ScoredDoc> top = scorer.topK(List.of("cherry", "cherry"), 10);
        assertEquals(2, top.get(0).docId());
        assertEquals(1.181723, top.get(0).score(), EPS);
        assertEquals(0.940007, top.get(1).score(), EPS);
    }

    @Test
    void bZeroIgnoresLength() {
        Bm25Scorer noLen = new Bm25Scorer(threeDocs(), new Bm25Params(1.2, 0.0));
        // apple tf=1 in d0 (length 2) vs banana tf=1 in d2 (length 4): same idf, same tf -> same score
        assertEquals(noLen.score(List.of("apple"), 0), noLen.score(List.of("banana"), 2), 1e-12);
    }

    @Test
    void k1ZeroMeansOnlyPresenceCounts() {
        Bm25Scorer presence = new Bm25Scorer(threeDocs(), new Bm25Params(0.0, 0.75));
        assertEquals(Bm25Scorer.idf(3, 2), presence.score(List.of("apple"), 0), 1e-12);
        assertEquals(Bm25Scorer.idf(3, 2), presence.score(List.of("apple"), 1), 1e-12);
    }

    @Test
    void emptyQueryGivesNoResults() {
        assertEquals(List.of(), scorer.topK(List.of(), 10));
    }

    @Test
    void unknownWordGivesNoResults() {
        assertEquals(List.of(), scorer.topK(List.of("zebra"), 10));
    }

    @Test
    void unknownWordDoesNotChangeScoresOfKnownWords() {
        assertEquals(scorer.topK(List.of("apple"), 10), scorer.topK(List.of("apple", "zebra"), 10));
    }

    @Test
    void kLargerThanMatchesReturnsOnlyMatches() {
        List<ScoredDoc> top = scorer.topK(List.of("apple"), 1000);
        assertEquals(2, top.size());
        assertEquals(1, top.get(0).docId());
    }

    @Test
    void kZeroReturnsNothingAndNegativeKIsRejected() {
        assertEquals(List.of(), scorer.topK(List.of("apple"), 0));
        assertThrows(IllegalArgumentException.class, () -> scorer.topK(List.of("apple"), -1));
    }

    @Test
    void tiesAreBrokenByLowerDocId() {
        IndexBuilder b = new IndexBuilder(plain);
        for (int i = 0; i < 5; i++) {
            b.addTerms("d" + i, List.of("same", "x" + i));
        }
        Bm25Scorer s = new Bm25Scorer(b.build(), Bm25Params.DEFAULT);
        assertEquals(List.of(0, 1, 2), s.topK(List.of("same"), 3).stream().map(ScoredDoc::docId).toList());
    }

    @Test
    void emptyIndexIsHandled() {
        Bm25Scorer s = new Bm25Scorer(new IndexBuilder(plain).build(), Bm25Params.DEFAULT);
        assertEquals(List.of(), s.topK(List.of("apple"), 10));
    }

    @Test
    void zeroLengthDocumentDoesNotBreakScoring() {
        IndexBuilder b = new IndexBuilder(plain);
        b.addTerms("empty", List.of());
        b.addTerms("full", List.of("apple"));
        List<ScoredDoc> top = new Bm25Scorer(b.build(), Bm25Params.DEFAULT).topK(List.of("apple"), 10);
        assertEquals(1, top.size());
        assertTrue(Double.isFinite(top.get(0).score()));
    }

    @Test
    void paramsAreValidated() {
        assertThrows(IllegalArgumentException.class, () -> new Bm25Params(-0.1, 0.5));
        assertThrows(IllegalArgumentException.class, () -> new Bm25Params(1.2, 1.1));
        assertThrows(IllegalArgumentException.class, () -> new Bm25Params(1.2, -0.1));
        assertThrows(IllegalArgumentException.class, () -> new Bm25Params(Double.NaN, 0.5));
        assertThrows(IllegalArgumentException.class, () -> new Bm25Params(Double.POSITIVE_INFINITY, 0.5));
    }
}
