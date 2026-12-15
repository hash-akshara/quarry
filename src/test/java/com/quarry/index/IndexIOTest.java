package com.quarry.index;

import com.quarry.data.Document;
import com.quarry.text.Stemmer;
import com.quarry.text.Tokenizer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IndexIOTest {

    @TempDir
    Path dir;

    private final Tokenizer tokenizer = Tokenizer.english();

    private InvertedIndex sample() {
        IndexBuilder b = new IndexBuilder(tokenizer);
        b.add(new Document("4983", "Microstructural development of human newborn cerebral white matter",
                "Alterations of the architecture of cerebral white matter in the developing human brain."));
        b.add(new Document("5836", "Induction of myelodysplasia", "TNF-α and IL-6 levels; Ca²⁺ signalling in café cells."));
        b.add(new Document("7912", "", ""));
        return b.build();
    }

    private static void assertSameIndex(InvertedIndex a, InvertedIndex b) {
        assertEquals(a.analyzerSignature(), b.analyzerSignature());
        assertEquals(a.numDocs(), b.numDocs());
        assertEquals(a.totalTokens(), b.totalTokens());
        assertEquals(a.terms(), b.terms());
        for (int d = 0; d < a.numDocs(); d++) {
            assertEquals(a.externalId(d), b.externalId(d));
            assertEquals(a.docLength(d), b.docLength(d));
        }
        for (String t : a.terms()) {
            assertEquals(a.postings(t), b.postings(t), t);
        }
    }

    @Test
    void roundTripPreservesEverything() throws IOException {
        InvertedIndex idx = sample();
        Path f = dir.resolve("idx.bin");
        IndexIO.save(idx, f);
        assertSameIndex(idx, IndexIO.load(f, tokenizer.signature()));
    }

    @Test
    void roundTripOfRandomLargeIndex() throws IOException {
        Random rnd = new Random(42);
        Tokenizer plain = new Tokenizer(Set.of(), Stemmer.NONE, "plain");
        IndexBuilder b = new IndexBuilder(plain);
        for (int d = 0; d < 3000; d++) {
            int n = rnd.nextInt(200);
            String[] words = new String[n];
            for (int i = 0; i < n; i++) {
                words[i] = "t" + (int) Math.abs(rnd.nextGaussian() * 500);
            }
            b.addTerms("doc-" + d, Arrays.asList(words));
        }
        InvertedIndex idx = b.build();
        Path f = dir.resolve("big.bin");
        IndexIO.save(idx, f);
        assertSameIndex(idx, IndexIO.load(f));
    }

    @Test
    void emptyIndexRoundTrips() throws IOException {
        InvertedIndex idx = new IndexBuilder(tokenizer).build();
        Path f = dir.resolve("empty.bin");
        IndexIO.save(idx, f);
        assertSameIndex(idx, IndexIO.load(f));
    }

    @Test
    void savingTwiceGivesIdenticalBytes() throws IOException {
        Path a = dir.resolve("a.bin");
        Path b = dir.resolve("b.bin");
        IndexIO.save(sample(), a);
        IndexIO.save(sample(), b);
        assertTrue(Arrays.equals(Files.readAllBytes(a), Files.readAllBytes(b)));
    }

    @Test
    void saveOverwritesAndLeavesNoTempFiles() throws IOException {
        Path f = dir.resolve("idx.bin");
        Files.writeString(f, "old junk");
        IndexIO.save(sample(), f);
        assertEquals(3, IndexIO.load(f).numDocs());
        try (Stream<Path> files = Files.list(dir)) {
            assertEquals(1, files.count());
        }
    }

    @Test
    void saveCreatesMissingDirectories() throws IOException {
        Path f = dir.resolve("a/b/c/idx.bin");
        IndexIO.save(sample(), f);
        assertTrue(Files.exists(f));
    }

    @Test
    void wrongTokenizerSignatureIsRejected() throws IOException {
        Path f = dir.resolve("idx.bin");
        IndexIO.save(sample(), f);
        IndexFormatException e = assertThrows(IndexFormatException.class, () -> IndexIO.load(f, "other"));
        assertTrue(e.getMessage().contains("rebuild"));
    }

    @Test
    void flippedByteIsDetected() throws IOException {
        Path f = dir.resolve("idx.bin");
        IndexIO.save(sample(), f);
        byte[] bytes = Files.readAllBytes(f);
        // Flip a bit in every position of the payload, one at a time; each must be caught.
        for (int pos = 0; pos < bytes.length; pos++) {
            byte[] copy = bytes.clone();
            copy[pos] ^= 0x01;
            Files.write(f, copy);
            assertThrows(IndexFormatException.class, () -> IndexIO.load(f), "flip at " + pos);
        }
    }

    @Test
    void truncatedFileIsDetected() throws IOException {
        Path f = dir.resolve("idx.bin");
        IndexIO.save(sample(), f);
        byte[] bytes = Files.readAllBytes(f);
        for (int len : new int[]{0, 3, 8, bytes.length / 2, bytes.length - 1}) {
            Files.write(f, Arrays.copyOf(bytes, len));
            assertThrows(IndexFormatException.class, () -> IndexIO.load(f), "length " + len);
        }
    }

    @Test
    void trailingBytesAreDetected() throws IOException {
        Path f = dir.resolve("idx.bin");
        IndexIO.save(sample(), f);
        byte[] bytes = Files.readAllBytes(f);
        byte[] longer = Arrays.copyOf(bytes, bytes.length + 1);
        Files.write(f, longer);
        assertThrows(IndexFormatException.class, () -> IndexIO.load(f));
    }

    @Test
    void nonIndexFileIsRejected() throws IOException {
        Path f = dir.resolve("corpus.jsonl");
        Files.writeString(f, "{\"_id\": \"1\", \"text\": \"hello\"}\n");
        IndexFormatException e = assertThrows(IndexFormatException.class, () -> IndexIO.load(f));
        assertTrue(e.getMessage().contains("magic"));
    }

    @Test
    void varIntRoundTripsBoundaryValues() throws IOException {
        int[] values = {0, 1, 127, 128, 16_383, 16_384, 2_097_151, 2_097_152, 268_435_455, 268_435_456, Integer.MAX_VALUE};
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bos);
        for (int v : values) {
            IndexIO.writeVarInt(out, v);
        }
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(bos.toByteArray()));
        for (int v : values) {
            assertEquals(v, IndexIO.readVarInt(in));
        }
        assertEquals(-1, in.read());
    }

    @Test
    void varIntUsesOneBytePerSmallValue() throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        IndexIO.writeVarInt(new DataOutputStream(bos), 127);
        assertEquals(1, bos.size());
        IndexIO.writeVarInt(new DataOutputStream(bos), 128);
        assertEquals(3, bos.size());
    }

    @Test
    void negativeVarIntIsRejected() {
        DataOutputStream out = new DataOutputStream(new ByteArrayOutputStream());
        assertThrows(IllegalArgumentException.class, () -> IndexIO.writeVarInt(out, -1));
    }

    @Test
    void overlongVarIntIsRejected() {
        byte[] sixBytes = {(byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0x01};
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(sixBytes));
        assertThrows(IndexFormatException.class, () -> IndexIO.readVarInt(in));
    }
}
