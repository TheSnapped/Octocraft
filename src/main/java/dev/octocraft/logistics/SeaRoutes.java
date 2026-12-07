package dev.octocraft.logistics;

import dev.octocraft.world.SeaMask;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Shipping lanes: A* over the open-sea chunks of the sea mask (one cell per chunk, 8 directions), from the sea
 * next to one port to the sea next to the other, then straightened where open water allows. Without a sea mask
 * ships sail straight. Lanes are cached (ports don't move).
 */
public final class SeaRoutes {
    private static final int MAX_EXPANSIONS = 2_000_000, NEAR = 8;
    private static final Map<String, long[]> cache = new HashMap<>();

    /** the lane from (fx, fz) to (tx, tz) as packed points, or null if no sea connects them */
    public static synchronized long[] lane(int fx, int fz, int tx, int tz) {
        String key = (fx >> 4) + "," + (fz >> 4) + ">" + (tx >> 4) + "," + (tz >> 4);
        if (cache.containsKey(key)) return cache.get(key);
        long[] out = compute(fx, fz, tx, tz);
        cache.put(key, out);
        return out;
    }

    private static boolean sea(int cx, int cz) {
        Boolean b = SeaMask.isSea(cx, cz);
        return b != null && b;
    }

    /** the open-sea chunk nearest to a port (within {@link #NEAR} chunks), or null */
    private static int[] nearSea(int x, int z) {
        int cx = x >> 4, cz = z >> 4;
        int[] best = null;
        double bd = Double.MAX_VALUE;
        for (int i = -NEAR; i <= NEAR; i++)
            for (int j = -NEAR; j <= NEAR; j++)
                if (sea(cx + i, cz + j) && i * i + j * j < bd) {
                    bd = i * i + j * j;
                    best = new int[] {cx + i, cz + j};
                }
        return best;
    }

    private static long[] compute(int fx, int fz, int tx, int tz) {
        if (SeaMask.isSea(fx >> 4, fz >> 4) == null)                // no mask: straight across
            return new long[] {Network.pack(fx, fz), Network.pack(tx, tz)};
        int[] s = nearSea(fx, fz), g = nearSea(tx, tz);
        if (s == null || g == null) return null;
        // A* on chunks
        Map<Long, Double> cost = new HashMap<>();
        Map<Long, Long> prev = new HashMap<>();
        PriorityQueue<double[]> open = new PriorityQueue<>((p, q) -> Double.compare(p[0], q[0]));
        long start = key(s[0], s[1]), goal = key(g[0], g[1]);
        cost.put(start, 0.0);
        open.add(new double[] {h(s[0], s[1], g), s[0], s[1]});
        int expanded = 0;
        boolean found = start == goal;
        while (!open.isEmpty() && !found) {
            double[] top = open.poll();
            int cx = (int) top[1], cz = (int) top[2];
            long k = key(cx, cz);
            double c = cost.get(k);
            if (top[0] > c + h(cx, cz, g) + 1e-9) continue;
            if (++expanded > MAX_EXPANSIONS) return null;
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    int nx = cx + dx, nz = cz + dz;
                    if (!sea(nx, nz)) continue;
                    if (dx != 0 && dz != 0 && (!sea(cx + dx, cz) || !sea(cx, cz + dz))) continue;   // no corner cutting
                    double nc = c + (dx != 0 && dz != 0 ? 1.4142 : 1);
                    long nk = key(nx, nz);
                    if (nc < cost.getOrDefault(nk, Double.MAX_VALUE)) {
                        cost.put(nk, nc);
                        prev.put(nk, k);
                        if (nk == goal) found = true;
                        open.add(new double[] {nc + h(nx, nz, g), nx, nz});
                    }
                }
        }
        if (!found) return null;
        List<int[]> cells = new ArrayList<>();
        for (Long k = goal; k != null; k = prev.get(k)) cells.add(new int[] {(int) (k >> 32), (int) (long) k});
        java.util.Collections.reverse(cells);
        // straighten: from each kept cell jump to the farthest cell still in open water's line of sight
        List<int[]> kept = new ArrayList<>();
        int i = 0;
        kept.add(cells.get(0));
        while (i < cells.size() - 1) {
            int j = cells.size() - 1;
            while (j > i + 1 && !clear(cells.get(i), cells.get(j))) j--;
            kept.add(cells.get(j));
            i = j;
        }
        long[] out = new long[kept.size() + 2];
        out[0] = Network.pack(fx, fz);
        for (int k = 0; k < kept.size(); k++) out[k + 1] = Network.pack(kept.get(k)[0] * 16 + 8, kept.get(k)[1] * 16 + 8);
        out[out.length - 1] = Network.pack(tx, tz);
        return out;
    }

    private static boolean clear(int[] a, int[] b) {
        int n = Math.max(Math.abs(b[0] - a[0]), Math.abs(b[1] - a[1])) * 2;
        for (int k = 0; k <= n; k++) {
            double t = n == 0 ? 0 : k / (double) n;
            if (!sea((int) Math.round(a[0] + (b[0] - a[0]) * t), (int) Math.round(a[1] + (b[1] - a[1]) * t))) return false;
        }
        return true;
    }

    private static double h(int x, int z, int[] g) {
        int dx = Math.abs(x - g[0]), dz = Math.abs(z - g[1]);
        return Math.max(dx, dz) + 0.4142 * Math.min(dx, dz);
    }

    private static long key(int x, int z) { return ((long) x << 32) | (z & 0xFFFFFFFFL); }

    public static double length(long[] pts) {
        double n = 0;
        for (int i = 1; i < pts.length; i++) n += Math.hypot(dev.octocraft.world.Route.x(pts[i]) - dev.octocraft.world.Route.x(pts[i - 1]),
                dev.octocraft.world.Route.z(pts[i]) - dev.octocraft.world.Route.z(pts[i - 1]));
        return n;
    }

    private SeaRoutes() {}
}
