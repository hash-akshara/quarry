package com.quarry.api;

import com.quarry.cache.LruCache;
import com.quarry.data.Document;
import com.quarry.rank.ScoredDoc;
import com.quarry.search.Highlighter;
import com.quarry.search.SearchMode;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Runs a search and builds the hits shown to users (titles, snippets, highlights),
 * with an LRU cache of finished hit lists in front.
 */
@Service
public class SearchService {

    static final int SNIPPET_CHARS = 320;

    /** What a cached result depends on. The query is normalized so trivial variants share an entry. */
    public record CacheKey(String query, int k, SearchMode mode) {
    }

    public record Hit(int rank, String id, String title, double score,
                      List<Highlighter.Span> titleHighlights,
                      String snippet, List<Highlighter.Span> snippetHighlights) {
    }

    /** Hits plus whether they came from the cache. */
    public record Outcome(List<Hit> hits, boolean cached) {
    }

    private final SearchEngine engine;
    private final Highlighter highlighter;
    private final LruCache<CacheKey, List<Hit>> cache;
    private final boolean cacheEnabled;

    public SearchService(SearchEngine engine, QuarryProperties props) {
        this.engine = engine;
        this.highlighter = new Highlighter(engine.tokenizer());
        this.cacheEnabled = props.cache().enabled() && props.cache().capacity() > 0;
        this.cache = new LruCache<>(cacheEnabled ? props.cache().capacity() : 0);
    }

    /**
     * Both the keyword tokenizer and the embedding model are case-insensitive, so
     * case and runs of whitespace never change results and are folded into one key.
     */
    static String normalize(String query) {
        return query.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    public Outcome search(String query, int k, SearchMode mode) {
        CacheKey key = new CacheKey(normalize(query), k, mode);
        if (cacheEnabled) {
            List<Hit> cached = cache.get(key);
            if (cached != null) {
                return new Outcome(cached, true);
            }
        }
        List<Hit> hits = compute(key);
        if (cacheEnabled) {
            cache.put(key, hits);
        }
        return new Outcome(hits, false);
    }

    public Set<String> queryTerms(String query) {
        return highlighter.queryTerms(query);
    }

    public boolean cacheEnabled() {
        return cacheEnabled;
    }

    public LruCache.Stats cacheStats() {
        return cache.stats();
    }

    private List<Hit> compute(CacheKey key) {
        List<ScoredDoc> top = engine.search(key.mode(), key.query(), key.k());
        Set<String> terms = highlighter.queryTerms(key.query());
        List<Hit> hits = new ArrayList<>(top.size());
        for (int i = 0; i < top.size(); i++) {
            Document d = engine.document(top.get(i).docId());
            Highlighter.Fragment title = highlighter.highlight(d.title(), terms);
            Highlighter.Fragment snippet = highlighter.snippet(d.text(), terms, SNIPPET_CHARS);
            hits.add(new Hit(i + 1, d.id(), d.title(), top.get(i).score(), title.highlights(),
                    snippet.text(), snippet.highlights()));
        }
        return List.copyOf(hits);
    }
}
