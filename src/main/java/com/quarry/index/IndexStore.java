package com.quarry.index;

import com.quarry.data.Document;
import com.quarry.text.Tokenizer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;

/** Loads a saved index if it is usable for this corpus and tokenizer, otherwise builds and saves one. */
public final class IndexStore {

    private static final Logger LOG = Logger.getLogger(IndexStore.class.getName());

    private IndexStore() {
    }

    public static InvertedIndex loadOrBuild(Tokenizer tokenizer, List<Document> corpus, Path indexFile) throws IOException {
        if (Files.exists(indexFile)) {
            try {
                InvertedIndex loaded = IndexIO.load(indexFile, tokenizer.signature());
                if (matches(loaded, corpus)) {
                    return loaded;
                }
                LOG.warning(indexFile + " was built from a different corpus; rebuilding");
            } catch (IndexFormatException e) {
                LOG.warning("cannot use " + indexFile + " (" + e.getMessage() + "); rebuilding");
            }
        }
        IndexBuilder builder = new IndexBuilder(tokenizer);
        corpus.forEach(builder::add);
        InvertedIndex built = builder.build();
        IndexIO.save(built, indexFile);
        return built;
    }

    private static boolean matches(InvertedIndex index, List<Document> corpus) {
        if (index.numDocs() != corpus.size()) {
            return false;
        }
        for (int i = 0; i < corpus.size(); i++) {
            if (!corpus.get(i).id().equals(index.externalId(i))) {
                return false;
            }
        }
        return true;
    }
}
