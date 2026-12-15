package com.quarry.api;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Runs only when the model has been downloaded (scripts/fetch_model.sh); CI downloads it. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIf("modelPresent")
class VectorApiTest {

    static final Path MODEL = Path.of("models/all-minilm-l6-v2");

    static boolean modelPresent() {
        return Files.exists(MODEL.resolve("model.onnx"));
    }

    @TempDir
    static Path tmp;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("quarry.data-dir", () -> Path.of("src/test/resources/tiny").toAbsolutePath().toString());
        r.add("quarry.index-file", () -> tmp.resolve("tiny.idx").toString());
        r.add("quarry.vector.model-dir", () -> MODEL.toAbsolutePath().toString());
        r.add("quarry.vector.vectors-file", () -> tmp.resolve("tiny.vec").toString());
    }

    @Autowired
    MockMvc mvc;

    @Test
    void vectorModeFindsMeaningWithoutSharedWords() throws Exception {
        // No document contains "diabetic" or "overweight", but d2 is about obesity and diabetes.
        mvc.perform(get("/search").param("q", "overweight people becoming diabetic").param("mode", "vector"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("vector"))
                .andExpect(jsonPath("$.count").value(3))
                .andExpect(jsonPath("$.results[0].id").value("d2"));
    }

    @Test
    void hybridModeReturnsFusedResults() throws Exception {
        mvc.perform(get("/search").param("q", "vitamin D fractures").param("mode", "hybrid"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("hybrid"))
                .andExpect(jsonPath("$.results[0].id").value("d1"));
    }

    @Test
    void statsShowVectors() throws Exception {
        mvc.perform(get("/stats"))
                .andExpect(jsonPath("$.vectors.enabled").value(true))
                .andExpect(jsonPath("$.vectors.dimension").value(384))
                .andExpect(jsonPath("$.vectors.search").value("exact"));
    }
}
