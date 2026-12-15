package dev.octocraft.town;

import dev.octocraft.OctoConfig;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Route;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

import java.util.Arrays;
import java.util.List;

/**
 * The height line of a road or railway and what carries it along the way (Q12). On gentle ground the line follows the
 * ground, smoothed. Where the ground is steeper than {@code roadMaxGrade} allows, the line keeps to that grade instead:
 * over a valley or a dip it runs on a {@link #VIADUCT}, through a hill in an open cutting or, where there is enough
 * rock overhead, a {@link #TUNNEL}. Used by the builders on the server and by the build view's preview on the client.
 */
public final class RoadSurvey {
    public static final int NORMAL = 0, VIADUCT = 1, TUNNEL = 2;
    /** highest bank of earth a road runs on; higher and it's a viaduct */
    static final int EMBANKMENT = 5;
    /** rock over a tunnel's clear height before it's a tunnel and not a cutting */
    static final int COVER = 3;

    /** how far past a joint the survey looks */
    private static final int AHEAD = 64;

    private RoadSurvey() {}

    /** clear height over the road surface: wagons and riders, or a locomotive with its chimney */
    public static int clear(boolean rail) { return rail ? 5 : 4; }

    /** {@code y}: the road surface block per sample; {@code kind}: what carries it there */
    public record Line(int[] y, int[] kind) {
        public int count(int k) {
            int n = 0;
            for (int x : kind) if (x == k) n++;
            return n;
        }

        boolean plain() { return count(VIADUCT) + count(TUNNEL) == 0; }
    }

    /**
     * Surveys the line of {@code r} in {@code level} (its chunks must be loaded).
     *
     * @param pinA    the height the line must start at (a stretch already surveyed ends there), or null
     * @param pinB    the same for its end
     * @param groundA the line starts on the ground (a road's own end), not partway along a longer line
     */
    public static Line survey(Level level, PlacedRoad r, boolean rail, Integer pinA, Integer pinB, boolean groundA, boolean groundB) {
        int n = r.samples();
        // where the line goes on past a joint, look ahead: a hill or valley across the joint is taken whole
        int pre = groundA || n < 2 ? 0 : AHEAD, post = groundB || n < 2 ? 0 : AHEAD, all = pre + n + post;
        double ux = (r.bx - r.ax) / Math.max(1.0, n - 1), uz = (r.bz - r.az) / Math.max(1.0, n - 1);
        int[] ground = new int[all], deck = new int[all];
        boolean[] wet = new boolean[all];
        for (int i = 0; i < all; i++) {
            int k = i - pre;
            int[] xz = k >= 0 && k < n ? r.sample(k) : new int[] {(int) Math.round(r.ax + ux * k), (int) Math.round(r.az + uz * k)};
            if (k < 0 || k >= n) level.getChunk(xz[0] >> 4, xz[1] >> 4);
            int w = TownService.waterY(level, xz[0], xz[1]);
            wet[i] = w != TownService.NO_WATER;
            if (wet[i]) deck[i] = w + 1;
            else ground[i] = Ground.groundY(level, xz[0], xz[1]);
        }
        double[] far = smooth(ground, deck, wet), s = Arrays.copyOfRange(far, pre, pre + n);
        ground = Arrays.copyOfRange(ground, pre, pre + n);
        deck = Arrays.copyOfRange(deck, pre, pre + n);
        wet = Arrays.copyOfRange(wet, pre, pre + n);
        boolean works = OctoConfig.ROAD_STRUCTURES.get() && !r.pathway;
        boolean pinned = pinA != null && Math.abs(pinA - s[0]) > 1 || pinB != null && Math.abs(pinB - s[n - 1]) > 1;
        if (!works || !pinned && gentle(s)) return new Line(steps(s), new int[n]);

        double grade = OctoConfig.ROAD_MAX_GRADE.get();
        double[] b = Arrays.copyOfRange(lie(far), pre, pre + n);
        double ha = pinA != null ? pinA : groundA ? s[0] : b[0], hb = pinB != null ? pinB : groundB ? s[n - 1] : b[n - 1];
        double g = n < 2 ? grade : Math.max(grade, Math.abs(ha - hb) / (n - 1) * 1.02);
        // the line that keeps to the grade: half-way between the one that cuts everything and the one that bridges everything
        int roof = clear(rail) + COVER + 1;
        double[] low = b.clone(), high = b.clone();
        for (int i = 1; i < n; i++) {
            low[i] = Math.min(low[i], low[i - 1] + g);
            high[i] = Math.max(high[i], high[i - 1] - g);
        }
        for (int i = n - 2; i >= 0; i--) {
            low[i] = Math.min(low[i], low[i + 1] + g);
            high[i] = Math.max(high[i], high[i + 1] - g);
        }
        double[] l = new double[n];
        for (int i = 0; i < n; i++) {
            double v = (low[i] + high[i]) / 2;
            double lo = Math.max(ha - g * i, hb - g * (n - 1 - i)), hi = Math.min(ha + g * i, hb + g * (n - 1 - i));
            l[i] = Math.min(hi, Math.max(lo, v));
            if (wet[i] && deck[i] - l[i] < roof) l[i] = Math.max(l[i], deck[i]);      // deeper: a tunnel under a pond on the hill
        }
        for (int i = 1; i < n; i++) l[i] = Math.max(l[i], l[i - 1] - g);       // ramps up to the decks over water
        for (int i = n - 2; i >= 0; i--) l[i] = Math.max(l[i], l[i + 1] - g);
        int[] y = steps(l), kind = new int[n];
        for (int i = 0; i < n; i++) {
            if (wet[i]) {                                                    // bridged column by column
                if (deck[i] - y[i] >= roof) kind[i] = TUNNEL;
                continue;
            }
            if (y[i] - ground[i] > EMBANKMENT) kind[i] = VIADUCT;
            else if (ground[i] - y[i] >= roof - 1) kind[i] = TUNNEL;
        }
        tidy(kind, ground, y);
        return new Line(y, kind);
    }

