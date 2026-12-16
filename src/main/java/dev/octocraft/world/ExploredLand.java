package dev.octocraft.world;

import dev.octocraft.Octocraft;
import dev.octocraft.network.ExploredPayload;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.zip.DeflaterOutputStream;

/**
 * What one nation's explorers have surveyed: an append-only file in the world folder (octocraft_explored/&lt;nation&gt;.dat),
 * one record an area: its cell (long), the length (int) and the deflated map colours. Only the index is kept in memory.
 */
final class ExploredLand {
    private static final int MAX = 40000;
    private final Path file;
    private final LongArrayList cells = new LongArrayList(), offsets = new LongArrayList();
    private final LongOpenHashSet set = new LongOpenHashSet();
    private long end;

    ExploredLand(Path dir, UUID owner) {
        file = dir.resolve(owner + ".dat");
        if (!Files.exists(file)) return;
        try (RandomAccessFile f = new RandomAccessFile(file.toFile(), "r")) {
            long size = f.length();
            while (end + 12 <= size) {
                f.seek(end);
                long cell = f.readLong();
                int len = f.readInt();
                if (len < 0 || len > MAX || end + 12 + len > size) break;      // cut short by a crash: written over from here
                cells.add(cell);
                offsets.add(end);
                set.add(cell);
                end += 12 + len;
            }
        } catch (IOException e) {
            Octocraft.LOGGER.warn("Explored land {} unreadable: {}", file, e.toString());
        }
    }

    int size() { return cells.size(); }

    boolean has(long cell) { return set.contains(cell); }

    void add(long cell, byte[] colours) {
        if (!set.add(cell)) return;
        try {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            try (DeflaterOutputStream d = new DeflaterOutputStream(o)) { d.write(colours); }
            byte[] z = o.toByteArray();
            Files.createDirectories(file.getParent());
            try (RandomAccessFile f = new RandomAccessFile(file.toFile(), "rw")) {
                f.seek(end);
                f.writeLong(cell);
                f.writeInt(z.length);
                f.write(z);
                f.setLength(end + 12 + z.length);
            }
            cells.add(cell);
            offsets.add(end);
            end += 12 + z.length;
        } catch (IOException e) {
            Octocraft.LOGGER.warn("Explored land {} not written: {}", file, e.toString());
        }
    }

    /** up to {@code max} areas from number {@code from} on */
    List<ExploredPayload.Area> read(int from, int max) {
        List<ExploredPayload.Area> out = new ArrayList<>();
        if (from >= cells.size()) return out;
        try (RandomAccessFile f = new RandomAccessFile(file.toFile(), "r")) {
            for (int i = from; i < cells.size() && out.size() < max; i++) {
                f.seek(offsets.getLong(i) + 8);
                byte[] z = new byte[f.readInt()];
                f.readFully(z);
                out.add(new ExploredPayload.Area(cells.getLong(i), z));
            }
        } catch (IOException e) {
            Octocraft.LOGGER.warn("Explored land {} unreadable: {}", file, e.toString());
        }
        return out;
    }
}
