package dev.octocraft.town;

import dev.octocraft.world.TownRecord;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Automatic pathways (C35): when a building is finished, the town queues a narrow path from its front door to the
 * nearest road (any of the town's roads, laid or planned) or else to the town hall's door. The path is found on the
 * block grid by a cheapest-path search (Dijkstra with a cost for every turn, so paths run in few straight stretches)
 * that never enters a building's footprint, stays on the town's land and shies away from steep steps. It becomes
 * Low priority dirt road sites one block wide ({@link PlacedRoad#pathway}), built and paid for like any road, so it
 * costs builders and stone; {@link TownState#autoPaths} turns it off.
 */
public final class TownPaths {
    public static final String TYPE = "dirt_road";
    /** blocks: the search box reaches this far round the door (and the hall, when it falls back to it) */
    public static final int REACH = 56;
    /** the longest pathway laid (blocks); a building further from every road gets none */
    public static final int MAX_PATH = 140;
    /** extra cost of a turn, and per block of height change between neighbours; steps higher than this are walls */
    private static final int TURN = 3, CLIMB = 3, MAX_STEP = 2;

    private TownPaths() {}

    /** once a second: queue paths for buildings finished since the last look */
    public static void tick(ServerLevel level, TownRecord town, TownState st) {
        for (PlacedBuilding b : new ArrayList<>(st.buildings)) {
            if (b.pathed || !b.complete) continue;
            b.pathed = true;
            if (!st.autoPaths || b.type.equals(BuildingTypes.TOWN_HALL)) continue;
            var e = BuildingTypes.get(b.type);
            if (e.isEmpty() || e.get().type().national() && !town.claims(b.origin)) continue;     // a mine out in the country
            queue(level, town, st, b, e.get());
        }
    }

    /** plans and queues the path for one building; returns the road sites added (none if no path) */
    public static int queue(ServerLevel level, TownRecord town, TownState st, PlacedBuilding b, BuildingTypes.Entry e) {
        Defs.Road road = Defs.ROADS.server().get(TYPE);
        if (road == null) return 0;
        BlockPos door = dev.octocraft.citizen.CitizenEntity.frontDoor(b, b.template(e));
        List<int[]> path = find(level, town, st, door.getX(), door.getZ());
        if (path == null || path.isEmpty()) return 0;
        int added = 0;
        for (int[] s : segments(path)) {
            PlacedRoad r = new PlacedRoad(st.nextBuildingId++, TYPE, s[0], s[1], s[2], s[3], 1);
            r.pathway = true;
            r.priority = Labour.LOW;
            r.status = "Queued (pathway to " + b.label(e.type().name()) + ")";
            st.roads.add(r);
            added++;
        }
        return added;
    }

    /**
     * The cheapest path of block columns from the door to the nearest road column or the hall's door, the door
     * first and the last column before the road last; null if there is none within reach. Package-visible for tests.
     */
    static List<int[]> find(ServerLevel level, TownRecord town, TownState st, int dx, int dz) {
        // what it may end on: road columns (laid or planned), the town hall's door
        LongOpenHashSet goal = new LongOpenHashSet();
        for (PlacedRoad r : st.roads) for (PlacedRoad.Column c : r.columns()) goal.add(key(c.x(), c.z()));
        BlockPos hall = null;
        for (PlacedBuilding o : st.buildings)
            if (o.type.equals(BuildingTypes.TOWN_HALL)) {
                var he = BuildingTypes.get(o.type);
                if (he.isPresent()) hall = dev.octocraft.citizen.CitizenEntity.frontDoor(o, o.template(he.get()));
            }
        if (hall != null) goal.add(key(hall.getX(), hall.getZ()));
        if (goal.contains(key(dx, dz))) return List.of();
        // the search box: round the door, stretched to take in the hall when it's the only way
        int x0 = dx - REACH, z0 = dz - REACH, x1 = dx + REACH, z1 = dz + REACH;
        if (hall != null) {
            x0 = Math.max(Math.min(x0, hall.getX() - 8), dx - MAX_PATH);
            z0 = Math.max(Math.min(z0, hall.getZ() - 8), dz - MAX_PATH);
            x1 = Math.min(Math.max(x1, hall.getX() + 8), dx + MAX_PATH);
            z1 = Math.min(Math.max(z1, hall.getZ() + 8), dz + MAX_PATH);
        }
        int w = x1 - x0 + 1, h = z1 - z0 + 1;
        // walls: every building's footprint (sites too), and land that isn't the town's
        boolean[] wall = new boolean[w * h];
        for (PlacedBuilding o : st.buildings) {
            var oe = BuildingTypes.get(o.type);
            if (oe.isEmpty()) continue;
            BoundingBox box = o.template(oe.get()).box(o.origin, o.rotation);
            for (int x = Math.max(x0, box.minX()); x <= Math.min(x1, box.maxX()); x++)
                for (int z = Math.max(z0, box.minZ()); z <= Math.min(z1, box.maxZ()); z++) wall[(x - x0) + (z - z0) * w] = true;
        }
        // the town's land and the ground height, looked up only where the search goes
        final int fx0 = x0, fz0 = z0, fw = w;
        byte[] land = new byte[w * h];                                    // 0 not looked at, 1 the town's, 2 not
        int[] ground = new int[w * h];
        java.util.Arrays.fill(ground, Integer.MAX_VALUE);
        java.util.function.IntPredicate townLand = i -> {
            if (land[i] == 0) land[i] = town.claims(new ChunkPos((fx0 + i % fw) >> 4, (fz0 + i / fw) >> 4)) ? (byte) 1 : (byte) 2;
            return land[i] == 1;
        };
        java.util.function.IntUnaryOperator groundAt = i -> {
            if (ground[i] == Integer.MAX_VALUE) {
                int bx = fx0 + i % fw, bz = fz0 + i / fw;
                ground[i] = level.hasChunk(bx >> 4, bz >> 4) ? Ground.groundY(level, bx, bz) : Integer.MIN_VALUE;
            }
            return ground[i];
        };
        int start = (dx - x0) + (dz - z0) * w;
        if (wall[start] || !townLand.test(start)) return null;
        // Dijkstra over (column, heading)
        int[] cost = new int[w * h * 4];
        int[] from = new int[w * h * 4];
        java.util.Arrays.fill(cost, Integer.MAX_VALUE);
        PriorityQueue<long[]> open = new PriorityQueue<>((a, b) -> Long.compare(a[0], b[0]));
        int[] mx = {1, -1, 0, 0}, mz = {0, 0, 1, -1};
        for (int d = 0; d < 4; d++) {
            cost[start * 4 + d] = 0;
            from[start * 4 + d] = -1;
            open.add(new long[] {0, start * 4L + d});
        }
        int end = -1;
        while (!open.isEmpty()) {
            long[] top = open.poll();
            int s = (int) top[1];
            if (top[0] > cost[s]) continue;
            int i = s / 4, d = s % 4, x = i % w, z = i / w;
            if (goal.contains(key(x0 + x, z0 + z))) { end = s; break; }
            if (top[0] > MAX_PATH * (1 + TURN)) break;
            for (int nd = 0; nd < 4; nd++) {
                int nx = x + mx[nd], nz = z + mz[nd];
                if (nx < 0 || nz < 0 || nx >= w || nz >= h) continue;
                int ni = nx + nz * w;
                boolean onGoal = goal.contains(key(x0 + nx, z0 + nz));
                if ((wall[ni] || !townLand.test(ni)) && !onGoal) continue;
                int step = 1 + (nd != d && i != start ? TURN : 0);
                int gi = groundAt.applyAsInt(i), gn = groundAt.applyAsInt(ni);
                if (gi != Integer.MIN_VALUE && gn != Integer.MIN_VALUE) {
                    int climb = Math.abs(gn - gi);
                    if (climb > MAX_STEP && !onGoal) continue;
                    step += climb * CLIMB;
                }
                int ns = ni * 4 + nd, nc = cost[s] + step;
                if (nc < cost[ns]) {
                    cost[ns] = nc;
                    from[ns] = s;
                    open.add(new long[] {nc, ns});
                }
            }
        }
        if (end < 0) return null;
        List<int[]> out = new ArrayList<>();
        for (int s = from[end]; s >= 0; s = from[s]) {               // the goal column itself is road already
            int i = s / 4;
            out.add(0, new int[] {x0 + i % w, z0 + i / w});
        }
        // the start was pushed once per heading: drop repeats
        List<int[]> clean = new ArrayList<>();
        for (int[] c : out) if (clean.isEmpty() || clean.get(clean.size() - 1)[0] != c[0] || clean.get(clean.size() - 1)[1] != c[1]) clean.add(c);
        return clean.size() > MAX_PATH ? null : clean;
    }

    /** a 4-connected path as straight stretches {ax, az, bx, bz}, none longer than a road segment may be */
    static List<int[]> segments(List<int[]> path) {
        List<int[]> out = new ArrayList<>();
        int i = 0;
        while (i < path.size()) {
            int j = i;
            while (j + 1 < path.size() && j - i < PlacedRoad.MAX_LENGTH - 1) {
                int[] a = path.get(i), b = path.get(j + 1);
                if (a[0] != b[0] && a[1] != b[1]) break;                   // turned
                j++;
            }
            int[] a = path.get(i), b = path.get(j);
            out.add(new int[] {a[0], a[1], b[0], b[1]});
            i = j + 1;
        }
        return out;
    }

    private static long key(int x, int z) { return ((long) x << 32) | (z & 0xFFFFFFFFL); }
}
