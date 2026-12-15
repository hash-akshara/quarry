package com.quarry.api;

import com.quarry.data.Document;
import com.quarry.index.IndexFormatException;
import com.quarry.vector.Embedder;
import com.quarry.vector.ExactVectorSearch;
import com.quarry.vector.OnnxEmbedder;
import com.quarry.vector.VectorIO;
import com.quarry.vector.VectorSearch;
import com.quarry.vector.VectorStore;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

/** The embedding model, the stored document vectors and the vector search over them. */
record VectorComponents(Embedder embedder, VectorStore store, VectorSearch search, String searchName, long fileBytes) {

    private static final Logger LOG = Logger.getLogger(VectorComponents.class.getName());

    static VectorComponents load(QuarryProperties.Vector cfg, List<Document> corpus) throws IOException {
        OnnxEmbedder embedder = new OnnxEmbedder(cfg.modelDir(), OnnxEmbedder.DEFAULT_MAX_TOKENS, 0);
        VectorStore store = loadIfValid(cfg, corpus, embedder);
        if (store == null) {
            LOG.warning("embedding " + corpus.size() + " documents; this runs once and is saved to " + cfg.vectorsFile());
            store = embedAll(corpus, embedder);
            VectorIO.save(store, cfg.vectorsFile());
        }
        VectorSearch search;
        String name;
        switch (cfg.search()) {
            case "exact" -> {
                search = new ExactVectorSearch(store);
                name = "exact";
            }
            case "hnsw" -> {
                search = HnswLoader.loadOrBuild(cfg.hnsw(), store);
                name = "hnsw(M=" + cfg.hnsw().m() + ", efConstruction=" + cfg.hnsw().efConstruction()
                        + ", efSearch=" + cfg.hnsw().efSearch() + ")";
            }
            default -> throw new IllegalArgumentException("quarry.vector.search must be exact or hnsw, got " + cfg.search());
        }
        return new VectorComponents(embedder, store, search, name, Files.size(cfg.vectorsFile()));
    }

    private static VectorStore loadIfValid(QuarryProperties.Vector cfg, List<Document> corpus, Embedder embedder)
            throws IOException {
        if (!Files.exists(cfg.vectorsFile())) {
            return null;
        }
        try {
            VectorStore s = VectorIO.load(cfg.vectorsFile());
            if (!s.signature().equals(embedder.signature()) || s.size() != corpus.size()) {
                LOG.warning(cfg.vectorsFile() + " does not match the model or corpus; re-embedding");
                return null;
            }
            for (int i = 0; i < corpus.size(); i++) {
                if (!corpus.get(i).id().equals(s.docId(i))) {
                    LOG.warning(cfg.vectorsFile() + " is in a different document order; re-embedding");
                    return null;
                }
            }
            return s;
        } catch (IndexFormatException e) {
            LOG.warning("cannot use " + cfg.vectorsFile() + " (" + e.getMessage() + "); re-embedding");
            return null;
        }
    }

    private static VectorStore embedAll(List<Document> corpus, Embedder embedder) {
        int dim = embedder.dimension();
        float[] data = new float[corpus.size() * dim];
        int batch = 32;
        for (int from = 0; from < corpus.size(); from += batch) {
            int to = Math.min(corpus.size(), from + batch);
            List<String> texts = new ArrayList<>();
            for (int i = from; i < to; i++) {
                texts.add(corpus.get(i).searchableText());
            }
            List<float[]> vecs = embedder.embedBatch(texts);
            for (int i = from; i < to; i++) {
                System.arraycopy(vecs.get(i - from), 0, data, i * dim, dim);
            }
        }
        return new VectorStore(embedder.signature(), corpus.stream().map(Document::id).toList(), dim, data);
    }
}
