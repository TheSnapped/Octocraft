package dev.octocraft.world;

import dev.octocraft.Octocraft;
import it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.awt.image.Raster;
import java.util.ArrayList;
import java.util.List;

/**
 * The 1:500 map's ground, a byte a chunk (worldmap/landchart.png, read from the map's own blocks by tools/map/landchart.py):
 * what a marching army finds where no chunk is loaded, since an unloaded chunk's biome comes from the world generator and
 * not from the map. Bits 0-2 the kind of ground, {@link #RIVER} a river to be crossed, {@link #EAST} and {@link #SOUTH}
 * whether one can walk on into the next chunk that way (no cliff, no wide water between). {@link #route} finds the way
 * of a long march over it.
 */
public final class LandChart {
    public static final int WATER = 0, OPEN = 1, WOOD = 2, ROUGH = 3, MOUNTAIN = 4, RIVER = 8, EAST = 16, SOUTH = 32;

    private static volatile boolean loaded;
    private static volatile byte[] map;
    /** which of the big lands a chunk is on (joined by land or rivers one can cross); 0: a small island */
    private static byte[] lands;
    private static int cx0, cz0, w, h;

    private LandChart() {}

    private static synchronized void load() {
        if (loaded) return;
        loaded = true;
        int[] b = SeaMask.bounds();
        if (b == null || b[0] != -2336 || b[1] != -1184) return;                // another map
        try (var in = LandChart.class.getResourceAsStream("/assets/octocraft/worldmap/landchart.png")) {
            BufferedImage img = in == null ? null : ImageIO.read(in);
            if (img == null || img.getWidth() != b[2] || img.getHeight() != b[3]) return;
            byte[] m = new byte[b[2] * b[3]];
            Raster r = img.getRaster();
            int[] row = new int[b[2]];
            for (int z = 0; z < b[3]; z++) {
                r.getSamples(0, z, b[2], 1, 0, row);
                for (int x = 0; x < b[2]; x++) m[z * b[2] + x] = (byte) row[x];
            }
            cx0 = b[0]; cz0 = b[1]; w = b[2]; h = b[3];
            int n = join(m);
            map = m;
            Octocraft.LOGGER.info("Land chart: {}x{} chunks, {} lands", w, h, n);
        } catch (Exception e) {
            Octocraft.LOGGER.warn("Land chart unreadable: {}", e.toString());
        }
    }

    /** reads the chart ahead of the first march, off the server's thread */
    public static void warm() {
        Thread t = new Thread(LandChart::load, "Octocraft land chart");
        t.setDaemon(true);
        t.start();
    }

    /** finds the lands: union of every two chunks one can walk between */
    private static int join(byte[] m) {
        int[] up = new int[m.length];
        for (int i = 0; i < up.length; i++) up[i] = i;
        for (int i = 0; i < m.length; i++) {
            if ((m[i] & 7) == WATER) continue;
            if ((m[i] & EAST) != 0 && i % w < w - 1 && (m[i + 1] & 7) != WATER) unite(up, i, i + 1);
            if ((m[i] & SOUTH) != 0 && i + w < m.length && (m[i + w] & 7) != WATER) unite(up, i, i + w);
        }
        int[] size = new int[m.length];
        for (int i = 0; i < up.length; i++) size[root(up, i)]++;
        byte[] out = new byte[m.length];
        int n = 0;
        for (int i = 0; i < up.length; i++) if (up[i] == i) size[i] = size[i] > 1500 && n < 255 ? -++n : 0;
        for (int i = 0; i < up.length; i++) out[i] = (byte) -size[root(up, i)];
        lands = out;
        return n;
    }

    private static int root(int[] up, int i) {
        while (up[i] != i) i = up[i] = up[up[i]];
        return i;
    }

    private static void unite(int[] up, int a, int b) {
        a = root(up, a);
        b = root(up, b);
        if (a < b) up[b] = a; else up[a] = b;
    }

    /** the chart's byte for a chunk, or -1 where there is none */
    public static int at(int cx, int cz) {
        if (!loaded) load();
        int x = cx - cx0, z = cz - cz0;
        return map == null || x < 0 || z < 0 || x >= w || z >= h ? -1 : map[z * w + x];
    }

