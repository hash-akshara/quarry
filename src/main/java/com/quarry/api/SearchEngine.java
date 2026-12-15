package com.quarry.api;

import com.quarry.data.BeirLoader;
import com.quarry.data.Document;
import com.quarry.index.IndexStore;
import com.quarry.index.InvertedIndex;
import com.quarry.rank.Bm25Params;
import com.quarry.rank.Bm25Scorer;
import com.quarry.rank.ScoredDoc;
import com.quarry.search.Retriever;
import com.quarry.search.SearchMode;
import com.quarry.text.Tokenizer;
import com.quarry.vector.VectorSearch;
import com.quarry.vector.VectorStore;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.logging.Logger;

/**
 * Everything loaded at startup: corpus, inverted index, BM25 and (optionally)
 * the embedding model with the document vectors. Immutable after construction,
 * so it is safe for concurrent requests.
 */
@Component
public class SearchEngine {

    private static final Logger LOG = Logger.getLogger(SearchEngine.class.getName());

    private final Tokenizer tokenizer = Tokenizer.english();
    private final List<Document> corpus;
    private final InvertedIndex index;
    private final Bm25Scorer bm25;
    private final VectorComponents vectors; // null when disabled
    private final Retriever retriever;
    private final long indexFileBytes;
    private final long startupMillis;

    public SearchEngine(QuarryProperties props) throws IOException {
        long start = System.nanoTime();
        corpus = BeirLoader.loadCorpus(props.dataDir().resolve("corpus.jsonl"));
        index = IndexStore.loadOrBuild(tokenizer, corpus, props.indexFile());
        bm25 = new Bm25Scorer(index, new Bm25Params(props.bm25().k1(), props.bm25().b()));
        indexFileBytes = Files.size(props.indexFile());
        QuarryProperties.Vector v = props.vector();
        vectors = v.enabled() ? VectorComponents.load(v, corpus) : null;
        retriever = new Retriever(tokenizer, bm25,
                vectors == null ? null : vectors.embedder(),
                vectors == null ? null : vectors.search(),
                v.fusionDepth(), v.rrfK());
        startupMillis = (System.nanoTime() - start) / 1_000_000;
        LOG.info(() -> "loaded " + corpus.size() + " documents, " + index.vocabularySize() + " terms"
                + (vectors == null ? ", vector search off" : ", vector search " + vectors.searchName())
                + " in " + startupMillis + " ms");
    }

    public List<ScoredDoc> search(SearchMode mode, String query, int k) {
        return retriever.search(mode, query, k);
    }

    public boolean vectorsEnabled() {
        return vectors != null;
    }

    public VectorStore vectorStore() {
        return vectors == null ? null : vectors.store();
    }

    public String vectorSearchName() {
        return vectors == null ? "off" : vectors.searchName();
    }

    public long vectorFileBytes() {
        return vectors == null ? 0 : vectors.fileBytes();
    }

    public Tokenizer tokenizer() {
        return tokenizer;
    }

    public Document document(int docId) {
        return corpus.get(docId);
    }

    public List<Document> corpus() {
        return corpus;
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

    VectorSearch vectorSearch() {
        return vectors == null ? null : vectors.search();
    }

    @PreDestroy
    void close() {
        if (vectors != null) {
            vectors.embedder().close();
        }
    }
}
