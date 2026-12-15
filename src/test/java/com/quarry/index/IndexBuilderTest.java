package com.quarry.index;

import com.quarry.data.Document;
import com.quarry.text.Stemmer;
import com.quarry.text.Tokenizer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IndexBuilderTest {

    private final Tokenizer plain = new Tokenizer(Set.of("the"), Stemmer.NONE, "test-plain");

    private InvertedIndex smallIndex() {
        IndexBuilder b = new IndexBuilder(plain);
        b.add(new Document("d0", "", "the cat sat on the mat"));
        b.add(new Document("d1", "", "the dog sat"));
        b.add(new Document("d2", "", "cat cat cat"));
        return b.build();
    }

    @Test
    void postingsHoldDocIdsAndTermFrequencies() {
        InvertedIndex idx = smallIndex();
        PostingList cat = idx.postings("cat");
        assertEquals(2, cat.size());
        assertEquals(0, cat.docId(0));
        assertEquals(1, cat.freq(0));
        assertEquals(2, cat.docId(1));
        assertEquals(3, cat.freq(1));
        assertEquals("[(0,1), (1,1)]", idx.postings("sat").toString());
    }

    @Test
    void documentStatisticsAreRecorded() {
        InvertedIndex idx = smallIndex();
        assertEquals(3, idx.numDocs());
        assertEquals(4, idx.docLength(0)); // "the" x2 removed
        assertEquals(2, idx.docLength(1));
        assertEquals(3, idx.docLength(2));
        assertEquals(9, idx.totalTokens());
        assertEquals(3.0, idx.avgDocLength(), 1e-12);
        assertEquals(Set.of("cat", "sat", "on", "mat", "dog"), idx.terms());
        assertEquals(5, idx.vocabularySize());
        assertEquals(7, idx.totalPostings());
    }

    @Test
    void stopWordsAreNotIndexed() {
        assertSame(PostingList.EMPTY, smallIndex().postings("the"));
    }

    @Test
    void unknownTermGivesEmptyPostingsNotNull() {
        InvertedIndex idx = smallIndex();
        assertTrue(idx.postings("zebra").isEmpty());
        assertEquals(0, idx.docFreq("zebra"));
        assertTrue(idx.postings("").isEmpty());
    }

    @Test
    void externalAndInternalIdsMapBothWays() {
        InvertedIndex idx = smallIndex();
        assertEquals("d1", idx.externalId(1));
        assertEquals(1, idx.internalId("d1"));
        assertEquals(-1, idx.internalId("missing"));
    }

    @Test
    void postingsAreSortedByDocId() {
        IndexBuilder b = new IndexBuilder(plain);
        for (int i = 0; i < 1000; i++) {
            b.add(new Document("d" + i, "", i % 3 == 0 ? "common rare" + i : "common"));
        }
        PostingList common = b.build().postings("common");
        assertEquals(1000, common.size());
        for (int i = 1; i < common.size(); i++) {
            assertTrue(common.docId(i) > common.docId(i - 1));
        }
    }

    @Test
    void documentWithNoTermsStillGetsAnId() {
        IndexBuilder b = new IndexBuilder(plain);
        b.add(new Document("empty", "", "the the"));
        b.add(new Document("full", "", "word"));
        InvertedIndex idx = b.build();
        assertEquals(2, idx.numDocs());
        assertEquals(0, idx.docLength(0));
        assertEquals(1, idx.postings("word").docId(0));
    }

    @Test
    void emptyIndexIsValid() {
        InvertedIndex idx = new IndexBuilder(plain).build();
        assertEquals(0, idx.numDocs());
        assertEquals(0, idx.vocabularySize());
        assertEquals(0.0, idx.avgDocLength());
        assertTrue(idx.postings("anything").isEmpty());
    }

    @Test
    void duplicateDocumentIdIsRejected() {
        IndexBuilder b = new IndexBuilder(plain);
        b.add(new Document("x", "", "a"));
        assertThrows(IllegalArgumentException.class, () -> b.add(new Document("x", "", "b")));
    }

    @Test
    void builderCannotBeReusedAfterBuild() {
        IndexBuilder b = new IndexBuilder(plain);
        b.build();
        assertThrows(IllegalStateException.class, b::build);
        assertThrows(IllegalStateException.class, () -> b.addTerms("y", List.of("a")));
    }

    @Test
    void titleIsIndexedTogetherWithText() {
        IndexBuilder b = new IndexBuilder(plain);
        b.add(new Document("x", "insulin", "resistance"));
        InvertedIndex idx = b.build();
        assertEquals(1, idx.docFreq("insulin"));
        assertEquals(1, idx.docFreq("resistance"));
    }

    @Test
    void indexRecordsTokenizerSignature() {
        assertEquals("test-plain", smallIndex().analyzerSignature());
    }

    @Test
    void growsPastInitialCapacity() {
        IndexBuilder b = new IndexBuilder(plain);
        for (int i = 0; i < 5000; i++) {
            b.addTerms("d" + i, List.of("t"));
        }
        InvertedIndex idx = b.build();
        assertEquals(5000, idx.numDocs());
        assertEquals(5000, idx.docFreq("t"));
        assertEquals(1, idx.docLength(4999));
    }
}
