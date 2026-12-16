package dev.octocraft.war;

import dev.octocraft.world.SeaMask;
import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;

/**
 * The march route of a division: an A* search over the ground in cells of {@link #CELL} blocks, so that a division
 * crosses a river by its bridge or ford instead of wading through deep water, goes round a lake, climbs a hill by its
 * slope rather than up a cliff, keeps to a town's streets and stops at the shore of an island it cannot reach.
 *
 * <p>Where a chunk is loaded the real blocks are read (water and its depth, the height of the ground, a canopy of
 * leaves over it, walls); where it is not, the map's own chart ({@link dev.octocraft.world.LandChart}) stands in, or on
 * another map the sea mask and the biome. Cells are cached for a minute. Deep water up to {@link #FERRY} cells across is
 * crossed slowly, by boats and pontoons: a bridge or a ford near by is better.
 *
 * <p>A long march is planned over the chart first ({@link Far}), from one end to the other, and then walked in legs.
 *
 * <p>Each division keeps its route ({@link Route}, not saved: it is planned again after a load) and follows it from
 * {@link Field#move}; the route is planned again when its goal moves, when the ground it was planned over comes into
 * view, and when the division stops getting anywhere. A division that makes no progress for {@link #STUCK_SECONDS}
 * halts and says so (counted in {@link #STUCK} for the devtests).
 */
public final class March {
    private March() {}

    /** blocks a side of a cell */
    public static final int CELL = 4;
    /** cell kinds */
    public static final byte OPEN = 1, FOREST = 2, ROUGH = 3, MOUNTAIN = 4, FORD = 5, DEEP = 6, CROSS = 7;
    /** deep water this many cells wide from bank to bank can be crossed */
    public static final int FERRY = 4;
    /** cost of a cell's ground per block, against open ground (the inverse of its march speed, a little more for fords) */
    private static final double[] COST = {1, 1, 1.4, 1.4, 2.5, 6, Double.POSITIVE_INFINITY, 25};
    /** blocks of climb between neighbouring cells above which the step is a cliff (straight, diagonal) */
    public static final int CLIFF = 4, CLIFF_DIAG = 5;
    /** cells round the start and the goal where walls and cliffs are ignored (a town square, a barracks yard) */
    static final int FREE = 6;
    /** search limits: cells expanded per search, and per second for all divisions together */
    public static int MAX_NODES = 12000, BUDGET = 20000;
    /** seconds without progress along the route before it is planned again, and before the division gives up */
    public static int REPLAN_SECONDS = 15, STUCK_SECONDS = 45;
    /** devtest counters: searches run, cells expanded, divisions that gave up stuck, routes refused (no way by land) */
    public static int SEARCHES, EXPANDED, STUCK, REFUSED;
    /** devtest: the last stuck or refused division's name */
    public static String LAST_TROUBLE = "";

    /** returned by {@link #aim} when the division should wait this second (the search budget is spent) */
    static final double[] WAIT = new double[0];

    private static final Long2IntOpenHashMap CACHE = new Long2IntOpenHashMap();
    private static long cacheAt = Long.MIN_VALUE;
    private static long budgetSecond = Long.MIN_VALUE;
    private static int budgetLeft;

    /** a division's route to its current goal (cell centres, smoothed), and how it is getting on */
    public static final class Route {
        double gx, gz;
        final List<double[]> pts = new ArrayList<>();
        int at;
        boolean partial, direct, unloaded;
        long plannedAt, progressAt;
        double best = Double.MAX_VALUE;

        /** the waypoint it is heading for now (the goal once the route is walked) */
        double[] aim() { return at < pts.size() ? pts.get(at) : pts.isEmpty() ? new double[] {gx, gz} : pts.getLast(); }

        public List<double[]> points() { return pts; }
    }

    // --------------------------------------------------------------------------------------------- the ground

    static long key(int cx, int cz) { return ((long) cx << 32) | (cz & 0xFFFFFFFFL); }

    static int cx(double x) { return Math.floorDiv((int) Math.floor(x), CELL); }

