package com.quarry.index;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;
import java.util.zip.CheckedOutputStream;

/**
 * Saves and loads an {@link InvertedIndex} in a compact binary format.
 *
 * <pre>
 * magic        4 bytes   "QIDX"
 * version      int32     1
 * signature    string    tokenizer signature
 * numDocs      varint
 *   per doc:   string externalId, varint length
 * numTerms     varint
 *   per term:  string term, varint df, then df x (varint docIdGap, varint tf)
 * crc32        int64     CRC32 of every byte above
 * </pre>
 * Strings are a varint byte length followed by UTF-8. Terms are written in
 * sorted order so the same index always produces the same bytes.
 * <p>
 * Posting doc ids are stored as gaps from the previous id (the first gap is
 * from -1), and every integer is a varint: 7 bits per byte, high bit set
 * when more bytes follow. Gaps in a sorted list are small, so most fit in one
 * byte. The CRC catches truncated or corrupted files at load time, and the
 * file is written to a temp file and then moved, so a crash mid-save never
 * leaves a half-written index in place.
 */
public final class IndexIO {

    private static final byte[] MAGIC = {'Q', 'I', 'D', 'X'};
    static final int VERSION = 1;

    private IndexIO() {
    }

    public static void save(InvertedIndex index, Path file) throws IOException {
        Path dir = file.toAbsolutePath().getParent();
        if (dir != null) {
            Files.createDirectories(dir);
        }
        Path tmp = Files.createTempFile(dir, file.getFileName().toString(), ".tmp");
        try {
            CRC32 crc = new CRC32();
            try (OutputStream raw = new BufferedOutputStream(Files.newOutputStream(tmp), 1 << 16);
                 CheckedOutputStream checked = new CheckedOutputStream(raw, crc);
                 DataOutputStream out = new DataOutputStream(checked)) {
                writePayload(index, out);
                out.flush();
                // The trailer is written to the raw stream so it is not part of its own checksum.
                new DataOutputStream(raw).writeLong(crc.getValue());
                raw.flush();
            }
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** Loads an index, checking that it was built with the expected tokenizer. */
    public static InvertedIndex load(Path file, String expectedSignature) throws IOException {
        InvertedIndex index = load(file);
        if (!index.analyzerSignature().equals(expectedSignature)) {
            throw new IndexFormatException("index was built with tokenizer '" + index.analyzerSignature()
                    + "' but '" + expectedSignature + "' was requested; rebuild the index");
        }
        return index;
    }

    public static InvertedIndex load(Path file) throws IOException {
        CRC32 crc = new CRC32();
        try (InputStream raw = new BufferedInputStream(Files.newInputStream(file), 1 << 16);
             CheckedInputStream checked = new CheckedInputStream(raw, crc);
             DataInputStream in = new DataInputStream(checked)) {
            InvertedIndex index;
            try {
                index = readPayload(in, Files.size(file));
            } catch (EOFException e) {
                throw new IndexFormatException(file + ": file is truncated", e);
            }
            long computed = crc.getValue();
            long stored;
            try {
                stored = new DataInputStream(raw).readLong();
            } catch (EOFException e) {
                throw new IndexFormatException(file + ": file is truncated (missing checksum)", e);
            }
            if (stored != computed) {
                throw new IndexFormatException(file + ": checksum mismatch, file is corrupt");
            }
            if (raw.read() != -1) {
                throw new IndexFormatException(file + ": unexpected bytes after checksum");
            }
            return index;
        }
    }

    // ------------------------------------------------------------- payload

    private static void writePayload(InvertedIndex index, DataOutputStream out) throws IOException {
        out.write(MAGIC);
        out.writeInt(VERSION);
        writeString(out, index.analyzerSignature());

        List<String> ids = index.externalIds();
        int[] lengths = index.docLengthsArray();
        writeVarInt(out, ids.size());
        for (int i = 0; i < ids.size(); i++) {
            writeString(out, ids.get(i));
            writeVarInt(out, lengths[i]);
        }

        Map<String, PostingList> postings = index.postingsMap();
        List<String> terms = new ArrayList<>(postings.keySet());
        terms.sort(null);
        writeVarInt(out, terms.size());
        for (String term : terms) {
            PostingList p = postings.get(term);
            writeString(out, term);
            writeVarInt(out, p.size());
            int prev = -1;
            for (int i = 0; i < p.size(); i++) {
                writeVarInt(out, p.docId(i) - prev);
                writeVarInt(out, p.freq(i));
                prev = p.docId(i);
            }
        }
    }

    /** fileSize bounds every count: each doc and term needs at least one byte, so larger counts mean corruption. */
    private static InvertedIndex readPayload(DataInputStream in, long fileSize) throws IOException {
        byte[] magic = new byte[MAGIC.length];
        in.readFully(magic);
        for (int i = 0; i < MAGIC.length; i++) {
            if (magic[i] != MAGIC[i]) {
                throw new IndexFormatException("not a Quarry index file (bad magic bytes)");
            }
        }
        int version = in.readInt();
        if (version != VERSION) {
            throw new IndexFormatException("unsupported index version " + version + ", expected " + VERSION);
        }
        String signature = readString(in);

        int numDocs = readVarInt(in);
        if (numDocs > fileSize) {
            throw new IndexFormatException("document count " + numDocs + " exceeds file size");
        }
        List<String> ids = new ArrayList<>(numDocs);
        int[] lengths = new int[numDocs];
        for (int i = 0; i < numDocs; i++) {
            ids.add(readString(in));
            lengths[i] = readVarInt(in);
        }

        int numTerms = readVarInt(in);
        if (numTerms > fileSize) {
            throw new IndexFormatException("term count " + numTerms + " exceeds file size");
        }
        Map<String, PostingList> postings = new HashMap<>(numTerms * 2);
        for (int t = 0; t < numTerms; t++) {
            String term = readString(in);
            int df = readVarInt(in);
            if (df == 0 || df > numDocs) {
                throw new IndexFormatException("term '" + term + "' has invalid document frequency " + df);
            }
            int[] docIds = new int[df];
            int[] freqs = new int[df];
            int prev = -1;
            for (int i = 0; i < df; i++) {
                int gap = readVarInt(in);
                int doc = prev + gap;
                if (gap == 0 || doc >= numDocs || doc < 0) {
                    throw new IndexFormatException("term '" + term + "' has an invalid doc id");
                }
                int tf = readVarInt(in);
                if (tf == 0) {
                    throw new IndexFormatException("term '" + term + "' has zero term frequency");
                }
                docIds[i] = doc;
                freqs[i] = tf;
                prev = doc;
            }
            if (postings.put(term, new PostingList(docIds, freqs)) != null) {
                throw new IndexFormatException("duplicate term '" + term + "'");
            }
        }
        try {
            return new InvertedIndex(signature, ids, lengths, postings);
        } catch (IllegalArgumentException e) {
            throw new IndexFormatException(e.getMessage(), e);
        }
    }

    // ------------------------------------------------------------- encoding

    static void writeVarInt(DataOutputStream out, int value) throws IOException {
        if (value < 0) {
            throw new IllegalArgumentException("varint must be non-negative: " + value);
        }
        while ((value & ~0x7F) != 0) {
            out.writeByte((value & 0x7F) | 0x80);
            value >>>= 7;
        }
        out.writeByte(value);
    }

    static int readVarInt(DataInputStream in) throws IOException {
        int result = 0;
        for (int shift = 0; shift < 32; shift += 7) {
            int b = in.readUnsignedByte();
            result |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                if (result < 0) {
                    throw new IndexFormatException("varint overflow");
                }
                return result;
            }
        }
        throw new IndexFormatException("varint longer than 5 bytes");
    }

    private static void writeString(DataOutputStream out, String s) throws IOException {
        byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        writeVarInt(out, bytes.length);
        out.write(bytes);
    }

    private static final int MAX_STRING_BYTES = 1 << 20;

    private static String readString(DataInputStream in) throws IOException {
        int len = readVarInt(in);
        if (len > MAX_STRING_BYTES) { // a corrupt length must not trigger a huge allocation
            throw new IndexFormatException("string length " + len + " is implausibly large");
        }
        byte[] bytes = new byte[len];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
