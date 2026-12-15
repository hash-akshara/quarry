package com.quarry.vector;

import com.quarry.index.IndexFormatException;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;
import java.util.zip.CheckedOutputStream;

/**
 * Binary vector file: magic "QVEC", version, signature, count, dimension,
 * doc ids, then count x dimension float32 (big-endian, as DataOutputStream
 * writes them), then a CRC32 of everything before it.
 * Written to a temp file and moved into place.
 */
public final class VectorIO {

    private static final int MAGIC = 0x51564543; // "QVEC"
    private static final int VERSION = 1;

    private VectorIO() {
    }

    public static void save(VectorStore store, Path file) throws IOException {
        Path dir = file.toAbsolutePath().getParent();
        Files.createDirectories(dir);
        Path tmp = Files.createTempFile(dir, file.getFileName().toString(), ".tmp");
        try {
            CRC32 crc = new CRC32();
            try (BufferedOutputStream raw = new BufferedOutputStream(Files.newOutputStream(tmp), 1 << 16);
                 DataOutputStream out = new DataOutputStream(new CheckedOutputStream(raw, crc))) {
                out.writeInt(MAGIC);
                out.writeInt(VERSION);
                out.writeUTF(store.signature());
                out.writeInt(store.size());
                out.writeInt(store.dimension());
                for (String id : store.docIds()) {
                    byte[] b = id.getBytes(StandardCharsets.UTF_8);
                    out.writeShort(b.length);
                    out.write(b);
                }
                for (float f : store.raw()) {
                    out.writeFloat(f);
                }
                out.flush();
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

    public static VectorStore load(Path file) throws IOException {
        long fileSize = Files.size(file);
        CRC32 crc = new CRC32();
        try (BufferedInputStream raw = new BufferedInputStream(Files.newInputStream(file), 1 << 16);
             DataInputStream in = new DataInputStream(new CheckedInputStream(raw, crc))) {
            if (in.readInt() != MAGIC) {
                throw new IndexFormatException(file + ": not a Quarry vector file (bad magic bytes)");
            }
            int version = in.readInt();
            if (version != VERSION) {
                throw new IndexFormatException(file + ": unsupported vector file version " + version);
            }
            String signature = in.readUTF();
            int count = in.readInt();
            int dim = in.readInt();
            if (count < 0 || dim <= 0 || (long) count * dim * 4 > fileSize) {
                throw new IndexFormatException(file + ": implausible shape " + count + " x " + dim);
            }
            List<String> ids = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                byte[] b = new byte[in.readUnsignedShort()];
                in.readFully(b);
                ids.add(new String(b, StandardCharsets.UTF_8));
            }
            float[] data = new float[count * dim];
            for (int i = 0; i < data.length; i++) {
                data[i] = in.readFloat();
            }
            long computed = crc.getValue();
            if (new DataInputStream(raw).readLong() != computed) {
                throw new IndexFormatException(file + ": checksum mismatch, file is corrupt");
            }
            if (raw.read() != -1) {
                throw new IndexFormatException(file + ": unexpected bytes after checksum");
            }
            return new VectorStore(signature, ids, dim, data);
        } catch (EOFException e) {
            throw new IndexFormatException(file + ": file is truncated", e);
        }
    }
}
