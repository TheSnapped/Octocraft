package dev.octocraft.client.worldmap;

import dev.octocraft.client.ClientState;
import dev.octocraft.world.WorldSnapshot;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.level.ChunkPos;

/**
 * Where nation names go on the map, HOI4 style (C32). Every connected piece of a nation's land (claims, and native
 * homelands where nobody has claimed, as the claim layer draws them) gets its own label, so an empire's colonies are
 * named where they are rather than at an average in the sea:
 * <ul>
 *   <li>the label sits at the piece's most interior chunk (a chamfer distance transform), stretched along the piece's
 *       principal axis (PCA of its chunks), the angle clamped to {@link #MAX_ANGLE} so it reads left to right;</li>
 *   <li>its length is the run of land along that axis through the interior point, its height twice the interior
 *       distance; the screen picks a font size and letter spacing from those (see WorldMapScreen#drawNationLabels);</li>
 *   <li>labels are listed biggest piece first, so overlap culling keeps the large names.</li>
 * </ul>
 * The layout depends only on who owns which chunk: it is cached and rebuilt only when that changes (a fingerprint of
 * the claims and homelands), not on every state sync. It is O(chunks owned): a few ms for hundreds of nations.
 */
public final class NationLabels {
    /** a label: owner, centre (blocks), angle (radians, screen/world space, x right z down), length and height (blocks), size (chunks) */
    public record Label(UUID owner, double x, double z, double angle, double length, double height, int cells, boolean homeland) {}

    /** pieces smaller than this many chunks get no label */
    public static final int MIN_CELLS = 6;
    /** labels never lean more than this (radians, 55 degrees) */
    public static final double MAX_ANGLE = Math.toRadians(55);

    private static List<Label> labels = List.of();
    private static int builtVersion = -1;
    private static long builtPrint = Long.MIN_VALUE;
    /** ms the last rebuild took (devtest and the debug readout) */
    public static double lastBuildMs;

    private NationLabels() {}

    /** the labels for the current synced state, biggest piece first */
    public static List<Label> get() {
        if (builtVersion == ClientState.version) return labels;
        builtVersion = ClientState.version;
        WorldSnapshot s = ClientState.snapshot;
        var natives = s.nativeLand();
        long print = s.claims.size() * 0x9E3779B97F4A7C15L + natives.size();
        for (Long2ObjectMap.Entry<UUID> e : s.claims.long2ObjectEntrySet()) print += mix(e.getLongKey(), e.getValue());
        for (Long2ObjectMap.Entry<UUID> e : natives.long2ObjectEntrySet()) print += 31 * mix(e.getLongKey(), e.getValue());
        if (print == builtPrint) return labels;
        builtPrint = print;
        long t0 = System.nanoTime();
        labels = layout(s);
        lastBuildMs = (System.nanoTime() - t0) / 1e6;
        return labels;
    }

    public static void clear() {
        labels = List.of();
        builtVersion = -1;
        builtPrint = Long.MIN_VALUE;
    }

    private static long mix(long k, UUID id) {
        long h = k * 0xC2B2AE3D27D4EB4FL + id.getLeastSignificantBits() * 31 + id.getMostSignificantBits();
        return h ^ (h >>> 29);
    }

    // ---- layout ------------------------------------------------------------------------------------
    /** the whole layout from a snapshot (also used by the devtest) */
    public static List<Label> layout(WorldSnapshot s) {
        // the owner of every chunk as the claim layer sees it: claims, then homelands nobody has claimed
        Long2ObjectOpenHashMap<UUID> owner = new Long2ObjectOpenHashMap<>(s.claims);
        for (Long2ObjectMap.Entry<UUID> e : s.nativeLand().long2ObjectEntrySet()) owner.putIfAbsent(e.getLongKey(), e.getValue());
        Long2IntOpenHashMap seen = new Long2IntOpenHashMap();
        List<Label> out = new ArrayList<>();
        LongArrayList piece = new LongArrayList(), queue = new LongArrayList();
        for (Long2ObjectMap.Entry<UUID> start : owner.long2ObjectEntrySet()) {
            long k0 = start.getLongKey();
            if (seen.containsKey(k0)) continue;
            UUID id = start.getValue();
            // flood fill the 4-connected piece of this owner
            piece.clear();
            queue.clear();
            queue.add(k0);
            seen.put(k0, 1);
            while (!queue.isEmpty()) {
                long k = queue.removeLong(queue.size() - 1);
                piece.add(k);
                int x = ChunkPos.getX(k), z = ChunkPos.getZ(k);
                for (int d = 0; d < 4; d++) {
                    long n = ChunkPos.asLong(x + (d == 0 ? 1 : d == 1 ? -1 : 0), z + (d == 2 ? 1 : d == 3 ? -1 : 0));
                    if (seen.containsKey(n) || !id.equals(owner.get(n))) continue;
                    seen.put(n, 1);
                    queue.add(n);
                }
            }
            if (piece.size() < MIN_CELLS) continue;
            Label l = label(id, piece, !s.claims.containsKey(k0));
            if (l != null) out.add(l);
        }
        out.sort((a, b) -> Integer.compare(b.cells(), a.cells()));
        return out;
    }

