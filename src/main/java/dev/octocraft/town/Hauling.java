package dev.octocraft.town;

import dev.octocraft.OctoConfig;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Goods inside a town move physically: nothing jumps between places. They lie at the gathering grounds
 * ({@link TownState#piles}), in a production building's bins ({@link PlacedBuilding#inBin} / {@link PlacedBuilding#outBin}),
 * on a building site ({@link PlacedBuilding#onSite}), in the stockpile (at the town hall and supply depots), or in
 * a hauler's arms ({@link TownState#trips}).
 * <p>
 * Every hauler does one trip at a time, carrying up to {@link #LOAD} items ({@link #LOAD_UNITS} supply units for a
 * building site). A trip takes the real distance between the nearest depot and the other end at walking pace,
 * faster where completed town roads run ({@link #WALK}, {@link #ROAD} blocks per second), there and back.
 * Deliveries from the stockpile are loaded at the depot and dropped on arrival; pick-ups (factory output,
 * gathered goods) are unloaded at the depot when the hauler returns. Trips are saved, so nothing is lost.
 * <p>
 * Each second idle haulers take the most urgent work: sites and factories that are waiting first, then full bins
 * and piles. The job's capacity is an estimate of the haulers the town's flows need.
 */
public final class Hauling {
    public static final String JOB = "haul";
    /** items per trip; supply units per trip to a building site */
    public static final int LOAD = 16, LOAD_UNITS = 32;
    /** loaded walking speed off and on roads, blocks per second; winding factor of real paths */
    public static final double WALK = 3.0, ROAD = 4.5, WINDING = 1.25;
    /** items a production building's output bin holds; gathered items waiting per resource */
    public static final int BIN = 64, PILE = 128;

    public enum Kind { SITE, INPUT, OUTPUT, PILE }

    /** one hauler under way */
    public static final class Trip {
        public Kind kind;
        /** building / road id (none for PILE) */
        public int target;
        /** item key (supply id for SITE) */
        public String what;
        public int count;
        /** seconds until the load is dropped at the far end (deliveries) and until the hauler is back */
        public double toDrop, toEnd;
        public boolean dropped;

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("kind", kind.ordinal());
            t.putInt("target", target);
            t.putString("what", what);
            t.putInt("count", count);
            t.putDouble("drop", toDrop);
            t.putDouble("end", toEnd);
            t.putBoolean("dropped", dropped);
            return t;
        }

        static Trip load(CompoundTag t) {
            Trip x = new Trip();
            x.kind = Kind.values()[Math.min(t.getInt("kind"), Kind.values().length - 1)];
            x.target = t.getInt("target");
            x.what = t.getString("what");
            x.count = t.getInt("count");
            x.toDrop = t.getDouble("drop");
            x.toEnd = t.getDouble("end");
            x.dropped = t.getBoolean("dropped");
            return x;
        }
    }

    public static CompoundTag saveTrip(Trip t) { return t.save(); }

    public static Trip loadTrip(CompoundTag t) { return Trip.load(t); }

    // ======== one second ========

    public static void tick(TownState st, BlockPos centre, int reach) {
        double pace = Food.workFactor(st);
        // trips under way
        st.haulStatus = "";
        for (var it = st.trips.iterator(); it.hasNext(); ) {
            Trip t = it.next();
            t.toDrop -= pace;
            t.toEnd -= pace;
            if (!t.dropped && (t.kind == Kind.SITE || t.kind == Kind.INPUT) && t.toDrop <= 0) {
                if (!drop(st, t)) t.kind = Kind.OUTPUT;           // target gone: carry it back to the stockpile
                t.dropped = t.kind != Kind.OUTPUT;
            }
            if (t.toEnd > 0) continue;
            if (!t.dropped) {                                     // pick-ups (and returned loads) go into the stockpile
                Item item = TownState.item(t.what);
                int added = st.add(item, t.count);
                t.count -= added;
                if (t.count > 0) {
                    st.haulStatus = "Stockpile full: haulers waiting to unload";
                    continue;
                }
            }
            it.remove();
        }
        dispatch(st, centre, reach);
    }

    /** drops a delivery at its target; false if the target is gone */
    private static boolean drop(TownState st, Trip t) {
        if (t.kind == Kind.SITE) {
            var b = st.building(t.target);
            if (b.isPresent() && (!b.get().complete || b.get().damaged())) {      // a site, or a repair
                b.get().onSite.merge(t.what, t.count, Integer::sum);
                return true;
            }
            var r = st.road(t.target);
            if (r.isPresent() && !r.get().complete) {
                r.get().onSite.merge(t.what, t.count, Integer::sum);
                return true;
            }
            // supply units back to items for the return trip
            Defs.Supply s = Defs.SUPPLIES.server().get(t.what);
            if (s == null) return true;                          // unknown: lost cause, drop it
            t.what = TownState.key(s.icon());
            t.count = Math.max(1, t.count / Math.max(1, s.value(s.icon())));
            return false;
        }
        var b = st.building(t.target);
        if (b.isEmpty() || !b.get().complete) return false;
        b.get().inBin.merge(t.what, t.count, Integer::sum);
        return true;
    }

    // ======== dispatching ========

    /** {@code want} already counts what was under way when the task was made ({@code base}): only later trips reduce it */
    private record Task(double urgency, Kind kind, int target, String what, int want, BlockPos far, int base) {}

    private static void dispatch(TownState st, BlockPos centre, int reach) {
        int idle = st.workers(JOB) - st.trips.size();
        if (idle <= 0) return;
        List<Task> tasks = tasks(st, centre, reach);
        tasks.sort(Comparator.comparingDouble(Task::urgency).reversed());
        boolean any = true;
        while (idle > 0 && any) {
            any = false;
            for (Task task : tasks) {
                if (idle <= 0) break;
                if (start(st, task, centre, reach)) {
                    idle--;
                    any = true;
                }
            }
        }
    }

    private static List<Task> tasks(TownState st, BlockPos centre, int reach) {
        List<Task> out = new ArrayList<>();
        boolean materials = OctoConfig.REQUIRE_MATERIALS.get();
        // building sites with builders: bring supplies before they run out
        if (materials) {
            for (PlacedBuilding b : st.buildings) {
                if (b.complete || st.workers(Labour.build(b.id)) <= 0) continue;
                var e = BuildingTypes.get(b.type);
                if (e.isEmpty()) continue;
                siteTasks(st, out, b.id, e.get().type().cost(), b.paid, b.onSite, siteSpot(st, b));
            }
            for (PlacedBuilding b : st.buildings) {            // damaged buildings being repaired
                if (!b.damaged() || st.workers(Labour.build(b.id)) <= 0) continue;
                var e = BuildingTypes.get(b.type);
                if (e.isEmpty()) continue;
                siteTasks(st, out, b.id, b.repairCost(e.get().type().cost(), b.template(e.get()).solidCount), b.repairPaid, b.onSite,
                        siteSpot(st, b));
            }
            for (PlacedRoad r : st.roads) {
                if (r.complete || st.queuedBehind(r) || st.workers(Labour.build(r.id)) <= 0) continue;
                Defs.Road road = Defs.ROADS.server().get(r.type);
                if (road == null) continue;
                siteTasks(st, out, r.id, road.cost(r), r.paid, r.onSite, roadSpot(r));
            }
        }
        // inputs some staffed factory is short of: outputs that match them are fetched first (barrels for the tank works)
        List<ItemReq> wanted = new ArrayList<>();
        for (PlacedBuilding b : st.buildings) {
            if (!b.complete || b.staffed <= 0) continue;
            var p = BuildingTypes.get(b.type).flatMap(x -> x.type().production()).orElse(null);
            if (p == null) continue;
            for (var in : Lines.inputs(Lines.active(b, p, st.tier)).entrySet())
                if (binCount(b.inBin, in.getKey()) + binCount(b.outBin, in.getKey()) < in.getValue()
                        && st.count(in.getKey()) <= 0) wanted.add(in.getKey());
        }
        for (PlacedBuilding b : st.buildings) {
            if (!b.complete) continue;
            var e = BuildingTypes.get(b.type);
            if (e.isEmpty() || e.get().type().production().isEmpty()) continue;
            BuildingType.Production p = e.get().type().production().get();
            BlockPos at = door(st, b);
            Map<ItemReq, Integer> ins = Lines.inputs(Lines.active(b, p, st.tier));
            if (b.staffed > 0) {
                for (var in : ins.entrySet()) {
                    int per = in.getValue(), have = binCount(b.inBin, in.getKey()) + binCount(b.outBin, in.getKey())
                            + inTransit(st, Kind.INPUT, b.id, in.getKey());
                    int target = Math.max(2 * per, Math.min(LOAD, 4 * per));
                    if (have >= target) continue;
                    String key = firstKey(st, in.getKey());
                    if (key == null) continue;
                    out.add(new Task(have < per ? 3 : 1, Kind.INPUT, b.id, key, target - have, at,
                            inTransit(st, Kind.INPUT, b.id, key)));
                }
            }
            int waiting = b.outBin.values().stream().mapToInt(Integer::intValue).sum();
            if (waiting > 0) {
                // what the building's own lines use (gun parts for its rifle line) stays for them: two cycles' worth,
                // the rest goes out to other factories (and everything once the bin fills up)
                boolean crowded = waiting >= BIN * 3 / 4;
                var eligible = b.outBin.entrySet().stream()
                        .filter(o -> crowded || o.getValue() > reserve(ins, o.getKey())).toList();
                var demanded = eligible.stream().filter(o -> isWanted(wanted, o.getKey())).max(Map.Entry.comparingByValue());
                var pick = demanded.isPresent() ? demanded : eligible.stream().max(Map.Entry.comparingByValue());
                if (pick.isPresent()) {
                    double u = waiting >= BIN / 2 ? 2.5 : waiting >= LOAD ? 1.2 : 0.3;
                    if (demanded.isPresent()) u = Math.max(u, 2.5);       // another factory is waiting for it
                    out.add(new Task(u, Kind.OUTPUT, b.id, pick.get().getKey(), waiting, at, 0));
                }
            }
        }
        BlockPos ground = groundsSpot(centre, reach);
        int room = st.freeSpace() - st.trips.stream().filter(x -> x.kind == Kind.PILE).mapToInt(x -> x.count).sum();
        for (var e : st.piles.entrySet()) {
            int n = e.getValue();
            if (n <= 0 || room <= 0) continue;                 // a full stockpile: piles wait rather than tie up haulers
            double u = n >= PILE / 2 ? 2 : n >= LOAD ? 1 : 0.3;
            out.add(new Task(u, Kind.PILE, 0, e.getKey(), n, ground, 0));
        }
        return out;
    }

    private static boolean isWanted(List<ItemReq> wanted, String key) {
        Item item = TownState.item(key);
        for (ItemReq r : wanted) if (r.matches(item)) return true;
        return false;
    }

    /** how many of an output the building keeps for its own lines: two cycles of what they take */
    private static int reserve(Map<ItemReq, Integer> ins, String key) {
        Item item = TownState.item(key);
        int n = 0;
        for (var in : ins.entrySet()) if (in.getKey().matches(item)) n += 2 * in.getValue();
        return n;
    }

    private static void siteTasks(TownState st, List<Task> out, int id, Map<String, Integer> cost, Map<String, Integer> paid,
                                  Map<String, Integer> onSite, BlockPos at) {
        for (var c : cost.entrySet()) {
            Defs.Supply s = Defs.SUPPLIES.server().get(c.getKey());
            if (s == null) continue;
            int there = onSite.getOrDefault(c.getKey(), 0) + inTransit(st, Kind.SITE, id, c.getKey());
            int remaining = c.getValue() - paid.getOrDefault(c.getKey(), 0) - there;
            if (remaining <= 0 || there >= 2 * LOAD_UNITS || st.supply(s) <= 0) continue;
            out.add(new Task(onSite.getOrDefault(c.getKey(), 0) <= 0 ? 3 : 1, Kind.SITE, id, c.getKey(),
                    Math.min(remaining, 2 * LOAD_UNITS - there), at, inTransit(st, Kind.SITE, id, c.getKey())));
        }
    }

    /** sends one hauler on a task; false if there's nothing left to carry for it */
    private static boolean start(TownState st, Task task, BlockPos centre, int reach) {
        Trip t = new Trip();
        t.kind = task.kind;
        t.target = task.target;
        t.what = task.what;
        switch (task.kind) {
            case SITE -> {
                Defs.Supply s = Defs.SUPPLIES.server().get(task.what);
                int sent = inTransit(st, Kind.SITE, task.target, task.what) - task.base;
                int want = Math.min(LOAD_UNITS, task.want - sent);
                if (s == null || want <= 0) return false;
                t.count = st.takeSupply(s, want);
            }
            case INPUT -> {
                int want = Math.min(LOAD, task.want - (inTransit(st, Kind.INPUT, task.target, task.what) - task.base));
                if (want <= 0) return false;
                t.count = st.take(TownState.item(task.what), want);
            }
            case OUTPUT -> {
                var b = st.building(task.target);
                if (b.isEmpty()) return false;
                int have = b.get().outBin.getOrDefault(task.what, 0);
                t.count = Math.min(LOAD, have);
                if (t.count <= 0) return false;
                if (have == t.count) b.get().outBin.remove(task.what);
                else b.get().outBin.put(task.what, have - t.count);
            }
            case PILE -> {
                int have = st.piles.getOrDefault(task.what, 0);
                t.count = Math.min(LOAD, have);
                if (t.count <= 0) return false;
                if (have == t.count) st.piles.remove(task.what);
                else st.piles.put(task.what, have - t.count);
            }
        }
        if (t.count <= 0) return false;
        double oneWay = seconds(st, depot(st, task.far, centre), task.far);
        t.toDrop = oneWay;
        t.toEnd = 2 * oneWay;
        st.trips.add(t);
        return true;
    }

    // ======== geography ========

    /** seconds to walk a loaded trip one way between two points */
    public static double seconds(TownState st, BlockPos a, BlockPos b) {
        double d = Math.sqrt(a.distSqr(new BlockPos(b.getX(), a.getY(), b.getZ()))) * WINDING;
        double speed = (WALK + (ROAD - WALK) * roadShare(st, a, b)) * dev.octocraft.OctoConfig.CITIZEN_SPEED.get();
        return Math.max(3, d / speed);
    }

    /** the stockpile end of a trip: the nearest finished building with storage (town hall, depots) */
    public static BlockPos depot(TownState st, BlockPos to, BlockPos fallback) {
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (PlacedBuilding b : st.buildings) {
            if (!b.complete) continue;
            var e = BuildingTypes.get(b.type);
            if (e.isEmpty() || e.get().type().effect(TownStats.STORAGE) <= 0) continue;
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

    /** the far end of a trip (site, factory door, road work face); null for gathered goods (the walkers' own spot) */
    public static BlockPos farEnd(TownState st, Trip t) {
        if (t.kind == Kind.PILE) return null;
        var b = st.building(t.target);
        if (b.isPresent()) return door(st, b.get());
        var r = st.road(t.target);
        return r.map(Hauling::roadSpot).orElse(null);
    }

    private static BlockPos siteSpot(TownState st, PlacedBuilding b) { return door(st, b); }

    private static BlockPos roadSpot(PlacedRoad r) {
        var cols = r.columns();
        if (cols.isEmpty()) return new BlockPos(r.ax, 64, r.az);
        var c = cols.get(Math.min(r.step, cols.size() - 1));
        return new BlockPos(c.x(), 64, c.z());
    }

    /** where gatherers leave their goods: on average a good way out toward the town's edge */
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

    // ======== helpers ========

    static int inTransit(TownState st, Kind kind, int target, String what) {
        int n = 0;
        for (Trip t : st.trips) if (t.kind == kind && t.target == target && !t.dropped && t.what.equals(what)) n += t.count;
        return n;
    }

    private static int inTransit(TownState st, Kind kind, int target, ItemReq req) {
        int n = 0;
        for (Trip t : st.trips)
            if (t.kind == kind && t.target == target && !t.dropped && req.matches(TownState.item(t.what))) n += t.count;
        return n;
    }

    public static int binCount(Map<String, Integer> bin, ItemReq req) {
        int n = 0;
        for (var e : bin.entrySet()) if (req.matches(TownState.item(e.getKey()))) n += e.getValue();
        return n;
    }

    /** removes {@code n} items matching {@code req} from a bin; false if there aren't enough (nothing removed) */
    public static boolean takeFromBin(Map<String, Integer> bin, ItemReq req, int n) {
        if (binCount(bin, req) < n) return false;
        for (var it = bin.entrySet().iterator(); it.hasNext() && n > 0; ) {
            var e = it.next();
            if (!req.matches(TownState.item(e.getKey()))) continue;
            int t = Math.min(n, e.getValue());
            n -= t;
            if (t == e.getValue()) it.remove();
            else e.setValue(e.getValue() - t);
        }
        return true;
    }

    /** the stockpile item that best satisfies a requirement (the one we have most of), or null */
    private static String firstKey(TownState st, ItemReq req) {
        String best = null;
        int bn = 0;
        for (var e : st.stockpile.entrySet())
            if (e.getValue() > bn && req.matches(TownState.item(e.getKey()))) {
                best = e.getKey();
                bn = e.getValue();
            }
        return best;
    }

    /**
     * Haulers the town's flows need: for every flow (production in and out, gathering, building sites) the items per
     * second times the round trip, over the load. The hauling job offers about this many places (at least 2).
     */
    public static int needed(TownState st, BlockPos centre, int reach) {
        double need = 0;
        for (PlacedBuilding b : st.buildings) {
            var e = BuildingTypes.get(b.type);
            if (e.isEmpty()) continue;
            BlockPos at = door(st, b);
            double rt = 2 * seconds(st, depot(st, at, centre), at);
            if (b.damaged() && st.workers(Labour.build(b.id)) > 0) {      // a repair's materials
                var tpl = b.template(e.get());
                int units = b.repairCost(e.get().type().cost(), tpl.solidCount).values().stream().mapToInt(Integer::intValue).sum();
                double blocksPerSec = 20.0 / OctoConfig.TICKS_PER_BLOCK.get();
                need += blocksPerSec * units / Math.max(1, b.damage) * rt / LOAD_UNITS;
            }
            if (!b.complete && st.workers(Labour.build(b.id)) <= 0) continue;
            if (!b.complete) {
                var tpl = b.template(e.get());
                int units = e.get().type().cost().values().stream().mapToInt(Integer::intValue).sum();
                double blocksPerSec = 20.0 / OctoConfig.TICKS_PER_BLOCK.get();
                need += blocksPerSec * units / Math.max(1, tpl.solidCount) * rt / LOAD_UNITS;
                continue;
            }
            if (e.get().type().production().isEmpty() || b.staffed <= 0) continue;
            var p = e.get().type().production().get();
            double flow = 0;                                // items in and out per second, all running lines
            for (Lines.Active a : Lines.active(b, p, st.tier))
                flow += (a.recipe().inputs().values().stream().mapToInt(Integer::intValue).sum()
                        + a.recipe().outputs().values().stream().mapToInt(Integer::intValue).sum()) / a.recipe().cycleSeconds();
            double rich = e.get().type().usesDeposits() ? 1.5 : 1;
            need += flow * rich * rt / LOAD;
        }
        double grounds = 2 * seconds(st, depot(st, groundsSpot(centre, reach), centre), groundsSpot(centre, reach));
        for (Labour.Resource r : Labour.RESOURCES)
            need += st.workers(r.key()) * r.perMinute() * st.richness.getOrDefault(r.key(), 1.0) / 60 * grounds / LOAD;
        return Math.max(2, (int) Math.ceil(need * 1.3));
    }

    private Hauling() {}
}
