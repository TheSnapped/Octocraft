package dev.octocraft.logistics;

import dev.octocraft.world.Route;
import dev.octocraft.world.SeaMask;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Ports at block scale: the quay (the deep water nearest a port, where ships lie alongside) and the channel
 * from it out to open water, found over real water blocks so ships don't sail across the shore. The sea lanes
 * ({@link SeaRoutes}, chunk scale) join the two channels' ends. Cached per quay.
 */
public final class Harbour {
    private static final int QUAY_REACH = 40, CHANNEL_REACH = 120, OPEN = 80, STEP = 2;
    private static final Map<Long, long[]> channels = new HashMap<>();
    /** quays found, by their port's terminal (ports don't move) */
    private static final Map<Long, BlockPos> quays = new HashMap<>();

    /** the chunk holding this column, loaded if it isn't (a heightmap of an unloaded chunk reads as the world's floor) */
    private static void load(ServerLevel level, int x, int z) {
        if (!level.hasChunk(x >> 4, z >> 4)) level.getChunk(x >> 4, z >> 4);
    }

    /** the surface y of a column of water at least 2 deep, or Integer.MIN_VALUE */
    public static int water(ServerLevel level, int x, int z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
        if (!level.getFluidState(new BlockPos(x, y, z)).is(FluidTags.WATER)) return Integer.MIN_VALUE;
        if (!level.getFluidState(new BlockPos(x, y - 1, z)).is(FluidTags.WATER)) return Integer.MIN_VALUE;
        return y;
    }

    /** the quay for a port: the nearest deep water within reach of the port's terminal, or null */
    public static synchronized BlockPos quay(ServerLevel level, BlockPos terminal) {
        if (terminal == null) return null;
        long key = Route.pack(terminal.getX(), terminal.getZ());
        BlockPos known = quays.get(key);
        if (known != null) return known;
        BlockPos q = findQuay(level, terminal);
        if (q != null) quays.put(key, q);
        return q;
    }

    private static BlockPos findQuay(ServerLevel level, BlockPos terminal) {
        // the port may lie where no player is: its chunks must be in memory to see the water
        int reach = QUAY_REACH + 3;
        for (int cx = (terminal.getX() - reach) >> 4; cx <= (terminal.getX() + reach) >> 4; cx++)
            for (int cz = (terminal.getZ() - reach) >> 4; cz <= (terminal.getZ() + reach) >> 4; cz++) load(level, cx << 4, cz << 4);
        for (int r = 0; r <= QUAY_REACH; r++)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int x = terminal.getX() + dx, z = terminal.getZ() + dz;
                    int y = water(level, x, z);
                    // a little out from the shore so the hull lies in the water
                    if (y != Integer.MIN_VALUE && water(level, x + Integer.signum(dx) * 3, z + Integer.signum(dz) * 3) != Integer.MIN_VALUE)
                        return new BlockPos(x + Integer.signum(dx) * 3, y, z + Integer.signum(dz) * 3);
                }
        return null;
    }

    /** the channel from a quay out to open water (quay first), or null if it is shut in (a pond) */
    public static synchronized long[] channel(ServerLevel level, BlockPos quay) {
        long key = Route.pack(quay.getX(), quay.getZ());
        if (channels.containsKey(key)) return channels.get(key);
        long[] out = search(level, quay);
        channels.put(key, out);
        return out;
    }

    private static long[] search(ServerLevel level, BlockPos q) {
        int qx = q.getX(), qz = q.getZ();
        Map<Long, Long> prev = new HashMap<>();
        ArrayDeque<int[]> open = new ArrayDeque<>();
        open.add(new int[] {qx, qz});
        prev.put(Route.pack(qx, qz), null);
        int[] goal = null, far = null;
        double farD = -1;
        while (!open.isEmpty()) {
            int[] c = open.poll();
            double d = Math.hypot(c[0] - qx, c[1] - qz);
            if (d > farD) { farD = d; far = c; }
            Boolean sea = SeaMask.isSea(c[0] >> 4, c[1] >> 4);
            if (d >= OPEN || (sea != null && sea && d >= 32)) { goal = c; break; }
            for (int dx = -STEP; dx <= STEP; dx += STEP)
                for (int dz = -STEP; dz <= STEP; dz += STEP) {
                    if (dx == 0 && dz == 0) continue;
                    int nx = c[0] + dx, nz = c[1] + dz;
                    long k = Route.pack(nx, nz);
                    if (prev.containsKey(k) || Math.hypot(nx - qx, nz - qz) > CHANNEL_REACH) continue;
                    load(level, nx, nz);
                    if (water(level, nx, nz) == Integer.MIN_VALUE) continue;
                    prev.put(k, Route.pack(c[0], c[1]));
                    open.add(new int[] {nx, nz});
                }
        }
        if (goal == null) return null;                       // shut in: no way out to sea
        List<long[]> cells = new ArrayList<>();
        for (Long k = Route.pack(goal[0], goal[1]); k != null; k = prev.get(k)) cells.add(new long[] {Route.x(k), Route.z(k)});
        java.util.Collections.reverse(cells);
        // straighten over open water
        List<Long> kept = new ArrayList<>();
        int i = 0;
        kept.add(Route.pack((int) cells.get(0)[0], (int) cells.get(0)[1]));
        while (i < cells.size() - 1) {
            int j = cells.size() - 1;
            while (j > i + 1 && !clear(level, cells.get(i), cells.get(j))) j--;
            kept.add(Route.pack((int) cells.get(j)[0], (int) cells.get(j)[1]));
            i = j;
        }
        return kept.stream().mapToLong(Long::longValue).toArray();
    }

    private static boolean clear(ServerLevel level, long[] a, long[] b) {
        int n = (int) Math.ceil(Math.hypot(b[0] - a[0], b[1] - a[1]));
        for (int k = 0; k <= n; k++) {
            double t = n == 0 ? 0 : k / (double) n;
            if (water(level, (int) Math.round(a[0] + (b[0] - a[0]) * t), (int) Math.round(a[1] + (b[1] - a[1]) * t)) == Integer.MIN_VALUE)
                return false;
        }
        return true;
    }

    /** quay to quay: out along one channel, the sea lane, in along the other; null if no way by sea */
    public static long[] route(ServerLevel level, BlockPos qa, BlockPos qb) {
        long[] ca = channel(level, qa), cb = channel(level, qb);
        if (ca == null || cb == null) return null;
        long ea = ca[ca.length - 1], eb = cb[cb.length - 1];
        long[] lane = SeaRoutes.lane(Route.x(ea), Route.z(ea), Route.x(eb), Route.z(eb));
        if (lane == null) return null;
        List<Long> out = new ArrayList<>();
        for (long p : ca) out.add(p);
        for (int i = 1; i < lane.length - 1; i++) out.add(lane[i]);
        for (int i = cb.length - 1; i >= 0; i--) out.add(cb[i]);
        return out.stream().mapToLong(Long::longValue).toArray();
    }

    private Harbour() {}
}
