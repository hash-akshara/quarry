package com.quarry.cli;

import com.quarry.data.BeirLoader;
import com.quarry.data.Document;
import com.quarry.index.IndexBuilder;
import com.quarry.index.IndexIO;
import com.quarry.index.InvertedIndex;
import com.quarry.text.Tokenizer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/**
 * Loads a BEIR corpus, builds the inverted index, saves it, loads it back and
 * prints measured statistics.
 * <pre>
 *   mvn -q compile exec:java -Dexec.args="data/scifact index/scifact.idx 5"
 * </pre>
 * The optional third argument repeats the build to report a median time; the
 * first run includes JIT warm-up, so all runs are printed.
 */
public final class BuildIndex {

    public static void main(String[] args) throws IOException {
        if (args.length < 2) {
            System.err.println("usage: BuildIndex <beir-dataset-dir> <index-file> [repeats]");
            System.exit(2);
        }
        Path dataDir = Path.of(args[0]);
        Path indexFile = Path.of(args[1]);
        int repeats = args.length > 2 ? Integer.parseInt(args[2]) : 1;

        Tokenizer tokenizer = Tokenizer.english();

        long t0 = System.nanoTime();
        List<Document> corpus = BeirLoader.loadCorpus(dataDir.resolve("corpus.jsonl"));
        long loadNanos = System.nanoTime() - t0;

        long[] buildNanos = new long[repeats];
        InvertedIndex index = null;
        for (int r = 0; r < repeats; r++) {
            long s = System.nanoTime();
            IndexBuilder builder = new IndexBuilder(tokenizer);
            for (Document d : corpus) {
                builder.add(d);
            }
            index = builder.build();
            buildNanos[r] = System.nanoTime() - s;
        }

        long s = System.nanoTime();
        IndexIO.save(index, indexFile);
        long saveNanos = System.nanoTime() - s;

        s = System.nanoTime();
        InvertedIndex loaded = IndexIO.load(indexFile, tokenizer.signature());
        long readNanos = System.nanoTime() - s;

        if (loaded.numDocs() != index.numDocs() || loaded.vocabularySize() != index.vocabularySize()
                || loaded.totalPostings() != index.totalPostings()) {
            throw new IllegalStateException("round trip changed the index");
        }

        long[] sorted = buildNanos.clone();
        Arrays.sort(sorted);
        System.out.println("# Quarry stage 1: index build");
        System.out.println("date: " + Instant.now());
        System.out.println(Hardware.describe());
        System.out.println("tokenizer: " + tokenizer.signature());
        System.out.println();
        System.out.println("documents: " + index.numDocs());
        System.out.println("vocabulary (distinct terms): " + index.vocabularySize());
        System.out.println("postings (term, doc) pairs: " + index.totalPostings());
        System.out.println("total tokens: " + index.totalTokens());
        System.out.printf("avg doc length (tokens): %.2f%n", index.avgDocLength());
        System.out.println("corpus file size: " + Files.size(dataDir.resolve("corpus.jsonl")) + " bytes");
        System.out.println("index file size: " + Files.size(indexFile) + " bytes");
        System.out.println();
        System.out.printf("load corpus: %.1f ms%n", loadNanos / 1e6);
        System.out.print("build index runs (ms):");
        for (long n : buildNanos) {
            System.out.printf(" %.1f", n / 1e6);
        }
        System.out.println();
        System.out.printf("build index median: %.1f ms over %d run(s)%n", sorted[repeats / 2] / 1e6, repeats);
        System.out.printf("save index: %.1f ms%n", saveNanos / 1e6);
        System.out.printf("load index: %.1f ms%n", readNanos / 1e6);
    }
}
