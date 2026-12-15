package com.quarry.rank;

import com.quarry.data.Document;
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

class KeywordSearcherTest {

    private final Tokenizer english = Tokenizer.english();
    private final List<Document> docs = List.of(
            new Document("A", "Vitamin D and fractures", "Supplementation reduced hip fractures."),
            new Document("B", "Insulin resistance", "Obesity is linked to insulin resistance."),
            new Document("C", "Bone density", "Vitamin D deficiency lowers bone density."));

    private KeywordSearcher searcher() {
        IndexBuilder b = new IndexBuilder(english);
        docs.forEach(b::add);
        InvertedIndex idx = b.build();
        return new KeywordSearcher(english, new Bm25Scorer(idx, Bm25Params.DEFAULT), docs);
    }

    @Test
    void returnsTitlesIdsRanksAndTiming() {
        SearchResponse r = searcher().search("Vitamin D fractures", 10);
        assertEquals("A", r.hits().get(0).docId());
        assertEquals("Vitamin D and fractures", r.hits().get(0).title());
        assertEquals(1, r.hits().get(0).rank());
        assertEquals(List.of("A", "C"), r.hits().stream().map(SearchHit::docId).toList());
        assertTrue(r.tookNanos() >= 0);
    }

    @Test
    void queryIsStemmedLikeDocuments() {
        assertEquals(List.of("A"), searcher().rankedIds("FRACTURE", 10));
    }

    @Test
    void emptyAndStopWordOnlyQueriesGiveNoHits() {
        assertEquals(List.of(), searcher().search("", 10).hits());
        assertEquals(List.of(), searcher().search(null, 10).hits());
        assertEquals(List.of(), searcher().search("the and of", 10).hits());
    }

    @Test
    void unknownWordGivesNoHits() {
        assertEquals(List.of(), searcher().search("xylophone", 10).hits());
    }

    @Test
    void kLargerThanMatches() {
        assertEquals(1, searcher().search("insulin", 50).hits().size());
    }

    @Test
    void mismatchedTokenizerIsRejected() {
        IndexBuilder b = new IndexBuilder(english);
        docs.forEach(b::add);
        Bm25Scorer s = new Bm25Scorer(b.build(), Bm25Params.DEFAULT);
        Tokenizer other = new Tokenizer(Set.of(), Stemmer.NONE, "other");
        assertThrows(IllegalArgumentException.class, () -> new KeywordSearcher(other, s, docs));
    }

    @Test
    void corpusThatDoesNotMatchIndexIsRejected() {
        IndexBuilder b = new IndexBuilder(english);
        docs.forEach(b::add);
        Bm25Scorer s = new Bm25Scorer(b.build(), Bm25Params.DEFAULT);
        assertThrows(IllegalArgumentException.class, () -> new KeywordSearcher(english, s, docs.subList(0, 2)));
        assertThrows(IllegalArgumentException.class,
                () -> new KeywordSearcher(english, s, List.of(docs.get(1), docs.get(0), docs.get(2))));
    }
}
