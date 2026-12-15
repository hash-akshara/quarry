package com.quarry.vector;

import java.util.Arrays;

/**
 * A binary heap of (node, similarity) pairs on primitive arrays, used by HNSW.
 * As a min-heap the root is the least similar node (used for the bounded result
 * set); as a max-heap the root is the most similar (used for the candidate queue).
 * Not thread-safe; each search makes its own.
 */
final class ScoreHeap {

    private final boolean maxHeap;
    private int[] nodes;
    private float[] scores;
    private int size;

    ScoreHeap(boolean maxHeap, int initialCapacity) {
        this.maxHeap = maxHeap;
        this.nodes = new int[Math.max(4, initialCapacity)];
        this.scores = new float[nodes.length];
    }

    static ScoreHeap min(int capacity) {
        return new ScoreHeap(false, capacity);
    }

    static ScoreHeap max(int capacity) {
        return new ScoreHeap(true, capacity);
    }

    int size() {
        return size;
    }

    boolean isEmpty() {
        return size == 0;
    }

    int topNode() {
        return nodes[0];
    }

    float topScore() {
        return scores[0];
    }

    void push(int node, float score) {
        if (size == nodes.length) {
            nodes = Arrays.copyOf(nodes, size * 2);
            scores = Arrays.copyOf(scores, size * 2);
        }
        nodes[size] = node;
        scores[size] = score;
        int i = size++;
        while (i > 0) {
            int p = (i - 1) >>> 1;
            if (!above(i, p)) {
                break;
            }
            swap(i, p);
            i = p;
        }
    }

    /** Removes the root and returns its node. */
    int pop() {
        int top = nodes[0];
        size--;
        if (size > 0) {
            nodes[0] = nodes[size];
            scores[0] = scores[size];
            int i = 0;
            while (true) {
                int l = 2 * i + 1;
                if (l >= size) {
                    break;
                }
                int r = l + 1;
                int c = r < size && above(r, l) ? r : l;
                if (!above(c, i)) {
                    break;
                }
                swap(i, c);
                i = c;
            }
        }
        return top;
    }

    /** True if slot a belongs above slot b. Ties go to the lower node id at the top of a max-heap. */
    private boolean above(int a, int b) {
        if (scores[a] != scores[b]) {
            return maxHeap ? scores[a] > scores[b] : scores[a] < scores[b];
        }
        return maxHeap ? nodes[a] < nodes[b] : nodes[a] > nodes[b];
    }

    private void swap(int a, int b) {
        int n = nodes[a];
        nodes[a] = nodes[b];
        nodes[b] = n;
        float s = scores[a];
        scores[a] = scores[b];
        scores[b] = s;
    }
}
