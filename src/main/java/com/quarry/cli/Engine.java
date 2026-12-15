package com.quarry.cli;

import com.quarry.data.BeirLoader;
import com.quarry.data.Document;
import com.quarry.index.IndexStore;
import com.quarry.index.InvertedIndex;
import com.quarry.text.Tokenizer;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** Shared startup for the command-line tools: load the corpus and load or build the index. */
final class Engine {

    final Tokenizer tokenizer = Tokenizer.english();
    final List<Document> corpus;
    final InvertedIndex index;

    Engine(Path dataDir, Path indexFile) throws IOException {
        corpus = BeirLoader.loadCorpus(dataDir.resolve("corpus.jsonl"));
        index = IndexStore.loadOrBuild(tokenizer, corpus, indexFile);
    }
}
