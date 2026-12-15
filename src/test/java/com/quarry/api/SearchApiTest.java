package com.quarry.api;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SearchApiTest {

    @TempDir
    static Path tmp;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("quarry.data-dir", () -> Path.of("src/test/resources/tiny").toAbsolutePath().toString());
        r.add("quarry.index-file", () -> tmp.resolve("tiny.idx").toString());
        r.add("quarry.vector.enabled", () -> "false");
    }

    @Autowired
    MockMvc mvc;

    @Test
    void searchReturnsRankedHitsWithHighlightsAndTiming() throws Exception {
        mvc.perform(get("/search").param("q", "Vitamin D fractures"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query").value("Vitamin D fractures"))
                .andExpect(jsonPath("$.mode").value("keyword"))
                .andExpect(jsonPath("$.k").value(10))
                .andExpect(jsonPath("$.count").value(2))
                .andExpect(jsonPath("$.tookMs", greaterThanOrEqualTo(0.0)))
                .andExpect(jsonPath("$.results[0].rank").value(1))
                .andExpect(jsonPath("$.results[0].id").value("d1"))
                .andExpect(jsonPath("$.results[0].title").value("Vitamin D and fractures"))
                .andExpect(jsonPath("$.results[0].titleHighlights[0].start").value(0))
                .andExpect(jsonPath("$.results[0].titleHighlights[0].end").value(7))
                .andExpect(jsonPath("$.results[1].id").value("d3"));
    }

    @Test
    void kLimitsResults() throws Exception {
        mvc.perform(get("/search").param("q", "vitamin").param("k", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1));
    }

    @Test
    void htmlInDocumentsIsReturnedAsPlainTextForThePageToEscape() throws Exception {
        mvc.perform(get("/search").param("q", "bone density"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results[0].title").value("Bone <b>density</b>"))
                .andExpect(content().contentTypeCompatibleWith("application/json"));
    }

    @Test
    void unknownWordGivesEmptyResults() throws Exception {
        mvc.perform(get("/search").param("q", "xylophone"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(0));
    }

    @Test
    void stopWordOnlyQueryGivesEmptyResults() throws Exception {
        mvc.perform(get("/search").param("q", "the and of"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(0));
    }

    @Test
    void missingQueryIs400() throws Exception {
        mvc.perform(get("/search"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("parameter 'q' must not be empty"))
                .andExpect(jsonPath("$.path").value("/search"));
    }

    @Test
    void blankQueryIs400() throws Exception {
        mvc.perform(get("/search").param("q", "   "))
                .andExpect(status().isBadRequest());
    }

    @Test
    void overlongQueryIs400() throws Exception {
        mvc.perform(get("/search").param("q", "a".repeat(501)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("at most 500")));
    }

    @Test
    void nonIntegerKIs400() throws Exception {
        mvc.perform(get("/search").param("q", "vitamin").param("k", "ten"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("parameter 'k' must be an integer"));
    }

    @Test
    void outOfRangeKIs400() throws Exception {
        for (String k : new String[]{"0", "-1", "101", "99999999999"}) {
            mvc.perform(get("/search").param("q", "vitamin").param("k", k))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void unknownModeIs400() throws Exception {
        mvc.perform(get("/search").param("q", "vitamin").param("mode", "magic"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("parameter 'mode' must be one of keyword, vector, hybrid"));
    }

    @Test
    void vectorModeWhenVectorsAreOffIs503() throws Exception {
        mvc.perform(get("/search").param("q", "vitamin").param("mode", "vector"))
                .andExpect(status().isServiceUnavailable());
        mvc.perform(get("/search").param("q", "vitamin").param("mode", "hybrid"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void modeIsCaseInsensitive() throws Exception {
        mvc.perform(get("/search").param("q", "vitamin").param("mode", "KEYWORD"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("keyword"));
    }

    @Test
    void statsReportsIndex() throws Exception {
        mvc.perform(get("/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents").value(3))
                .andExpect(jsonPath("$.indexFileBytes", greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.bm25.k1").value(1.2))
                .andExpect(jsonPath("$.bm25.b").value(0.75));
    }

    @Test
    void repeatedQueryIsServedFromCacheAndCounted() throws Exception {
        mvc.perform(get("/search").param("q", "Insulin   RESISTANCE").param("k", "5"))
                .andExpect(jsonPath("$.cached").value(false));
        mvc.perform(get("/search").param("q", "insulin resistance").param("k", "5"))
                .andExpect(jsonPath("$.cached").value(true))
                .andExpect(jsonPath("$.results[0].id").value("d2"));
        // a different k is a different entry
        mvc.perform(get("/search").param("q", "insulin resistance").param("k", "6"))
                .andExpect(jsonPath("$.cached").value(false));
        mvc.perform(get("/stats"))
                .andExpect(jsonPath("$.cache.enabled").value(true))
                .andExpect(jsonPath("$.cache.hits", greaterThanOrEqualTo(1)));
    }

    @Test
    void autocompleteCompletesLastWord() throws Exception {
        mvc.perform(get("/autocomplete").param("prefix", "Vitamin D def"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestions[0].text").value("vitamin d deficiency"));
        mvc.perform(get("/autocomplete").param("prefix", "insu"))
                .andExpect(jsonPath("$.suggestions[0].text").value("insulin"))
                .andExpect(jsonPath("$.suggestions[0].weight").value(1));
        mvc.perform(get("/autocomplete").param("prefix", "qqq"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestions.length()").value(0));
    }

    @Test
    void autocompleteValidation() throws Exception {
        mvc.perform(get("/autocomplete")).andExpect(status().isBadRequest());
        mvc.perform(get("/autocomplete").param("prefix", " ")).andExpect(status().isBadRequest());
        mvc.perform(get("/autocomplete").param("prefix", "a".repeat(101))).andExpect(status().isBadRequest());
        mvc.perform(get("/autocomplete").param("prefix", "vit").param("limit", "0")).andExpect(status().isBadRequest());
        mvc.perform(get("/autocomplete").param("prefix", "vit").param("limit", "21")).andExpect(status().isBadRequest());
        mvc.perform(get("/autocomplete").param("prefix", "vit").param("limit", "x")).andExpect(status().isBadRequest());
    }

    @Test
    void healthIsUp() throws Exception {
        mvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.documents").value(3));
    }

    @Test
    void unknownPathIsJson404() throws Exception {
        mvc.perform(get("/nope"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void wrongMethodIs405() throws Exception {
        mvc.perform(post("/search").param("q", "x"))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void pageIsServed() throws Exception {
        mvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Quarry")));
    }
}
