package dev.octocraft.logistics;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.Defs;
import dev.octocraft.town.Hauling;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.PlacedRoad;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
import dev.octocraft.world.Freight;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Route;
import dev.octocraft.world.SupplyLine;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Goods between towns. Every few seconds each supply line (and each town's automatic request for building
 * supplies) looks for a carrier that can make the trip: a terminal at both ends (supply depot for wagons,
 * motor pool for trucks, railway station for trains, port for ships), a free vehicle, fuel for the round trip
 * and a way there (the nation's road or rail {@link Network}, or a shipping lane). The cargo leaves the source
 * stockpile, travels the actual path at the carrier's speed ({@link Freight}), is unloaded into the destination
 * (as much as fits; the rest goes back) and the vehicles return home.
 */
public final class LogisticsService {
    /** a stopped vehicle (crew killed, wrecked) is written off after two days: whatever is left is lost */
    public static final long STRANDED_TICKS = 48000;
    public static final int DISPATCH_TICKS = 100, MIN_AUTO = 8, MAX_LINES = 64;
    /** how far a terminal may be from the road / rail network, and the speed on that last stretch */
    public static final double ROAD_REACH = 32, RAIL_REACH = 24, ACCESS_SPEED = 1.5;

    public enum Op { ADD_LINE, REMOVE_LINE, SET_AUTO }

    private static final Map<String, Network> nets = new HashMap<>();
    private static long netBuilt;
    private static boolean dirty;
    private static int ticks;

    /** the road or rail network changed: rebuild the graphs on next use */
    public static void invalidate() {
        nets.clear();
        Access.clear();
    }

    /** how long a shipment stands at its destination while it is unloaded (and road vehicles turn round) */
    public static int dwell(MinecraftServer server, Freight f) {
        Defs.Carrier c = Defs.CARRIERS.server().get(f.carrier);
        if (c == null) return 120;
        return switch (c.mode()) {
            case "rail" -> f.loop != 0 ? dev.octocraft.vehicle.RunAround.ticks(server, f) : 400;
            case "sea" -> 600;                                   // unloading, then warping round at the quay
            default -> 120;
        };
    }

    /** standing at home before the vehicles go back into the yard (and the crew walk in) */
    public static final int HOME_DWELL = 100;

    /** how long a carrier takes to get up to speed (and to brake) */
    public static int ramp(Defs.Carrier c) {
        return switch (c.mode()) {
            case "rail" -> 400;
            case "sea" -> 300;
            default -> c.speed() > 4 ? 80 : 40;
        };
    }

    /** freight changed outside the service (test trains): sync soon */
    public static void changed() { dirty = true; }

    private static Network net(MinecraftServer server, UUID nation, boolean rail) {
        long now = server.overworld().getGameTime();
        if (now - netBuilt > 1200) {                              // and once a minute anyway
            nets.clear();
            Access.clear();                                       // buildings and terrain change too
            netBuilt = now;
        }
        return nets.computeIfAbsent(nation + (rail ? ":rail" : ":road"), k -> Network.build(server, nation, rail));
    }

    public static void tick(MinecraftServer server) {
        ticks++;
        if (ticks % 20 == 0) move(server);
        if (ticks % DISPATCH_TICKS == 0) dispatch(server);
        if (dirty && ticks % 20 == 0) {
            dirty = false;
            OctoWorldData.get(server).setDirty();
            OctoNetwork.syncAll(server);
        }
    }

    // ======== terminals and fleets ========

    /** where vehicles stop at the town's first finished building of this type (out in front of its door), or null */
    public static BlockPos terminal(TownState st, ResourceLocation type) {
        // the town's own building first: a remote airfield or depot out in the country isn't the town's terminal
        MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        var town = server == null ? Optional.<TownRecord>empty() : OctoWorld.get(server).town(st.town);
        PlacedBuilding far = null;
        for (PlacedBuilding b : st.buildings) {
            if (!b.complete || !b.type.equals(type)) continue;
            if (town.isPresent() && Sites.remote(town.get(), b)) { if (far == null) far = b; continue; }
            return terminal(st, b);
        }
        return far == null || Sites.kind(far) ? null : terminal(st, far);
    }

    /** where vehicles stop at this building: a few blocks out in front of its door */
    public static BlockPos terminal(TownState st, PlacedBuilding b) {
        var e = dev.octocraft.town.BuildingTypes.get(b.type);
        if (e.isEmpty()) return Hauling.door(st, b);
        // a few blocks out from the door, so a wagon or truck has room to turn round in front of it
        BlockPos door = dev.octocraft.citizen.CitizenEntity.frontDoor(b, b.template(e.get())), mid = Hauling.door(st, b);
        double dx = door.getX() - mid.getX(), dz = door.getZ() - mid.getZ(), l = Math.max(1e-6, Math.hypot(dx, dz));
        return door.offset((int) Math.round(dx / l * 3), 0, (int) Math.round(dz / l * 3));
    }

    public static int fleet(TownState st, Defs.Carrier c) {
        int n = 0;
        for (PlacedBuilding b : st.buildings) if (b.complete && b.type.equals(c.terminal())) n++;
        return n * c.fleet();
    }

    public static int busy(WorldSnapshot w, UUID town, String carrier) {
        int n = 0;
        for (Freight f : w.freight) if (f.from.equals(town) && f.carrier.equals(carrier)) n += f.running();
        return n;
    }

    private static String typeName(ResourceLocation type) {
        var e = BuildingTypes.get(type);
        return e.isPresent() ? e.get().type().name() : type.getPath();
    }

    /** the railway path between two towns' stations (stopping beside them), or null */
    public static long[] trainRoute(MinecraftServer server, UUID nation, TownState a, TownState b) {
        Defs.Carrier c = Defs.CARRIERS.server().get("train");
        if (c == null) return null;
        BlockPos ta = terminal(a, c.terminal()), tb = terminal(b, c.terminal());
        if (ta == null || tb == null) return null;
        Network.Path p = net(server, nation, true).route(ta.getX(), ta.getZ(), tb.getX(), tb.getZ(), c.speed(), RAIL_REACH, c.speed() * 0.3);
        return p == null ? null : onRails(p).points();
    }

    /** a train's path without the legs off the line to the station buildings: it stops on the track beside them */
    private static Network.Path onRails(Network.Path p) {
        long[] pts = p.points();
        if (pts.length < 4) return p;
        long[] in = java.util.Arrays.copyOfRange(pts, 1, pts.length - 1);
        double cut = Math.hypot(Route.x(pts[1]) - Route.x(pts[0]), Route.z(pts[1]) - Route.z(pts[0]))
                + Math.hypot(Route.x(pts[pts.length - 1]) - Route.x(pts[pts.length - 2]), Route.z(pts[pts.length - 1]) - Route.z(pts[pts.length - 2]));
        return new Network.Path(in, p.seconds(), Math.max(1, p.length() - cut));
    }

    /**
     * a road carrier's way from terminal {@code ta} to {@code tb}: along the road network, with the short legs
     * between the terminals and the road found over the ground (round buildings, water and trees). The path or the
     * reason there's none.
     */
    private static Object roadPath(MinecraftServer server, UUID nation, Defs.Carrier c, BlockPos ta, BlockPos tb, String aName, String bName) {
        double access = c.offroad() > 0 ? c.offroad() : ACCESS_SPEED;
        Network.Path p = net(server, nation, false).route(ta.getX(), ta.getZ(), tb.getX(), tb.getZ(), c.speed(), ROAD_REACH, access);
        if (p == null) return "Not connected by road";
        long[] pts = p.points();
        var level = server.overworld();
        int last = pts.length - 1;
        long[] on = Access.leg(level, Route.x(pts[0]), Route.z(pts[0]), Route.x(pts[1]), Route.z(pts[1]));
        if (on == null) return "No clear way from " + aName + "'s " + c.name().toLowerCase() + " yard to the road";
        long[] off = Access.leg(level, Route.x(pts[last - 1]), Route.z(pts[last - 1]), Route.x(pts[last]), Route.z(pts[last]));
        if (off == null) return "No clear way from the road to " + bName;
        List<Long> out = new ArrayList<>();
        for (long q : on) out.add(q);
        for (int i = 2; i < last - 1; i++) out.add(pts[i]);
        for (long q : off) out.add(q);
        double before = legLength(new long[] {pts[0], pts[1]}) + legLength(new long[] {pts[last - 1], pts[last]});
        double extra = Math.max(0, legLength(on) + legLength(off) - before);
        return new Network.Path(out.stream().mapToLong(Long::longValue).toArray(), p.seconds() + extra / access, p.length() + extra);
    }

    private static double legLength(long[] pts) {
        double l = 0;
        for (int i = 1; i < pts.length; i++) l += Math.hypot(Route.x(pts[i]) - Route.x(pts[i - 1]), Route.z(pts[i]) - Route.z(pts[i - 1]));
        return l;
    }

    // ======== planning a trip ========

    private record Plan(String id, Defs.Carrier c, long[] path, double seconds, double length, int free) {}

    /** the fastest carrier that can go from a to b now (or the given one), else the reason none can */
    private static Object plan(MinecraftServer server, WorldSnapshot w, UUID nation, TownRecord a, TownState sa,
                               TownRecord b, TownState sb, String pref) {
        String reason = "No carrier available";
        Plan best = null;
        List<Map.Entry<String, Defs.Carrier>> carriers = new ArrayList<>(Defs.CARRIERS.server().entrySet());
        carriers.sort(Comparator.comparingInt(e -> e.getValue().order()));
        for (var e : carriers) {
            String id = e.getKey();
            Defs.Carrier c = e.getValue();
            if (!pref.equals("auto") && !pref.equals(id)) continue;
            BlockPos ta = terminal(sa, c.terminal()), tb = terminal(sb, c.terminal());
            if (ta == null) { reason = "No " + typeName(c.terminal()) + " in " + a.name(); continue; }
            if (tb == null) { reason = "No " + typeName(c.terminal()) + " in " + b.name(); continue; }
            int free = fleet(sa, c) - busy(w, a.id(), id);
            if (free <= 0) { reason = "All of " + a.name() + "'s " + c.name().toLowerCase() + "s are out"; continue; }
            Network.Path p;
            switch (c.mode()) {
                case "sea" -> {
                    var lv = server.overworld();
                    BlockPos qa = Harbour.quay(lv, ta), qb = Harbour.quay(lv, tb);
                    if (qa == null) { reason = "The port in " + a.name() + " isn't by deep water"; continue; }
                    if (qb == null) { reason = "The port in " + b.name() + " isn't by deep water"; continue; }
                    String bl = dev.octocraft.war.navy.Fleets.blockade(w, nation, qa, a.name());
                    if (bl == null) bl = dev.octocraft.war.navy.Fleets.blockade(w, nation, qb, b.name());
                    if (bl != null) { reason = bl; continue; }
                    long[] lane = Harbour.route(lv, qa, qb);
                    if (lane == null) { reason = "No sea route between the ports"; continue; }
                    double len = SeaRoutes.length(lane);
                    p = new Network.Path(lane, len / c.speed(), len);
                }
                case "rail" -> {
                    p = net(server, nation, true).route(ta.getX(), ta.getZ(), tb.getX(), tb.getZ(), c.speed(), RAIL_REACH, c.speed() * 0.3);
                    if (p == null) { reason = "The stations aren't connected by railway"; continue; }
                    p = onRails(p);
                }
                default -> {
                    Object r = roadPath(server, nation, c, ta, tb, a.name(), b.name());
                    if (r instanceof String why) { reason = why; continue; }
                    p = (Network.Path) r;
                }
            }
            if (c.fuel().isPresent()) {
                int need = c.fuelFor(p.length(), 1);
                if (sa.count(c.fuel().get()) < need) {
                    reason = c.name() + "s need " + need + " " + c.fuel().get().raw().replaceAll(".*:", "") + " in " + a.name();
                    continue;
                }
            }
            if (best == null || p.seconds() < best.seconds) best = new Plan(id, c, p.points(), p.seconds(), p.length(), free);
        }
        return best != null ? best : reason;
    }

    /** loads up to {@code amount} of the item and sends it; returns the number sent */
    private static int send(MinecraftServer server, WorldSnapshot w, Plan p, UUID nation, TownRecord a, TownState sa,
                            TownRecord b, Item item, int amount, int line) {
        Defs.Carrier c = p.c;
        int vehicles = Math.min(p.free, (amount + c.capacity() - 1) / c.capacity());
        int perVehicleFuel = c.fuelFor(p.length, 1);
        if (c.fuel().isPresent() && perVehicleFuel > 0) vehicles = Math.min(vehicles, sa.count(c.fuel().get()) / perVehicleFuel);
        if (vehicles <= 0) return 0;
        int load = Math.min(amount, vehicles * c.capacity());
        vehicles = (load + c.capacity() - 1) / c.capacity();
        int took = sa.take(item, load);
        if (took <= 0) return 0;
        if (c.fuel().isPresent()) sa.take(c.fuel().get(), c.fuelFor(p.length, vehicles));
        long now = server.overworld().getGameTime();
        Map<String, Integer> cargo = new LinkedHashMap<>();
        cargo.put(TownState.key(item), took);
        Freight f = new Freight(UUID.randomUUID(), nation, a.id(), b.id(), p.id, vehicles, line, cargo, p.path, now,
                now + Math.max(20, Math.round(p.seconds * 20)), false);
        if (c.mode().equals("rail")) f.consist = dev.octocraft.rail.Consist.of(cargo);
        f.ramp = ramp(c);
        f.stop(now, "boarding");                                  // the crew get aboard first (Convoys)
        w.freight.add(f);
        TownService.sync(server, a, sa);
        dirty = true;
        return took;
    }

    // ======== moving ========

    private static void move(MinecraftServer server) {
        WorldSnapshot w = OctoWorldData.get(server).state;
        long now = server.overworld().getGameTime();
        TownData towns = TownData.get(server);
        for (Iterator<Freight> it = w.freight.iterator(); it.hasNext(); ) {
            Freight f = it.next();
            if (f.driven()) continue;                             // players' own vehicles go where they're driven
            if (f.stopped()) {                                    // stopped on the way: wait, or give up
                boolean stranded = !f.halt.equals("boarding") && f.wrecked.isEmpty();   // a wreck's record stays: it lies there for good
                if (stranded && (f.cargo.isEmpty() || now - f.haltedAt > STRANDED_TICKS)) {
                    it.remove();
                    dirty = true;
                }
                continue;
            }
            if (now < f.arrives) continue;
            if (!f.returning && f.dwellUntil > 0 && now < f.dwellUntil) continue;   // still unloading
            dirty = true;
            Defs.Carrier tc = Defs.CARRIERS.server().get(f.carrier);
            if (f.line == Freight.TEST && (f.returning || tc == null || !tc.mode().equals("sea"))) {   // test runs vanish at the end (ships: after turning round)
                it.remove();
                continue;
            }
            if (f.returning && f.dwellUntil == 0 && f.line != Freight.TEST) {   // home: stand a moment, crews walk in
                f.dwellUntil = now + HOME_DWELL;
                continue;
            }
            if (f.returning && now < f.dwellUntil) continue;
            if (!f.returning && f.dwellUntil == 0) {             // arrived: unload what fits, then wait a moment
                f.loop = dev.octocraft.vehicle.RunAround.findLoop(server.overworld(), f);
                f.dwellUntil = now + dwell(server, f);
                Optional<TownRecord> b = OctoWorld.get(server).town(f.to);
                if (f.site >= 0) {                                 // a remote airfield or depot: into its own store
                    PlacedBuilding site = b.isEmpty() ? null : building(towns.state(f.to), f.site);
                    if (site != null && f.nation.equals(b.get().nation())) {
                        for (var e = f.cargo.entrySet().iterator(); e.hasNext(); ) {
                            var c = e.next();
                            int added = Sites.add(site, c.getKey(), c.getValue());
                            if (added >= c.getValue()) e.remove();
                            else c.setValue(c.getValue() - added);
                        }
                        TownService.sync(server, b.get(), towns.state(f.to));
                    }
                    continue;
                }
                if (b.isPresent() && w.trades(f.nation, b.get().nation())) {     // our town, or a trade partner's
                    TownState sb = towns.state(f.to);
                    for (var e = f.cargo.entrySet().iterator(); e.hasNext(); ) {
                        var c = e.next();
                        int added = sb.add(TownState.item(c.getKey()), c.getValue());
                        if (added >= c.getValue()) e.remove();
                        else c.setValue(c.getValue() - added);
                    }
                    TownService.sync(server, b.get(), sb);
                }
                continue;
            }
            if (!f.returning) {                                   // unloaded: turn round and go home
                f.dwellUntil = 0;
                long[] back = new long[f.path.length];
                for (int i = 0; i < back.length; i++) back[i] = f.path[back.length - 1 - i];
                long dur = f.arrives - f.departed;
                f.path = back;
                f.returning = true;
                f.departed = now;
                f.arrives = now + dur;
            } else {                                              // home: whatever came back goes into stock
                Optional<TownRecord> a = OctoWorld.get(server).town(f.from);
                if (a.isPresent() && !f.cargo.isEmpty()) {
                    TownState sa = towns.state(f.from);
                    f.cargo.forEach((k, n) -> sa.stockpile.merge(k, n, Integer::sum));
                    TownService.sync(server, a.get(), sa);
                }
                it.remove();
            }
        }
    }

    // ======== dispatching ========

    private static int inTransit(WorldSnapshot w, UUID to, String key) {
        int n = 0;
        for (Freight f : w.freight) if (!f.returning && f.to.equals(to) && f.site < 0) n += f.cargo.getOrDefault(key, 0);
        return n;
    }

    private static PlacedBuilding building(TownState st, int id) {
        for (PlacedBuilding b : st.buildings) if (b.id == id) return b;
        return null;
    }

    /**
     * keeps every remote airfield and depot stocked: whatever it is short of its standing level (less what is already on
     * the road to it) is loaded on the town's lorries (or wagons) and driven out there by road
     */
    private static void stockSites(MinecraftServer server, WorldSnapshot w, TownData towns) {
        for (Sites.Remote r : Sites.remotes(server, null)) {
            String before = r.b().status;
            r.b().status = Sites.summary(r) + stockSite(server, w, towns, r);
            if (!r.b().status.equals(before)) dirty = true;
        }
    }

    private static String stockSite(MinecraftServer server, WorldSnapshot w, TownData towns, Sites.Remote r) {
        TownRecord a = r.town();
        TownState sa = towns.state(a.id());
        Map<String, Integer> short_ = new LinkedHashMap<>();
        int room = Sites.CAPACITY - Sites.total(r.b());
        for (Freight f : w.freight) if (!f.returning && f.site == r.b().id && f.to.equals(a.id())) room -= f.items();
        for (var e : Sites.targets(r).entrySet()) {
            int coming = 0;
            for (Freight f : w.freight) if (!f.returning && f.site == r.b().id && f.to.equals(a.id())) coming += f.cargo.getOrDefault(e.getKey(), 0);
            int want = Math.min(e.getValue() - r.b().store.getOrDefault(e.getKey(), 0) - coming, sa.count(TownState.item(e.getKey())));
            if (want > 0) short_.put(e.getKey(), want);
        }
        int total = short_.values().stream().mapToInt(Integer::intValue).sum();
        if (total <= 0) return "";
        String reason = " (nothing to send from " + a.name() + ")";
        List<Map.Entry<String, Defs.Carrier>> carriers = new ArrayList<>(Defs.CARRIERS.server().entrySet());
        carriers.sort(Comparator.comparingInt(e -> e.getValue().order()));
        for (var e : carriers) {
            Defs.Carrier c = e.getValue();
            if (c.mode().equals("rail") || c.mode().equals("sea")) continue;        // out to a field site: by road
            BlockPos ta = terminal(sa, c.terminal());
            if (ta == null) continue;
            int free = fleet(sa, c) - busy(w, a.id(), e.getKey());
            if (free <= 0) { reason = " (" + a.name() + "'s " + c.name().toLowerCase() + "s are all out)"; continue; }
            if (total < Math.max(1, c.capacity() / 4)) return " (gathering a load)";
            Object rp = roadPath(server, a.nation(), c, ta, r.door(), a.name(), "the site");
            if (rp instanceof String why) { reason = " (" + why.toLowerCase() + ")"; continue; }
            Network.Path p = (Network.Path) rp;
            int vehicles = Math.min(free, (Math.min(total, room) + c.capacity() - 1) / c.capacity());
            int perFuel = c.fuelFor(p.length(), 1);
            if (c.fuel().isPresent() && perFuel > 0) vehicles = Math.min(vehicles, sa.count(c.fuel().get()) / perFuel);
            if (vehicles <= 0) { reason = " (no fuel for the " + c.name().toLowerCase() + "s)"; continue; }
            int space = Math.min(room, vehicles * c.capacity());
            Map<String, Integer> cargo = new LinkedHashMap<>();
            for (var x : short_.entrySet()) {
                if (space <= 0) break;
                int took = sa.take(TownState.item(x.getKey()), Math.min(space, x.getValue()));
                if (took > 0) { cargo.put(x.getKey(), took); space -= took; }
            }
            if (cargo.isEmpty()) return reason;
            if (c.fuel().isPresent()) sa.take(c.fuel().get(), c.fuelFor(p.length(), vehicles));
            long now = server.overworld().getGameTime();
            Freight f = new Freight(UUID.randomUUID(), a.nation(), a.id(), a.id(), e.getKey(), vehicles, 0, cargo, p.points(), now,
                    now + Math.max(20, Math.round(p.seconds() * 20)), false);
            f.site = r.b().id;
            f.ramp = ramp(c);
            f.stop(now, "boarding");
            w.freight.add(f);
            TownService.sync(server, a, sa);
            dirty = true;
            return " (" + vehicles + " " + c.name().toLowerCase() + (vehicles == 1 ? "" : "s") + " on the way)";
        }
        return reason;
    }

    private static int inTransitAll(WorldSnapshot w, UUID to) {
        int n = 0;
        for (Freight f : w.freight) if (!f.returning && f.to.equals(to) && f.site < 0) n += f.items();
        return n;
    }

    private static void dispatch(MinecraftServer server) {
        WorldSnapshot w = OctoWorldData.get(server).state;
        TownData towns = TownData.get(server);
        OctoWorld world = OctoWorld.get(server);
        long day = server.overworld().getGameTime() / 24000;
        for (SupplyLine l : w.supplyLines) {
            String before = l.status;
            runLine(server, w, towns, world, l, day);
            if (!l.status.equals(before)) dirty = true;
        }
        for (TownRecord t : world.towns()) {
            if (t.nation() == null) continue;
            TownState st = towns.state(t.id());
            if (st.autoSupply) autoRequest(server, w, towns, world, t, st);
        }
        stockSites(server, w, towns);
    }

    private static void runLine(MinecraftServer server, WorldSnapshot w, TownData towns, OctoWorld world, SupplyLine l, long day) {
        Optional<TownRecord> oa = world.town(l.from), ob = world.town(l.to);
        if (oa.isEmpty() || ob.isEmpty()) { l.status = "A town on this line no longer exists"; return; }
        TownRecord a = oa.get(), b = ob.get();
        if (!l.nation.equals(a.nation())) { l.status = "A town on this line is no longer yours"; return; }
        if (!l.nation.equals(b.nation())) {                               // a trade line: still allowed?
            String why = w.tradeBlock(l.nation, b.nation());
            if (why != null) { l.status = why; return; }
        }
        TownState sa = towns.state(a.id()), sb = towns.state(b.id());
        Item item = TownState.item(l.item);
        String name = item.getDescription().getString();
        int want;
        if (l.keep) {
            want = l.amount - sb.count(item) - inTransit(w, b.id(), l.item);
        } else {
            if (l.day != day) {
                l.day = day;
                l.sentToday = 0;
            }
            want = l.amount - l.sentToday;
        }
        if (want <= 0) { l.status = l.keep ? "Stocked" : "Today's " + l.amount + " sent"; return; }
        want = Math.min(want, sb.freeSpace() - inTransitAll(w, b.id()));
        if (want <= 0) { l.status = b.name() + "'s storage is full"; return; }
        int can = Math.min(want, sa.count(item));
        if (can <= 0) { l.status = "Waiting for " + name + " in " + a.name(); return; }
        Object pr = plan(server, w, l.nation, a, sa, b, sb, l.carrier);
        if (pr instanceof String reason) { l.status = reason; return; }
        Plan p = (Plan) pr;
        int threshold = Math.min(want, Math.max(1, p.c.capacity() / 4));      // don't send near-empty vehicles
        if (can < threshold) { l.status = "Gathering a load (" + can + "/" + threshold + ")"; return; }
        int sent = send(server, w, p, l.nation, a, sa, b, item, can, l.id);
        if (sent <= 0) { l.status = "Couldn't load"; return; }
        if (!l.keep) l.sentToday += sent;
        l.status = "Sent " + sent + " by " + p.c.name().toLowerCase();
    }

    /** supplies (id -> units) the town's construction sites still need: cost minus paid minus delivered */
    public static Map<String, Integer> remainingNeeds(TownState st) {
        Map<String, Integer> need = new HashMap<>();
        for (PlacedBuilding b : st.buildings) {
            if (b.complete && !b.damaged()) continue;
            var e = BuildingTypes.get(b.type);
            if (e.isEmpty()) continue;
            if (b.damaged()) {
                b.repairCost(e.get().type().cost(), b.template(e.get()).solidCount).forEach((k, v) -> need.merge(k,
                        Math.max(0, v - b.repairPaid.getOrDefault(k, 0) - b.onSite.getOrDefault(k, 0)), Integer::sum));
                continue;
            }
            e.get().type().cost().forEach((k, v) -> need.merge(k,
                    Math.max(0, v - b.paid.getOrDefault(k, 0) - b.onSite.getOrDefault(k, 0)), Integer::sum));
        }
        for (PlacedRoad r : st.roads) {
            if (r.complete || st.queuedBehind(r)) continue;
            Defs.Road road = Defs.ROADS.server().get(r.type);
            if (road == null) continue;
            road.cost(r).forEach((k, v) -> need.merge(k,
                    Math.max(0, v - r.paid.getOrDefault(k, 0) - r.onSite.getOrDefault(k, 0)), Integer::sum));
        }
        return need;
    }

    private static int inTransitSupply(WorldSnapshot w, UUID to, Defs.Supply s) {
        int n = 0;
        for (Freight f : w.freight)
            if (!f.returning && f.to.equals(to) && f.site < 0) for (var c : f.cargo.entrySet()) n += s.value(TownState.item(c.getKey())) * c.getValue();
        return n;
    }

    /** asks the nation's other towns for building supplies this town's sites are short of */
    private static void autoRequest(MinecraftServer server, WorldSnapshot w, TownData towns, OctoWorld world, TownRecord t, TownState st) {
        Map<String, Integer> need = remainingNeeds(st);
        for (var n : need.entrySet()) {
            Defs.Supply s = Defs.SUPPLIES.server().get(n.getKey());
            if (s == null) continue;
            int shortage = n.getValue() - st.supply(s) - inTransitSupply(w, t.id(), s);
            if (shortage < MIN_AUTO) continue;
            List<TownRecord> sources = new ArrayList<>();
            for (TownRecord o : world.towns()) if (!o.id().equals(t.id()) && t.nation().equals(o.nation())) sources.add(o);
            sources.sort(Comparator.comparingDouble(o -> o.centre().distSqr(t.centre())));
            for (TownRecord o : sources) {
                TownState so = towns.state(o.id());
                int surplus = so.supply(s) - remainingNeeds(so).getOrDefault(n.getKey(), 0);
                if (surplus < MIN_AUTO) continue;
                String bestKey = null;
                int bestUnits = 0;
                for (var e : so.stockpile.entrySet()) {
                    int u = s.value(TownState.item(e.getKey())) * e.getValue();
                    if (u > bestUnits) {
                        bestUnits = u;
                        bestKey = e.getKey();
                    }
                }
                if (bestKey == null) continue;
                Item item = TownState.item(bestKey);
                int v = Math.max(1, s.value(item));
                int items = Math.min((Math.min(shortage, surplus) + v - 1) / v, so.stockpile.getOrDefault(bestKey, 0));
                if (items <= 0) continue;
                Object pr = plan(server, w, t.nation(), o, so, t, st, "auto");
                if (!(pr instanceof Plan p)) continue;
                if (send(server, w, p, t.nation(), o, so, t, item, items, 0) > 0) break;
            }
        }
    }

    // ======== player requests ========

    public static void handle(ServerPlayer player, Op op, String a, String b, String c, int amount, int flag) {
        Component msg = switch (op) {
            case ADD_LINE -> addLine(player, a, b, c, amount, flag != 0);
            case REMOVE_LINE -> removeLine(player, amount);
            case SET_AUTO -> setAuto(player, a, flag != 0);
        };
        if (msg != null) OctoNetwork.feedback(player, msg);
    }

    private static Optional<TownRecord> myTown(ServerPlayer player, Nation n, String id) {
        try {
            Optional<TownRecord> t = OctoWorld.get(player.server).town(UUID.fromString(id));
            return t.filter(x -> n.id.equals(x.nation()));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static Component addLine(ServerPlayer player, String from, String to, String itemAndCarrier, int amount, boolean keep) {
        WorldSnapshot w = OctoWorldData.get(player.server).state;
        Nation n = w.nationOf(player.getUUID());
        if (n == null) return Component.literal("Found or join a nation first.");
        Optional<TownRecord> a = myTown(player, n, from), b = myTown(player, n, to);
        if (b.isEmpty()) {                                                // a trade partner's town
            try { b = OctoWorld.get(player.server).town(UUID.fromString(to)); } catch (IllegalArgumentException e) { b = Optional.empty(); }
            if (b.isPresent() && !w.trades(n.id, b.get().nation())) return Component.literal(w.tradeBlock(n.id, b.get().nation()) + ".");
        }
        if (a.isEmpty() || b.isEmpty()) return Component.literal("Pick one of your towns, and one of yours or a trade partner's.");
        if (a.get().id().equals(b.get().id())) return Component.literal("Pick two different towns.");
        String[] parts = itemAndCarrier.split("\\|", 2);
        ResourceLocation item = ResourceLocation.tryParse(parts[0]);
        if (item == null || !BuiltInRegistries.ITEM.containsKey(item)) return Component.literal("Unknown item.");
        String carrier = parts.length > 1 ? parts[1] : "auto";
        if (!carrier.equals("auto") && !Defs.CARRIERS.server().containsKey(carrier)) return Component.literal("Unknown carrier.");
        if (amount < 1 || amount > 1_000_000) return Component.literal("Amount must be 1 to 1,000,000.");
        if (w.supplyLines.stream().filter(l -> l.nation.equals(n.id)).count() >= MAX_LINES) return Component.literal("Too many supply lines.");
        int id = 1;
        for (SupplyLine l : w.supplyLines) id = Math.max(id, l.id + 1);
        SupplyLine l = new SupplyLine(id, n.id, a.get().id(), b.get().id(), item.toString(), keep, amount, carrier);
        l.status = "Starting";
        w.supplyLines.add(l);
        dirty = true;
        return null;
    }

    private static Component removeLine(ServerPlayer player, int id) {
        WorldSnapshot w = OctoWorldData.get(player.server).state;
        Nation n = w.nationOf(player.getUUID());
        if (n == null) return null;
        w.supplyLines.removeIf(l -> l.id == id && l.nation.equals(n.id));      // freight already sent keeps going
        dirty = true;
        return null;
    }

    private static Component setAuto(ServerPlayer player, String town, boolean on) {
        WorldSnapshot w = OctoWorldData.get(player.server).state;
        Nation n = w.nationOf(player.getUUID());
        if (n == null) return null;
        Optional<TownRecord> t = myTown(player, n, town);
        if (t.isEmpty()) return null;
        TownState st = TownData.get(player.server).state(t.get().id());
        st.autoSupply = on;
        TownService.sync(player.server, t.get(), st);
        return null;
    }

    /** a packed path point as block x/z (for the client) */
    public static int[] xz(long p) { return new int[] {Route.x(p), Route.z(p)}; }

    private LogisticsService() {}
}
