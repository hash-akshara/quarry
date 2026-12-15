package com.quarry.api;

import com.quarry.data.BeirLoader;
import com.quarry.data.Document;
import com.quarry.index.IndexStore;
import com.quarry.index.InvertedIndex;
import com.quarry.rank.Bm25Params;
import com.quarry.rank.Bm25Scorer;
import com.quarry.rank.ScoredDoc;
import com.quarry.text.Tokenizer;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.logging.Logger;

/**
 * Everything loaded at startup: corpus, inverted index and the BM25 scorer.
 * Immutable after construction, so it is safe for concurrent requests.
 */
@Component
public class SearchEngine {

    private static final Logger LOG = Logger.getLogger(SearchEngine.class.getName());

    private final Tokenizer tokenizer = Tokenizer.english();
    private final List<Document> corpus;
    private final InvertedIndex index;
    private final Bm25Scorer bm25;
    private final long indexFileBytes;
    private final long startupMillis;

    public SearchEngine(QuarryProperties props) throws IOException {
        long start = System.nanoTime();
        corpus = BeirLoader.loadCorpus(props.dataDir().resolve("corpus.jsonl"));
        index = IndexStore.loadOrBuild(tokenizer, corpus, props.indexFile());
        bm25 = new Bm25Scorer(index, new Bm25Params(props.bm25().k1(), props.bm25().b()));
        indexFileBytes = Files.size(props.indexFile());
        startupMillis = (System.nanoTime() - start) / 1_000_000;
        LOG.info(() -> "loaded " + corpus.size() + " documents and " + index.vocabularySize()
                + " terms in " + startupMillis + " ms");
    }

    public List<ScoredDoc> keyword(String query, int k) {
        return bm25.topK(tokenizer.tokenize(query), k);
    }

    public Tokenizer tokenizer() {
        return tokenizer;
    }

    public Document document(int docId) {
        return corpus.get(docId);
    }

    public InvertedIndex index() {
        return index;
    }

    public Bm25Params bm25Params() {
        return bm25.params();
    }

    public long indexFileBytes() {
        return indexFileBytes;
    }

    public long startupMillis() {
        return startupMillis;
    }
}
