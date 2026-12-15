package com.quarry.cli;

import com.quarry.data.BeirLoader;
import com.quarry.data.Query;
import com.quarry.eval.Metrics;
import com.quarry.rank.ScoredDoc;
import com.quarry.vector.ExactVectorSearch;
import com.quarry.vector.HnswIO;
import com.quarry.vector.HnswIndex;
import com.quarry.vector.OnnxEmbedder;
import com.quarry.vector.VectorIO;
import com.quarry.vector.VectorSearch;
import com.quarry.vector.VectorStore;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * HNSW vs exact search on one dataset: build time, graph size, recall@10 against
 * exact top-10, nDCG@10 against the relevance labels, and single-thread latency.
 * <pre>
 *   HnswBenchmark <data-dir> <vectors-file> <model-dir> <split> <out-prefix> [M,M,...] [efConstruction] [ef,ef,...]
 * </pre>
 * Every timed pass is preceded by an untimed pass over the same queries (JIT warm-up).
 */
public final class HnswBenchmark {

    public static void main(String[] args) throws IOException {
        if (args.length < 5) {
            System.err.println("usage: HnswBenchmark <data-dir> <vectors-file> <model-dir> <split> <out-prefix> [Ms] [efC] [efs]");
            System.exit(2);
        }
        Locale.setDefault(Locale.ROOT);
        Path dataDir = Path.of(args[0]);
        VectorStore store = VectorIO.load(Path.of(args[1]));
        String split = args[3];
        String outPrefix = args[4];
        int[] ms = args.length > 5 ? parse(args[5]) : new int[]{8, 16, 32};
        int efc = args.length > 6 ? Integer.parseInt(args[6]) : 200;
        int[] efs = args.length > 7 ? parse(args[7]) : new int[]{10, 20, 40, 80, 160, 320};

        Map<String, Query> queries = BeirLoader.loadQueries(dataDir.resolve("queries.jsonl"));
        Map<String, Map<String, Integer>> qrels = BeirLoader.loadQrels(dataDir.resolve("qrels").resolve(split + ".tsv"));
        List<String> qids = new ArrayList<>(qrels.keySet());
        List<float[]> qvecs;
        try (OnnxEmbedder embedder = new OnnxEmbedder(Path.of(args[2]), OnnxEmbedder.DEFAULT_MAX_TOKENS, 0)) {
            if (!embedder.signature().equals(store.signature())) {
                throw new IllegalStateException("vectors were made with " + store.signature());
            }
            List<String> texts = qids.stream().map(q -> queries.get(q).text()).toList();
            qvecs = new ArrayList<>();
            for (int i = 0; i < texts.size(); i += 64) {
                qvecs.addAll(embedder.embedBatch(texts.subList(i, Math.min(texts.size(), i + 64))));
            }
        }

        ExactVectorSearch exact = new ExactVectorSearch(store);
        List<Set<Integer>> truth = new ArrayList<>();
        for (float[] q : qvecs) {
            Set<Integer> t = new HashSet<>();
            for (ScoredDoc d : exact.search(q, 10)) {
                t.add(d.docId());
            }
            truth.add(t);
        }

        StringBuilder md = new StringBuilder();
        StringBuilder tsv = new StringBuilder("method\tM\tefConstruction\tefSearch\tbuild_s\tgraph_bytes\trecall@10\tndcg@10\tp50_ms\tp99_ms\tmean_ms\tqps_1thread\n");
        md.append("# Stage 5d: HNSW vs exact vector search\n\n```\n")
                .append("date: ").append(Instant.now()).append('\n')
                .append(Hardware.describe()).append('\n')
                .append("dataset: ").append(dataDir).append(", ").append(store.size()).append(" vectors x ")
                .append(store.dimension()).append(" (").append(store.signature()).append(")\n")
                .append("queries: ").append(qids.size()).append(" (").append(split).append(" split), k=10, single thread\n")
                .append("recall@10 = overlap with exact top-10; nDCG@10 uses the dataset's relevance labels\n")
                .append("latency = vector search only (query embedding excluded), after one warm-up pass\n```\n\n")
                .append("| Method | M | efConstruction | efSearch | Build (s) | Graph file | Recall@10 | nDCG@10 | p50 (ms) | p99 (ms) | QPS (1 thread) |\n")
                .append("|---|---|---|---|---|---|---|---|---|---|---|\n");

        Result ex = measure(exact, qvecs, truth, qids, qrels, store);
        md.append(String.format("| exact | - | - | - | - | - | %.4f | %.4f | %.3f | %.3f | %.0f |%n",
                ex.recall, ex.ndcg, ex.p50, ex.p99, 1000 / ex.mean));
        tsv.append(String.format("exact\t\t\t\t\t\t%.4f\t%.4f\t%.4f\t%.4f\t%.4f\t%.1f%n", ex.recall, ex.ndcg, ex.p50, ex.p99, ex.mean, 1000 / ex.mean));
        System.err.println("exact: " + ex);

        for (int m : ms) {
            long t0 = System.nanoTime();
            HnswIndex h = HnswIndex.build(store, m, efc, efs[0], 42);
            double buildS = (System.nanoTime() - t0) / 1e9;
            Path graph = Path.of(outPrefix + "-M" + m + ".hnsw");
            HnswIO.save(h, graph);
            long bytes = Files.size(graph);
            Files.delete(graph);
            for (int ef : efs) {
                h.setEfSearch(ef);
                Result r = measure(h, qvecs, truth, qids, qrels, store);
                md.append(String.format("| hnsw | %d | %d | %d | %.1f | %.1f MB | %.4f | %.4f | %.3f | %.3f | %.0f |%n",
                        m, efc, ef, buildS, bytes / 1e6, r.recall, r.ndcg, r.p50, r.p99, 1000 / r.mean));
                tsv.append(String.format("hnsw\t%d\t%d\t%d\t%.2f\t%d\t%.4f\t%.4f\t%.4f\t%.4f\t%.4f\t%.1f%n",
                        m, efc, ef, buildS, bytes, r.recall, r.ndcg, r.p50, r.p99, r.mean, 1000 / r.mean));
                System.err.println("M=" + m + " ef=" + ef + ": " + r);
            }
        }
        md.append(String.format("%nVector file: %.1f MB.%n", Files.size(Path.of(args[1])) / 1e6));
        System.out.print(md);
        Files.writeString(Path.of(outPrefix + ".md"), md);
        Files.writeString(Path.of(outPrefix + ".tsv"), tsv);
    }

