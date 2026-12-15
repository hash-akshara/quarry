package com.quarry.text;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TokenizerTest {

    private final Tokenizer english = Tokenizer.english();
    private final Tokenizer plain = new Tokenizer(Set.of(), Stemmer.NONE, "test-plain");

    @Test
    void lowercasesSplitsRemovesStopWordsAndStems() {
        assertEquals(List.of("protein", "mutat", "caus", "diseas"),
                english.tokenize("The Protein mutations are causing the disease."));
    }

    @Test
    void nullEmptyAndWhitespaceGiveNoTokens() {
        assertEquals(List.of(), english.tokenize(null));
        assertEquals(List.of(), english.tokenize(""));
        assertEquals(List.of(), english.tokenize("   \t\n  "));
        assertEquals(List.of(), english.tokenize("!!! ... ---"));
    }

    @Test
    void onlyStopWordsGiveNoTokens() {
        assertEquals(List.of(), english.tokenize("The and of it is to be"));
    }

    @Test
    void stopWordsAreMatchedAfterLowercasing() {
        assertEquals(List.of(), english.tokenize("THE And OF"));
    }

    @Test
    void punctuationAndHyphensSplit() {
        assertEquals(List.of("il", "6", "tnf", "α", "cd4", "t", "cells"),
                plain.tokenize("IL-6, TNF-α; CD4+ T-cells"));
    }

    @Test
    void decimalsSplitOnThePoint() {
        assertEquals(List.of("p", "0", "05"), plain.tokenize("p<0.05"));
    }

    @Test
    void possessiveSIsDropped() {
        assertEquals(List.of("patient", "risk"), plain.tokenize("patient's risk"));
        assertEquals(List.of("alzheimer", "disease"), plain.tokenize("Alzheimer’s disease"));
        assertEquals(List.of("parkinson"), plain.tokenize("Parkinson's"));
    }

    @Test
    void apostropheThatIsNotPossessiveSplits() {
        assertEquals(List.of("don", "t"), plain.tokenize("don't"));
        assertEquals(List.of("it", "sum"), plain.tokenize("it'sum"));
    }

    @Test
    void unicodeLettersAreKeptAndLowercased() {
        assertEquals(List.of("café", "naïve", "δ"), plain.tokenize("Café NAÏVE Δ"));
    }

    @Test
    void symbolsAndEmojiAreSeparators() {
        assertEquals(List.of("dna", "rna"), plain.tokenize("DNA😀→RNA ±"));
    }

    @Test
    void supplementaryLettersAreHandledAsOneCodePoint() {
        // U+1D6FC MATHEMATICAL ITALIC SMALL ALPHA is a letter outside the BMP.
        String alpha = new String(Character.toChars(0x1D6FC));
        assertEquals(List.of("x" + alpha), plain.tokenize("x" + alpha));
    }

    @Test
    void lowercasingIgnoresTheDefaultLocale() {
        Locale saved = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr"));
            assertEquals(List.of("insulin"), plain.tokenize("INSULIN"));
        } finally {
            Locale.setDefault(saved);
        }
    }

    @Test
    void overlongTokensAreDropped() {
        String longRun = "a".repeat(Tokenizer.MAX_TOKEN_LENGTH + 1);
        String maxRun = "b".repeat(Tokenizer.MAX_TOKEN_LENGTH);
        assertEquals(List.of("x", maxRun, "y"), plain.tokenize("x " + longRun + " " + maxRun + " y"));
    }

    @Test
    void offsetsPointAtTheOriginalText() {
        String text = "The Cells' membranes";
        List<Token> tokens = english.analyze(text);
        assertEquals(2, tokens.size());
        assertEquals("cell", tokens.get(0).term());
        assertEquals("Cells", text.substring(tokens.get(0).start(), tokens.get(0).end()));
        assertEquals("membran", tokens.get(1).term());
        assertEquals("membranes", text.substring(tokens.get(1).start(), tokens.get(1).end()));
    }

    @Test
    void duplicatesAreKeptInOrder() {
        assertEquals(List.of("cell", "cell", "cell"), english.tokenize("cell cells Cell"));
    }

    @Test
    void sameTextAlwaysGivesSameTerms() {
        String text = "Vitamin D supplementation reduces fracture risk in elderly women.";
        assertEquals(english.tokenize(text), english.tokenize(text));
        assertTrue(english.signature().contains("porter"));
    }
}
