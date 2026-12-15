package com.quarry.api;

import com.quarry.data.Document;
import com.quarry.rank.ScoredDoc;
import com.quarry.search.Highlighter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
public class SearchController {

    static final int SNIPPET_CHARS = 320;

    private final SearchEngine engine;
    private final QuarryProperties props;
    private final Highlighter highlighter;

    public SearchController(SearchEngine engine, QuarryProperties props) {
        this.engine = engine;
        this.props = props;
        this.highlighter = new Highlighter(engine.tokenizer());
    }

    public record Hit(int rank, String id, String title, double score,
                      List<Highlighter.Span> titleHighlights,
                      String snippet, List<Highlighter.Span> snippetHighlights) {
    }

    public record SearchResult(String query, String mode, int k, List<String> queryTerms,
                               double tookMs, int count, List<Hit> results) {
    }

    @GetMapping("/search")
    public SearchResult search(@RequestParam(required = false) String q,
                               @RequestParam(defaultValue = "10") int k) {
        String query = validateQuery(q);
        validateK(k);

        long start = System.nanoTime();
        List<ScoredDoc> top = engine.keyword(query, k);
        double tookMs = (System.nanoTime() - start) / 1e6;

        Set<String> terms = highlighter.queryTerms(query);
        List<Hit> hits = new ArrayList<>(top.size());
        for (int i = 0; i < top.size(); i++) {
            Document d = engine.document(top.get(i).docId());
            Highlighter.Fragment title = highlighter.highlight(d.title(), terms);
            Highlighter.Fragment snippet = highlighter.snippet(d.text(), terms, SNIPPET_CHARS);
            hits.add(new Hit(i + 1, d.id(), d.title(), top.get(i).score(), title.highlights(),
                    snippet.text(), snippet.highlights()));
        }
        return new SearchResult(query, "keyword", k, List.copyOf(terms), tookMs, hits.size(), hits);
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
