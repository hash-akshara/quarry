package com.quarry.suggest;

import com.quarry.data.Document;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Word completion over the corpus vocabulary. Words are lowercase runs of
 * letters/digits (2 to 40 chars, not purely numeric), weighted by how many
 * documents contain them, so common domain words come first.
 * <p>
 * For a multi-word input only the last word is completed and the rest is kept:
 * "vitamin d defi" -> "vitamin d deficiency".
 */
public final class Autocomplete {

    public static final int MAX_SUGGESTIONS = 20;

    /** A full suggested query and the weight of its completed word. */
    public record Completion(String text, long weight) {
    }

    private final Trie trie;

    private Autocomplete(Trie trie) {
        this.trie = trie;
    }

    public static Autocomplete fromCorpus(List<Document> corpus) {
        Trie trie = new Trie(MAX_SUGGESTIONS);
        for (Document d : corpus) {
            for (String w : words(d.searchableText())) {
                trie.add(w, 1);
            }
        }
        return new Autocomplete(trie.freeze());
    }

    public List<Completion> complete(String input, int limit) {
        String lower = input.toLowerCase(Locale.ROOT);
        int cut = lastSeparator(lower);
        String head = lower.substring(0, cut + 1);
        String last = lower.substring(cut + 1);
        if (last.isEmpty()) {
            return List.of();
        }
        List<Completion> out = new ArrayList<>();
        for (Trie.Suggestion s : trie.complete(last, limit)) {
            out.add(new Completion(head + s.word(), s.weight()));
        }
        return out;
    }

    public int vocabularySize() {
        return trie.wordCount();
    }

    public int nodeCount() {
        return trie.nodeCount();
    }

    private static int lastSeparator(String s) {
        for (int i = s.length() - 1; i >= 0; i--) {
            if (!Character.isLetterOrDigit(s.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    /** Distinct words of one document (each counts once per document). */
    static Set<String> words(String text) {
        Set<String> out = new HashSet<>();
        String lower = text.toLowerCase(Locale.ROOT);
        int i = 0;
        while (i < lower.length()) {
            while (i < lower.length() && !Character.isLetterOrDigit(lower.charAt(i))) {
                i++;
            }
            int start = i;
            boolean hasLetter = false;
            while (i < lower.length() && Character.isLetterOrDigit(lower.charAt(i))) {
                hasLetter |= Character.isLetter(lower.charAt(i));
                i++;
            }
            int len = i - start;
            if (len >= 2 && len <= 40 && hasLetter) {
                out.add(lower.substring(start, i));
            }
        }
        return out;
    }
}
