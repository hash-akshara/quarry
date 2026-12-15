package com.quarry.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BeirLoaderTest {

    @TempDir
    Path dir;

    private Path write(String name, String content) throws IOException {
        Path p = dir.resolve(name);
        Files.writeString(p, content);
        return p;
    }

    @Test
    void loadsCorpusInFileOrder() throws IOException {
        Path p = write("corpus.jsonl", """
                {"_id": "10", "title": "Title A", "text": "Body A"}
                {"_id": "2", "title": "Title B", "text": "Body B", "metadata": {}}
                """);
        List<Document> docs = BeirLoader.loadCorpus(p);
        assertEquals(2, docs.size());
        assertEquals(new Document("10", "Title A", "Body A"), docs.get(0));
        assertEquals("2", docs.get(1).id());
        assertEquals("Title B Body B", docs.get(1).searchableText());
    }

    @Test
    void missingOrNullTitleAndTextBecomeEmpty() throws IOException {
        Path p = write("corpus.jsonl", """
                {"_id": "1", "text": "only text"}
                {"_id": "2", "title": null, "text": null}
                """);
        List<Document> docs = BeirLoader.loadCorpus(p);
        assertEquals("only text", docs.get(0).searchableText());
        assertEquals("", docs.get(1).searchableText());
    }

    @Test
    void numericIdsAreReadAsStrings() throws IOException {
        Path p = write("corpus.jsonl", "{\"_id\": 4983, \"title\": \"t\", \"text\": \"x\"}\n");
        assertEquals("4983", BeirLoader.loadCorpus(p).get(0).id());
    }

    @Test
    void blankLinesAreSkipped() throws IOException {
        Path p = write("corpus.jsonl", "\n{\"_id\": \"1\", \"text\": \"a\"}\n   \n\n{\"_id\": \"2\", \"text\": \"b\"}\n");
        assertEquals(2, BeirLoader.loadCorpus(p).size());
    }

    @Test
    void emptyFileGivesEmptyCorpus() throws IOException {
        assertEquals(List.of(), BeirLoader.loadCorpus(write("corpus.jsonl", "")));
    }

    @Test
    void unicodeIsPreserved() throws IOException {
        Path p = write("corpus.jsonl", "{\"_id\": \"1\", \"title\": \"TNF-α\", \"text\": \"Ca²⁺ signalling\"}\n");
        assertEquals("TNF-α Ca²⁺ signalling", BeirLoader.loadCorpus(p).get(0).searchableText());
    }

    @Test
    void malformedJsonNamesFileAndLine() throws IOException {
        Path p = write("corpus.jsonl", "{\"_id\": \"1\", \"text\": \"a\"}\n{\"_id\": \"2\", \"text\": \n");
        DatasetFormatException e = assertThrows(DatasetFormatException.class, () -> BeirLoader.loadCorpus(p));
        assertTrue(e.getMessage().startsWith("corpus.jsonl:2:"), e.getMessage());
    }

    @Test
    void nonObjectLineIsRejected() throws IOException {
        Path p = write("corpus.jsonl", "[1, 2, 3]\n");
        assertThrows(DatasetFormatException.class, () -> BeirLoader.loadCorpus(p));
    }

    @Test
    void missingIdIsRejected() throws IOException {
        Path p = write("corpus.jsonl", "{\"title\": \"t\", \"text\": \"x\"}\n");
        DatasetFormatException e = assertThrows(DatasetFormatException.class, () -> BeirLoader.loadCorpus(p));
        assertTrue(e.getMessage().contains("_id"));
    }

    @Test
    void blankIdIsRejected() throws IOException {
        Path p = write("corpus.jsonl", "{\"_id\": \"  \", \"text\": \"x\"}\n");
        assertThrows(DatasetFormatException.class, () -> BeirLoader.loadCorpus(p));
    }

    @Test
    void duplicateDocumentIdIsRejected() throws IOException {
        Path p = write("corpus.jsonl", "{\"_id\": \"1\", \"text\": \"a\"}\n{\"_id\": \"1\", \"text\": \"b\"}\n");
        DatasetFormatException e = assertThrows(DatasetFormatException.class, () -> BeirLoader.loadCorpus(p));
        assertTrue(e.getMessage().contains("duplicate"));
    }

    @Test
    void missingFileIsAnIoError() {
        assertThrows(UncheckedIOException.class, () -> BeirLoader.loadCorpus(dir.resolve("nope.jsonl")));
    }

    @Test
    void loadsQueries() throws IOException {
        Path p = write("queries.jsonl", """
                {"_id": "1", "text": "0-dimensional biomaterials show inductive properties."}
                {"_id": "3", "text": "1,000 genomes project enables mapping.", "metadata": {}}
                """);
        Map<String, Query> q = BeirLoader.loadQueries(p);
        assertEquals(List.of("1", "3"), List.copyOf(q.keySet()));
        assertEquals("1,000 genomes project enables mapping.", q.get("3").text());
    }

    @Test
    void queryWithoutTextIsRejected() throws IOException {
        Path p = write("queries.jsonl", "{\"_id\": \"1\"}\n");
        assertThrows(DatasetFormatException.class, () -> BeirLoader.loadQueries(p));
    }

    @Test
    void duplicateQueryIdIsRejected() throws IOException {
        Path p = write("queries.jsonl", "{\"_id\": \"1\", \"text\": \"a\"}\n{\"_id\": \"1\", \"text\": \"b\"}\n");
        assertThrows(DatasetFormatException.class, () -> BeirLoader.loadQueries(p));
    }

    @Test
    void loadsQrelsSkippingHeaderAndKeepingZeroScores() throws IOException {
        Path p = write("test.tsv", "query-id\tcorpus-id\tscore\n1\t100\t1\n1\t200\t0\n3\t100\t2\n\n");
        Map<String, Map<String, Integer>> qrels = BeirLoader.loadQrels(p);
        assertEquals(Map.of("100", 1, "200", 0), qrels.get("1"));
        assertEquals(Map.of("100", 2), qrels.get("3"));
        assertEquals(2, qrels.size());
    }

    @Test
    void qrelsWithoutHeaderAreAccepted() throws IOException {
        Path p = write("test.tsv", "1\t100\t1\n");
        assertEquals(Map.of("1", Map.of("100", 1)), BeirLoader.loadQrels(p));
    }

    @Test
    void qrelsWithWindowsLineEndingsAreAccepted() throws IOException {
        Path p = write("test.tsv", "query-id\tcorpus-id\tscore\r\n1\t100\t1\r\n");
        assertEquals(Map.of("1", Map.of("100", 1)), BeirLoader.loadQrels(p));
    }

    @Test
    void qrelsWithWrongColumnCountAreRejected() throws IOException {
        Path p = write("test.tsv", "query-id\tcorpus-id\tscore\n1\t100\n");
        DatasetFormatException e = assertThrows(DatasetFormatException.class, () -> BeirLoader.loadQrels(p));
        assertTrue(e.getMessage().startsWith("test.tsv:2:"), e.getMessage());
    }

    @Test
    void qrelsWithNonIntegerScoreAreRejected() throws IOException {
        Path p = write("test.tsv", "1\t100\thigh\n");
        assertThrows(DatasetFormatException.class, () -> BeirLoader.loadQrels(p));
    }
}
