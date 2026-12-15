package com.quarry.cli;

import com.quarry.data.BeirLoader;
import com.quarry.data.Document;
import com.quarry.index.IndexBuilder;
import com.quarry.index.IndexFormatException;
import com.quarry.index.IndexIO;
import com.quarry.index.InvertedIndex;
import com.quarry.text.Tokenizer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Shared startup for the command-line tools: load the corpus and load or build the index. */
final class Engine {

    final Tokenizer tokenizer = Tokenizer.english();
    final List<Document> corpus;
    final InvertedIndex index;

    Engine(Path dataDir, Path indexFile) throws IOException {
        corpus = BeirLoader.loadCorpus(dataDir.resolve("corpus.jsonl"));
        index = loadOrBuild(indexFile);
    }

    private InvertedIndex loadOrBuild(Path indexFile) throws IOException {
        if (Files.exists(indexFile)) {
            try {
                InvertedIndex loaded = IndexIO.load(indexFile, tokenizer.signature());
                if (loaded.numDocs() == corpus.size()) {
                    return loaded;
                }
                System.err.println("index does not match corpus size; rebuilding");
            } catch (IndexFormatException e) {
                System.err.println("cannot use " + indexFile + " (" + e.getMessage() + "); rebuilding");
            }
        }
        IndexBuilder builder = new IndexBuilder(tokenizer);
        corpus.forEach(builder::add);
        InvertedIndex built = builder.build();
        IndexIO.save(built, indexFile);
        return built;
    }
}
