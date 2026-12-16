package dev.octocraft.town;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.Map;

/**
 * Goods inside a town are carried by the workers who need them: there is no separate hauling job (removed in 0.3).
 * The stockpile stands at the town hall, the supply depots and the warehouses; everyone else walks there.
 * <ul>
 *   <li>Builders fetch their site's supplies themselves ({@link #supplySites}): when what lies on the site runs low,
 *       half the crew walks to the nearest store and back (the site goes on at half speed meanwhile) and brings
 *       {@link #LOAD_UNITS} units a builder of each supply the site still needs.</li>
 *   <li>Production workers take a line's inputs from the stockpile and put its outputs back themselves: every cycle
 *       costs the walking for its goods on top of the work ({@link #carrySeconds}), {@link #LOAD} items a worker a trip.</li>
 *   <li>Gatherers and land labourers carry what they fell or dig to the stockpile the same way.</li>
 * </ul>
 * A walk takes the real distance between the building and the nearest store at walking pace, faster where completed
 * town roads run ({@link #WALK}, {@link #ROAD} blocks a second, times the citizenSpeed config), so roads in town still
 * matter. Nothing is ever "in the air": goods are in the stockpile or on a building site ({@link PlacedBuilding#onSite}).
 */
public final class Hauling {
    /** items a worker carries a trip; supply units a builder brings to a site a trip */
    public static final int LOAD = 16, LOAD_UNITS = 32;
    /** loaded walking speed off and on roads, blocks per second (raised 1.5x in 0.3, was 3 and 4.5); winding factor of real paths */
    public static final double WALK = 4.5, ROAD = 7.0, WINDING = 1.25;

    // ======== building sites: the builders fetch ========

    /**
     * One second of fetching for every site with builders (new buildings, repairs, roads). A fetch under way counts
     * down; when it ends the supplies are taken from the stockpile onto the site. A new fetch starts when a supply
     * the site still needs runs low on the site and the stockpile has some.
     */
    public static void supplySites(TownState st, BlockPos centre) {
        if (!dev.octocraft.OctoConfig.REQUIRE_MATERIALS.get()) {
            st.fetching.clear();
            return;
        }
        double pace = Food.workFactor(st);
        java.util.Set<Integer> live = new java.util.HashSet<>();
        // high-priority sites first: when stock runs short they get it (C19)
        for (int prio = Labour.HIGH; prio >= Labour.LOW; prio--) supplySites(st, centre, pace, live, prio);
        st.fetching.keySet().retainAll(live);
    }

    private static void supplySites(TownState st, BlockPos centre, double pace, java.util.Set<Integer> live, int prio) {
        for (PlacedBuilding b : st.buildings) {
            if (b.priority != prio) continue;
            boolean site = !b.complete, repair = b.damaged();
            if (!site && !repair && !b.raising()) continue;
            int crew = st.workers(Labour.build(b.id));
            if (crew <= 0) continue;
            var e = BuildingTypes.get(b.type);
            if (e.isEmpty()) continue;
            Map<String, Integer> cost = site ? e.get().type().cost() : !repair ? Levels.cost(e.get().type(), b.levelTo)
                    : b.repairCost(e.get().type().cost(), b.template(e.get()).solidCount);
            live.add(b.id);
            fetch(st, b.id, crew, cost, site ? b.paid : repair ? b.repairPaid : b.levelPaid, b.onSite, door(st, b), centre, pace);
        }
        for (PlacedRoad r : st.roads) {
            if (r.priority != prio || r.complete || st.queuedBehind(r)) continue;
            int crew = st.workers(Labour.build(r.id));
            if (crew <= 0) continue;
            Defs.Road road = Defs.ROADS.server().get(r.type);
            if (road == null) continue;
            live.add(r.id);
            fetch(st, r.id, road.track().isPresent() ? crew * Labour.TRACK_PACE : crew, road.cost(r), r.paid, r.onSite, roadSpot(r), centre, pace);
        }
    }

    private static void fetch(TownState st, int id, int crew, Map<String, Integer> cost, Map<String, Integer> paid,
                              Map<String, Integer> onSite, BlockPos at, BlockPos centre, double pace) {
        int load = crew * LOAD_UNITS;
        Double left = st.fetching.get(id);
        if (left != null) {
            left -= pace;
            if (left > 0) {
                st.fetching.put(id, left);
                return;
            }
            st.fetching.remove(id);
            for (var c : cost.entrySet()) {                       // back at the site: what they carried is put down
                Defs.Supply s = Defs.SUPPLIES.server().get(c.getKey());
                if (s == null) continue;
                int still = c.getValue() - paid.getOrDefault(c.getKey(), 0) - onSite.getOrDefault(c.getKey(), 0);
                if (still <= 0) continue;
                int got = st.takeSupply(s, Math.min(still, load), (k, n) -> st.consumed(k, n));
                if (got > 0) onSite.merge(c.getKey(), got, Integer::sum);
            }
            return;
        }
        for (var c : cost.entrySet()) {                           // anything running low that the stockpile has?
            Defs.Supply s = Defs.SUPPLIES.server().get(c.getKey());
            if (s == null) continue;
            int there = onSite.getOrDefault(c.getKey(), 0);
            int still = c.getValue() - paid.getOrDefault(c.getKey(), 0) - there;
            if (still <= 0 || there >= load / 4 || st.supply(s) <= 0) continue;
            st.fetching.put(id, 2 * seconds(st, depot(st, at, centre), at));
            return;
        }
    }

