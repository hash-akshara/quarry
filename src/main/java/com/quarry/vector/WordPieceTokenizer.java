package com.quarry.vector;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The BERT "uncased" tokenizer used by all-MiniLM-L6-v2, reimplemented so the
 * app needs no native tokenizer library. It reads the vocabulary from the
 * model's tokenizer.json and reproduces Hugging Face's BertNormalizer,
 * BertPreTokenizer and WordPiece steps:
 * <ol>
 *   <li>clean: drop NUL, U+FFFD and control characters; turn whitespace into spaces</li>
 *   <li>put spaces around CJK ideographs</li>
 *   <li>lowercase, then strip accents (NFD, drop combining marks)</li>
 *   <li>split on whitespace, and make every punctuation character its own word</li>
 *   <li>WordPiece: greedy longest match from the vocabulary, continuation pieces
 *       prefixed "##"; a word with no full cover, or longer than 100 chars, is [UNK]</li>
 *   <li>wrap as [CLS] ... [SEP], truncating the pieces to fit maxLength</li>
 * </ol>
 * Immutable and thread-safe.
 */
public final class WordPieceTokenizer {

    private static final int MAX_CHARS_PER_WORD = 100;

    private final Map<String, Integer> vocab;
    private final int clsId;
    private final int sepId;
    private final int unkId;

    public WordPieceTokenizer(Map<String, Integer> vocab) {
        this.vocab = Map.copyOf(vocab);
        this.clsId = require("[CLS]");
        this.sepId = require("[SEP]");
        this.unkId = require("[UNK]");
    }

    /** Reads model.vocab from a Hugging Face tokenizer.json. */
    public static WordPieceTokenizer fromTokenizerJson(Path file) throws IOException {
        JsonNode root = new ObjectMapper().readTree(Files.readString(file));
        JsonNode vocabNode = root.path("model").path("vocab");
        if (!vocabNode.isObject() || vocabNode.isEmpty()) {
            throw new IOException(file + " has no model.vocab");
        }
        Map<String, Integer> vocab = new HashMap<>();
        for (Map.Entry<String, JsonNode> e : vocabNode.properties()) {
            vocab.put(e.getKey(), e.getValue().asInt());
        }
        return new WordPieceTokenizer(vocab);
    }

    private int require(String token) {
        Integer id = vocab.get(token);
        if (id == null) {
            throw new IllegalArgumentException("vocabulary has no " + token);
        }
        return id;
    }

    /** Token ids including [CLS] and [SEP]; at most maxLength ids (maxLength >= 2). */
    public int[] encode(String text, int maxLength) {
        if (maxLength < 2) {
            throw new IllegalArgumentException("maxLength must be >= 2");
        }
        List<Integer> pieces = new ArrayList<>();
        int budget = maxLength - 2;
        for (String word : basicTokenize(text == null ? "" : text)) {
            if (pieces.size() >= budget) {
                break;
            }
            wordPiece(word, pieces);
        }
        int n = Math.min(pieces.size(), budget);
        int[] ids = new int[n + 2];
        ids[0] = clsId;
        for (int i = 0; i < n; i++) {
            ids[i + 1] = pieces.get(i);
        }
        ids[n + 1] = sepId;
        return ids;
    }

    /** The word-piece strings, for debugging and tests. */
    public List<String> tokenize(String text) {
        Map<Integer, String> reverse = new HashMap<>();
        vocab.forEach((k, v) -> reverse.put(v, k));
        List<Integer> pieces = new ArrayList<>();
        for (String word : basicTokenize(text)) {
            wordPiece(word, pieces);
        }
        List<String> out = new ArrayList<>(pieces.size());
        for (int id : pieces) {
            out.add(reverse.get(id));
        }
        return out;
    }

    // ------------------------------------------------------------ basic tokenizer

