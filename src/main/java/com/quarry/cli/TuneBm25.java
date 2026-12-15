package com.quarry.cli;

import com.quarry.data.BeirLoader;
import com.quarry.data.Query;
import com.quarry.eval.Evaluator;
import com.quarry.rank.Bm25Params;
import com.quarry.rank.Bm25Scorer;
import com.quarry.rank.KeywordSearcher;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;

/**
 * Grid search over k1 and b on the TRAIN queries only, picking the best nDCG@10.
 * Refuses to run on the test split, so test queries can never leak into tuning.
 * <pre>
 *   TuneBm25 <data-dir> <index-file> <out-file>
 * </pre>
 */
public final class TuneBm25 {

    static final double[] K1_GRID = {0.4, 0.6, 0.8, 0.9, 1.0, 1.2, 1.4, 1.6, 1.8, 2.0};
    static final double[] B_GRID = {0.3, 0.4, 0.5, 0.6, 0.7, 0.75, 0.8, 0.9, 1.0};

    public static void main(String[] args) throws IOException {
        if (args.length != 3) {
            System.err.println("usage: TuneBm25 <data-dir> <index-file> <out-file>");
            System.exit(2);
        }
        Locale.setDefault(Locale.ROOT);
        Path dataDir = Path.of(args[0]);
        Engine engine = new Engine(dataDir, Path.of(args[1]));
        Map<String, Query> queries = BeirLoader.loadQueries(dataDir.resolve("queries.jsonl"));
        Map<String, Map<String, Integer>> train = BeirLoader.loadQrels(dataDir.resolve("qrels/train.tsv"));
        Map<String, Map<String, Integer>> test = BeirLoader.loadQrels(dataDir.resolve("qrels/test.tsv"));
        for (String qid : train.keySet()) {
            if (test.containsKey(qid)) {
                throw new IllegalStateException("query " + qid + " is in both train and test qrels");
            }
        }
        Evaluator evaluator = new Evaluator(queries, train);

        StringBuilder out = new StringBuilder();
        out.append("# Quarry stage 2: BM25 grid search on TRAIN queries only\n")
                .append("date: ").append(Instant.now()).append('\n')
                .append(Hardware.describe()).append('\n')
                .append("train queries: ").append(train.size()).append('\n')
                .append("k1\tb\tndcg@10\trecall@100\n");
        Bm25Params best = null;
        double bestNdcg = -1;
        for (double k1 : K1_GRID) {
            for (double b : B_GRID) {
                Bm25Params p = new Bm25Params(k1, b);
                KeywordSearcher s = new KeywordSearcher(engine.tokenizer, new Bm25Scorer(engine.index, p), engine.corpus);
                Evaluator.Report r = evaluator.evaluate(s::rankedIds);
                out.append(String.format("%.2f\t%.2f\t%.4f\t%.4f%n", k1, b, r.meanNdcg10(), r.meanRecall100()));
                if (r.meanNdcg10() > bestNdcg) {
                    bestNdcg = r.meanNdcg10();
                    best = p;
                }
            }
        }
        out.append(String.format("best on train: k1=%.2f b=%.2f nDCG@10=%.4f%n", best.k1(), best.b(), bestNdcg));
        System.out.print(out);
        Files.writeString(Path.of(args[2]), out);
    }
}
