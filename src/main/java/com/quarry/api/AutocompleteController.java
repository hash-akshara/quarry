package com.quarry.api;

import com.quarry.suggest.Autocomplete;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.logging.Logger;

@RestController
public class AutocompleteController {

    private static final Logger LOG = Logger.getLogger(AutocompleteController.class.getName());
    static final int MAX_PREFIX = 100;

    private final Autocomplete autocomplete;

    public AutocompleteController(SearchEngine engine) {
        long start = System.nanoTime();
        this.autocomplete = Autocomplete.fromCorpus(engine.corpus());
        LOG.info(() -> String.format("autocomplete: %d words, %d trie nodes, built in %d ms",
                autocomplete.vocabularySize(), autocomplete.nodeCount(), (System.nanoTime() - start) / 1_000_000));
    }

    public record Response(String prefix, double tookMs, List<Autocomplete.Completion> suggestions) {
    }

    @GetMapping("/autocomplete")
    public Response complete(@RequestParam(required = false) String prefix,
                             @RequestParam(defaultValue = "8") int limit) {
        if (prefix == null || prefix.isBlank()) {
            throw ApiException.badRequest("parameter 'prefix' must not be empty");
        }
        if (prefix.length() > MAX_PREFIX) {
            throw ApiException.badRequest("parameter 'prefix' must be at most " + MAX_PREFIX + " characters");
        }
        if (limit < 1 || limit > Autocomplete.MAX_SUGGESTIONS) {
            throw ApiException.badRequest("parameter 'limit' must be between 1 and " + Autocomplete.MAX_SUGGESTIONS);
        }
        long start = System.nanoTime();
        List<Autocomplete.Completion> s = autocomplete.complete(prefix.stripLeading(), limit);
        return new Response(prefix, (System.nanoTime() - start) / 1e6, s);
    }
}