    /** the way found: chunk positions from the start to the goal; {@code reached} false when there is no way by land; null points off the chart */
    public record Way(List<int[]> chunks, boolean reached, int expanded) {}

    private static final float[] COST = {0, 1, 1.4f, 1.5f, 2.6f};
    /** what wading or ferrying over a river costs, in chunks of open ground */
    private static final float CROSSING = 3;
    public static int MAX = 300_000;

    /** the nearest chunk with ground to walk on within r chunks, as an index, or -1 */
    private static int near(int cx, int cz, int r) {
        for (int k = 0; k <= r; k++)
            for (int i = -k; i <= k; i++)
                for (int j = -k; j <= k; j++) {
                    if (Math.max(Math.abs(i), Math.abs(j)) != k) continue;
                    int v = at(cx + i, cz + j);
                    if (v > 0 && (v & 7) != WATER) return (cz + j - cz0) * w + cx + i - cx0;
                }
        return -1;
    }

    private static boolean east(int i) { return (map[i] & EAST) != 0; }

    private static boolean south(int i) { return (map[i] & SOUTH) != 0; }

    /** may one walk from chunk i by (dx, dz)? */
    private static boolean open(int i, int dx, int dz) {
        int x = i % w + dx, z = i / w + dz;
        if (x < 0 || z < 0 || x >= w || z >= h) return false;
        int j = z * w + x;
        if ((map[j] & 7) == WATER) return false;
        if (dz == 0) return dx > 0 ? east(i) : east(j);
        if (dx == 0) return dz > 0 ? south(i) : south(j);
        return open(i, dx, 0) && open(i + dx, 0, dz) || open(i, 0, dz) && open(i + dz * w, dx, 0);
    }

    /** the way by land between two chunks, or null where the chart doesn't reach */
    public static Way route(int ax, int az, int bx, int bz) {
        if (at(ax, az) < 0 || at(bx, bz) < 0) return null;
        int start = near(ax, az, 3), goal = near(bx, bz, 3);
        if (start < 0 || goal < 0) return new Way(List.of(), false, 0);
        if (lands[start] != lands[goal]) return new Way(List.of(), false, 0);
        int gx = goal % w, gz = goal / w;
        Int2FloatOpenHashMap g = new Int2FloatOpenHashMap();
        g.defaultReturnValue(Float.MAX_VALUE);
        Int2IntOpenHashMap from = new Int2IntOpenHashMap();
        java.util.PriorityQueue<long[]> q = new java.util.PriorityQueue<>((a, b) -> Long.compare(a[0], b[0]));
        it.unimi.dsi.fastutil.ints.IntOpenHashSet closed = new it.unimi.dsi.fastutil.ints.IntOpenHashSet();
        g.put(start, 0);
        q.add(new long[] {0, start});
        int n = 0, best = start;
        float bestH = far(start, gx, gz);
        boolean reached = false, spent = false;
        while (!q.isEmpty()) {
            int i = (int) q.poll()[1];
            if (!closed.add(i)) continue;
            if (i == goal) { reached = true; best = i; break; }
            if (++n > MAX) { spent = true; break; }
            float gi = g.get(i);
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0 || !open(i, dx, dz)) continue;
                    int j = i + dz * w + dx;
                    if (closed.contains(j)) continue;
                    float c = COST[map[j] & 7] * (dx != 0 && dz != 0 ? 1.4142f : 1) + ((map[j] & RIVER) != 0 ? CROSSING : 0);
                    if (gi + c >= g.get(j)) continue;
                    g.put(j, gi + c);
                    from.put(j, i);
                    float f = far(j, gx, gz);
                    if (f < bestH) { bestH = f; best = j; }
                    q.add(new long[] {(long) ((gi + c + f * 1.2f) * 1000), j});
                }
        }
        if (!reached && !spent) return new Way(List.of(), false, n);             // everywhere it can walk to has been tried
        List<int[]> out = new ArrayList<>();
        for (int i = best; ; i = from.get(i)) {
            out.add(new int[] {i % w + cx0, i / w + cz0});
            if (i == start) break;
        }
        java.util.Collections.reverse(out);
        return new Way(out, true, n);
    }

    private static float far(int i, int gx, int gz) {
        int dx = Math.abs(i % w - gx), dz = Math.abs(i / w - gz);
        return Math.max(dx, dz) + 0.4142f * Math.min(dx, dz);
    }
}
