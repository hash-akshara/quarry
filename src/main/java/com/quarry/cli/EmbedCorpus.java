package com.quarry.cli;

import com.quarry.data.BeirLoader;
import com.quarry.data.Document;
import com.quarry.vector.OnnxEmbedder;
import com.quarry.vector.VectorIO;
import com.quarry.vector.VectorStore;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Embeds every document once and saves the vectors.
 * <pre>
 *   EmbedCorpus <data-dir> <model-dir> <out.vec> [batch=32] [results-file]
 * </pre>
 * Documents are embedded in order of length so each batch pads little, then
 * stored in corpus order so vector i belongs to document i.
 */
public final class EmbedCorpus {

    public static void main(String[] args) throws IOException {
        if (args.length < 3) {
            System.err.println("usage: EmbedCorpus <data-dir> <model-dir> <out.vec> [batch] [results-file]");
            System.exit(2);
        }
        Path dataDir = Path.of(args[0]);
        int batch = args.length > 3 ? Integer.parseInt(args[3]) : 32;
        List<Document> corpus = BeirLoader.loadCorpus(dataDir.resolve("corpus.jsonl"));

        try (OnnxEmbedder embedder = new OnnxEmbedder(Path.of(args[1]), OnnxEmbedder.DEFAULT_MAX_TOKENS, 0)) {
            int dim = embedder.dimension();
            float[] data = new float[corpus.size() * dim];
            Integer[] order = IntStream.range(0, corpus.size()).boxed().toArray(Integer[]::new);
            Arrays.sort(order, Comparator.comparingInt(i -> corpus.get(i).searchableText().length()));

            long start = System.nanoTime();
            for (int from = 0; from < order.length; from += batch) {
                int to = Math.min(order.length, from + batch);
                List<String> texts = new ArrayList<>(to - from);
                for (int i = from; i < to; i++) {
                    texts.add(corpus.get(order[i]).searchableText());
                }
                List<float[]> vecs = embedder.embedBatch(texts);
                for (int i = from; i < to; i++) {
                    System.arraycopy(vecs.get(i - from), 0, data, order[i] * dim, dim);
                }
                if ((from / batch) % 50 == 0) {
                    System.err.printf("%d / %d%n", to, corpus.size());
                }
            }
            double seconds = (System.nanoTime() - start) / 1e9;

            List<String> ids = corpus.stream().map(Document::id).toList();
            VectorStore store = new VectorStore(embedder.signature(), ids, dim, data);
            Path out = Path.of(args[2]);
            VectorIO.save(store, out);

            String report = String.join("\n",
                    "# Quarry stage 5: corpus embedding",
                    "date: " + Instant.now(),
                    Hardware.describe(),
                    "dataset: " + dataDir,
                    "model: " + embedder.signature(),
                    "documents: " + corpus.size(),
                    "dimension: " + dim,
                    "batch size: " + batch,
                    String.format("embedding time: %.1f s (%.1f docs/s)", seconds, corpus.size() / seconds),
                    "vector file: " + out + " (" + Files.size(out) + " bytes)",
                    "");
            System.out.print(report);
            if (args.length > 4) {
                Files.writeString(Path.of(args[4]), report);
            }
        }
    }
}