    private record Result(double recall, double ndcg, double p50, double p99, double mean) {
    }

    private static Result measure(VectorSearch s, List<float[]> qvecs, List<Set<Integer>> truth, List<String> qids,
                                  Map<String, Map<String, Integer>> qrels, VectorStore store) {
        for (float[] q : qvecs) {
            s.search(q, 10); // warm-up
        }
        long[] nanos = new long[qvecs.size()];
        double recall = 0;
        double ndcg = 0;
        for (int i = 0; i < qvecs.size(); i++) {
            long t = System.nanoTime();
            List<ScoredDoc> top = s.search(qvecs.get(i), 10);
            nanos[i] = System.nanoTime() - t;
            int hit = 0;
            List<String> ids = new ArrayList<>();
            for (ScoredDoc d : top) {
                if (truth.get(i).contains(d.docId())) {
                    hit++;
                }
                ids.add(store.docId(d.docId()));
            }
            recall += hit / (double) Math.max(1, truth.get(i).size());
            ndcg += Metrics.ndcgAtK(ids, qrels.get(qids.get(i)), 10);
        }
        Arrays.sort(nanos);
        double mean = Arrays.stream(nanos).average().orElse(0) / 1e6;
        return new Result(recall / qvecs.size(), ndcg / qvecs.size(),
                nanos[nanos.length / 2] / 1e6, nanos[(int) Math.ceil(nanos.length * 0.99) - 1] / 1e6, mean);
    }

    private static int[] parse(String csv) {
        return Arrays.stream(csv.split(",")).mapToInt(Integer::parseInt).toArray();
    }
}
