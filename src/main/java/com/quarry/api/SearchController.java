package com.quarry.api;

import com.quarry.cache.LruCache;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
public class SearchController {

    private final SearchEngine engine;
    private final SearchService service;
    private final QuarryProperties props;

    public SearchController(SearchEngine engine, SearchService service, QuarryProperties props) {
        this.engine = engine;
        this.service = service;
        this.props = props;
    }

    /** tookMs is the server-side time for this request's search, including a cache lookup. */
    public record SearchResult(String query, String mode, int k, List<String> queryTerms,
                               double tookMs, boolean cached, int count, List<SearchService.Hit> results) {
    }

    @GetMapping("/search")
    public SearchResult search(@RequestParam(required = false) String q,
                               @RequestParam(defaultValue = "10") int k) {
        String query = validateQuery(q);
        validateK(k);

        long start = System.nanoTime();
        SearchService.Outcome outcome = service.search(query, k, "keyword");
        double tookMs = (System.nanoTime() - start) / 1e6;
        return new SearchResult(query, "keyword", k, List.copyOf(service.queryTerms(query)), tookMs,
                outcome.cached(), outcome.hits().size(), outcome.hits());
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("documents", engine.index().numDocs());
        s.put("vocabularySize", engine.index().vocabularySize());
        s.put("postings", engine.index().totalPostings());
        s.put("avgDocLength", engine.index().avgDocLength());
        s.put("indexFileBytes", engine.indexFileBytes());
        s.put("bm25", Map.of("k1", engine.bm25Params().k1(), "b", engine.bm25Params().b()));
        s.put("tokenizer", engine.tokenizer().signature());
        s.put("startupMs", engine.startupMillis());
        LruCache.Stats c = service.cacheStats();
        Map<String, Object> cache = new LinkedHashMap<>();
        cache.put("enabled", service.cacheEnabled());
        cache.put("capacity", c.capacity());
        cache.put("size", c.size());
        cache.put("hits", c.hits());
        cache.put("misses", c.misses());
        cache.put("evictions", c.evictions());
        cache.put("hitRate", c.hitRate());
        s.put("cache", cache);
        return s;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("status", "UP", "documents", engine.index().numDocs());
    }

    private String validateQuery(String q) {
        if (q == null || q.isBlank()) {
            throw ApiException.badRequest("parameter 'q' must not be empty");
        }
        String query = q.strip();
        int max = props.limits().maxQueryLength();
        if (query.length() > max) {
            throw ApiException.badRequest("parameter 'q' must be at most " + max + " characters");
        }
        return query;
    }

    private void validateK(int k) {
        int max = props.limits().maxK();
        if (k < 1 || k > max) {
            throw ApiException.badRequest("parameter 'k' must be between 1 and " + max);
        }
    }
}
