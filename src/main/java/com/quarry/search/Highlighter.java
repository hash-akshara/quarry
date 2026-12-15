package com.quarry.search;

import com.quarry.text.Token;
import com.quarry.text.Tokenizer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Finds the words in a text that matched the query, after the same normalization
 * the index uses: "Mutations" in an abstract is highlighted for the query "mutated",
 * because both stem to "mutat". Spans are character offsets into the original text,
 * so the page can wrap them in &lt;mark&gt; without re-implementing the tokenizer.
 */
public final class Highlighter {

    /** A highlighted range [start, end) of a string. */
    public record Span(int start, int end) {
    }

    /** A piece of text plus the ranges in it to highlight. */
    public record Fragment(String text, List<Span> highlights) {
    }

    private final Tokenizer tokenizer;

    public Highlighter(Tokenizer tokenizer) {
        this.tokenizer = Objects.requireNonNull(tokenizer, "tokenizer");
    }

    public Set<String> queryTerms(String query) {
        return new HashSet<>(tokenizer.tokenize(query));
    }

    /** Highlights every matching word in the full text. */
    public Fragment highlight(String text, Set<String> queryTerms) {
        return new Fragment(text, spans(text, queryTerms));
    }

    /**
     * A window of about maxChars around the first match (or the start of the text
     * if nothing matched), cut at word boundaries, with "…" where text was dropped.
     */
    public Fragment snippet(String text, Set<String> queryTerms, int maxChars) {
        if (maxChars <= 0) {
            throw new IllegalArgumentException("maxChars must be > 0");
        }
        List<Span> all = spans(text, queryTerms);
        if (text.length() <= maxChars) {
            return new Fragment(text, all);
        }
        int anchor = all.isEmpty() ? 0 : all.get(0).start();
        int start = Math.max(0, anchor - maxChars / 4);
        int end = Math.min(text.length(), start + maxChars);
        start = Math.max(0, Math.min(start, end - maxChars));
        if (start > 0) {
            int space = text.indexOf(' ', start);
            if (space >= 0 && space < anchor) {
                start = space + 1;
            }
        }
        if (end < text.length()) {
            int space = text.lastIndexOf(' ', end);
            if (space > start) {
                end = space;
            }
        }
        String prefix = start > 0 ? "… " : "";
        String suffix = end < text.length() ? " …" : "";
        String body = text.substring(start, end);
        List<Span> shifted = new ArrayList<>();
        for (Span s : all) {
            if (s.start() >= start && s.end() <= end) {
                shifted.add(new Span(s.start() - start + prefix.length(), s.end() - start + prefix.length()));
            }
        }
        return new Fragment(prefix + body + suffix, shifted);
    }

    private List<Span> spans(String text, Set<String> queryTerms) {
        List<Span> out = new ArrayList<>();
        if (text == null || queryTerms.isEmpty()) {
            return out;
        }
        for (Token t : tokenizer.analyze(text)) {
            if (queryTerms.contains(t.term())) {
                out.add(new Span(t.start(), t.end()));
            }
        }
        return out;
    }
}
