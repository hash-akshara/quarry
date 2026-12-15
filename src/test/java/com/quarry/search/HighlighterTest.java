package com.quarry.search;

import com.quarry.text.Tokenizer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HighlighterTest {

    private final Highlighter h = new Highlighter(Tokenizer.english());

    private static List<String> marked(Highlighter.Fragment f) {
        return f.highlights().stream().map(s -> f.text().substring(s.start(), s.end())).toList();
    }

    @Test
    void highlightsStemMatchesInOriginalCase() {
        Set<String> terms = h.queryTerms("mutated proteins");
        Highlighter.Fragment f = h.highlight("Protein MUTATIONS and a mutation.", terms);
        assertEquals(List.of("Protein", "MUTATIONS", "mutation"), marked(f));
    }

    @Test
    void stopWordsInQueryAreNotHighlighted() {
        Highlighter.Fragment f = h.highlight("the cell and the nucleus", h.queryTerms("the cell"));
        assertEquals(List.of("cell"), marked(f));
    }

    @Test
    void noQueryTermsMeansNoHighlights() {
        assertEquals(List.of(), h.highlight("anything at all", Set.of()).highlights());
        assertEquals(List.of(), h.highlight("", h.queryTerms("cell")).highlights());
    }

    @Test
    void shortTextIsReturnedWhole() {
        Highlighter.Fragment f = h.snippet("Short text about cells.", h.queryTerms("cells"), 100);
        assertEquals("Short text about cells.", f.text());
        assertEquals(List.of("cells"), marked(f));
    }

    @Test
    void longTextIsCutAroundFirstMatchWithEllipses() {
        String text = "word ".repeat(200) + "insulin resistance " + "tail ".repeat(200);
        Highlighter.Fragment f = h.snippet(text, h.queryTerms("insulin"), 120);
        assertTrue(f.text().startsWith("… "), f.text());
        assertTrue(f.text().endsWith(" …"), f.text());
        assertTrue(f.text().length() <= 120 + 4);
        assertEquals(List.of("insulin"), marked(f));
    }

    @Test
    void longTextWithoutMatchStartsAtBeginning() {
        String text = "alpha ".repeat(100);
        Highlighter.Fragment f = h.snippet(text, h.queryTerms("zebra"), 50);
        assertTrue(f.text().startsWith("alpha"));
        assertTrue(f.text().endsWith(" …"));
    }

    @Test
    void matchNearTheEndKeepsTheEnd() {
        String text = "lead ".repeat(100) + "final insulin";
        Highlighter.Fragment f = h.snippet(text, h.queryTerms("insulin"), 60);
        assertTrue(f.text().endsWith("insulin"), f.text());
        assertEquals(List.of("insulin"), marked(f));
    }

    @Test
    void spansAlwaysFallInsideTheSnippet() {
        String text = ("cell growth and cell death " + "x ".repeat(30)).repeat(20);
        for (int max : new int[]{10, 37, 80, 200}) {
            Highlighter.Fragment f = h.snippet(text, h.queryTerms("cell death"), max);
            for (Highlighter.Span s : f.highlights()) {
                assertTrue(s.start() >= 0 && s.end() <= f.text().length() && s.start() < s.end());
            }
        }
    }

    @Test
    void nonPositiveSnippetLengthIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> h.snippet("x", Set.of(), 0));
    }
}