    /** the ground averaged over 3 blocks either way; over water straight from bank to bank, never below the deck */
    private static double[] smooth(int[] ground, int[] deck, boolean[] wet) {
        int n = ground.length;
        double[] s = new double[n];
        for (int i = 0; i < n; i++) {
            if (wet[i]) continue;
            double sum = 0;
            int k = 0;
            for (int j = Math.max(0, i - 3); j <= Math.min(n - 1, i + 3); j++)
                if (!wet[j]) { sum += ground[j]; k++; }
            s[i] = sum / k;
        }
        for (int i = 0; i < n; i++) {
            if (!wet[i]) continue;
            int a = i, b = i;
            while (a >= 0 && wet[a]) a--;
            while (b < n && wet[b]) b++;
            double v = a >= 0 && b < n ? s[a] + (s[b] - s[a]) * (i - a) / (double) (b - a) : a >= 0 ? s[a] : b < n ? s[b] : deck[i];
            s[i] = Math.max(v, deck[i]);
        }
        return s;
    }

    /** whole blocks, never a step of more than one between neighbours (the low side is built up) */
    private static int[] steps(double[] s) {
        int n = s.length;
        int[] p = new int[n];
        for (int i = 0; i < n; i++) p[i] = (int) Math.round(s[i]);
        for (int i = 1; i < n; i++) p[i] = Math.max(p[i], p[i - 1] - 1);
        for (int i = n - 2; i >= 0; i--) p[i] = Math.max(p[i], p[i + 1] - 1);
        return p;
    }

    /** no two points of the line further apart in height than the slope rule allows */
    private static boolean gentle(double[] s) {
        double grade = OctoConfig.ROAD_MAX_GRADE.get();
        int bump = OctoConfig.ROAD_MAX_BUMP.get();
        for (int i = 0; i < s.length; i++)
            for (int j = i + 1; j < s.length; j++)
                if (Math.abs(s[j] - s[i]) > bump + grade * (j - i)) return false;
        return true;
    }

    /**
     * the lie of the land: hills and valleys too steep for the line are levelled off whole, to the ground on either
     * side of them, so it runs straight through or over; the smallest that will do, and gentle ones stay
     */
    private static double[] lie(double[] line) {
        int pad = 130;                                                   // the ground is taken to run on level past the ends
        double[] s = new double[line.length + 2 * pad];
        for (int i = 0; i < s.length; i++) s[i] = line[Math.max(0, Math.min(line.length - 1, i - pad))];
        double[] out = s;
        for (int w = 4; w <= 64 && !gentle(out); w *= 2) {
            double[] oc = window(window(window(s, w, true), w, false), w, false), co = window(window(window(s, w, false), w, true), w, true);
            oc = window(oc, w, true);
            co = window(co, w, false);
            double[] b = new double[s.length];
            for (int i = 0; i < b.length; i++) b[i] = (oc[i] + co[i]) / 2;
            out = s.clone();
            for (int i = 0; i < b.length; ) {
                int j = i;
                while (j < b.length && Math.abs(b[j] - s[j]) > 0.5) j++;
                if (j > i && !gentle(Arrays.copyOfRange(s, Math.max(0, i - 1), Math.min(s.length, j + 1)))) System.arraycopy(b, i, out, i, j - i);
                i = Math.max(j, i + 1);
            }
        }
        return Arrays.copyOfRange(out, pad, pad + line.length);
    }

