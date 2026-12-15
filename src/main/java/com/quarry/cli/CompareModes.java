package com.quarry.cli;

import com.quarry.data.BeirLoader;
import com.quarry.data.Query;
import com.quarry.eval.Evaluator;
import com.quarry.rank.Bm25Params;
import com.quarry.rank.Bm25Scorer;
import com.quarry.rank.ReciprocalRankFusion;
import com.quarry.rank.ScoredDoc;
import com.quarry.search.Retriever;
import com.quarry.search.SearchMode;
import com.quarry.vector.ExactVectorSearch;
import com.quarry.vector.OnnxEmbedder;
import com.quarry.vector.VectorIO;
import com.quarry.vector.VectorStore;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * nDCG@10 and Recall@100 for keyword, vector (exact cosine) and hybrid (RRF, k=60) on one qrels split.
 * <pre>
 *   CompareModes <data-dir> <index-file> <vectors-file> <model-dir> <split> <out-prefix>
 * </pre>
 * No parameter is tuned here: BM25 uses k1=1.2, b=0.75 and RRF uses k=60, depth 100.
 */
public final class CompareModes {

    public static void main(String[] args) throws IOException {
        if (args.length != 6) {
            System.err.println("usage: CompareModes <data-dir> <index-file> <vectors-file> <model-dir> <split> <out-prefix>");
            System.exit(2);
        }
        Locale.setDefault(Locale.ROOT);
        Path dataDir = Path.of(args[0]);
        Engine engine = new Engine(dataDir, Path.of(args[1]));
        VectorStore vectors = VectorIO.load(Path.of(args[2]));
        for (int i = 0; i < vectors.size(); i++) {
            if (!vectors.docId(i).equals(engine.index.externalId(i))) {
                throw new IllegalStateException("vector file does not match the corpus order at " + i);
            }
        }
        String split = args[4];
        Map<String, Query> queries = BeirLoader.loadQueries(dataDir.resolve("queries.jsonl"));
        Map<String, Map<String, Integer>> qrels = BeirLoader.loadQrels(dataDir.resolve("qrels").resolve(split + ".tsv"));
        Evaluator evaluator = new Evaluator(queries, qrels);

        StringBuilder md = new StringBuilder();
        md.append("# Stage 5c: keyword vs vector vs hybrid\n\n```\n")
                .append("date: ").append(Instant.now()).append('\n')
                .append(Hardware.describe()).append('\n')
                .append("dataset: ").append(dataDir).append(" split=").append(split)
                .append(" queries=").append(qrels.size()).append('\n')
                .append("bm25: k1=1.2 b=0.75 | vectors: ").append(vectors.signature())
                .append(", exact cosine | hybrid: RRF k=").append(ReciprocalRankFusion.DEFAULT_K)
                .append(", depth ").append(Retriever.DEFAULT_FUSION_DEPTH).append(" from each\n```\n\n")
                .append("| Mode | nDCG@10 | Recall@100 |\n|---|---|---|\n");

        try (OnnxEmbedder embedder = new OnnxEmbedder(Path.of(args[3]), OnnxEmbedder.DEFAULT_MAX_TOKENS, 0)) {
            if (!embedder.signature().equals(vectors.signature())) {
                throw new IllegalStateException("vectors were made with " + vectors.signature());
            }
            Retriever retriever = new Retriever(engine.tokenizer, new Bm25Scorer(engine.index, Bm25Params.DEFAULT),
                    embedder, new ExactVectorSearch(vectors), Retriever.DEFAULT_FUSION_DEPTH, ReciprocalRankFusion.DEFAULT_K);
            for (SearchMode mode : SearchMode.values()) {
                StringBuilder run = new StringBuilder();
                Evaluator.Report r = evaluator.evaluate((text, depth) -> {
                    List<ScoredDoc> top = retriever.search(mode, text, depth);
                    List<String> ids = new ArrayList<>(top.size());
                    for (ScoredDoc s : top) {
                        ids.add(engine.index.externalId(s.docId()));
                    }
                    return ids;
                });
                for (String qid : qrels.keySet()) {
                    List<ScoredDoc> top = retriever.search(mode, queries.get(qid).text(), 100);
                    for (int i = 0; i < top.size(); i++) {
                        run.append(String.format("%s Q0 %s %d %.6f quarry-%s%n", qid,
                                engine.index.externalId(top.get(i).docId()), i + 1, top.get(i).score(), mode.id()));
                    }
                }
                Files.writeString(Path.of(args[5] + "-" + mode.id() + ".run"), run);
                md.append(String.format("| %s | %.4f | %.4f |%n", mode.id(), r.meanNdcg10(), r.meanRecall100()));
                System.err.println(mode.id() + " done");
            }
        }
        System.out.print(md);
        Files.writeString(Path.of(args[5] + ".md"), md);
    }
}
