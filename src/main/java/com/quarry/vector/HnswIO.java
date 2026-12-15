package com.quarry.vector;

import com.quarry.index.IndexFormatException;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;
import java.util.zip.CheckedOutputStream;

/**
 * Saves the HNSW graph (not the vectors, which live in the vector file):
 * magic "QHNS", version, vector signature, node count, M, efConstruction,
 * entry point, max level, then per node its level and neighbour lists, then CRC32.
 */
public final class HnswIO {

    private static final int MAGIC = 0x51484E53; // "QHNS"
    private static final int VERSION = 1;

    private HnswIO() {
    }

    public static void save(HnswIndex h, Path file) throws IOException {
        Path dir = file.toAbsolutePath().getParent();
        Files.createDirectories(dir);
        Path tmp = Files.createTempFile(dir, file.getFileName().toString(), ".tmp");
        try {
            CRC32 crc = new CRC32();
            try (BufferedOutputStream raw = new BufferedOutputStream(Files.newOutputStream(tmp), 1 << 16);
                 DataOutputStream out = new DataOutputStream(new CheckedOutputStream(raw, crc))) {
                out.writeInt(MAGIC);
                out.writeInt(VERSION);
                out.writeUTF(h.store().signature());
                out.writeInt(h.size());
                out.writeInt(h.m());
                out.writeInt(h.efConstruction());
                out.writeInt(h.entryPoint());
                out.writeInt(h.maxLevel());
                for (int node = 0; node < h.size(); node++) {
                    int level = h.level(node);
                    out.writeInt(level);
                    for (int l = 0; l <= level; l++) {
                        int[] nb = h.neighbors(node, l);
                        out.writeInt(nb.length);
                        for (int x : nb) {
                            out.writeInt(x);
                        }
                    }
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

    /** Loads a graph built over exactly this store with exactly this M and efConstruction. */
    public static HnswIndex load(Path file, VectorStore store, int m, int efConstruction, int efSearch) throws IOException {
        CRC32 crc = new CRC32();
        try (BufferedInputStream raw = new BufferedInputStream(Files.newInputStream(file), 1 << 16);
             DataInputStream in = new DataInputStream(new CheckedInputStream(raw, crc))) {
            if (in.readInt() != MAGIC) {
                throw new IndexFormatException(file + ": not a Quarry HNSW file");
            }
            if (in.readInt() != VERSION) {
                throw new IndexFormatException(file + ": unsupported HNSW file version");
            }
            String signature = in.readUTF();
            int n = in.readInt();
            int fileM = in.readInt();
            int fileEfc = in.readInt();
            if (!signature.equals(store.signature()) || n != store.size() || fileM != m || fileEfc != efConstruction) {
                throw new IndexFormatException(file + ": built with different vectors or parameters");
            }
            HnswIndex h = new HnswIndex(store, m, efConstruction, efSearch);
            int entry = in.readInt();
            int maxLevel = in.readInt();
            for (int node = 0; node < n; node++) {
                int level = in.readInt();
                if (level < 0 || level > maxLevel) {
                    throw new IndexFormatException(file + ": bad level for node " + node);
                }
                int[][] nodeLinks = new int[level + 1][];
                for (int l = 0; l <= level; l++) {
                    int count = in.readInt();
                    int cap = l == 0 ? 2 * m : m;
                    if (count < 0 || count > cap) {
                        throw new IndexFormatException(file + ": bad neighbour count for node " + node);
                    }
                    int[] nb = new int[cap + 1];
                    nb[0] = count;
                    for (int i = 1; i <= count; i++) {
                        int x = in.readInt();
                        if (x < 0 || x >= n) {
                            throw new IndexFormatException(file + ": bad neighbour id for node " + node);
                        }
                        nb[i] = x;
                    }
                    nodeLinks[l] = nb;
                }
                h.restore(node, level, nodeLinks);
            }
            long computed = crc.getValue();
            if (new DataInputStream(raw).readLong() != computed) {
                throw new IndexFormatException(file + ": checksum mismatch, file is corrupt");
            }
            if (n > 0 && (entry < 0 || entry >= n)) {
                throw new IndexFormatException(file + ": bad entry point");
            }
            h.restoreEntry(n == 0 ? -1 : entry, n == 0 ? -1 : maxLevel);
            return h;
        } catch (EOFException e) {
            throw new IndexFormatException(file + ": file is truncated", e);
        }
    }
}
