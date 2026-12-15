package com.quarry.vector;

import com.quarry.rank.ScoredDoc;
import com.quarry.rank.TopK;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.SplittableRandom;

/**
 * Hierarchical Navigable Small World graph (Malkov and Yashunin, 2018), written
 * from scratch, for approximate nearest-neighbour search by cosine similarity
 * over unit vectors.
 * <p>
 * <b>Structure.</b> Every vector is a node in layer 0. Each node also appears in
 * layers 1..L with probability that falls by a factor of M per layer
 * (L = floor(-ln(U) / ln(M))), so upper layers are sparse "express lanes".
 * Each node keeps at most M neighbours per upper layer and 2M in layer 0.
 * <p>
 * <b>Search.</b> Start at the entry point on the top layer and greedily move
 * to any neighbour more similar to the query until stuck; drop a layer and
 * repeat. On layer 0 run a best-first search that keeps the ef best nodes
 * found so far (efSearch), and return the top k. Larger ef = higher recall,
 * slower search. Cost is roughly O(ef * M * log N) distance computations.
 * <p>
 * <b>Insert.</b> Pick the new node's level, descend like a search to that
 * level, then on each layer below find efConstruction candidates and link to
 * M of them chosen with the paper's diversity heuristic (keep a candidate only
 * if it is closer to the new node than to any neighbour already kept). Links
 * are two-way; a neighbour with too many links is pruned with the same heuristic.
 * <p>
 * Build is single-threaded. After build the graph is read-only and searches
 * may run concurrently (each search uses its own visited marks).
 */
public final class HnswIndex implements VectorSearch {

    private final VectorStore store;
    private final int m;
    private final int maxM0;
    private final int efConstruction;
    private volatile int efSearch;
    private final double levelMult;

    /** links[node][level] = {count, n1, n2, ...}; levels beyond a node's own are absent. */
    private final int[][][] links;
    private final int[] levels;
    private int entryPoint = -1;
    private int maxLevel = -1;
    private int size;

    private final ThreadLocal<Visited> visited;

    public HnswIndex(VectorStore store, int m, int efConstruction, int efSearch) {
        this.store = Objects.requireNonNull(store, "store");
        if (m < 2) {
            throw new IllegalArgumentException("M must be >= 2, got " + m);
        }
        if (efConstruction < 1 || efSearch < 1) {
            throw new IllegalArgumentException("efConstruction and efSearch must be >= 1");
        }
        this.m = m;
        this.maxM0 = 2 * m;
        this.efConstruction = efConstruction;
        this.efSearch = efSearch;
        this.levelMult = 1.0 / Math.log(m);
        this.links = new int[store.size()][][];
        this.levels = new int[store.size()];
        int n = store.size();
        this.visited = ThreadLocal.withInitial(() -> new Visited(n));
    }

    /** Builds a graph over every vector in the store, inserted in id order with a fixed seed. */
    public static HnswIndex build(VectorStore store, int m, int efConstruction, int efSearch, long seed) {
        HnswIndex h = new HnswIndex(store, m, efConstruction, efSearch);
        SplittableRandom rnd = new SplittableRandom(seed);
        for (int i = 0; i < store.size(); i++) {
            h.insert(i, h.randomLevel(rnd));
        }
        return h;
    }

    public int m() {
        return m;
    }

    public int efConstruction() {
        return efConstruction;
    }

    public int efSearch() {
        return efSearch;
    }

    /** efSearch can be changed after build; it only affects searching. */
    public void setEfSearch(int ef) {
        if (ef < 1) {
            throw new IllegalArgumentException("efSearch must be >= 1");
        }
        this.efSearch = ef;
    }

    public int size() {
        return size;
    }

    public int maxLevel() {
        return maxLevel;
    }

    int randomLevel(SplittableRandom rnd) {
        double u = 1.0 - rnd.nextDouble(); // (0, 1]
        return (int) Math.floor(-Math.log(u) * levelMult);
    }

    // ------------------------------------------------------------------ search

