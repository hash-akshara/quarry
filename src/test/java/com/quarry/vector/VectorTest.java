package com.quarry.vector;

import com.quarry.index.IndexFormatException;
import com.quarry.rank.ScoredDoc;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class VectorTest {

    @TempDir
    Path dir;

    static VectorStore randomStore(int n, int dim, long seed) {
        Random rnd = new Random(seed);
        float[] data = new float[n * dim];
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            float[] v = new float[dim];
            for (int d = 0; d < dim; d++) {
                v[d] = (float) rnd.nextGaussian();
            }
            VectorMath.normalize(v);
            System.arraycopy(v, 0, data, i * dim, dim);
            ids.add("doc" + i);
        }
        return new VectorStore("test", ids, dim, data);
    }

    @Test
    void cosineAndNormalize() {
        assertEquals(1.0f, VectorMath.cosine(new float[]{1, 2, 3}, new float[]{2, 4, 6}), 1e-6);
        assertEquals(0.0f, VectorMath.cosine(new float[]{1, 0}, new float[]{0, 1}), 1e-6);
        assertEquals(-1.0f, VectorMath.cosine(new float[]{1, 1}, new float[]{-1, -1}), 1e-6);
        assertEquals(0.0f, VectorMath.cosine(new float[]{0, 0}, new float[]{1, 1}));
        assertArrayEquals(new float[]{0.6f, 0.8f}, VectorMath.normalize(new float[]{3, 4}), 1e-6f);
        assertArrayEquals(new float[]{0, 0}, VectorMath.normalize(new float[]{0, 0}));
        assertThrows(IllegalArgumentException.class, () -> VectorMath.dot(new float[2], new float[3]));
    }

    @Test
    void meanPoolingIgnoresPaddingAndNormalizes() {
        float[][] tokens = {{1, 0}, {3, 0}, {100, 100}}; // third row is padding
        assertArrayEquals(new float[]{1, 0}, OnnxEmbedder.meanPoolAndNormalize(tokens, 2), 1e-6f);
    }

    @Test
    void exactSearchMatchesSortingAllScores() {
        VectorStore store = randomStore(500, 16, 1);
        ExactVectorSearch search = new ExactVectorSearch(store);
        Random rnd = new Random(2);
        for (int t = 0; t < 20; t++) {
            float[] q = store.vector(rnd.nextInt(store.size()));
            List<ScoredDoc> all = new ArrayList<>();
            for (int i = 0; i < store.size(); i++) {
                all.add(new ScoredDoc(i, store.dot(q, i)));
            }
            all.sort(Comparator.comparingDouble(ScoredDoc::score).reversed().thenComparingInt(ScoredDoc::docId));
            assertEquals(all.subList(0, 10), search.search(q, 10));
        }
    }

    @Test
    void exactSearchFindsTheQueryVectorItselfFirst() {
        VectorStore store = randomStore(200, 8, 3);
        List<ScoredDoc> top = new ExactVectorSearch(store).search(store.vector(42), 1);
        assertEquals(42, top.get(0).docId());
        assertEquals(1.0, top.get(0).score(), 1e-5);
    }

    @Test
    void exactSearchEdgeCases() {
        VectorStore store = randomStore(3, 4, 4);
        ExactVectorSearch s = new ExactVectorSearch(store);
        assertEquals(3, s.search(store.vector(0), 100).size());
        assertEquals(0, s.search(store.vector(0), 0).size());
        assertThrows(IllegalArgumentException.class, () -> s.search(new float[5], 1));
        VectorStore empty = new VectorStore("e", List.of(), 4, new float[0]);
        assertEquals(List.of(), new ExactVectorSearch(empty).search(new float[4], 5));
    }

    @Test
    void storeRejectsWrongShape() {
        assertThrows(IllegalArgumentException.class, () -> new VectorStore("x", List.of("a"), 3, new float[4]));
        assertThrows(IllegalArgumentException.class, () -> new VectorStore("x", List.of(), 0, new float[0]));
    }

    @Test
    void vectorFileRoundTrips() throws IOException {
        VectorStore s = randomStore(50, 12, 5);
        Path f = dir.resolve("v.vec");
        VectorIO.save(s, f);
        VectorStore back = VectorIO.load(f);
        assertEquals(s.signature(), back.signature());
        assertEquals(s.docIds(), back.docIds());
        for (int i = 0; i < s.size(); i++) {
            assertArrayEquals(s.vector(i), back.vector(i));
        }
    }

    @Test
    void corruptVectorFileIsRejected() throws IOException {
        Path f = dir.resolve("v.vec");
        VectorIO.save(randomStore(10, 4, 6), f);
        byte[] bytes = Files.readAllBytes(f);
        byte[] flipped = bytes.clone();
        flipped[bytes.length - 20] ^= 0x10;
        Files.write(f, flipped);
        assertThrows(IndexFormatException.class, () -> VectorIO.load(f));
        Files.write(f, Arrays.copyOf(bytes, bytes.length - 3));
        assertThrows(IndexFormatException.class, () -> VectorIO.load(f));
        Files.writeString(f, "not vectors");
        assertThrows(IndexFormatException.class, () -> VectorIO.load(f));
    }
}