    private static Label label(UUID id, LongArrayList piece, boolean homeland) {
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        double sx = 0, sz = 0;
        for (int i = 0; i < piece.size(); i++) {
            long k = piece.getLong(i);
            int x = ChunkPos.getX(k), z = ChunkPos.getZ(k);
            minX = Math.min(minX, x); maxX = Math.max(maxX, x);
            minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
            sx += x; sz += z;
        }
        int n = piece.size();
        double mx = sx / n, mz = sz / n;
        // principal axis
        double cxx = 0, czz = 0, cxz = 0;
        for (int i = 0; i < n; i++) {
            long k = piece.getLong(i);
            double dx = ChunkPos.getX(k) - mx, dz = ChunkPos.getZ(k) - mz;
            cxx += dx * dx; czz += dz * dz; cxz += dx * dz;
        }
        double angle = 0.5 * Math.atan2(2 * cxz, cxx - czz);           // direction of the larger eigenvector
        double tr = cxx + czz, det = cxx * czz - cxz * cxz;
        double gap = Math.sqrt(Math.max(0, tr * tr / 4 - det));
        double l1 = tr / 2 + gap, l2 = tr / 2 - gap;
        if (l1 < 1e-9 || l2 / l1 > 0.8) angle = 0;                      // round pieces read flat
        if (angle > Math.PI / 2) angle -= Math.PI;
        if (angle < -Math.PI / 2) angle += Math.PI;
        angle = Math.max(-MAX_ANGLE, Math.min(MAX_ANGLE, angle));

        // distance transform (chamfer 2-3) inside the piece's box, with a border of outside cells
        int w = maxX - minX + 3, h = maxZ - minZ + 3;
        int[] dist = new int[w * h];
        boolean[] in = new boolean[w * h];
        for (int i = 0; i < n; i++) {
            long k = piece.getLong(i);
            int idx = (ChunkPos.getX(k) - minX + 1) + (ChunkPos.getZ(k) - minZ + 1) * w;
            in[idx] = true;
            dist[idx] = Integer.MAX_VALUE / 2;
        }
        for (int z = 1; z < h - 1; z++)
            for (int x = 1; x < w - 1; x++) {
                int i = x + z * w;
                if (!in[i]) continue;
                int d = dist[i];
                d = Math.min(d, dist[i - 1] + 2);
                d = Math.min(d, dist[i - w] + 2);
                d = Math.min(d, dist[i - w - 1] + 3);
                d = Math.min(d, dist[i - w + 1] + 3);
                dist[i] = d;
            }
        int best = -1, bestD = -1;
        double bestTie = Double.MAX_VALUE;
        for (int z = h - 2; z >= 1; z--)
            for (int x = w - 2; x >= 1; x--) {
                int i = x + z * w;
                if (!in[i]) continue;
                int d = dist[i];
                d = Math.min(d, dist[i + 1] + 2);
                d = Math.min(d, dist[i + w] + 2);
                d = Math.min(d, dist[i + w + 1] + 3);
                d = Math.min(d, dist[i + w - 1] + 3);
                dist[i] = d;
                // the deepest chunk; among equals, the one nearest the piece's middle
                double tie = Math.pow(x - 1 + minX - mx, 2) + Math.pow(z - 1 + minZ - mz, 2);
                if (d > bestD || d == bestD && tie < bestTie) { bestD = d; best = i; bestTie = tie; }
            }
        if (best < 0) return null;
        double px = best % w - 1 + minX + 0.5, pz = best / w - 1 + minZ + 0.5;     // chunk units
        double depth = bestD / 2.0;                                       // chunks from the interior point to outside

        // the run of land along the axis through the interior point (gaps of one chunk are bridged)
        double ux = Math.cos(angle), uz = Math.sin(angle);
        double fwd = run(in, w, h, minX, minZ, px, pz, ux, uz), back = run(in, w, h, minX, minZ, px, pz, -ux, -uz);
        double length = fwd + back;
        double cx = px + ux * (fwd - back) / 2, cz = pz + uz * (fwd - back) / 2;  // the middle of the run
        double height = Math.max(1, 2 * depth - 0.5);
        return new Label(id, cx * 16, cz * 16, angle, length * 16 * 0.9, height * 16, n, homeland);
    }

    /** chunks of land from (px, pz) along (ux, uz) before leaving the piece for more than one chunk */
    private static double run(boolean[] in, int w, int h, int minX, int minZ, double px, double pz, double ux, double uz) {
        double t = 0, lastIn = 0;
        for (double step = 0.5; ; step += 0.5) {
            int x = (int) Math.floor(px + ux * step) - minX + 1, z = (int) Math.floor(pz + uz * step) - minZ + 1;
            if (x < 0 || z < 0 || x >= w || z >= h) break;
            if (in[x + z * w]) lastIn = step;
            else if (step - lastIn > 1.0) break;
            t = step;
        }
        return Math.min(t, lastIn);
    }
}
