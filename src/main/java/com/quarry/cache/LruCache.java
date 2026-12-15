package com.quarry.cache;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

/**
 * A fixed-capacity least-recently-used cache, written from scratch.
 * <p>
 * A {@link HashMap} finds the node for a key in O(1); a doubly linked list keeps
 * nodes in recency order, most recent next to the head sentinel, least recent
 * next to the tail sentinel. A hit unlinks its node and relinks it at the head;
 * an insert into a full cache drops the node before the tail. Every operation
 * is O(1).
 * <p>
 * Thread safety: one lock guards the map and the list together. A read-write
 * lock would not help, because a get also moves its node, so every operation
 * writes. Values are computed <em>outside</em> the lock in
 * {@link #getOrCompute}, so a slow search never blocks other requests; two
 * threads that miss on the same key at once may both compute it, and the
 * second result simply replaces the first.
 * <p>
 * Capacity 0 disables caching: nothing is stored and every lookup is a miss.
 */
public final class LruCache<K, V> {

    private static final class Node<K, V> {
        K key;
        V value;
        Node<K, V> prev;
        Node<K, V> next;
    }

    /** A consistent snapshot of the counters. */
    public record Stats(int capacity, int size, long hits, long misses, long evictions) {
        public double hitRate() {
            long total = hits + misses;
            return total == 0 ? 0.0 : (double) hits / total;
        }
    }

    private final int capacity;
    private final Map<K, Node<K, V>> map;
    private final Node<K, V> head = new Node<>();
    private final Node<K, V> tail = new Node<>();
    private final ReentrantLock lock = new ReentrantLock();
    private long hits;
    private long misses;
    private long evictions;

    public LruCache(int capacity) {
        if (capacity < 0) {
            throw new IllegalArgumentException("capacity must be >= 0, got " + capacity);
        }
        this.capacity = capacity;
        this.map = new HashMap<>(Math.max(16, (int) (capacity / 0.75f) + 1));
        head.next = tail;
        tail.prev = head;
    }

    /** The value for key, or null on a miss. Counts a hit or a miss. */
    public V get(K key) {
        Objects.requireNonNull(key, "key");
        lock.lock();
        try {
            Node<K, V> n = map.get(key);
            if (n == null) {
                misses++;
                return null;
            }
            hits++;
            unlink(n);
            linkAtHead(n);
            return n.value;
        } finally {
            lock.unlock();
        }
    }

    /** Inserts or replaces a value and marks it most recently used. Null values are rejected. */
    public void put(K key, V value) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(value, "value");
        if (capacity == 0) {
            return;
        }
        lock.lock();
        try {
            Node<K, V> n = map.get(key);
            if (n != null) {
                n.value = value;
                unlink(n);
                linkAtHead(n);
                return;
            }
            if (map.size() == capacity) {
                Node<K, V> lru = tail.prev;
                unlink(lru);
                map.remove(lru.key);
                evictions++;
            }
            n = new Node<>();
            n.key = key;
            n.value = value;
            map.put(key, n);
            linkAtHead(n);
        } finally {
            lock.unlock();
        }
    }

    /** Returns the cached value, or computes it without holding the lock, caches it and returns it. */
    public V getOrCompute(K key, Function<? super K, ? extends V> compute) {
        V v = get(key);
        if (v != null) {
            return v;
        }
        V computed = compute.apply(key);
        put(key, computed);
        return computed;
    }

    public int size() {
        lock.lock();
        try {
            return map.size();
        } finally {
            lock.unlock();
        }
    }

    public int capacity() {
        return capacity;
    }

    public Stats stats() {
        lock.lock();
        try {
            return new Stats(capacity, map.size(), hits, misses, evictions);
        } finally {
            lock.unlock();
        }
    }

    /** Removes all entries and resets the counters. */
    public void clear() {
        lock.lock();
        try {
            map.clear();
            head.next = tail;
            tail.prev = head;
            hits = 0;
            misses = 0;
            evictions = 0;
        } finally {
            lock.unlock();
        }
    }

    private void unlink(Node<K, V> n) {
        n.prev.next = n.next;
        n.next.prev = n.prev;
        n.prev = null;
        n.next = null;
    }

    private void linkAtHead(Node<K, V> n) {
        n.next = head.next;
        n.prev = head;
        head.next.prev = n;
        head.next = n;
    }

    /** Keys from most to least recently used. For tests; O(n). */
    List<K> keysByRecency() {
        lock.lock();
        try {
            List<K> keys = new ArrayList<>(map.size());
            for (Node<K, V> n = head.next; n != tail; n = n.next) {
                keys.add(n.key);
            }
            return keys;
        } finally {
            lock.unlock();
        }
    }
}
