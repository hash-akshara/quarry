package com.quarry.suggest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Prefix tree for autocomplete, written from scratch.
 * <p>
 * Each node has its children in a sorted char array (binary search, so no
 * per-node HashMap overhead). Words are added with a weight; after
 * {@link #freeze()}, every node caches the top {@code maxSuggestions} words
 * below it, so a lookup is O(length of prefix + suggestions returned),
 * independent of how many words share the prefix. Freezing costs
 * O(total nodes x maxSuggestions) via one post-order merge.
 * <p>
 * Ranking: higher weight first, then alphabetical, so results are stable.
 * Build is single-threaded; after freeze() the trie is read-only and thread-safe.
 */
public final class Trie {

    /** A completion with its weight (here, the number of documents containing it). */
    public record Suggestion(String word, long weight) {
    }

    private static final class Node {
        char[] keys = new char[0];
        Node[] kids = new Node[0];
        String word;      // non-null if a word ends here
        long weight;
        Suggestion[] top = new Suggestion[0];

        Node child(char c) {
            int i = Arrays.binarySearch(keys, c);
            return i >= 0 ? kids[i] : null;
        }

        Node childOrCreate(char c) {
            int i = Arrays.binarySearch(keys, c);
            if (i >= 0) {
                return kids[i];
            }
            int at = -i - 1;
            char[] nk = new char[keys.length + 1];
            Node[] nc = new Node[kids.length + 1];
            System.arraycopy(keys, 0, nk, 0, at);
            System.arraycopy(kids, 0, nc, 0, at);
            nk[at] = c;
            nc[at] = new Node();
            System.arraycopy(keys, at, nk, at + 1, keys.length - at);
            System.arraycopy(kids, at, nc, at + 1, kids.length - at);
            keys = nk;
            kids = nc;
            return nc[at];
        }
    }

    private final Node root = new Node();
    private final int maxSuggestions;
    private int words;
    private int nodes = 1;
    private boolean frozen;

    public Trie(int maxSuggestions) {
        if (maxSuggestions < 1) {
            throw new IllegalArgumentException("maxSuggestions must be >= 1");
        }
        this.maxSuggestions = maxSuggestions;
    }

    /** Adds weight to a word (adding the same word twice sums the weights). Empty words are ignored. */
    public void add(String word, long weight) {
        Objects.requireNonNull(word, "word");
        if (frozen) {
            throw new IllegalStateException("trie is frozen");
        }
        if (weight < 0) {
            throw new IllegalArgumentException("weight must be >= 0");
        }
        if (word.isEmpty()) {
            return;
        }
        Node n = root;
        for (int i = 0; i < word.length(); i++) {
            Node next = n.child(word.charAt(i));
            if (next == null) {
                next = n.childOrCreate(word.charAt(i));
                nodes++;
            }
            n = next;
        }
        if (n.word == null) {
            n.word = word;
            words++;
        }
        n.weight += weight;
    }

    /** Precomputes the top suggestions of every node. Call once, after all adds. */
    public Trie freeze() {
        if (!frozen) {
            computeTop(root);
            frozen = true;
        }
        return this;
    }

    /** Up to limit completions of prefix, best first. The trie must be frozen. */
    public List<Suggestion> complete(String prefix, int limit) {
        if (!frozen) {
            throw new IllegalStateException("call freeze() first");
        }
        if (limit < 1 || prefix == null) {
            return List.of();
        }
        Node n = root;
        for (int i = 0; i < prefix.length() && n != null; i++) {
            n = n.child(prefix.charAt(i));
        }
        if (n == null) {
            return List.of();
        }
        int count = Math.min(limit, n.top.length);
        return List.of(Arrays.copyOf(n.top, count));
    }

    public boolean contains(String word) {
        Node n = root;
        for (int i = 0; i < word.length() && n != null; i++) {
            n = n.child(word.charAt(i));
        }
        return n != null && n.word != null;
    }

    public int wordCount() {
        return words;
    }

    public int nodeCount() {
        return nodes;
    }

    /** Post-order: a node's top list is the best of its own word and its children's top lists. */
    private void computeTop(Node n) {
        List<Suggestion> pool = new ArrayList<>();
        if (n.word != null) {
            pool.add(new Suggestion(n.word, n.weight));
        }
        for (Node kid : n.kids) {
            computeTop(kid);
            pool.addAll(Arrays.asList(kid.top));
        }
        pool.sort((a, b) -> {
            int c = Long.compare(b.weight(), a.weight());
            return c != 0 ? c : a.word().compareTo(b.word());
        });
        n.top = pool.subList(0, Math.min(maxSuggestions, pool.size())).toArray(new Suggestion[0]);
    }
}
