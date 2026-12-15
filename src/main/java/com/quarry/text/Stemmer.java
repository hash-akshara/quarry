package com.quarry.text;

/** Reduces a lowercase word to its stem, e.g. "connections" -> "connect". */
@FunctionalInterface
public interface Stemmer {

    String stem(String word);

    /** A stemmer that leaves words unchanged, useful for tests and ablations. */
    Stemmer NONE = word -> word;
}
