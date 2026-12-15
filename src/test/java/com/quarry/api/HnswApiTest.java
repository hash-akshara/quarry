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

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The app with quarry.vector.search=hnsw; builds and saves the graph at startup. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIf("modelPresent")
class HnswApiTest {

    static boolean modelPresent() {
        return Files.exists(VectorApiTest.MODEL.resolve("model.onnx"));
    }

    @TempDir
    static Path tmp;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("quarry.data-dir", () -> Path.of("src/test/resources/tiny").toAbsolutePath().toString());
        r.add("quarry.index-file", () -> tmp.resolve("tiny.idx").toString());
        r.add("quarry.vector.model-dir", () -> VectorApiTest.MODEL.toAbsolutePath().toString());
        r.add("quarry.vector.vectors-file", () -> tmp.resolve("tiny.vec").toString());
        r.add("quarry.vector.search", () -> "hnsw");
        r.add("quarry.vector.hnsw.file", () -> tmp.resolve("tiny.hnsw").toString());
    }

    @Autowired
    MockMvc mvc;

    @Test
    void vectorSearchRunsOnHnsw() throws Exception {
        mvc.perform(get("/search").param("q", "overweight people becoming diabetic").param("mode", "vector"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results[0].id").value("d2"));
        mvc.perform(get("/stats")).andExpect(jsonPath("$.vectors.search", startsWith("hnsw(M=16")));
    }
}