    @Override
    public List<ScoredDoc> search(float[] query, int k) {
        if (query.length != store.dimension()) {
            throw new IllegalArgumentException("query has dimension " + query.length + ", index has " + store.dimension());
        }
        if (size == 0 || k <= 0) {
            return List.of();
        }
        int ep = entryPoint;
        float epSim = store.dot(query, ep);
        for (int level = maxLevel; level > 0; level--) {
            int[] best = greedyClosest(query, ep, epSim, level);
            ep = best[0];
            epSim = Float.intBitsToFloat(best[1]);
        }
        ScoreHeap found = searchLayer(query, ep, epSim, Math.max(efSearch, k), 0);
        TopK top = new TopK(k);
        while (!found.isEmpty()) {
            float s = found.topScore();
            top.offer(found.pop(), s);
        }
        return top.drainSorted();
    }

    /** Hill-climbs on one layer; returns {node, floatBits(similarity)}. */
    private int[] greedyClosest(float[] q, int ep, float epSim, int level) {
        boolean improved = true;
        while (improved) {
            improved = false;
            int[] nb = links[ep][level];
            for (int i = 1; i <= nb[0]; i++) {
                int c = nb[i];
                float s = store.dot(q, c);
                if (s > epSim || (s == epSim && c < ep)) {
                    ep = c;
                    epSim = s;
                    improved = true;
                }
            }
        }
        return new int[]{ep, Float.floatToIntBits(epSim)};
    }

    /** Best-first search on one layer, returning up to ef nodes as a min-heap (worst at the root). */
    private ScoreHeap searchLayer(float[] q, int ep, float epSim, int ef, int level) {
        Visited seen = visited.get();
        seen.reset();
        seen.mark(ep);
        ScoreHeap candidates = ScoreHeap.max(ef * 2);
        ScoreHeap results = ScoreHeap.min(ef + 1);
        candidates.push(ep, epSim);
        results.push(ep, epSim);
        while (!candidates.isEmpty()) {
            float cSim = candidates.topScore();
            if (results.size() >= ef && cSim < results.topScore()) {
                break; // the best remaining candidate is worse than everything we keep
            }
            int c = candidates.pop();
            int[] nb = links[c][level];
            for (int i = 1; i <= nb[0]; i++) {
                int e = nb[i];
                if (!seen.mark(e)) {
                    continue;
                }
                float s = store.dot(q, e);
                if (results.size() < ef || s > results.topScore()) {
                    candidates.push(e, s);
                    results.push(e, s);
                    if (results.size() > ef) {
                        results.pop();
                    }
                }
            }
        }
        return results;
    }

    // ------------------------------------------------------------------ insert

    void insert(int node, int level) {
        float[] q = store.vector(node);
        levels[node] = level;
        links[node] = new int[level + 1][];
        for (int l = 0; l <= level; l++) {
            links[node][l] = new int[(l == 0 ? maxM0 : m) + 1];
        }
        size++;
        if (entryPoint < 0) {
            entryPoint = node;
            maxLevel = level;
            return;
        }
        int ep = entryPoint;
        float epSim = store.dot(q, ep);
        for (int l = maxLevel; l > level; l--) {
            int[] best = greedyClosest(q, ep, epSim, l);
            ep = best[0];
            epSim = Float.intBitsToFloat(best[1]);
        }
        for (int l = Math.min(level, maxLevel); l >= 0; l--) {
            ScoreHeap found = searchLayer(q, ep, epSim, efConstruction, l);
            int n = found.size();
            int[] cand = new int[n];
            float[] candSim = new float[n];
            for (int i = n - 1; i >= 0; i--) { // pop worst first -> fill from the back -> best first
                candSim[i] = found.topScore();
                cand[i] = found.pop();
            }
            int cap = l == 0 ? maxM0 : m;
            int[] chosen = selectNeighbors(cand, candSim, n, m);
            for (int c : chosen) {
                addLink(node, c, l);
                addLink(c, node, l);
                if (links[c][l][0] > cap) {
                    prune(c, l, cap);
                }
            }
            ep = cand[0];
            epSim = candSim[0];
        }
        if (level > maxLevel) {
            maxLevel = level;
            entryPoint = node;
        }
    }

