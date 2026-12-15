package com.quarry.vector;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Needs the real model (scripts/fetch_model.sh). */
@EnabledIf("modelPresent")
class OnnxEmbedderTest {

    static final Path MODEL = Path.of("models/all-minilm-l6-v2");
    static OnnxEmbedder embedder;

    static boolean modelPresent() {
        return Files.exists(MODEL.resolve("model.onnx"));
    }

    @BeforeAll
    static void load() throws IOException {
        embedder = new OnnxEmbedder(MODEL, OnnxEmbedder.DEFAULT_MAX_TOKENS, 1);
    }

    @AfterAll
    static void close() {
        embedder.close();
    }

    @Test
    void producesUnitVectorsOf384Dimensions() {
        float[] v = embedder.embed("Vitamin D reduces fracture risk.");
        assertEquals(384, v.length);
        assertEquals(1.0, VectorMath.norm(v), 1e-5);
    }

    @Test
    void similarMeaningIsCloserThanUnrelated() {
        float[] a = embedder.embed("Obesity increases the risk of type 2 diabetes.");
        float[] b = embedder.embed("Being overweight makes people more likely to develop diabetes.");
        float[] c = embedder.embed("The stock market closed higher on Friday.");
        assertTrue(VectorMath.dot(a, b) > VectorMath.dot(a, c) + 0.3,
                () -> "similar=" + VectorMath.dot(a, b) + " unrelated=" + VectorMath.dot(a, c));
    }

    @Test
    void batchingAndPaddingDoNotChangeVectors() {
        String shortText = "insulin";
        String longText = "insulin resistance in skeletal muscle is an early defect in type 2 diabetes";
        float[] alone = embedder.embed(shortText);
        float[] batched = embedder.embedBatch(List.of(longText, shortText)).get(1);
        assertArrayEquals(alone, batched, 1e-4f);
    }

    @Test
    void emptyTextStillEmbeds() {
        assertEquals(384, embedder.embed("").length);
        assertEquals(List.of(), embedder.embedBatch(List.of()));
    }

    @Test
    void veryLongTextIsTruncatedNotRejected() {
        assertEquals(384, embedder.embed("cell ".repeat(5000)).length);
    }
}
