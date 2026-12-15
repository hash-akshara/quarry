package com.quarry.cli;

import com.quarry.rank.Bm25Params;
import com.quarry.rank.Bm25Scorer;
import com.quarry.rank.KeywordSearcher;
import com.quarry.rank.SearchHit;
import com.quarry.rank.SearchResponse;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * Interactive keyword search. Type a query, get the top 10. Empty line or Ctrl-D quits.
 * <pre>
 *   mvn -q compile exec:java -Dexec.mainClass=com.quarry.cli.Search \
 *       -Dexec.args="data/scifact index/scifact.idx [k1 b]"
 * </pre>
 */
public final class Search {

    public static void main(String[] args) throws IOException {
        if (args.length != 2 && args.length != 4) {
            System.err.println("usage: Search <beir-dataset-dir> <index-file> [k1 b]");
            System.exit(2);
        }
        Bm25Params params = args.length == 4
                ? new Bm25Params(Double.parseDouble(args[2]), Double.parseDouble(args[3]))
                : Bm25Params.DEFAULT;
        Engine engine = new Engine(Path.of(args[0]), Path.of(args[1]));
        KeywordSearcher searcher = new KeywordSearcher(engine.tokenizer,
                new Bm25Scorer(engine.index, params), engine.corpus);
        System.out.printf("Quarry: %d documents, BM25 k1=%.2f b=%.2f. Empty line to quit.%n",
                engine.index.numDocs(), params.k1(), params.b());

        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        while (true) {
            System.out.print("query> ");
            System.out.flush();
            String line = in.readLine();
            if (line == null || line.isBlank()) {
                return;
            }
            SearchResponse r = searcher.search(line, 10);
            if (r.hits().isEmpty()) {
                System.out.println("  no matches");
            }
            for (SearchHit h : r.hits()) {
                System.out.printf("  %2d. %7.3f  [%s] %s%n", h.rank(), h.score(), h.docId(), shorten(h.title(), 90));
            }
            System.out.printf("  (%d hits in %.3f ms)%n", r.hits().size(), r.tookMillis());
        }
    }

    private static String shorten(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 3) + "...";
    }
}