    /** a cell's packed state: kind (bits 0-3), loaded (bit 4), ground height + 2048 (bits 8-20; 0 when unknown) */
    static int cell(ServerLevel level, int cx, int cz) {
        long now = level.getGameTime();
        if (now - cacheAt > 1200 || now < cacheAt || CACHE.size() > 600_000) { CACHE.clear(); cacheAt = now; }
        long k = key(cx, cz);
        int v = CACHE.getOrDefault(k, 0);
        if (v != 0 && ((v & 16) != 0 || level.getChunkSource().getChunkNow((cx * CELL) >> 4, (cz * CELL) >> 4) == null)) return v;
        v = raw(level, cx, cz);
        if (kind(v) == DEEP && loaded(v) && (v & LAVA) == 0 && narrow(level, cx, cz)) v = v & ~15 | CROSS;
        CACHE.put(k, v);
        return v;
    }

    private static final int LAVA = 32;
    private static final Long2IntOpenHashMap RAW = new Long2IntOpenHashMap();

    /** a cell as the blocks have it, before rivers are told from lakes */
    private static int raw(ServerLevel level, int cx, int cz) {
        if (CACHE.isEmpty()) RAW.clear();
        long k = key(cx, cz);
        int v = RAW.getOrDefault(k, 0);
        if (v != 0 && (loaded(v) || level.getChunkSource().getChunkNow((cx * CELL) >> 4, (cz * CELL) >> 4) == null)) return v;
        v = sample(level, cx, cz);
        RAW.put(k, v);
        return v;
    }

    /** is there a bank on both sides, no more than {@link #FERRY} cells of water between? */
    private static boolean narrow(ServerLevel level, int cx, int cz) {
        for (int[] d : new int[][] {{1, 0}, {0, 1}, {1, 1}, {1, -1}}) {
            int a = bank(level, cx, cz, d[0], d[1]), b = bank(level, cx, cz, -d[0], -d[1]);
            if (a + b - 1 <= FERRY) return true;
        }
        return false;
    }

    private static int bank(ServerLevel level, int cx, int cz, int dx, int dz) {
        for (int r = 1; r <= FERRY; r++) if (kind(raw(level, cx + dx * r, cz + dz * r)) != DEEP) return r;
        return 99;
    }

    /** forget what is known of the ground (blocks changed under a test) */
    public static void forget() { CACHE.clear(); RAW.clear(); }

    public static byte kind(int v) { return (byte) (v & 15); }

    static boolean loaded(int v) { return (v & 16) != 0; }

    static int height(int v) { return (v >> 8) - 2048; }

    static boolean known(int v) { return (v >> 8) != 0; }