    static List<String> basicTokenize(String text) {
        String cleaned = clean(text);
        String lowered = stripAccents(cleaned.toLowerCase(Locale.ROOT));
        List<String> words = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < lowered.length(); ) {
            int cp = lowered.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == ' ') {
                flush(current, words);
            } else if (isPunctuation(cp)) {
                flush(current, words);
                words.add(new String(Character.toChars(cp)));
            } else {
                current.appendCodePoint(cp);
            }
        }
        flush(current, words);
        return words;
    }

    private static void flush(StringBuilder sb, List<String> words) {
        if (!sb.isEmpty()) {
            words.add(sb.toString());
            sb.setLength(0);
        }
    }

    /** Clean-up plus spacing around CJK characters, as BertNormalizer does. */
    private static String clean(String text) {
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == 0 || cp == 0xFFFD || isControl(cp)) {
                continue;
            }
            if (isWhitespace(cp)) {
                sb.append(' ');
            } else if (isCjk(cp)) {
                sb.append(' ').appendCodePoint(cp).append(' ');
            } else {
                sb.appendCodePoint(cp);
            }
        }
        return sb.toString();
    }

    private static String stripAccents(String s) {
        String nfd = Normalizer.normalize(s, Normalizer.Form.NFD);
        StringBuilder sb = new StringBuilder(nfd.length());
        for (int i = 0; i < nfd.length(); ) {
            int cp = nfd.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.getType(cp) != Character.NON_SPACING_MARK) {
                sb.appendCodePoint(cp);
            }
        }
        return sb.toString();
    }

    static boolean isWhitespace(int cp) {
        if (cp == ' ' || cp == '\t' || cp == '\n' || cp == '\r') {
            return true;
        }
        return Character.getType(cp) == Character.SPACE_SEPARATOR;
    }

    static boolean isControl(int cp) {
        if (cp == '\t' || cp == '\n' || cp == '\r') {
            return false;
        }
        int t = Character.getType(cp);
        return t == Character.CONTROL || t == Character.FORMAT || t == Character.PRIVATE_USE
                || t == Character.SURROGATE || t == Character.UNASSIGNED;
    }

    static boolean isPunctuation(int cp) {
        if ((cp >= 33 && cp <= 47) || (cp >= 58 && cp <= 64) || (cp >= 91 && cp <= 96) || (cp >= 123 && cp <= 126)) {
            return true;
        }
        return switch (Character.getType(cp)) {
            case Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION,
                 Character.END_PUNCTUATION, Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION,
                 Character.OTHER_PUNCTUATION -> true;
            default -> false;
        };
    }

    static boolean isCjk(int cp) {
        return (cp >= 0x4E00 && cp <= 0x9FFF) || (cp >= 0x3400 && cp <= 0x4DBF)
                || (cp >= 0x20000 && cp <= 0x2A6DF) || (cp >= 0x2A700 && cp <= 0x2B73F)
                || (cp >= 0x2B740 && cp <= 0x2B81F) || (cp >= 0x2B820 && cp <= 0x2CEAF)
                || (cp >= 0xF900 && cp <= 0xFAFF) || (cp >= 0x2F800 && cp <= 0x2FA1F);
    }

    // ------------------------------------------------------------ word piece

    private void wordPiece(String word, List<Integer> out) {
        int len = word.codePointCount(0, word.length());
        if (len > MAX_CHARS_PER_WORD) {
            out.add(unkId);
            return;
        }
        List<Integer> pieces = new ArrayList<>();
        int start = 0;
        while (start < word.length()) {
            int end = word.length();
            Integer found = null;
            int foundEnd = -1;
            while (start < end) {
                String sub = word.substring(start, end);
                if (start > 0) {
                    sub = "##" + sub;
                }
                Integer id = vocab.get(sub);
                if (id != null) {
                    found = id;
                    foundEnd = end;
                    break;
                }
                end = word.offsetByCodePoints(end, -1);
            }
            if (found == null) {
                out.add(unkId);
                return;
            }
            pieces.add(found);
            start = foundEnd;
        }
        out.addAll(pieces);
    }

    @Override
    public String toString() {
        return "WordPieceTokenizer[" + vocab.size() + " pieces]";
    }

    int vocabSize() {
        return vocab.size();
    }
}
