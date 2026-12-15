package com.quarry.index;

/** The index file is corrupt, truncated, from another version, or built with another tokenizer. */
public class IndexFormatException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public IndexFormatException(String message) {
        super(message);
    }

    public IndexFormatException(String message, Throwable cause) {
        super(message, cause);
    }
}
