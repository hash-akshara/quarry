package com.quarry.cache;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LruCacheTest {

    @Test
    void getReturnsWhatWasPut() {
        LruCache<String, Integer> c = new LruCache<>(2);
        c.put("a", 1);
        assertEquals(1, c.get("a"));
        assertNull(c.get("b"));
    }

    @Test
    void evictsLeastRecentlyUsed() {
        LruCache<String, Integer> c = new LruCache<>(2);
        c.put("a", 1);
        c.put("b", 2);
        c.get("a");          // a is now most recent
        c.put("c", 3);       // evicts b
        assertNull(c.get("b"));
        assertEquals(1, c.get("a"));
        assertEquals(3, c.get("c"));
        assertEquals(1, c.stats().evictions());
    }

    @Test
    void putOfExistingKeyReplacesValueAndRefreshesRecency() {
        LruCache<String, Integer> c = new LruCache<>(2);
        c.put("a", 1);
        c.put("b", 2);
        c.put("a", 10);      // refresh a
        c.put("c", 3);       // evicts b, not a
        assertEquals(10, c.get("a"));
        assertNull(c.get("b"));
        assertEquals(2, c.size());
    }

    @Test
    void recencyOrderIsMaintained() {
        LruCache<String, Integer> c = new LruCache<>(3);
        c.put("a", 1);
        c.put("b", 2);
        c.put("c", 3);
        c.get("a");
        assertEquals(List.of("a", "c", "b"), c.keysByRecency());
    }

    @Test
    void capacityOneKeepsOnlyLatest() {
        LruCache<String, Integer> c = new LruCache<>(1);
        c.put("a", 1);
        c.put("b", 2);
        assertNull(c.get("a"));
        assertEquals(2, c.get("b"));
    }

    @Test
    void capacityZeroDisablesCaching() {
        LruCache<String, Integer> c = new LruCache<>(0);
        c.put("a", 1);
        assertNull(c.get("a"));
        assertEquals(0, c.size());
        AtomicInteger calls = new AtomicInteger();
        c.getOrCompute("a", k -> calls.incrementAndGet());
        c.getOrCompute("a", k -> calls.incrementAndGet());
        assertEquals(2, calls.get());
    }

    @Test
    void getOrComputeComputesOnceThenHits() {
        LruCache<String, Integer> c = new LruCache<>(4);
        AtomicInteger calls = new AtomicInteger();
        assertEquals(5, c.getOrCompute("x", k -> { calls.incrementAndGet(); return 5; }));
        assertEquals(5, c.getOrCompute("x", k -> { calls.incrementAndGet(); return 6; }));
        assertEquals(1, calls.get());
        assertEquals(new LruCache.Stats(4, 1, 1, 1, 0), c.stats());
        assertEquals(0.5, c.stats().hitRate());
    }

    @Test
    void hitRateIsZeroWithNoLookups() {
        assertEquals(0.0, new LruCache<String, String>(3).stats().hitRate());
    }

    @Test
    void clearEmptiesAndResetsCounters() {
        LruCache<String, Integer> c = new LruCache<>(2);
        c.put("a", 1);
        c.get("a");
        c.clear();
        assertEquals(new LruCache.Stats(2, 0, 0, 0, 0), c.stats());
        assertNull(c.get("a"));
        c.put("b", 2);
        assertEquals(List.of("b"), c.keysByRecency());
    }

    @Test
    void nullsAndNegativeCapacityAreRejected() {
        LruCache<String, Integer> c = new LruCache<>(2);
        assertThrows(NullPointerException.class, () -> c.get(null));
        assertThrows(NullPointerException.class, () -> c.put(null, 1));
        assertThrows(NullPointerException.class, () -> c.put("a", null));
        assertThrows(IllegalArgumentException.class, () -> new LruCache<String, Integer>(-1));
    }

    @Test
    void matchesReferenceLruOnRandomOperations() {
        // LinkedHashMap in access order with removeEldestEntry is a known-correct LRU.
        int cap = 7;
        Map<Integer, Integer> ref = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Integer, Integer> e) {
                return size() > cap;
            }
        };
        LruCache<Integer, Integer> c = new LruCache<>(cap);
        Random rnd = new Random(3);
        for (int i = 0; i < 100_000; i++) {
            int key = rnd.nextInt(20);
            if (rnd.nextBoolean()) {
                assertEquals(ref.get(key), c.get(key), "op " + i);
            } else {
                ref.put(key, i);
                c.put(key, i);
            }
            assertEquals(ref.size(), c.size());
        }
        assertEquals(List.copyOf(ref.keySet()).reversed(), c.keysByRecency());
    }

    @Test
    void concurrentUseKeepsInvariants() throws Exception {
        int cap = 50;
        LruCache<Integer, Integer> c = new LruCache<>(cap);
        int threads = 16;
        int opsPerThread = 50_000;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Long>> futures = new java.util.ArrayList<>();
            for (int t = 0; t < threads; t++) {
                int seed = t;
                futures.add(pool.submit(() -> {
                    Random rnd = new Random(seed);
                    start.await();
                    long lookups = 0;
                    for (int i = 0; i < opsPerThread; i++) {
                        int key = rnd.nextInt(200);
                        Integer v = c.getOrCompute(key, k -> k * 2);
                        lookups++;
                        if (v != key * 2) {
                            throw new AssertionError("wrong value for " + key);
                        }
                    }
                    return lookups;
                }));
            }
            start.countDown();
            long total = 0;
            for (Future<Long> f : futures) {
                total += f.get(60, TimeUnit.SECONDS);
            }
            LruCache.Stats s = c.stats();
            assertEquals(total, s.hits() + s.misses());
            assertTrue(s.size() <= cap);
            assertEquals(s.size(), c.keysByRecency().size());
        } finally {
            pool.shutdownNow();
        }
    }
}
