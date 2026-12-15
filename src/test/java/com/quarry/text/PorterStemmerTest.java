package com.quarry.text;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PorterStemmerTest {

    private final PorterStemmer stemmer = new PorterStemmer();

    /** Worked examples from Porter (1980), "An algorithm for suffix stripping", run through all steps. */
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            // step 1a
            "caresses, caress", "ponies, poni", "ties, ti", "caress, caress", "cats, cat",
            // step 1b
            "feed, feed", "agreed, agre", "plastered, plaster", "bled, bled", "motoring, motor", "sing, sing",
            "conflated, conflat", "troubled, troubl", "sized, size", "hopping, hop", "tanned, tan",
            "falling, fall", "hissing, hiss", "fizzed, fizz", "failing, fail", "filing, file",
            // step 1c
            "happy, happi", "sky, sky",
            // step 2 (then later steps)
            "relational, relat", "conditional, condit", "rational, ration", "valenci, valenc",
            "hesitanci, hesit", "digitizer, digit", "conformabli, conform", "radicalli, radic",
            "differentli, differ", "vileli, vile", "analogousli, analog", "vietnamization, vietnam",
            "predication, predic", "operator, oper", "feudalism, feudal", "decisiveness, decis",
            "hopefulness, hope", "callousness, callous", "formaliti, formal", "sensitiviti, sensit",
            "sensibiliti, sensibl",
            // step 3
            "triplicate, triplic", "formative, form", "formalize, formal", "electriciti, electr",
            "electrical, electr", "hopeful, hope", "goodness, good",
            // step 4
            "revival, reviv", "allowance, allow", "inference, infer", "airliner, airlin",
            "gyroscopic, gyroscop", "adjustable, adjust", "defensible, defens", "irritant, irrit",
            "replacement, replac", "adjustment, adjust", "dependent, depend", "adoption, adopt",
            "homologou, homolog", "communism, commun", "activate, activ", "angulariti, angular",
            "homologous, homolog", "effective, effect", "bowdlerize, bowdler",
            // step 5
            "probate, probat", "rate, rate", "cease, ceas", "controll, control", "roll, roll",
            // domain words
            "connections, connect", "connected, connect", "connecting, connect",
            "generalizations, gener", "proteins, protein", "mutations, mutat", "studies, studi"
    })
    void stemsLikeThePaper(String word, String expected) {
        assertEquals(expected, stemmer.stem(word));
    }

    @ParameterizedTest
    @CsvSource({"a, a", "is, is", "as, as"})
    void wordsOfTwoLettersOrLessAreUnchanged(String word, String expected) {
        assertEquals(expected, stemmer.stem(word));
    }

    @Test
    void emptyStringIsUnchanged() {
        assertEquals("", stemmer.stem(""));
    }

    @Test
    void wordsWithDigitsOrNonAsciiLettersAreUnchanged() {
        assertEquals("1990s", stemmer.stem("1990s"));
        assertEquals("covid19", stemmer.stem("covid19"));
        assertEquals("cafés", stemmer.stem("cafés"));
        assertEquals("αβγ", stemmer.stem("αβγ"));
    }

    @Test
    void degenerateWordsDoNotCrash() {
        for (String w : new String[]{"sss", "ies", "eed", "ing", "yyy", "eeeeeed", "ssses", "abli", "ation"}) {
            String stem = stemmer.stem(w);
            assertEquals(false, stem.isEmpty(), () -> "empty stem for " + w);
        }
    }
}
