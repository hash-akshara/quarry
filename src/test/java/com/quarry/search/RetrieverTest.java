package com.quarry.search;

import com.quarry.index.IndexBuilder;
import com.quarry.rank.Bm25Params;
import com.quarry.rank.Bm25Scorer;
import com.quarry.rank.ScoredDoc;
import com.quarry.text.Stemmer;
import com.quarry.text.Tokenizer;
import com.quarry.vector.Embedder;
import com.quarry.vector.ExactVectorSearch;
import com.quarry.vector.VectorStore;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RetrieverTest {

    private final Tokenizer plain = new Tokenizer(Set.of(), Stemmer.NONE, "plain");

    /** Maps known queries to fixed 2-d vectors. */
    private static final class FakeEmbedder implements Embedder {
        private final Map<String, float[]> table;

        FakeEmbedder(Map<String, float[]> table) {
            this.table = table;
        }

        public int dimension() { return 2; }
        public String signature() { return "fake"; }
        public float[] embed(String text) { return table.getOrDefault(text, new float[]{0, 0}); }
        public List<float[]> embedBatch(List<String> texts) { return texts.stream().map(this::embed).toList(); }
        public void close() { }
    }

    private Retriever retriever() {
        IndexBuilder b = new IndexBuilder(plain);
        b.addTerms("d0", List.of("apple"));
        b.addTerms("d1", List.of("apple", "pie"));
        b.addTerms("d2", List.of("banana"));
        VectorStore store = new VectorStore("fake", List.of("d0", "d1", "d2"), 2,
                new float[]{1, 0, 0.6f, 0.8f, 0, 1});
        Embedder e = new FakeEmbedder(Map.of("apple", new float[]{0, 1}));
        return new Retriever(plain, new Bm25Scorer(b.build(), Bm25Params.DEFAULT), e,
                new ExactVectorSearch(store), 100, 60);
    }

    private static List<Integer> ids(List<ScoredDoc> r) {
        return r.stream().map(ScoredDoc::docId).toList();
    }

    @Test
    void keywordUsesBm25() {
        assertEquals(List.of(0, 1), ids(retriever().search(SearchMode.KEYWORD, "apple", 10)));
    }

    @Test
    void vectorUsesEmbeddings() {
        assertEquals(List.of(2, 1, 0), ids(retriever().search(SearchMode.VECTOR, "apple", 10)));
    }

    @Test
    void hybridFusesBothRankings() {
        // keyword: d0, d1 | vector: d2, d1, d0
        // d1: 1/62 + 1/62 = 0.03226; d0: 1/61 + 1/63 = 0.03227; d2: 1/61 = 0.01639
        assertEquals(List.of(0, 1, 2), ids(retriever().search(SearchMode.HYBRID, "apple", 10)));
    }

    @Test
    void blankQueryGivesNothingInEveryMode() {
        for (SearchMode m : SearchMode.values()) {
            assertEquals(List.of(), retriever().search(m, "  ", 10), m.id());
        }
    }

    @Test
    void vectorModeWithoutVectorsFails() {
        IndexBuilder b = new IndexBuilder(plain);
        Retriever r = new Retriever(plain, new Bm25Scorer(b.build(), Bm25Params.DEFAULT), null, null, 100, 60);
        assertThrows(IllegalStateException.class, () -> r.search(SearchMode.VECTOR, "x", 1));
    }

    @Test
    void modeParsing() {
        assertEquals(SearchMode.HYBRID, SearchMode.parse(" Hybrid "));
        assertThrows(IllegalArgumentException.class, () -> SearchMode.parse("fuzzy"));
        assertThrows(IllegalArgumentException.class, () -> SearchMode.parse(null));
    }
}
