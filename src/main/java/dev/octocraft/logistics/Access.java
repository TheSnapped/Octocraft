package dev.octocraft.logistics;

import dev.octocraft.world.Route;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * The short legs between a terminal and the road network, found once when a trip is planned: a block grid search
 * over the ground for a way a wagon can take. A block is passable where its ground is dry land (not water, lava or
 * a tree trunk) and the blocks beside it are within a step of it (room for a 3-wide vehicle), and the step to the
 * next is one block at most, so walls, fences, houses and rivers are gone round. Results are kept until the network
 * is rebuilt.
 */
public final class Access {
    /** blocks beyond the two ends the search may swing out; cells it looks at */
    static final int MARGIN = 16, BUDGET = 12000;
    private static final Map<Long, long[]> cache = new HashMap<>();
    private static final long[] NONE = new long[0];

    static void clear() { cache.clear(); }

    /** the way on the ground from (x0, z0) to (x1, z1) as packed points, or null if there's none */
    static long[] leg(ServerLevel level, int x0, int z0, int x1, int z1) {
        if (Math.abs(x1 - x0) <= 1 && Math.abs(z1 - z0) <= 1) return new long[] {Route.pack(x0, z0), Route.pack(x1, z1)};
        long key = Route.pack(x0, z0) * 31 + Route.pack(x1, z1);
        long[] got = cache.computeIfAbsent(key, k -> {
            long[] p = search(level, x0, z0, x1, z1);
            return p == null ? NONE : p;
        });
        return got.length == 0 ? null : got;
    }

    private record Node(int x, int z, double g, double f) {}

    private static long[] search(ServerLevel level, int x0, int z0, int x1, int z1) {
        int minX = Math.min(x0, x1) - MARGIN, maxX = Math.max(x0, x1) + MARGIN;
        int minZ = Math.min(z0, z1) - MARGIN, maxZ = Math.max(z0, z1) + MARGIN;
        Map<Long, Integer> heights = new HashMap<>();
        Map<Long, Double> best = new HashMap<>();
        Map<Long, Long> from = new HashMap<>();
        PriorityQueue<Node> open = new PriorityQueue<>((a, b) -> Double.compare(a.f, b.f));
        long start = key(x0, z0), end = key(x1, z1);
        open.add(new Node(x0, z0, 0, Math.hypot(x1 - x0, z1 - z0)));
        best.put(start, 0.0);
        int n = 0;
        boolean found = false;
        while (!open.isEmpty() && n++ < BUDGET) {
            Node c = open.poll();
            long ck = key(c.x, c.z);
            if (c.g > best.getOrDefault(ck, Double.MAX_VALUE)) continue;
            if (ck == end) { found = true; break; }
            int ch = height(level, heights, c.x, c.z);
            for (int ox = -1; ox <= 1; ox++)
                for (int oz = -1; oz <= 1; oz++) {
                    if (ox == 0 && oz == 0) continue;
                    int nx = c.x + ox, nz = c.z + oz;
                    if (nx < minX || nx > maxX || nz < minZ || nz > maxZ) continue;
                    long nk = key(nx, nz);
                    int nh = height(level, heights, nx, nz);
                    if (nh == WET || ch != WET && step(nh, ch) > 1) continue;
                    if (nk != end && !roomy(level, heights, nx, nz, nh)) continue;
                    if (ox != 0 && oz != 0                         // no cutting a corner past a wall
                            && (step(height(level, heights, c.x + ox, c.z), nh) > 1 || step(height(level, heights, c.x, c.z + oz), nh) > 1)) continue;
                    double g = c.g + (ox != 0 && oz != 0 ? 1.414 : 1) + (ch == WET ? 0 : step(nh, ch) * 2);
                    if (g >= best.getOrDefault(nk, Double.MAX_VALUE)) continue;
                    best.put(nk, g);
                    from.put(nk, ck);
                    open.add(new Node(nx, nz, g, g + Math.hypot(x1 - nx, z1 - nz)));
                }
        }
        if (!found) return null;
        List<Long> back = new ArrayList<>();
        for (long k = end; ; k = from.get(k)) {
            back.add(Route.pack(cx(k), cz(k)));
            if (k == start || !from.containsKey(k)) break;
        }
        // keep the corners only
        List<Long> out = new ArrayList<>();
        for (int i = back.size() - 1; i >= 0; i--) {
            long p = back.get(i);
            if (out.size() >= 2) {
                long a = out.get(out.size() - 2), b = out.get(out.size() - 1);
                if ((Route.x(b) - Route.x(a)) == (Route.x(p) - Route.x(b)) && (Route.z(b) - Route.z(a)) == (Route.z(p) - Route.z(b)))
                    out.remove(out.size() - 1);
            }
            out.add(p);
        }
        return out.stream().mapToLong(Long::longValue).toArray();
    }

    private static final int WET = Integer.MIN_VALUE, UNSEEN = Integer.MIN_VALUE + 1;

    /** the rise between two blocks; ground that isn't loaded counts as level (the edge of the loaded land is no cliff) */
    private static int step(int a, int b) {
        if (a == WET || b == WET) return Integer.MAX_VALUE / 4;
        return a == UNSEEN || b == UNSEEN ? 0 : Math.abs(a - b);
    }

    /** the ground height a wheel stands on at (x, z), or {@link #WET} where it's water, lava or a trunk */
    private static int height(ServerLevel level, Map<Long, Integer> cache, int x, int z) {
        return cache.computeIfAbsent(key(x, z), k -> {
            if (!level.hasChunk(x >> 4, z >> 4)) return UNSEEN;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int i = 0; i < 3; i++) {                          // grass, flowers and the like aren't in the way
                p.set(x, y - 1, z);
                var st = level.getBlockState(p);
                if (st.getFluidState().isEmpty() && st.getCollisionShape(level, p).isEmpty()) y--;
                else break;
            }
            var st = level.getBlockState(p.set(x, y - 1, z));
            if (!st.getFluidState().isEmpty() || st.is(BlockTags.LOGS)) return WET;
            return y;
        });
    }

    /** the blocks either side are within a step: room for a wagon's width */
    private static boolean roomy(ServerLevel level, Map<Long, Integer> cache, int x, int z, int h) {
        int[][] side = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] s : side) {
            int o = height(level, cache, x + s[0], z + s[1]);
            if (o == WET || step(o, h) > 1) return false;
        }
        return true;
    }

    private static long key(int x, int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }

    private static int cx(long k) { return (int) (k >> 32); }

    private static int cz(long k) { return (int) k; }

    private Access() {}
}
