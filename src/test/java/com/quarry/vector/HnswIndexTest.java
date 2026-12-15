package com.quarry.vector;

import com.quarry.index.IndexFormatException;
import com.quarry.rank.ScoredDoc;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HnswIndexTest {

    @TempDir
    Path dir;

    private static double recallAt10(HnswIndex h, ExactVectorSearch exact, VectorStore queries) {
        double sum = 0;
        for (int i = 0; i < queries.size(); i++) {
            float[] q = queries.vector(i);
            Set<Integer> truth = new HashSet<>();
            for (ScoredDoc d : exact.search(q, 10)) {
                truth.add(d.docId());
            }
            int hit = 0;
            for (ScoredDoc d : h.search(q, 10)) {
                if (truth.contains(d.docId())) {
                    hit++;
                }
            }
            sum += hit / 10.0;
        }
        return sum / queries.size();
    }

    @Test
    void highRecallOnRandomData() {
        VectorStore store = VectorTest.randomStore(3000, 32, 11);
        VectorStore queries = VectorTest.randomStore(100, 32, 12);
        HnswIndex h = HnswIndex.build(store, 16, 200, 100, 42);
        double recall = recallAt10(h, new ExactVectorSearch(store), queries);
        assertTrue(recall > 0.95, "recall@10 = " + recall);
    }

    @Test
    void largerEfSearchDoesNotLowerRecall() {
        VectorStore store = VectorTest.randomStore(3000, 32, 13);
        VectorStore queries = VectorTest.randomStore(100, 32, 14);
        HnswIndex h = HnswIndex.build(store, 8, 100, 10, 42);
        ExactVectorSearch exact = new ExactVectorSearch(store);
        double low = recallAt10(h, exact, queries);
        h.setEfSearch(200);
        double high = recallAt10(h, exact, queries);
        assertTrue(high >= low, low + " -> " + high);
        assertTrue(high > 0.9, "recall at ef=200 = " + high);
    }

    @Test
    void findsStoredVectorsExactly() {
        VectorStore store = VectorTest.randomStore(1000, 16, 15);
        HnswIndex h = HnswIndex.build(store, 16, 100, 50, 1);
        Random rnd = new Random(1);
        for (int t = 0; t < 50; t++) {
            int i = rnd.nextInt(store.size());
            assertEquals(i, h.search(store.vector(i), 1).get(0).docId());
        }
    }

    @Test
    void resultsAreSortedAndScoresAreCosines() {
        VectorStore store = VectorTest.randomStore(500, 16, 16);
        HnswIndex h = HnswIndex.build(store, 8, 64, 64, 2);
        float[] q = store.vector(7);
        List<ScoredDoc> top = h.search(q, 20);
        assertEquals(20, top.size());
        for (int i = 1; i < top.size(); i++) {
            assertTrue(top.get(i - 1).score() >= top.get(i).score());
        }
        for (ScoredDoc d : top) {
            assertEquals(store.dot(q, d.docId()), d.score(), 1e-6);
        }
    }

    @Test
    void neighbourListsRespectCapsAndHaveNoSelfLinks() {
        VectorStore store = VectorTest.randomStore(2000, 16, 17);
        HnswIndex h = HnswIndex.build(store, 6, 50, 50, 3);
        for (int node = 0; node < store.size(); node++) {
            for (int l = 0; l <= h.level(node); l++) {
                int[] nb = h.neighbors(node, l);
                assertTrue(nb.length <= (l == 0 ? 12 : 6));
                Set<Integer> unique = new HashSet<>();
                for (int x : nb) {
                    assertTrue(x != node, "self link at " + node);
                    assertTrue(h.level(x) >= l, "neighbour below its layer");
                    assertTrue(unique.add(x), "duplicate link");
                }
            }
        }
    }

    @Test
    void levelsFollowTheGeometricDistribution() {
        HnswIndex h = new HnswIndex(VectorTest.randomStore(1, 2, 1), 16, 10, 10);
        SplittableRandom rnd = new SplittableRandom(5);
        int n = 200_000;
        int atLeast1 = 0;
        for (int i = 0; i < n; i++) {
            if (h.randomLevel(rnd) >= 1) {
                atLeast1++;
            }
        }
        // P(level >= 1) = 1/M = 0.0625
        assertEquals(0.0625, atLeast1 / (double) n, 0.003);
    }

    @Test
    void edgeCases() {
        VectorStore empty = new VectorStore("e", List.of(), 4, new float[0]);
        assertEquals(List.of(), HnswIndex.build(empty, 4, 10, 10, 1).search(new float[4], 5));
        VectorStore one = VectorTest.randomStore(1, 4, 1);
        HnswIndex h = HnswIndex.build(one, 4, 10, 10, 1);
        assertEquals(1, h.search(one.vector(0), 5).size());
        assertEquals(List.of(), h.search(one.vector(0), 0));
        assertThrows(IllegalArgumentException.class, () -> h.search(new float[3], 1));
        assertThrows(IllegalArgumentException.class, () -> new HnswIndex(one, 1, 10, 10));
        assertThrows(IllegalArgumentException.class, () -> new HnswIndex(one, 4, 0, 10));
        assertThrows(IllegalArgumentException.class, () -> h.setEfSearch(0));
        VectorStore small = VectorTest.randomStore(5, 4, 2);
        assertEquals(5, HnswIndex.build(small, 4, 10, 10, 1).search(small.vector(0), 100).size());
    }

    @Test
    void buildIsDeterministicForASeed() {
        VectorStore store = VectorTest.randomStore(800, 16, 18);
        HnswIndex a = HnswIndex.build(store, 8, 50, 50, 9);
        HnswIndex b = HnswIndex.build(store, 8, 50, 50, 9);
        float[] q = VectorTest.randomStore(1, 16, 99).vector(0);
        assertEquals(a.search(q, 10), b.search(q, 10));
    }

    @Test
    void saveAndLoadGiveIdenticalSearches() throws IOException {
        VectorStore store = VectorTest.randomStore(1500, 16, 19);
        HnswIndex h = HnswIndex.build(store, 8, 64, 40, 4);
        Path f = dir.resolve("g.hnsw");
        HnswIO.save(h, f);
        HnswIndex back = HnswIO.load(f, store, 8, 64, 40);
        VectorStore queries = VectorTest.randomStore(30, 16, 20);
        for (int i = 0; i < queries.size(); i++) {
            assertEquals(h.search(queries.vector(i), 10), back.search(queries.vector(i), 10));
        }
        assertThrows(IndexFormatException.class, () -> HnswIO.load(f, store, 16, 64, 40));
        byte[] bytes = Files.readAllBytes(f);
        bytes[bytes.length - 12] ^= 1;
        Files.write(f, bytes);
        assertThrows(IndexFormatException.class, () -> HnswIO.load(f, store, 8, 64, 40));
    }
}
