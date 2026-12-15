package com.quarry.data;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads datasets in the BEIR layout:
 * <pre>
 *   corpus.jsonl      {"_id": "...", "title": "...", "text": "..."} one per line
 *   queries.jsonl     {"_id": "...", "text": "..."} one per line
 *   qrels/test.tsv    query-id \t corpus-id \t score   (first line is a header)
 * </pre>
 * Every parse error names the file and the 1-based line number, so a broken
 * download fails loudly instead of silently producing a smaller corpus.
 */
public final class BeirLoader {

    private static final ObjectMapper JSON = new ObjectMapper();

    private BeirLoader() {
    }

    /** Loads the whole corpus in file order. Duplicate ids are an error. */
    public static List<Document> loadCorpus(Path corpusJsonl) {
        List<Document> docs = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        forEachJsonLine(corpusJsonl, (node, lineNo) -> {
            String id = requiredText(node, "_id", corpusJsonl, lineNo);
            if (!seen.add(id)) {
                throw new DatasetFormatException(where(corpusJsonl, lineNo) + "duplicate document id '" + id + "'");
            }
            docs.add(new Document(id, optionalText(node, "title"), optionalText(node, "text")));
        });
        return Collections.unmodifiableList(docs);
    }

    /** Loads all queries, keyed by id, in file order. */
    public static Map<String, Query> loadQueries(Path queriesJsonl) {
        Map<String, Query> queries = new LinkedHashMap<>();
        forEachJsonLine(queriesJsonl, (node, lineNo) -> {
            String id = requiredText(node, "_id", queriesJsonl, lineNo);
            String text = requiredText(node, "text", queriesJsonl, lineNo);
            if (queries.putIfAbsent(id, new Query(id, text)) != null) {
                throw new DatasetFormatException(where(queriesJsonl, lineNo) + "duplicate query id '" + id + "'");
            }
        });
        return Collections.unmodifiableMap(queries);
    }

    /**
     * Loads relevance judgements: query id -> (doc id -> graded relevance).
     * Judgements with score 0 are kept, because nDCG needs to know a document
     * was judged non-relevant; evaluation decides what counts as relevant.
     */
    public static Map<String, Map<String, Integer>> loadQrels(Path qrelsTsv) {
        Map<String, Map<String, Integer>> qrels = new LinkedHashMap<>();
        try (BufferedReader reader = Files.newBufferedReader(qrelsTsv, StandardCharsets.UTF_8)) {
            String line;
            int lineNo = 0;
            while ((line = reader.readLine()) != null) {
                lineNo++;
                if (line.isBlank()) {
                    continue;
                }
                String[] cols = line.strip().split("\t");
                if (lineNo == 1 && cols.length >= 1 && cols[0].equalsIgnoreCase("query-id")) {
                    continue; // header
                }
                if (cols.length != 3) {
                    throw new DatasetFormatException(where(qrelsTsv, lineNo) + "expected 3 tab-separated columns, got " + cols.length);
                }
                int score;
                try {
                    score = Integer.parseInt(cols[2].strip());
                } catch (NumberFormatException e) {
                    throw new DatasetFormatException(where(qrelsTsv, lineNo) + "score is not an integer: '" + cols[2] + "'", e);
                }
                qrels.computeIfAbsent(cols[0].strip(), k -> new HashMap<>()).put(cols[1].strip(), score);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read " + qrelsTsv, e);
        }
        qrels.replaceAll((k, v) -> Collections.unmodifiableMap(v));
        return Collections.unmodifiableMap(qrels);
    }

    // ---------------------------------------------------------------- helpers

    @FunctionalInterface
    private interface LineHandler {
        void accept(JsonNode node, int lineNo);
    }

    private static void forEachJsonLine(Path file, LineHandler handler) {
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            int lineNo = 0;
            while ((line = reader.readLine()) != null) {
                lineNo++;
                if (line.isBlank()) {
                    continue;
                }
                JsonNode node;
                try {
                    node = JSON.readTree(line);
                } catch (JsonProcessingException e) {
                    throw new DatasetFormatException(where(file, lineNo) + "invalid JSON: " + e.getOriginalMessage(), e);
                }
                if (node == null || !node.isObject()) {
                    throw new DatasetFormatException(where(file, lineNo) + "expected a JSON object");
                }
                handler.accept(node, lineNo);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read " + file, e);
        }
    }

    private static String requiredText(JsonNode node, String field, Path file, int lineNo) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            throw new DatasetFormatException(where(file, lineNo) + "missing field '" + field + "'");
        }
        String text = value.asText();
        if (text.isBlank() && field.equals("_id")) {
            throw new DatasetFormatException(where(file, lineNo) + "blank '_id'");
        }
        return text;
    }

    private static String optionalText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? "" : value.asText();
    }

    private static String where(Path file, int lineNo) {
        return file.getFileName() + ":" + lineNo + ": ";
    }
}
