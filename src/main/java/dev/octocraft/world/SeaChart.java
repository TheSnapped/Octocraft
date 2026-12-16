package dev.octocraft.world;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A chart of the navigable water, one cell a chunk, and the way across it. Levels: 0 land, 1 and 2 mostly water (a
 * coast, an island, a strait; at 1 its middle isn't all water), 3 all water. Each body of water of at least
 * {@link #MIN_BASIN} cells is a basin: ships sail only within their own. Plain arrays, safe to search from any thread.
 */
public final class SeaChart {
    public static final int MIN_BASIN = 150;
    public final int cx0, cz0, w, h;
    private final byte[] level;
    private final short[] basin;

    public SeaChart(int cx0, int cz0, int w, int h, byte[] level) {
        this.cx0 = cx0;
        this.cz0 = cz0;
        this.w = w;
        this.h = h;
        this.level = level;
        basin = new short[w * h];
        int[] q = new int[w * h];
        short next = 1;
        for (int s = 0; s < level.length; s++) {
            if (level[s] == 0 || basin[s] != 0) continue;
            int head = 0, tail = 0;
            q[tail++] = s;
            basin[s] = -1;
            while (head < tail) {
                int c = q[head++], x = c % w;
                if (x > 0 && level[c - 1] != 0 && basin[c - 1] == 0) { basin[c - 1] = -1; q[tail++] = c - 1; }
                if (x < w - 1 && level[c + 1] != 0 && basin[c + 1] == 0) { basin[c + 1] = -1; q[tail++] = c + 1; }
                if (c >= w && level[c - w] != 0 && basin[c - w] == 0) { basin[c - w] = -1; q[tail++] = c - w; }
                if (c < level.length - w && level[c + w] != 0 && basin[c + w] == 0) { basin[c + w] = -1; q[tail++] = c + w; }
            }
            short id = tail >= MIN_BASIN && next < Short.MAX_VALUE ? next++ : -1;
            for (int i = 0; i < tail; i++) basin[q[i]] = id;
        }
    }

    public boolean on(int cx, int cz) { return cx >= cx0 && cz >= cz0 && cx < cx0 + w && cz < cz0 + h; }

    private int at(int cx, int cz) { return (cz - cz0) * w + cx - cx0; }

    /** how navigable the chunk is, 0 to 3 (0 off the chart) */
    public int level(int cx, int cz) { return on(cx, cz) ? level[at(cx, cz)] : 0; }

    /** the sea this chunk is part of, or 0 (land, a pond, off the chart) */
    public int basin(int cx, int cz) { return on(cx, cz) ? Math.max(0, basin[at(cx, cz)]) : 0; }

    /** the water chunk nearest (cx, cz) within {@code reach} chunks, of {@code sea} (0 = any sea), or null */
    public int[] nearest(int cx, int cz, int reach, int sea) {
        int[] best = null;
        long bd = Long.MAX_VALUE;
        for (int r = 0; r <= reach; r++) {
            if (best != null && (long) r * r > bd) break;
            for (int i = -r; i <= r; i++)
                for (int j = -r; j <= r; j += Math.abs(i) == r ? 1 : Math.max(1, 2 * r)) {
                    long d = (long) i * i + (long) j * j;
                    if (d >= bd) continue;
                    int b = basin(cx + i, cz + j);
                    if (b == 0 || sea != 0 && b != sea) continue;
                    bd = d;
                    best = new int[] {cx + i, cz + j};
                }
        }
        return best;
    }

    /** open water all the way from one chunk's middle to the other's */
    public boolean clear(int ax, int az, int bx, int bz) {
        int n = Math.max(Math.abs(bx - ax), Math.abs(bz - az)) * 3;
        for (int k = 0; k <= n; k++) {
            double t = n == 0 ? 0 : k / (double) n;
            if (level((int) Math.floor(ax + 0.5 + (bx - ax) * t), (int) Math.floor(az + 0.5 + (bz - az) * t)) < 3) return false;
        }
        return true;
    }

    /** the way over water from chunk a to chunk b of the same sea, straightened over open water: {cx, cz} corners, or null */
    public List<int[]> way(int[] a, int[] b) {
        int sea = basin(a[0], a[1]);
        if (sea == 0 || sea != basin(b[0], b[1])) return null;
        if (clear(a[0], a[1], b[0], b[1])) return Arrays.equals(a, b) ? List.of(a) : List.of(a, b);
        List<int[]> cells = search(a, b, true);
        if (cells == null) return null;
        List<int[]> kept = new ArrayList<>();
        kept.add(cells.get(0));
        for (int i = 0; i < cells.size() - 1; ) {
            int j = i + 1;                                                  // as far along as open water allows
            for (int step = 256; step > 0; step /= 2)
                while (j + step < cells.size() && clear(cells.get(i)[0], cells.get(i)[1], cells.get(j + step)[0], cells.get(j + step)[1])) j += step;
            kept.add(cells.get(j));
            i = j;
        }
        return kept;
    }

    /** one can walk from chunk a to chunk b without crossing a sea */
    public boolean overland(int[] a, int[] b) {
        return on(a[0], a[1]) && on(b[0], b[1]) && basin(a[0], a[1]) == 0 && basin(b[0], b[1]) == 0 && search(a, b, false) != null;
    }

    private static final int[] DX = {1, -1, 0, 0, 1, 1, -1, -1}, DZ = {0, 0, 1, -1, 1, -1, 1, -1};

    /** A* over one sea (8 ways, never cutting a corner of land), or over land (round lakes too) */
    private List<int[]> search(int[] a, int[] b, boolean water) {
        int start = at(a[0], a[1]), goal = at(b[0], b[1]), gx = b[0] - cx0, gz = b[1] - cz0;
        float[] cost = new float[w * h];
        byte[] from = new byte[w * h];                                      // 1 + the step that led here; negative = settled
        Heap open = new Heap();
        cost[start] = 1;                                                    // costs run from 1, so 0 = not seen
        open.add(h(start % w, start / w, gx, gz), start);
        boolean found = false;
        while (open.size > 0) {
            int c = open.poll();
            if (c == goal) { found = true; break; }
            if (from[c] < 0 || c == start && from[c] == 100) continue;
            byte how = from[c];
            from[c] = c == start ? 100 : (byte) -how;
            int x = c % w, z = c / w;
            for (int k = 0; k < 8; k++) {
                int nx = x + DX[k], nz = z + DZ[k];
                if (nx < 0 || nz < 0 || nx >= w || nz >= h) continue;
                int m = nz * w + nx;
                if (from[m] < 0 || m == start || basin[m] > 0 != water) continue;
                if (k > 3 && (basin[z * w + nx] > 0 != water || basin[nz * w + x] > 0 != water)) continue;
                float nc = cost[c] + (k > 3 ? 1.41421f : 1f) * (!water || level[m] == 3 ? 1f : level[m] == 2 ? 1.5f : 4f);
                if (cost[m] != 0 && nc >= cost[m]) continue;
                cost[m] = nc;
                from[m] = (byte) (k + 1);
                open.add(nc + h(nx, nz, gx, gz), m);
            }
        }
        if (!found) return null;
        List<int[]> out = new ArrayList<>();
        for (int c = goal; ; ) {
            out.add(new int[] {c % w + cx0, c / w + cz0});
            if (c == start) break;
            int k = Math.abs(from[c]) - 1;
            c -= DZ[k] * w + DX[k];
        }
        java.util.Collections.reverse(out);
        return out;
    }

    private static float h(int x, int z, int gx, int gz) {
        int dx = Math.abs(x - gx), dz = Math.abs(z - gz);
        return 1.05f * (Math.max(dx, dz) + 0.41421f * Math.min(dx, dz));    // a little greedy: far fewer cells looked at
    }

    /** a binary heap of cells by cost */
    private static final class Heap {
        float[] key = new float[4096];
        int[] val = new int[4096];
        int size;

        void add(float k, int v) {
            if (size == key.length) { key = Arrays.copyOf(key, size * 2); val = Arrays.copyOf(val, size * 2); }
            int i = size++;
            for (int p; i > 0 && key[p = (i - 1) >> 1] > k; i = p) { key[i] = key[p]; val[i] = val[p]; }
            key[i] = k;
            val[i] = v;
        }

        int poll() {
            int out = val[0];
            float k = key[--size];
            int v = val[size], i = 0;
            for (int c; (c = 2 * i + 1) < size; i = c) {
                if (c + 1 < size && key[c + 1] < key[c]) c++;
                if (key[c] >= k) break;
                key[i] = key[c];
                val[i] = val[c];
            }
            key[i] = k;
            val[i] = v;
            return out;
        }
    }
}
