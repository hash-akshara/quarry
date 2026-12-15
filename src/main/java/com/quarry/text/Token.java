package com.quarry.text;

/**
 * A normalized term plus where it came from in the original text.
 * The offsets let later stages highlight matched words in the raw abstract.
 *
 * @param term  normalized term (lowercased, stemmed)
 * @param start index of the first char in the original string (inclusive)
 * @param end   index after the last char in the original string (exclusive)
 */
public record Token(String term, int start, int end) {
}
