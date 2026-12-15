package com.quarry.vector;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WordPieceTokenizerTest {

    private static WordPieceTokenizer tiny() {
        String[] pieces = {"[PAD]", "[UNK]", "[CLS]", "[SEP]", "un", "##aff", "##able", "the", "cafe", ",", "-",
                "il", "6", "a", "##b", "中", "国"};
        Map<String, Integer> vocab = new HashMap<>();
        for (int i = 0; i < pieces.length; i++) {
            vocab.put(pieces[i], i);
        }
        return new WordPieceTokenizer(vocab);
    }

    @Test
    void greedyLongestMatchWithContinuationPieces() {
        assertEquals(List.of("un", "##aff", "##able"), tiny().tokenize("unaffable"));
    }

    @Test
    void lowercasesStripsAccentsAndSplitsPunctuation() {
        assertEquals(List.of("the", "cafe", ",", "il", "-", "6"), tiny().tokenize("The  CAFÉ, IL-6"));
    }

    @Test
    void unknownWordBecomesSingleUnk() {
        assertEquals(List.of("[UNK]", "the"), tiny().tokenize("zzz the"));
        assertEquals(List.of("[UNK]"), tiny().tokenize("abz")); // "a", "##b", then no cover -> whole word UNK
    }

    @Test
    void cjkCharactersAreSeparateWords() {
        assertEquals(List.of("中", "国"), tiny().tokenize("中国"));
    }

    @Test
    void controlCharactersAreDropped() {
        assertEquals(List.of("the", "cafe"), tiny().tokenize("the\u0000​ cafe\u0007"));
    }

    @Test
    void overlongWordIsUnk() {
        assertEquals(List.of("[UNK]"), tiny().tokenize("a".repeat(101)));
    }

    @Test
    void encodeAddsClsSepAndTruncates() {
        WordPieceTokenizer t = tiny();
        assertArrayEquals(new int[]{2, 7, 8, 3}, t.encode("the cafe", 10));
        assertArrayEquals(new int[]{2, 7, 3}, t.encode("the cafe", 3));
        assertArrayEquals(new int[]{2, 3}, t.encode("", 10));
        assertArrayEquals(new int[]{2, 3}, t.encode(null, 10));
        assertArrayEquals(new int[]{2, 4, 5, 3}, t.encode("unaffable", 4)); // cut inside a word's pieces
        assertThrows(IllegalArgumentException.class, () -> t.encode("x", 1));
    }

    @Test
    void vocabularyMustHaveSpecialTokens() {
        assertThrows(IllegalArgumentException.class, () -> new WordPieceTokenizer(Map.of("a", 0)));
    }
}
