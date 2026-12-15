package com.quarry.suggest;

import com.quarry.data.Document;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrieTest {

    private static Trie sample() {
        Trie t = new Trie(5);
        t.add("cell", 10);
        t.add("cells", 30);
        t.add("cellular", 5);
        t.add("cancer", 20);
        t.add("car", 1);
        return t.freeze();
    }

    private static List<String> words(List<Trie.Suggestion> s) {
        return s.stream().map(Trie.Suggestion::word).toList();
    }

    @Test
    void completesByWeight() {
        assertEquals(List.of("cells", "cancer", "cell", "cellular", "car"), words(sample().complete("c", 10)));
        assertEquals(List.of("cells", "cell", "cellular"), words(sample().complete("cel", 10)));
    }

    @Test
    void exactWordIsItsOwnCompletion() {
        assertEquals(List.of("cellular"), words(sample().complete("cellular", 10)));
    }

    @Test
    void limitIsRespected() {
        assertEquals(List.of("cells", "cancer"), words(sample().complete("c", 2)));
        assertEquals(List.of(), sample().complete("c", 0));
    }

    @Test
    void unknownPrefixGivesNothing() {
        assertEquals(List.of(), sample().complete("x", 5));
        assertEquals(List.of(), sample().complete("cellularity", 5));
    }

    @Test
    void emptyPrefixGivesGlobalTop() {
        assertEquals(List.of("cells", "cancer"), words(sample().complete("", 2)));
    }

    @Test
    void tiesAreAlphabetical() {
        Trie t = new Trie(5);
        t.add("beta", 1);
        t.add("alpha", 1);
        t.add("gamma", 1);
        t.freeze();
        assertEquals(List.of("alpha", "beta", "gamma"), words(t.complete("", 5)));
    }

    @Test
    void repeatedAddsSumWeights() {
        Trie t = new Trie(3);
        t.add("dna", 1);
        t.add("dna", 4);
        t.add("drug", 3);
        t.freeze();
        assertEquals(List.of(new Trie.Suggestion("dna", 5), new Trie.Suggestion("drug", 3)), t.complete("d", 5));
        assertEquals(2, t.wordCount());
    }

    @Test
    void unicodeWords() {
        Trie t = new Trie(3);
        t.add("α-helix", 2);
        t.add("αβ", 1);
        t.freeze();
        assertEquals(List.of("α-helix", "αβ"), words(t.complete("α", 5)));
        assertTrue(t.contains("αβ"));
        assertFalse(t.contains("α"));
    }

    @Test
    void matchesBruteForceOnRandomWords() {
        Random rnd = new Random(1);
        Trie t = new Trie(8);
        Map<String, Long> all = new HashMap<>();
        for (int i = 0; i < 5000; i++) {
            StringBuilder sb = new StringBuilder();
            int len = 1 + rnd.nextInt(6);
            for (int j = 0; j < len; j++) {
                sb.append((char) ('a' + rnd.nextInt(4)));
            }
            long w = rnd.nextInt(100);
            t.add(sb.toString(), w);
            all.merge(sb.toString(), w, Long::sum);
        }
        t.freeze();
        for (String prefix : List.of("", "a", "ab", "abc", "dd", "bca", "cccc")) {
            List<Map.Entry<String, Long>> expected = new ArrayList<>();
            for (Map.Entry<String, Long> e : all.entrySet()) {
                if (e.getKey().startsWith(prefix)) {
                    expected.add(e);
                }
            }
            expected.sort(Comparator.<Map.Entry<String, Long>>comparingLong(Map.Entry::getValue).reversed()
                    .thenComparing(Map.Entry::getKey));
            List<String> want = expected.stream().limit(8).map(Map.Entry::getKey).toList();
            assertEquals(want, words(t.complete(prefix, 8)), "prefix '" + prefix + "'");
        }
    }

    @Test
    void misuseIsRejected() {
        Trie t = new Trie(2);
        assertThrows(IllegalStateException.class, () -> t.complete("a", 1));
        assertThrows(IllegalArgumentException.class, () -> t.add("a", -1));
        t.add("", 3); // ignored
        assertEquals(0, t.wordCount());
        t.freeze();
        assertThrows(IllegalStateException.class, () -> t.add("b", 1));
        assertThrows(IllegalArgumentException.class, () -> new Trie(0));
    }

    @Test
    void autocompleteCompletesLastWordAndCountsDocuments() {
        Autocomplete ac = Autocomplete.fromCorpus(List.of(
                new Document("1", "Vitamin D deficiency", "deficiency deficiency"),
                new Document("2", "Vitamin D defects", "Vitamins"),
                new Document("3", "", "1990 x")));
        assertEquals(List.of(new Autocomplete.Completion("vitamin d defects", 1),
                        new Autocomplete.Completion("vitamin d deficiency", 1)),
                ac.complete("Vitamin D DEF", 5));
        assertEquals(List.of(new Autocomplete.Completion("vitamin", 2), new Autocomplete.Completion("vitamins", 1)),
                ac.complete("vit", 5));
        assertEquals(List.of(), ac.complete("vitamin ", 5)); // nothing to complete after a space
        assertEquals(List.of(), ac.complete("19", 5));       // pure numbers are not indexed
        assertEquals(List.of(), ac.complete("x", 5));        // single letters are not indexed
    }
}
