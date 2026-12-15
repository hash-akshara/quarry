package com.quarry.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SearchServiceTest {

    @Test
    void normalizationFoldsCaseAndWhitespace() {
        assertEquals("vitamin d", SearchService.normalize("  Vitamin \t\n D  "));
        assertEquals("tnf-α", SearchService.normalize("TNF-Α"));
    }
}