    /** the highest (or lowest) within w either way */
    private static double[] window(double[] s, int w, boolean max) {
        double[] o = new double[s.length];
        for (int i = 0; i < s.length; i++) {
            double v = s[i];
            for (int j = Math.max(0, i - w); j <= Math.min(s.length - 1, i + w); j++) v = max ? Math.max(v, s[j]) : Math.min(v, s[j]);
            o[i] = v;
        }
        return o;
    }

    /** joins tunnels with a short gap between them and turns very short ones into cuttings */
    private static void tidy(int[] kind, int[] ground, int[] y) {
        int n = kind.length;
        for (int i = 0; i < n; i++) {
            if (kind[i] != TUNNEL) continue;
            int j = i;
            while (j < n && kind[j] == TUNNEL) j++;
            int k = j;
            while (k < n && k - j < 4 && kind[k] == NORMAL && ground[k] > y[k]) k++;
            if (k < n && kind[k] == TUNNEL) Arrays.fill(kind, j, k, TUNNEL);
        }
        for (int i = 0; i < n; ) {
            int j = i;
            while (j < n && kind[j] == kind[i]) j++;
            if (kind[i] == TUNNEL && j - i < 4) Arrays.fill(kind, i, j, NORMAL);
            i = j;
        }
    }

    // ---- the builders' survey ------------------------------------------------------------------------

    /** surveys a road before work starts: its height line, and the bridge and tunnel columns to pay for */
    static void survey(ServerLevel level, Defs.Road road, PlacedRoad r) {
        List<PlacedRoad.Column> cols = r.columns();
        for (PlacedRoad.Column c : cols) level.getChunk(c.x() >> 4, c.z() >> 4);
        Integer[] a = joint(level, r, r.ax, r.az), b = joint(level, r, r.bx, r.bz);
        Line line = survey(level, r, road.track().isPresent(), a[0], b[0], a.length == 1, b.length == 1);
        r.profile = line.y();
        r.kinds = line.kind();
        r.ends = new int[] {line.y()[0], line.y()[line.y().length - 1]};
        r.bridgeCols = r.tunnelCols = 0;
        for (PlacedRoad.Column c : cols) {
            int k = r.kindAt(c.x(), c.z());
            if (k == TUNNEL) r.tunnelCols++;
            else if (k == VIADUCT || TownService.waterY(level, c.x(), c.z()) != TownService.NO_WATER) r.bridgeCols++;
        }
        r.surveyed = true;
        changed();
    }

    /**
     * where a stretch of a world-map line meets the next at (x, z): {height} if that one is surveyed already (both
     * must meet there), {null, null} if it isn't yet, {null} if nothing joins (the line's own end)
     */
    private static Integer[] joint(ServerLevel level, PlacedRoad r, int x, int z) {
        Route route = r.route == 0 ? null : OctoWorldData.get(level.getServer()).state.route(r.route);
        if (route == null) return new Integer[] {null};
        boolean joined = false;
        for (Route.Stretch s : route.stretches()) {
            if (s.ax == r.ax && s.az == r.az && s.bx == r.bx && s.bz == r.bz) continue;
            boolean start = s.ax == x && s.az == z;
            if (!start && !(s.bx == x && s.bz == z)) continue;
            joined = true;
            TownState st = TownData.get(level.getServer()).state(s.town);
            PlacedRoad o = st == null ? null : st.road(s.road).orElse(null);
            if (o != null && o.ends != null) return new Integer[] {start ? o.ends[0] : o.ends[1]};
        }
        return joined ? new Integer[] {null, null} : new Integer[] {null};
    }

    // ---- where the roads run over or under the ground --------------------------------------------------

    public static final int NONE = Integer.MIN_VALUE;
    private static Long2IntOpenHashMap heights;

    /** roads were surveyed, finished or removed, or the server stopped */
    public static void changed() { heights = null; }

    /**
     * the surface block's height of a viaduct or tunnel at a column, or {@link #NONE}: the height map only knows the
     * hill over a tunnel, so what drives through it asks here
     */
    public static int structureY(ServerLevel level, int x, int z) {
        if (level.dimension() != Level.OVERWORLD) return NONE;
        if (heights == null) index(level.getServer());
        return heights.getOrDefault(ChunkPos.asLong(x, z), NONE);
    }

    private static void index(MinecraftServer server) {
        Long2IntOpenHashMap m = new Long2IntOpenHashMap();
        for (TownState st : TownData.get(server).all())
            for (PlacedRoad r : st.roads) {
                if (r.profile == null || !r.structured()) continue;
                for (PlacedRoad.Column c : r.columns()) {
                    int i = r.sampleOf(c.x(), c.z());
                    if (r.kinds[i] != NORMAL) m.put(ChunkPos.asLong(c.x(), c.z()), r.profile[i]);
                }
            }
        heights = m;
    }
}