    /** a site's crew is out fetching: it builds at half speed meanwhile */
    public static boolean fetching(TownState st, int siteId) {
        return st.fetching.containsKey(siteId);
    }

    // ======== production and gathering: the workers carry ========

    /** seconds of walking a cycle of {@code items} goods costs a building's {@code workers} (there and back) */
    public static double carrySeconds(TownState st, PlacedBuilding b, BlockPos centre, int items, int workers) {
        if (items <= 0) return 0;
        return roundTrip(st, b, centre) * items / (double) (LOAD * Math.max(1, workers));
    }

    /** a building's round trip to the nearest store, recomputed every 30 seconds (roads, new depots) */
    public static double roundTrip(TownState st, PlacedBuilding b, BlockPos centre) {
        long now = st.clock;
        if (b.tripAt < 0 || now - b.tripAt >= 30) {
            BlockPos at = door(st, b);
            b.trip = 2 * seconds(st, depot(st, at, centre), at);
            b.tripAt = now;
        }
        return b.trip;
    }

    /** items a second {@code workers} gatherers bring in from the grounds, working {@code perMinute} each between walks */
    public static double gatherRate(TownState st, BlockPos centre, int reach, int workers, double perMinute) {
        if (workers <= 0 || perMinute <= 0) return 0;
        BlockPos grounds = groundsSpot(centre, reach);
        double rt = 2 * seconds(st, depot(st, grounds, centre), grounds);
        double perSecond = perMinute / 60;
        return workers * LOAD / (LOAD / perSecond + rt);
    }

    // ======== geography ========

    /** seconds to walk a loaded trip one way between two points */
    public static double seconds(TownState st, BlockPos a, BlockPos b) {
        double d = Math.sqrt(a.distSqr(new BlockPos(b.getX(), a.getY(), b.getZ()))) * WINDING;
        double speed = (WALK + (ROAD - WALK) * roadShare(st, a, b)) * dev.octocraft.OctoConfig.CITIZEN_SPEED.get();
        return Math.max(3, d / speed);
    }

    /** the stockpile end of a walk: the nearest finished building with storage (town hall, depots, warehouses) */
    public static BlockPos depot(TownState st, BlockPos to, BlockPos fallback) {
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (PlacedBuilding b : st.buildings) {
            if (!b.complete) continue;
            var e = BuildingTypes.get(b.type);
            if (e.isEmpty() || e.get().type().effect(TownStats.STORAGE) <= 0) continue;
            if (st.town != null && dev.octocraft.logistics.Sites.remote(st.town, b)) continue;   // a forward depot keeps its own store
            BlockPos p = door(st, b);
            double d = p.distSqr(to);
            if (d < bd) {
                bd = d;
                best = p;
            }
        }
        return best == null ? fallback : best;
    }

    public static BlockPos door(TownState st, PlacedBuilding b) {
        var e = BuildingTypes.get(b.type);
        if (e.isEmpty()) return b.origin;
        BoundingBox box = b.template(e.get()).box(b.origin, b.rotation);
        return new BlockPos((box.minX() + box.maxX()) / 2, box.minY() + 1, (box.minZ() + box.maxZ()) / 2);
    }

    public static BlockPos roadSpot(PlacedRoad r) {
        var cols = r.columns();
        if (cols.isEmpty()) return new BlockPos(r.ax, 64, r.az);
        var c = cols.get(Math.min(r.step, cols.size() - 1));
        return new BlockPos(c.x(), 64, c.z());
    }

    /** where gatherers work: on average a good way out toward the town's edge */
    public static BlockPos groundsSpot(BlockPos centre, int reach) {
        return centre.offset((int) (reach * 0.6), 0, 0);
    }

    /** share of the straight line a-b that runs along completed town roads (0..1) */
    private static double roadShare(TownState st, BlockPos a, BlockPos b) {
        LongOpenHashSet roads = st.roadColumns();
        if (roads.isEmpty()) return 0;
        double len = Math.hypot(b.getX() - a.getX(), b.getZ() - a.getZ());
        int n = Math.max(1, (int) (len / 4)), on = 0;
        for (int i = 0; i <= n; i++) {
            int x = (int) Math.round(a.getX() + (b.getX() - a.getX()) * i / (double) n);
            int z = (int) Math.round(a.getZ() + (b.getZ() - a.getZ()) * i / (double) n);
            search:
            for (int dx = -2; dx <= 2; dx++)
                for (int dz = -2; dz <= 2; dz++)
                    if (roads.contains(BlockPos.asLong(x + dx, 0, z + dz))) {
                        on++;
                        break search;
                    }
        }
        return on / (double) (n + 1);
    }

    private Hauling() {}
}
