package com.quarry.text;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Turns raw text into index terms. The same instance must be used for documents
 * and queries, otherwise query terms will not match index terms.
 * <p>
 * Pipeline, applied in one left-to-right pass:
 * <ol>
 *   <li><b>Split</b> into maximal runs of Unicode letters and digits. Everything
 *       else (spaces, punctuation, hyphens, Greek-letter symbols that are not
 *       letters, etc.) is a separator. A trailing possessive {@code 's} is dropped.</li>
 *   <li><b>Lowercase</b> with {@link Character#toLowerCase(int)}, which is
 *       locale-independent (no Turkish dotless-i surprises).</li>
 *   <li><b>Drop</b> stop words and tokens longer than {@link #MAX_TOKEN_LENGTH}.</li>
 *   <li><b>Stem</b> what is left.</li>
 * </ol>
 * Time is O(n) in the length of the input. Instances are immutable and thread-safe.
 */
public final class Tokenizer {

    /** Longer runs are almost always junk (URLs, sequences, base64) and are dropped. */
    public static final int MAX_TOKEN_LENGTH = 64;

    private final Set<String> stopWords;
    private final Stemmer stemmer;
    private final String signature;

    public Tokenizer(Set<String> stopWords, Stemmer stemmer, String signature) {
        this.stopWords = Set.copyOf(Objects.requireNonNull(stopWords, "stopWords"));
        this.stemmer = Objects.requireNonNull(stemmer, "stemmer");
        this.signature = Objects.requireNonNull(signature, "signature");
    }

    /** The default analysis chain: Lucene's 33 English stop words + Porter stemming. */
    public static Tokenizer english() {
        return new Tokenizer(StopWords.ENGLISH, new PorterStemmer(), "quarry-v1:split-unicode:lower:stop-en33:porter");
    }

    /**
     * Identifies this analysis chain. It is stored in the index file so that an
     * index built with one tokenizer is never queried with a different one.
     */
    public String signature() {
        return signature;
    }

    /** Terms only, in order, duplicates kept. Null or empty input gives an empty list. */
    public List<String> tokenize(String text) {
        List<Token> tokens = analyze(text);
        List<String> terms = new ArrayList<>(tokens.size());
        for (Token t : tokens) {
            terms.add(t.term());
        }
        return terms;
    }

    /** Terms with their character offsets in the original text. */
    public List<Token> analyze(String text) {
        List<Token> out = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return out;
        }
        int n = text.length();
        int i = 0;
        StringBuilder sb = new StringBuilder();
        while (i < n) {
            int cp = text.codePointAt(i);
            if (!Character.isLetterOrDigit(cp)) {
                i += Character.charCount(cp);
                continue;
            }
            int start = i;
            sb.setLength(0);
            while (i < n) {
                cp = text.codePointAt(i);
                if (!Character.isLetterOrDigit(cp)) {
                    break;
                }
                sb.appendCodePoint(Character.toLowerCase(cp));
                i += Character.charCount(cp);
            }
            int end = i;
            i = skipPossessive(text, i);
            emit(sb.toString(), start, end, out);
        }
        return out;
    }

    /** If text[i..] is "'s" or "’s" followed by a non-word char or the end, skip it. */
    private static int skipPossessive(String text, int i) {
        int n = text.length();
        if (i + 1 < n && (text.charAt(i) == '\'' || text.charAt(i) == '’')
                && (text.charAt(i + 1) == 's' || text.charAt(i + 1) == 'S')
                && (i + 2 == n || !Character.isLetterOrDigit(text.codePointAt(i + 2)))) {
            return i + 2;
        }
        return i;
    }

    private void emit(String word, int start, int end, List<Token> out) {
        if (word.length() > MAX_TOKEN_LENGTH || stopWords.contains(word)) {
            return;
        }
        String term = stemmer.stem(word);
        if (!term.isEmpty()) {
            out.add(new Token(term, start, end));
        }
    }
}
