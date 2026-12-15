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
 * Evaluates BM25 on one qrels split and writes a summary and per-query metrics.
 * <pre>
 *   Evaluate <data-dir> <index-file> <split> <k1> <b> <out-prefix>
 *   e.g. data/scifact index/scifact.idx test 1.2 0.75 results/stage2-bm25-test
 * </pre>
 * Writes out-prefix.txt (summary + hardware), out-prefix.per-query.tsv and
 * out-prefix.run (top 100 per query in TREC run format, so the metrics can be
 * re-checked with an independent tool such as trec_eval or pytrec_eval).
 */
public final class Evaluate {

    public static void main(String[] args) throws IOException {
        if (args.length != 6) {
            System.err.println("usage: Evaluate <data-dir> <index-file> <split> <k1> <b> <out-prefix>");
            System.exit(2);
        }
        Locale.setDefault(Locale.ROOT);
        Path dataDir = Path.of(args[0]);
        String split = args[2];
        Bm25Params params = new Bm25Params(Double.parseDouble(args[3]), Double.parseDouble(args[4]));
        Path outPrefix = Path.of(args[5]);

        Engine engine = new Engine(dataDir, Path.of(args[1]));
        Map<String, Query> queries = BeirLoader.loadQueries(dataDir.resolve("queries.jsonl"));
        Map<String, Map<String, Integer>> qrels = BeirLoader.loadQrels(dataDir.resolve("qrels").resolve(split + ".tsv"));
        KeywordSearcher searcher = new KeywordSearcher(engine.tokenizer, new Bm25Scorer(engine.index, params), engine.corpus);

        long start = System.nanoTime();
        Evaluator.Report report = new Evaluator(queries, qrels).evaluate(searcher::rankedIds);
        double seconds = (System.nanoTime() - start) / 1e9;

        String summary = String.join("\n",
                "# Quarry stage 2: BM25 evaluation",
                "date: " + Instant.now(),
                Hardware.describe(),
                "dataset: " + dataDir + " split=" + split,
                "tokenizer: " + engine.tokenizer.signature(),
                String.format("bm25: k1=%.3f b=%.3f idf=ln(1+(N-df+0.5)/(df+0.5))", params.k1(), params.b()),
                "documents: " + engine.index.numDocs(),
                "queries evaluated: " + report.numQueries(),
                String.format("nDCG@10: %.4f", report.meanNdcg10()),
                String.format("Recall@100: %.4f", report.meanRecall100()),
                String.format("wall time for all queries (single thread, includes JIT warm-up): %.3f s", seconds),
                "");
        System.out.print(summary);

        Files.createDirectories(outPrefix.toAbsolutePath().getParent());
        Files.writeString(Path.of(outPrefix + ".txt"), summary);
        StringBuilder tsv = new StringBuilder("query-id\tndcg@10\trecall@100\tnum-relevant\tnum-retrieved\n");
        for (Evaluator.QueryResult r : report.perQuery()) {
            tsv.append(String.format("%s\t%.4f\t%.4f\t%d\t%d%n", r.queryId(), r.ndcg10(), r.recall100(),
                    r.numRelevant(), r.numRetrieved()));
        }
        Files.writeString(Path.of(outPrefix + ".per-query.tsv"), tsv);

        Bm25Scorer scorer = new Bm25Scorer(engine.index, params);
        StringBuilder run = new StringBuilder();
        for (String qid : qrels.keySet()) {
            var top = scorer.topK(engine.tokenizer.tokenize(queries.get(qid).text()), 100);
            for (int i = 0; i < top.size(); i++) {
                run.append(String.format("%s Q0 %s %d %.6f quarry-bm25%n", qid,
                        engine.index.externalId(top.get(i).docId()), i + 1, top.get(i).score()));
            }
        }
        Files.writeString(Path.of(outPrefix + ".run"), run);
    }
}