    private void addLink(int from, int to, int level) {
        int[] nb = links[from][level];
        int count = nb[0];
        if (count + 1 >= nb.length) {
            nb = Arrays.copyOf(nb, nb.length + 1); // temporary overflow slot, pruned right after
            links[from][level] = nb;
        }
        nb[count + 1] = to;
        nb[0] = count + 1;
    }

    /** Re-selects a node's neighbours with the heuristic when it has more than cap. */
    private void prune(int node, int level, int cap) {
        int[] nb = links[node][level];
        int n = nb[0];
        Integer[] order = new Integer[n];
        float[] sims = new float[n];
        for (int i = 0; i < n; i++) {
            order[i] = i;
            sims[i] = store.dotRows(node, nb[i + 1]);
        }
        Arrays.sort(order, (a, b) -> {
            int c = Float.compare(sims[b], sims[a]);
            return c != 0 ? c : Integer.compare(nb[a + 1], nb[b + 1]);
        });
        int[] cand = new int[n];
        float[] candSim = new float[n];
        for (int i = 0; i < n; i++) {
            cand[i] = nb[order[i] + 1];
            candSim[i] = sims[order[i]];
        }
        int[] chosen = selectNeighbors(cand, candSim, n, cap);
        int[] fresh = new int[cap + 1];
        fresh[0] = chosen.length;
        System.arraycopy(chosen, 0, fresh, 1, chosen.length);
        links[node][level] = fresh;
    }

    /**
     * The paper's heuristic (algorithm 4, without extending candidates): walk
     * candidates from most to least similar and keep one only if it is more
     * similar to the base node than to every neighbour kept so far. This spreads
     * links in different directions. If fewer than max survive, the best
     * discarded ones fill the remaining slots ("keepPrunedConnections").
     */
    private int[] selectNeighbors(int[] cand, float[] candSim, int n, int max) {
        int[] kept = new int[Math.min(max, n)];
        int keptCount = 0;
        int[] discarded = new int[n];
        int discardedCount = 0;
        for (int i = 0; i < n && keptCount < max; i++) {
            int c = cand[i];
            boolean good = true;
            for (int j = 0; j < keptCount; j++) {
                if (store.dotRows(c, kept[j]) > candSim[i]) {
                    good = false;
                    break;
                }
            }
            if (good) {
                kept[keptCount++] = c;
            } else {
                discarded[discardedCount++] = c;
            }
        }
        for (int i = 0; i < discardedCount && keptCount < kept.length; i++) {
            kept[keptCount++] = discarded[i];
        }
        return Arrays.copyOf(kept, keptCount);
    }

    // ------------------------------------------------------------------ persistence support

    VectorStore store() {
        return store;
    }

    int level(int node) {
        return levels[node];
    }

    int entryPoint() {
        return entryPoint;
    }

    /** Neighbours of node on a level (a copy). */
    public int[] neighbors(int node, int level) {
        int[] nb = links[node][level];
        return Arrays.copyOfRange(nb, 1, nb[0] + 1);
    }

    /** Used by HnswIO to rebuild a saved graph without re-inserting. */
    void restore(int node, int level, int[][] nodeLinks) {
        levels[node] = level;
        links[node] = nodeLinks;
        size++;
    }

    void restoreEntry(int entry, int top) {
        this.entryPoint = entry;
        this.maxLevel = top;
    }

    /** Per-thread visited marks: a stamp array reset in O(1) by bumping the generation. */
    private static final class Visited {
        private final int[] stamp;
        private int generation;

        Visited(int n) {
            stamp = new int[n];
        }

        void reset() {
            generation++;
            if (generation == Integer.MAX_VALUE) {
                Arrays.fill(stamp, 0);
                generation = 1;
            }
        }

        /** Marks n; returns false if it was already marked in this generation. */
        boolean mark(int n) {
            if (stamp[n] == generation) {
                return false;
            }
            stamp[n] = generation;
            return true;
        }
    }
}