    private static int sample(ServerLevel level, int cx, int cz) {
        int x0 = cx * CELL, z0 = cz * CELL;
        LevelChunk ch = level.getChunkSource().getChunkNow(x0 >> 4, z0 >> 4);
        if (ch == null) return unloaded(level, x0 + CELL / 2, z0 + CELL / 2);
        int dry = 0, ford = 0, deep = 0, canopy = 0;
        boolean lava = false;
        int[] hs = new int[CELL * CELL];
        int n = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int min = level.getMinBuildHeight();
        for (int i = 0; i < CELL; i++)
            for (int j = 0; j < CELL; j++) {
                int x = x0 + i, z = z0 + j;
                int top = ch.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15);
                BlockState s = ch.getBlockState(p.set(x, top, z));
                if (s.isAir() && top > min) s = ch.getBlockState(p.set(x, --top, z));
                if (s.getFluidState().is(FluidTags.LAVA)) { deep++; lava = true; continue; }
                if (s.getFluidState().is(FluidTags.WATER)) {
                    BlockState below = ch.getBlockState(p.set(x, top - 1, z));
                    if (below.getFluidState().is(FluidTags.WATER)) deep++;
                    else { ford++; hs[n++] = top; }
                    continue;
                }
                dry++;
                hs[n++] = top + 1;
                int surf = ch.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
                if (surf >= top + 3) canopy++;
            }
        byte kind;
        int all = CELL * CELL;
        if (dry >= all / 2) kind = canopy * 3 >= dry ? FOREST : OPEN;      // dry land (a bridge, a causeway)
        else if (dry >= all / 4 || dry + ford >= all / 2) kind = FORD;      // wading depth, a shore, a narrow plank bridge
        else kind = DEEP;
        int h = 0;
        if (n > 0) {
            java.util.Arrays.sort(hs, 0, n);
            h = hs[n / 2];
            if (kind != FORD && kind != DEEP && hs[n - 1] - hs[0] > CLIFF + 2 && kind == OPEN) kind = ROUGH;   // a wall or cliff edge inside it
        }
        return pack(kind, true, n > 0 ? h : Integer.MIN_VALUE) | (lava ? LAVA : 0);
    }

    private static int unloaded(ServerLevel level, int x, int z) {
        int c = dev.octocraft.world.LandChart.at(x >> 4, z >> 4);
        if (c >= 0) return pack((c & 7) == 0 ? DEEP : (c & dev.octocraft.world.LandChart.RIVER) != 0 ? FORD : (byte) (c & 7), false, Integer.MIN_VALUE);
        Boolean sea = SeaMask.isSea(x >> 4, z >> 4);
        if (sea != null && sea) return pack(DEEP, false, Integer.MIN_VALUE);
        Holder<Biome> b = level.getBiome(new BlockPos(x, 64, z));
        byte k;
        if (b.is(BiomeTags.IS_OCEAN) || b.is(BiomeTags.IS_DEEP_OCEAN)) k = DEEP;
        else if (b.is(BiomeTags.IS_RIVER)) k = FORD;
        else if (b.is(BiomeTags.IS_MOUNTAIN)) k = MOUNTAIN;
        else if (b.is(BiomeTags.IS_HILL) || b.is(BiomeTags.IS_BADLANDS)) k = ROUGH;
        else if (b.is(BiomeTags.IS_FOREST) || b.is(BiomeTags.IS_JUNGLE) || b.is(BiomeTags.IS_TAIGA)) k = FOREST;
        else {
            String path = b.unwrapKey().map(r -> r.location().getPath()).orElse("");
            k = path.contains("swamp") || path.contains("marsh") || path.contains("mangrove") ? ROUGH
                    : path.contains("peak") || path.contains("slope") ? MOUNTAIN : OPEN;
        }
        return pack(k, false, Integer.MIN_VALUE);
    }

    private static int pack(byte kind, boolean loaded, int h) {
        int hc = h == Integer.MIN_VALUE ? 0 : Math.max(1, Math.min(8191, h + 2048));
        return kind | (loaded ? 16 : 0) | (hc << 8);
    }

    /** the ground at a block, as the field model knows it from the blocks (null where the chunk isn't loaded) */
    public static Field.Terrain ground(ServerLevel level, double x, double z) {
        int v = cell(level, cx(x), cx(z));
        if (!loaded(v)) return null;
        return switch (kind(v)) {
            case FOREST -> Field.Terrain.FOREST;
            case FORD, CROSS -> Field.Terrain.RIVER;
            default -> null;
        };
    }

    /** can a division stand at x, z (not deep water)? */
    public static boolean land(ServerLevel level, double x, double z) { return stand(cell(level, cx(x), cx(z))); }

    private static boolean stand(int v) { return kind(v) != DEEP && kind(v) != CROSS; }

    /** is it in water it can neither stand in nor cross? (devtests) */
    public static boolean drowned(ServerLevel level, double x, double z) { return kind(cell(level, cx(x), cx(z))) == DEEP; }

    /** the nearest place a division can stand within r blocks of x, z (itself if it can), or null */
    public static double[] landNear(ServerLevel level, double x, double z, int r) {
        int cx = cx(x), cz = cx(z);
        if (stand(cell(level, cx, cz))) return new double[] {x, z};
        int rc = Math.max(1, r / CELL);
        for (int ring = 1; ring <= rc; ring++) {
            double best = Double.MAX_VALUE;
            double[] at = null;
            for (int i = -ring; i <= ring; i++)
                for (int j = -ring; j <= ring; j++) {
                    if (Math.max(Math.abs(i), Math.abs(j)) != ring) continue;
                    if (!stand(cell(level, cx + i, cz + j))) continue;
                    double d = i * i + j * j;
                    if (d < best) { best = d; at = centre(cx + i, cz + j); }
                }
            if (at != null) return at;
        }
        return null;
    }

    static double[] centre(int cx, int cz) { return new double[] {cx * CELL + CELL / 2.0, cz * CELL + CELL / 2.0}; }

    /** the cost of a step from cell a to its neighbour b (infinite: no way), per block walked */
    private static double stepCost(int a, int b, boolean diag) {
        byte kb = kind(b);
        if (kb == DEEP) return Double.POSITIVE_INFINITY;
        double c = COST[kb];
        if (known(a) && known(b)) {
            int dh = Math.abs(height(a) - height(b));
            if (dh > (diag ? CLIFF_DIAG : CLIFF)) return Double.POSITIVE_INFINITY;
            if (dh > 1) c *= 1 + 0.35 * (dh - 1);                     // a steep slope: slow going
        }
        return c;
    }

    // --------------------------------------------------------------------------------------------- planning

    /** the result of a search: the waypoints (cell centres) from start to goal, or to the nearest place reached */
    public record Plan(List<double[]> pts, boolean reached, boolean refused, int expanded) {}

    /**
     * plans a route from (fx, fz) to (tx, tz). Refused when the goal can't be reached by land at all (an island, the
     * open sea); partial (not reached) when the search ran out before the goal: the route then goes as far as it saw.
     */
    public static Plan plan(ServerLevel level, double fx, double fz, double tx, double tz, int maxNodes, int free0) {
        SEARCHES++;
        int sx = cx(fx), sz = cx(fz);
        // standing in deep water (put ashore badly, or the water rose): out by the nearest land
        if (kind(cell(level, sx, sz)) == DEEP) {
            double[] out = landNear(level, fx, fz, 48);
            if (out == null) return new Plan(List.of(), false, true, 0);
            sx = cx(out[0]);
            sz = cx(out[1]);
        }
        double[] goal = landNear(level, tx, tz, 24);
        if (goal == null) return new Plan(List.of(), false, true, 0);
        int gx = cx(goal[0]), gz = cx(goal[1]);
        long start = key(sx, sz), end = key(gx, gz);
        Long2DoubleOpenHashMap g = new Long2DoubleOpenHashMap();
        g.defaultReturnValue(Double.POSITIVE_INFINITY);
        Long2LongOpenHashMap from = new Long2LongOpenHashMap();
        Heap open = new Heap();
        g.put(start, 0);
        open.push(start, h(sx, sz, gx, gz));
        long bestKey = start;
        double bestH = h(sx, sz, gx, gz);
        int expanded = 0;
        boolean reached = false, exhausted = true;
        it.unimi.dsi.fastutil.longs.LongOpenHashSet closed = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        while (!open.empty()) {
            long k = open.pop();
            if (!closed.add(k)) continue;
            if (k == end) { reached = true; bestKey = k; exhausted = false; break; }
            if (++expanded > maxNodes) { exhausted = false; break; }
            int kx = (int) (k >> 32), kz = (int) k;
            int vk = cell(level, kx, kz);
            double gk = g.get(k);
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    int nx = kx + dx, nz = kz + dz;
                    long nk = key(nx, nz);
                    if (closed.contains(nk)) continue;
                    boolean diag = dx != 0 && dz != 0;
                    int vn = cell(level, nx, nz);
                    double c = stepCost(vk, vn, diag);
                    // near the start and the goal walls and steps don't count: a division stands "in" a town square
                    // or a barracks yard that its counter shares with the hall, and must be able to march out and in
                    boolean free = free0 > 0 && (Math.max(Math.abs(nx - sx), Math.abs(nz - sz)) <= free0 || Math.max(Math.abs(nx - gx), Math.abs(nz - gz)) <= free0);
                    if (free && c == Double.POSITIVE_INFINITY && kind(vn) != DEEP) c = COST[ROUGH];
                    if (diag && c < Double.POSITIVE_INFINITY && !free) {               // no cutting a corner of water or a wall: both sides open
                        if (stepCost(vk, cell(level, kx + dx, kz), false) == Double.POSITIVE_INFINITY
                                || stepCost(vk, cell(level, kx, kz + dz), false) == Double.POSITIVE_INFINITY) continue;
                    }
                    if (c == Double.POSITIVE_INFINITY) continue;
                    double ng = gk + c * (diag ? 1.4142 : 1) * CELL;
                    if (ng < g.get(nk)) {
                        g.put(nk, ng);
                        from.put(nk, k);
                        double hh = h(nx, nz, gx, gz);
                        open.push(nk, ng + hh * 1.15);
                        if (hh < bestH) { bestH = hh; bestKey = nk; }
                    }
                }
        }
        EXPANDED += expanded;
        if (exhausted) {
            // every cell it can walk to has been tried and the goal isn't among them: no way by land
            return new Plan(bestKey == start ? List.of() : walkBack(from, start, bestKey), false, true, expanded);
        }
        List<double[]> pts = walkBack(from, start, bestKey);
        if (reached && pts.isEmpty()) pts.add(goal);
        else if (reached) pts.set(pts.size() - 1, goal);
        return new Plan(pts, reached, false, expanded);
    }

    private static double h(int ax, int az, int bx, int bz) {
        int dx = Math.abs(ax - bx), dz = Math.abs(az - bz);
        return (Math.max(dx, dz) + 0.4142 * Math.min(dx, dz)) * CELL;
    }

    private static List<double[]> walkBack(Long2LongOpenHashMap from, long start, long end) {
        List<double[]> pts = new ArrayList<>();
        long k = end;
        int guard = 0;
        while (k != start && guard++ < 1_000_000) {
            pts.add(centre((int) (k >> 32), (int) k));
            if (!from.containsKey(k)) break;
            k = from.get(k);
        }
        java.util.Collections.reverse(pts);
        return pts;
    }

    /**
     * is the straight way from a to b walkable over ground no worse than {@code worst} (a cost), without deep water
     * or a cliff? Every cell the line passes through is checked (a grid walk, so no corner is clipped unseen).
     */
    public static boolean clear(ServerLevel level, double ax, double az, double bx, double bz, double worst) {
        int x = cx(ax), z = cx(az), ex = cx(bx), ez = cx(bz);
        double dx = bx - ax, dz = bz - az;
        int sx = dx > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        double tdx = dx == 0 ? Double.POSITIVE_INFINITY : CELL / Math.abs(dx), tdz = dz == 0 ? Double.POSITIVE_INFINITY : CELL / Math.abs(dz);
        double nextX = dx > 0 ? (x + 1) * CELL : x * CELL, nextZ = dz > 0 ? (z + 1) * CELL : z * CELL;
        double tmx = dx == 0 ? Double.POSITIVE_INFINITY : (nextX - ax) / dx, tmz = dz == 0 ? Double.POSITIVE_INFINITY : (nextZ - az) / dz;
        int prev = cell(level, x, z);
        for (int guard = 0; (x != ex || z != ez) && guard < 100_000; guard++) {
            if (Math.min(tmx, tmz) > 1) break;
            boolean corner = Math.abs(tmx - tmz) < 1e-9;
            if (corner) {                                                     // through a corner exactly: both sides must be open
                int s1 = cell(level, x + sx, z), s2 = cell(level, x, z + sz);
                if (stepCost(prev, s1, false) == Double.POSITIVE_INFINITY || stepCost(prev, s2, false) == Double.POSITIVE_INFINITY) return false;
                if (COST[kind(s1)] > worst + 1e-9 || COST[kind(s2)] > worst + 1e-9) return false;
                x += sx; z += sz; tmx += tdx; tmz += tdz;
            } else if (tmx < tmz) { x += sx; tmx += tdx; }
            else { z += sz; tmz += tdz; }
            int v = cell(level, x, z);
            if (stepCost(prev, v, corner) == Double.POSITIVE_INFINITY || COST[kind(v)] > worst + 1e-9) return false;
            prev = v;
        }
        return true;
    }

    /** what the straight line between two points costs to walk, block by block over the kinds of ground */
    private static double walk(ServerLevel level, double ax, double az, double bx, double bz) {
        double d = Math.hypot(bx - ax, bz - az), sum = 0;
        int n = Math.max(1, (int) Math.ceil(d / 2));
        for (int i = 0; i < n; i++) {
            double t = (i + 0.5) / n;
            sum += Math.min(100, COST[kind(cell(level, cx(ax + (bx - ax) * t), cx(az + (bz - az) * t)))]);
        }
        return sum * d / n;
    }

    /** string-pulling: drops waypoints the division can walk past in a straight line over no worse ground */
    static List<double[]> smooth(ServerLevel level, double fx, double fz, List<double[]> pts) {
        if (pts.size() <= 2) return new ArrayList<>(pts);
        List<double[]> out = new ArrayList<>();
        double ax = fx, az = fz;
        int i = 0;
        while (i < pts.size()) {
            int j = i, limit = Math.min(pts.size() - 1, i + 64);
            double worst = 0, way = 0;                                         // the way's own cost so far: a short cut along a river bed is none
            for (int k = i; k <= limit; k++) {
                double[] p = pts.get(k);
                worst = Math.max(worst, COST[kind(cell(level, cx(p[0]), cx(p[1])))]);
                double[] q = k == i ? new double[] {ax, az} : pts.get(k - 1);
                way += walk(level, q[0], q[1], p[0], p[1]);
                if (clear(level, ax, az, p[0], p[1], Math.max(worst, COST[kind(cell(level, cx(ax), cx(az)))])) && walk(level, ax, az, p[0], p[1]) <= way * 1.02 + 1) j = k;
                else if (k > i + 2) break;
            }
            double[] p = pts.get(j);
            out.add(p);
            ax = p[0];
            az = p[1];
            i = j + 1;
        }
        return out;
    }

    // --------------------------------------------------------------------------------------------- following

    /**
     * the point d should walk toward this second on its way to (tx, tz): the goal itself when the way is clear,
     * otherwise the next waypoint of its route (planned or re-planned here). Null when there is no way by land
     * (the division should halt: the reason is in {@code why[0]}).
     */
    static double[] aim(ServerLevel level, Division d, double tx, double tz, long now, String[] why) {
        double[] leg = far(level, d, tx, tz, why);
        if (leg == WAIT) return WAIT;
        if (why[0] != null) { d.route = null; d.far = null; return null; }
        if (leg == null) return near(level, d, tx, tz, now, why);
        double[] a = near(level, d, leg[0], leg[1], now, why);
        if (a == null && ++d.far.skipped <= 3) {                               // that leg's end can't be reached: make for the next
            why[0] = null;
            d.far.at++;
            return WAIT;
        }
        return a;
    }

    /** the legs of a long march, found over the whole map's chart */
    public static final class Far {
        double gx, gz;
        final List<double[]> legs = new ArrayList<>();
        int at, skipped;

        public List<double[]> legs() { return legs; }
    }

    /** blocks: a march longer than this is planned over the chart first; the length of a leg in chunks */
    public static int FAR = 480, LEG = 15;

    /** the end of the leg d is on, null for the last (or a short march): the goal itself */
    private static double[] far(ServerLevel level, Division d, double tx, double tz, String[] why) {
        double dist = Math.hypot(tx - d.x, tz - d.z);
        Far f = d.far;
        if (f != null && Math.hypot(f.gx - tx, f.gz - tz) > 32) f = d.far = null;
        if (f == null) {
            if (dist < FAR) return null;
            if (!spend()) return WAIT;
            var way = dev.octocraft.world.LandChart.route(((int) Math.floor(d.x)) >> 4, ((int) Math.floor(d.z)) >> 4, ((int) Math.floor(tx)) >> 4, ((int) Math.floor(tz)) >> 4);
            if (way == null) return null;                                      // no chart here
            budgetLeft -= way.expanded() / 8;
            if (!way.reached()) {
                if (dist < 900) return null;                                   // a bridge the chart doesn't know, perhaps: look at the blocks
                REFUSED++;
                LAST_TROUBLE = d.name;
                why[0] = d.name + " can find no way there by land and has halted (an island or across the sea: it needs ships).";
                return null;
            }
            f = d.far = new Far();
            f.gx = tx;
            f.gz = tz;
            for (int i = LEG; i < way.chunks().size() - LEG / 2; i += LEG) {
                int k = i;                                                     // a leg ends on dry ground, not in a river
                while (k < way.chunks().size() - 1 && k < i + 5 && (dev.octocraft.world.LandChart.at(way.chunks().get(k)[0], way.chunks().get(k)[1]) & dev.octocraft.world.LandChart.RIVER) != 0) k++;
                f.legs.add(new double[] {way.chunks().get(k)[0] * 16 + 8, way.chunks().get(k)[1] * 16 + 8});
            }
        }
        while (f.at < f.legs.size()) {
            double[] p = f.legs.get(f.at);
            if (Math.hypot(p[0] - d.x, p[1] - d.z) > 32) return p;
            f.at++;
        }
        return null;
    }

    private static double[] near(ServerLevel level, Division d, double tx, double tz, long now, String[] why) {
        Route r = d.route;
        boolean goalMoved = r == null || Math.hypot(r.gx - tx, r.gz - tz) > (r.direct ? 0.5 : 12);
        if (r != null && goalMoved && r.direct && Math.hypot(r.gx - tx, r.gz - tz) <= 24 && Math.hypot(d.x - tx, d.z - tz) < 600
                && clear(level, d.x, d.z, tx, tz, COST[FOREST])) {
            r.gx = tx;                                                         // a goal moving a little (a target followed)
            r.gz = tz;
            r.progressAt = now;
            goalMoved = false;
        }
        if (r != null && !goalMoved && !r.direct && !r.partial && !r.pts.isEmpty() && (r.gx != tx || r.gz != tz) && land(level, tx, tz)) {
            r.pts.set(r.pts.size() - 1, new double[] {tx, tz});            // the goal moved a little: the route's end with it
        }
        boolean stale = r != null && !goalMoved && (now - r.progressAt > REPLAN_SECONDS * 20L
                || r.partial && r.at >= r.pts.size()
                || (r.unloaded || r.direct) && now - r.plannedAt > 200);
        if (goalMoved || stale) {
            if (r != null && !goalMoved && now - r.progressAt > STUCK_SECONDS * 20L) {
                STUCK++;
                LAST_TROUBLE = d.name;
                why[0] = d.name + " can make no headway (stuck) and has halted.";
                d.route = null;
                return null;
            }
            Route nr = new Route();
            nr.gx = tx;
            nr.gz = tz;
            nr.plannedAt = now;
            nr.progressAt = goalMoved || r == null ? now : r.progressAt;      // a re-plan doesn't reset the stuck clock
            double straight = Math.hypot(tx - d.x, tz - d.z);
            int here = cell(level, cx(d.x), cx(d.z));
            if (straight < 800 && kind(here) != DEEP && clear(level, d.x, d.z, tx, tz, Math.clamp(COST[kind(here)], COST[FOREST], COST[MOUNTAIN]))
                    && land(level, tx, tz)) {
                nr.direct = true;
            } else {
                if (!spend()) return WAIT;                                     // over this second's search budget: next second
                Plan p = plan(level, d.x, d.z, tx, tz, MAX_NODES, 0);
                if (!p.reached()) {                                            // walled in at either end (a hall, a barracks yard): try again ignoring walls there
                    budgetLeft -= p.expanded();
                    Plan q = plan(level, d.x, d.z, tx, tz, MAX_NODES, FREE);
                    if (q.reached()) p = q;
                }
                budgetLeft -= p.expanded();
                if (p.refused() || !p.reached() && p.pts().isEmpty()) {
                    // the goal is on an island or over the sea (or it already stands at the water's edge nearest to it)
                    REFUSED++;
                    LAST_TROUBLE = d.name;
                    why[0] = d.name + " can find no way there by land and has halted (an island or across the sea: it needs ships).";
                    d.route = null;
                    return null;
                }
                nr.pts.addAll(smooth(level, d.x, d.z, p.pts()));
                nr.partial = !p.reached();
                for (double[] q : nr.pts) if (!loaded(cell(level, cx(q[0]), cx(q[1])))) { nr.unloaded = true; break; }
            }
            if (r != null && !goalMoved) nr.best = Double.MAX_VALUE;
            d.route = nr;
            r = nr;
        }
        if (r.direct) {
            track(r, Math.hypot(tx - d.x, tz - d.z), now);
            return new double[] {tx, tz};
        }
        // past the waypoints already reached
        while (r.at < r.pts.size() - (r.partial ? 0 : 1)) {
            double[] p = r.pts.get(r.at);
            if (Math.hypot(p[0] - d.x, p[1] - d.z) > 1.5) break;
            r.at++;
            r.best = Double.MAX_VALUE;
            r.progressAt = now;
        }
        double[] a = r.aim();
        track(r, Math.hypot(a[0] - d.x, a[1] - d.z), now);
        return a;
    }

    /** is the point it walks toward now the end of its march (the goal, or where the route brings it nearest)? */
    static boolean finalLeg(Division d) {
        Route r = d.route;
        if (d.far != null && d.far.at < d.far.legs.size()) return false;
        return r == null || r.direct || !r.partial && r.at >= r.pts.size() - 1;
    }

    /** a waypoint passed while walking (Field.move walks on to the next within the same second) */
    static void passed(Division d, long now) {
        Route r = d.route;
        if (r == null || r.direct || r.at >= r.pts.size()) return;
        r.at++;
        r.best = Double.MAX_VALUE;
        r.progressAt = now;
    }

    /** the next waypoint once the current one is passed (null: none this second) */
    static double[] after(Division d) {
        Route r = d.route;
        if (r == null || r.direct || r.at >= r.pts.size()) return null;
        return r.pts.get(r.at);
    }

    private static void track(Route r, double dist, long now) {
        if (dist < r.best - 2) { r.best = dist; r.progressAt = now; }
    }

    /** a division that can't move this second (in a square, unlimbering, halted to fight) isn't stuck */
    static void excuse(Division d, long now) {
        if (d.route != null) d.route.progressAt = now;
    }

    private static boolean spend() {
        long sec = System.currentTimeMillis() / 1000;
        if (sec != budgetSecond) { budgetSecond = sec; budgetLeft = BUDGET; }
        return budgetLeft > 0;
    }

    /** a binary min-heap of (priority, cell key) */
    private static final class Heap {
        private double[] pr = new double[256];
        private long[] ks = new long[256];
        private int n;

        boolean empty() { return n == 0; }

        void push(long k, double p) {
            if (n == pr.length) { pr = java.util.Arrays.copyOf(pr, n * 2); ks = java.util.Arrays.copyOf(ks, n * 2); }
            int i = n++;
            while (i > 0) {
                int par = (i - 1) / 2;
                if (pr[par] <= p) break;
                pr[i] = pr[par]; ks[i] = ks[par];
                i = par;
            }
            pr[i] = p; ks[i] = k;
        }

        long pop() {
            long top = ks[0];
            n--;
            if (n > 0) {
                double p = pr[n];
                long k = ks[n];
                int i = 0;
                while (true) {
                    int l = 2 * i + 1;
                    if (l >= n) break;
                    int c = l + 1 < n && pr[l + 1] < pr[l] ? l + 1 : l;
                    if (pr[c] >= p) break;
                    pr[i] = pr[c]; ks[i] = ks[c];
                    i = c;
                }
                pr[i] = p; ks[i] = k;
            }
            return top;
        }
    }
}
