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
import dev.octocraft.world.tech.TechService;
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
    public static final int DISPATCH_TICKS = 100, MIN_AUTO = 8, MAX_LINES = 64, MAX_ITEMS = 8;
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

    static Network net(MinecraftServer server, UUID nation, boolean rail) {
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
        return c.owned(st, n);
    }

    /** may this nation use the carrier yet ("carrier:lorry")? */
    public static boolean known(WorldSnapshot w, UUID nation, String id, Defs.Carrier c) {
        return TechService.allowed(w, nation == null ? null : w.nations.get(nation), "carrier:" + id);
    }

    /** a vehicle of the town's own was destroyed: off its books */
    public static void lost(MinecraftServer server, Freight f) {
        Defs.Carrier c = Defs.CARRIERS.server().get(f.carrier);
        if (c == null || c.vehicle().isEmpty() || f.line == Freight.TEST) return;
        Optional<TownRecord> t = OctoWorld.get(server).town(f.from);
        if (t.isEmpty()) return;
        TownState st = TownData.get(server).state(f.from);
        st.take(TownState.item(c.vehicle()), 1);
        TownService.sync(server, t.get(), st);
    }

    public static int busy(WorldSnapshot w, UUID town, String carrier) {
        int n = 0;
        Defs.Carrier c = Defs.CARRIERS.server().get(carrier);
        boolean own = c != null && !c.vehicle().isEmpty();        // a wrecked lorry is off the books already (lost)
        for (Freight f : w.freight) if (f.from.equals(town) && f.carrier.equals(carrier)) {
            n += f.running();
            if (own) for (int u : f.wrecked) if (!f.gone.contains(u)) n--;
        }
        return n;
    }

    /**
     * the town's terminals of this type that freight leaves from: its own finished buildings (a remote depot keeps its
     * own store and isn't one), or, with none of those, a remote building that isn't a depot (a field airstrip)
     */
    public static List<PlacedBuilding> terminals(TownRecord t, TownState st, ResourceLocation type) {
        List<PlacedBuilding> home = new ArrayList<>(), far = new ArrayList<>();
        for (PlacedBuilding b : st.buildings) {
            if (!b.complete || !b.type.equals(type)) continue;
            if (t != null && Sites.remote(t, b)) { if (!Sites.kind(b)) far.add(b); } else home.add(b);
        }
        return home.isEmpty() && !far.isEmpty() ? far.subList(0, 1) : home;
    }

    /**
     * vehicles of this carrier out from one terminal (building id) of the town; shipments from before terminals were
     * recorded count against {@code first}, the terminal they used then
     */
    public static int busyAt(WorldSnapshot w, UUID town, String carrier, int depot, int first) {
        int n = 0;
        for (Freight f : w.freight)
            if (f.from.equals(town) && f.carrier.equals(carrier) && (f.depot == depot || f.depot < 0 && depot == first)) n += f.running();
        return n;
    }

    /** a building of the town that some carrier leaves from (a depot, station or port), or null */
    public static PlacedBuilding terminalBuilding(TownState st, int id) {
        PlacedBuilding b = building(st, id);
        if (b == null || !b.complete) return null;
        for (Defs.Carrier c : Defs.CARRIERS.server().values()) if (c.terminal().equals(b.type)) return b;
        return null;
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

    /** seconds a train takes between two towns' stations, or -1 when no railway joins them (war.Barracks: troop trains) */
    public static double trainSeconds(MinecraftServer server, UUID nation, TownState a, TownState b) {
        Defs.Carrier c = Defs.CARRIERS.server().get("train");
        if (c == null) return -1;
        BlockPos ta = terminal(a, c.terminal()), tb = terminal(b, c.terminal());
        if (ta == null || tb == null) return -1;
        Network.Path p = net(server, nation, true).route(ta.getX(), ta.getZ(), tb.getX(), tb.getZ(), c.speed(), RAIL_REACH, c.speed() * 0.3);
        return p == null ? -1 : p.seconds();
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

    private record Plan(String id, Defs.Carrier c, long[] path, double seconds, double length, int free, int depot) {}

    /**
     * the fastest carrier that can go from a to b now (or the given one), leaving from the given terminal building of
     * a ({@link SupplyLine#ANY}: whichever of its kind has the most vehicles in), else the reason none can
     */
    private static Object plan(MinecraftServer server, WorldSnapshot w, UUID nation, TownRecord a, TownState sa,
                               TownRecord b, TownState sb, String pref, int terminal) {
        String reason = "No carrier available";
        boolean bare = true;
        Plan best = null;
        PlacedBuilding chosen = null;
        if (terminal != SupplyLine.ANY) {
            chosen = terminalBuilding(sa, terminal);
            if (chosen == null) return "The chosen terminal in " + a.name() + " is gone";
        }
        List<Map.Entry<String, Defs.Carrier>> carriers = new ArrayList<>(Defs.CARRIERS.server().entrySet());
        carriers.sort(Comparator.comparingInt(e -> e.getValue().order()));
        for (var e : carriers) {
            String id = e.getKey();
            Defs.Carrier c = e.getValue();
            if (!pref.equals("auto") && !pref.equals(id)) continue;
            if (!known(w, nation, id, c)) { if (!pref.equals("auto")) reason = TechService.refusal(w, w.nations.get(nation), "carrier:" + id, c.name()); continue; }
            if (chosen != null && !chosen.type.equals(c.terminal())) {
                if (!pref.equals("auto")) reason = c.name() + "s don't leave from a " + typeName(chosen.type);
                continue;
            }
            List<PlacedBuilding> mine = chosen != null ? List.of(chosen) : terminals(a, sa, c.terminal());
            if (mine.isEmpty()) { if (bare) reason = "No " + typeName(c.terminal()) + " in " + a.name(); continue; }
            BlockPos tb = terminal(sb, c.terminal());
            if (tb == null) { if (bare) reason = "No " + typeName(c.terminal()) + " in " + b.name(); continue; }
            bare = false;                                         // both ends have one: from here on the reason says what is really wrong
            // the terminal with the most vehicles in (the chosen one, if any)
            List<PlacedBuilding> all = terminals(a, sa, c.terminal());
            int first = all.isEmpty() ? -1 : all.get(0).id;
            PlacedBuilding from = null;
            int free = 0;
            for (PlacedBuilding t : mine) {
                int fr = c.fleet() - busyAt(w, a.id(), id, t.id, first);
                if (from == null || fr > free) { from = t; free = fr; }
            }
            if (!c.vehicle().isEmpty()) {                         // its own lorries, not the yard's carts
                int own = fleet(sa, c);
                if (own == 0) { if (!pref.equals("auto")) reason = a.name() + " has no " + c.name().toLowerCase() + "s: the foundry builds them"; continue; }
                free = Math.min(free, own - busy(w, a.id(), id));
            }
            if (free <= 0) {
                reason = "All of " + a.name() + "'s " + c.name().toLowerCase() + "s" + (chosen != null ? " at that " + typeName(chosen.type).toLowerCase() : "") + " are out";
                continue;
            }
            BlockPos ta = terminal(sa, from);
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
            if (best == null || p.seconds() < best.seconds) best = new Plan(id, c, p.points(), p.seconds(), p.length(), free, from.id);
        }
        return best != null ? best : reason;
    }

    /** the fastest carrier that burns nothing (wagons, clippers), or null when none can go now */
    private static Plan fuelless(MinecraftServer server, WorldSnapshot w, UUID nation, TownRecord a, TownState sa, TownRecord b, TownState sb, int terminal) {
        Plan best = null;
        for (var e : Defs.CARRIERS.server().entrySet())
            if (e.getValue().fuel().isEmpty() && plan(server, w, nation, a, sa, b, sb, e.getKey(), terminal) instanceof Plan q && (best == null || q.seconds < best.seconds)) best = q;
        return best;
    }

    /** the smallest load worth a vehicle's trip there and back: never less than the fuel it burns, twice that when the load is itself that fuel */
    private static int worth(Plan p, java.util.Collection<String> goods) {
        int burns = p.c.fuelFor(p.length, 1);
        if (burns <= 0) return 1;
        return goods.stream().allMatch(k -> p.c.fuel().get().matches(TownState.item(k))) ? burns * 2 : burns;
    }

    /** the least a supply line sends at a time: a quarter load or a quarter of what it keeps in stock, and always worth the trip */
    private static int least(SupplyLine l, Plan p, java.util.Collection<String> goods, int wanted, int room) {
        int quarter = Math.max(1, p.c.capacity() / 4), usual = Math.min(Math.min(quarter, room), l.keep ? (l.total() + 3) / 4 : wanted);
        return Math.max(usual, Math.max(Math.min(16, l.total()), worth(p, goods)));
    }

    /** loads up to {@code amount} of the item and sends it; returns the number sent */
    private static int send(MinecraftServer server, WorldSnapshot w, Plan p, UUID nation, TownRecord a, TownState sa,
                            TownRecord b, Item item, int amount, int line) {
        Map<String, Integer> want = new LinkedHashMap<>();
        want.put(TownState.key(item), amount);
        return send(server, w, p, nation, a, sa, b, want, line).values().stream().mapToInt(Integer::intValue).sum();
    }

    /**
     * loads the wanted items (key -> count, in order) into as few vehicles as hold them, up to the free vehicles'
     * capacity, and sends them; returns what was loaded (key -> count)
     */
    private static Map<String, Integer> send(MinecraftServer server, WorldSnapshot w, Plan p, UUID nation, TownRecord a, TownState sa,
                                             TownRecord b, Map<String, Integer> want, int line) {
        Defs.Carrier c = p.c;
        Map<String, Integer> cargo = new LinkedHashMap<>();
        int amount = want.values().stream().mapToInt(Integer::intValue).sum();
        int vehicles = Math.min(p.free, (amount + c.capacity() - 1) / c.capacity());
        int perVehicleFuel = c.fuelFor(p.length, 1);
        if (c.fuel().isPresent() && perVehicleFuel > 0) vehicles = Math.min(vehicles, sa.count(c.fuel().get()) / perVehicleFuel);
        if (vehicles <= 0) return cargo;
        int space = Math.min(amount, vehicles * c.capacity());
        int last = space - (vehicles - 1) * c.capacity();
        if (line > 0 && vehicles > 1 && last < perVehicleFuel) {           // the last one would carry less than it burns: it stays
            vehicles--;
            space -= last;
        }
        int burns = c.fuelFor(p.length, vehicles), coal = c.fuel().isEmpty() ? 0 : sa.count(c.fuel().get()) - burns;   // what is left to carry of its own fuel
        if (burns > 0 && want.keySet().stream().allMatch(k -> c.fuel().get().matches(TownState.item(k))) && Math.min(space, coal) <= burns) return cargo;
        for (var e : want.entrySet()) {
            if (space <= 0) break;
            boolean fuel = burns > 0 && c.fuel().get().matches(TownState.item(e.getKey()));
            int took = sa.take(TownState.item(e.getKey()), Math.max(0, Math.min(Math.min(space, e.getValue()), fuel ? coal : Integer.MAX_VALUE)));
            if (fuel) coal -= took;
            if (took > 0) {
                cargo.merge(e.getKey(), took, Integer::sum);
                space -= took;
            }
        }
        int load = cargo.values().stream().mapToInt(Integer::intValue).sum();
        if (load <= 0) return cargo;
        vehicles = (load + c.capacity() - 1) / c.capacity();
        if (c.fuel().isPresent()) sa.take(c.fuel().get(), c.fuelFor(p.length, vehicles));
        long now = server.overworld().getGameTime();
        Freight f = new Freight(UUID.randomUUID(), nation, a.id(), b.id(), p.id, vehicles, line, cargo, p.path, now,
                now + Math.max(20, Math.round(p.seconds * 20)), false);
        if (c.mode().equals("rail")) f.consist = dev.octocraft.rail.Consist.of(cargo);
        f.depot = p.depot;
        f.ramp = ramp(c);
        f.stop(now, "boarding");                                  // the crew get aboard first (Convoys)
        w.freight.add(f);
        TownService.sync(server, a, sa);
        dirty = true;
        return new LinkedHashMap<>(cargo);
    }

    /** goods sold on the exchange (world.Market): sent by the seller's own vehicles; the convoy, or why none can go */
    public static Object ship(MinecraftServer server, WorldSnapshot w, UUID nation, TownRecord a, TownState sa, TownRecord b, TownState sb, Item item, int amount) {
        Object pr = plan(server, w, nation, a, sa, b, sb, "auto", SupplyLine.ANY);
        if (!(pr instanceof Plan p)) return pr;
        int had = w.freight.size();
        return send(server, w, p, nation, a, sa, b, item, amount, 0) > 0 && w.freight.size() > had ? w.freight.getLast() : "Couldn't load in " + a.name();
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
                        dev.octocraft.world.Market.duty(w, f.nation, b.get().nation(), c.getKey(), added);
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
            int want = Math.min(e.getValue() - r.b().store.getOrDefault(e.getKey(), 0) - coming, sa.spare(e.getKey()));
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
            if (!known(w, a.nation(), e.getKey(), c) || !c.vehicle().isEmpty() && fleet(sa, c) == 0) continue;
            BlockPos ta = terminal(sa, c.terminal());
            if (ta == null) {                                    // no yard of its own in the town to send them from
                if (reason.startsWith(" (nothing")) reason = " (" + a.name() + " has no " + dev.octocraft.town.BuildingTypes.get(c.terminal()).map(x -> x.type().name().toLowerCase()).orElse("depot") + " of its own to send " + c.name().toLowerCase() + "s from)";
                continue;
            }
            int free = fleet(sa, c) - busy(w, a.id(), e.getKey());
            if (free <= 0) { reason = " (" + a.name() + "'s " + c.name().toLowerCase() + "s are all out)"; continue; }
            if (room < Math.max(1, c.capacity() / 4)) return " (nearly full)";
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
            List<PlacedBuilding> yards = terminals(a, sa, c.terminal());
            if (!yards.isEmpty()) f.depot = yards.get(0).id;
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
            if (st.autoSupply != TownState.AUTO_OFF) autoRequest(server, w, towns, world, t, st);
        }
        stockSites(server, w, towns);
    }

    private static void runLine(MinecraftServer server, WorldSnapshot w, TownData towns, OctoWorld world, SupplyLine l, long day) {
        // a subject's tribute: settle the day before (shortfalls count even if the line can't run) and set today's due
        if (l.locked() && l.day != day) dev.octocraft.world.diplo.TributeService.settle(server, w, l, day);
        Optional<TownRecord> oa = world.town(l.from), ob = world.town(l.to);
        if (oa.isEmpty() || ob.isEmpty()) { l.status = "A town on this line no longer exists"; return; }
        TownRecord a = oa.get(), b = ob.get();
        if (!l.nation.equals(a.nation())) { l.status = "A town on this line is no longer yours"; return; }
        if (w.occupations.containsKey(a.id()) || w.occupations.containsKey(b.id())) {
            l.status = (w.occupations.containsKey(a.id()) ? a : b).name() + " is under enemy occupation";
            return;
        }
        if (!l.nation.equals(b.nation())) {                               // a trade line: still allowed?
            String why = w.tradeBlock(l.nation, b.nation());
            if (why != null) { l.status = why; return; }
        }
        TownState sa = towns.state(a.id()), sb = towns.state(b.id());
        if (!l.keep && l.day != day) {
            l.day = day;
            l.sentToday.clear();
        }
        // what each item is short of (kept in stock) or still due today
        Map<String, Integer> want = new LinkedHashMap<>();
        for (var e : l.items.entrySet()) {
            int n = l.keep ? e.getValue() - sb.count(TownState.item(e.getKey())) - inTransit(w, b.id(), e.getKey())
                    : e.getValue() - l.sentToday.getOrDefault(e.getKey(), 0);
            if (n > 0) want.put(e.getKey(), n);
        }
        if (want.isEmpty()) { l.status = l.keep ? "Stocked" : "Today's " + l.total() + " sent"; return; }
        int room = sb.freeSpace() - inTransitAll(w, b.id());
        if (room <= 0) { l.status = b.name() + "'s storage is full"; return; }
        // what the source has of it, up to the room at the other end
        Map<String, Integer> can = new LinkedHashMap<>();
        int wanted = 0, have = 0;
        String missing = null;
        for (var e : want.entrySet()) {
            // what the town's ledger keeps back stays (but a tribute is owed whatever the ledger says)
            int n = Math.min(Math.min(e.getValue(), room - have), l.locked() ? sa.count(TownState.item(e.getKey())) : sa.spare(e.getKey()));
            wanted += e.getValue();
            if (n > 0) { can.put(e.getKey(), n); have += n; }
            else if (missing == null) missing = TownState.item(e.getKey()).getDescription().getString();
        }
        if (have <= 0) { l.status = "Waiting for " + missing + " in " + a.name(); return; }
        Object pr = plan(server, w, l.nation, a, sa, b, sb, l.carrier, l.terminal);
        if (pr instanceof String reason) { l.status = reason; return; }
        Plan p = (Plan) pr;
        boolean set = l.wait.keySet().stream().anyMatch(want::containsKey);            // the player said how full, not the quarter load
        if (!set && !l.locked()) {                                         // (a tribute goes whatever it costs)
            int least = least(l, p, can.keySet(), wanted, room);           // no near-empty vehicles, none that burn more than they bring
            if (have < least && l.carrier.equals("auto") && p.c.fuel().isPresent()) {
                Plan q = fuelless(server, w, l.nation, a, sa, b, sb, l.terminal);
                if (q != null) { p = q; least = least(l, p, can.keySet(), wanted, room); }
            }
            int most = l.keep ? l.total() : Math.max(wanted, l.total());
            if (least > most) {                                            // the line asks for less than a trip burns
                int burns = p.c.fuelFor(p.length, 1);
                if (worth(p, can.keySet()) > burns) {
                    l.status = "Not worth the trip: it burns " + burns + " " + p.c.fuel().get().label().toLowerCase(java.util.Locale.ROOT).replace("any ", "") + ". Raise the amount to " + least;
                    return;
                }
                least = most;
            }
            if (have < least) { l.status = room < least && wanted >= least ? b.name() + "'s storage is nearly full" : "Gathering a load (" + have + "/" + least + ")"; return; }
        }
        if (set) {
            if (l.carrier.equals("auto")) {                              // the fastest whose vehicles can hold that much
                Object big = roomier(server, w, l, a, sa, b, sb, want, p);
                if (big instanceof String reason) { l.status = reason; return; }
                p = (Plan) big;
            }
            String why = fill(l, p, a, sa, b, want, can, room);
            if (why != null) { l.status = why; return; }
        }
        Map<String, Integer> sent = send(server, w, p, l.nation, a, sa, b, can, l.id);
        int n = sent.values().stream().mapToInt(Integer::intValue).sum();
        if (n <= 0) { l.status = "Couldn't load"; return; }
        if (!l.keep) sent.forEach((k, v) -> l.sentToday.merge(k, v, Integer::sum));
        l.status = "Sent " + n + (sent.size() > 1 ? " (" + sent.size() + " kinds)" : "") + " by " + p.c.name().toLowerCase();
    }

    /** the goods a line waits for now, and how much of each its next load must hold */
    private static Map<String, Integer> due(SupplyLine l, Map<String, Integer> want) {
        Map<String, Integer> out = new LinkedHashMap<>();
        l.wait.forEach((k, v) -> { int d = want.getOrDefault(k, 0); if (d > 0) out.put(k, l.keep ? v : Math.min(v, d)); });   // the last load of a day may be smaller
        return out;
    }

    /** all the vehicles of this kind that leave from one yard of the town, full */
    private static long yard(TownState sa, Defs.Carrier c) {
        return (long) (c.vehicle().isEmpty() ? c.fleet() : Math.min(c.fleet(), fleet(sa, c))) * c.capacity();
    }

    /** {@code p}, or when its vehicles are too few for the set load the fastest kind that can hold it; else why that kind can't go now */
    private static Object roomier(MinecraftServer server, WorldSnapshot w, SupplyLine l, TownRecord a, TownState sa, TownRecord b, TownState sb, Map<String, Integer> want, Plan p) {
        int load = due(l, want).values().stream().mapToInt(Integer::intValue).sum();
        if (load <= yard(sa, p.c)) return p;
        Plan best = null;
        String reason = null;
        for (var e : Defs.CARRIERS.server().entrySet()) {
            Defs.Carrier c = e.getValue();
            if (load > yard(sa, c) || !known(w, l.nation, e.getKey(), c) || terminals(a, sa, c.terminal()).isEmpty() || terminal(sb, c.terminal()) == null) continue;
            Object o = plan(server, w, l.nation, a, sa, b, sb, e.getKey(), l.terminal);
            if (o instanceof Plan q) { if (best == null || q.seconds < best.seconds) best = q; }
            else if (reason == null) reason = (String) o;
        }
        return best != null ? best : reason != null ? reason : p;
    }

    /**
     * a line whose vehicles wait for a set load ({@link SupplyLine#wait}): why they wait still, or null when it is there. Then
     * {@code can} is shared out so that each of those goods has its full measure aboard before anything else is loaded.
     */
    private static String fill(SupplyLine l, Plan p, TownRecord a, TownState sa, TownRecord b, Map<String, Integer> want, Map<String, Integer> can, int room) {
        Map<String, Integer> must = new LinkedHashMap<>();
        int load = 0;
        for (var e : due(l, want).entrySet()) {
            int due = want.get(e.getKey()), n = e.getValue();
            String name = TownState.item(e.getKey()).getDescription().getString();
            if (due < n) return "Loads of " + n + " " + name + ": " + b.name() + " needs only " + due + " now";
            int spare = sa.spare(e.getKey());
            if (spare < n) return "Filling: " + spare + " of " + n + " " + name;
            must.put(e.getKey(), n);
            load += n;
        }
        if (must.isEmpty()) return null;
        if (load > room) return b.name() + " has room for only " + room + " of a load of " + load;
        String kind = p.c.name().toLowerCase();
        int cap = p.c.capacity(), per = p.c.fuelFor(p.length, 1);
        if (load > yard(sa, p.c)) return "A load of " + load + " won't fit: the " + kind + "s hold " + yard(sa, p.c);
        int ready = p.free;
        if (p.c.fuel().isPresent() && per > 0) ready = Math.min(ready, sa.count(p.c.fuel().get()) / per);
        if (load > (long) ready * cap) return ready < p.free ? "Waiting for fuel to carry " + load : "Waiting for more " + kind + "s to come home";
        int space = (int) Math.min((long) ready * cap, room);
        Map<String, Integer> out = new LinkedHashMap<>(must);
        space -= load;
        for (var e : can.entrySet()) {
            int more = Math.min(space, Math.min(want.get(e.getKey()), Math.max(e.getValue(), must.containsKey(e.getKey()) ? sa.spare(e.getKey()) : 0)) - must.getOrDefault(e.getKey(), 0));
            if (more <= 0) continue;
            out.merge(e.getKey(), more, Integer::sum);
            space -= more;
        }
        can.clear();
        can.putAll(out);
        return null;
    }

    /** supplies (id -> units) the town's construction sites still need: cost minus paid minus delivered */
    public static Map<String, Integer> remainingNeeds(TownState st) {
        Map<String, Integer> need = new HashMap<>();
        for (PlacedBuilding b : st.buildings) {
            if (b.complete && !b.damaged() && !b.raising()) continue;
            var e = BuildingTypes.get(b.type);
            if (e.isEmpty()) continue;
            if (b.damaged()) {
                b.repairCost(e.get().type().cost(), b.template(e.get()).solidCount).forEach((k, v) -> need.merge(k,
                        Math.max(0, v - b.repairPaid.getOrDefault(k, 0) - b.onSite.getOrDefault(k, 0)), Integer::sum));
                continue;
            }
            if (b.raising()) {
                dev.octocraft.town.Levels.cost(e.get().type(), b.levelTo).forEach((k, v) -> need.merge(k,
                        Math.max(0, v - b.levelPaid.getOrDefault(k, 0) - b.onSite.getOrDefault(k, 0)), Integer::sum));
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

    /**
     * may town {@code o} send building supplies to {@code t} of its own accord? Always within a nation; to an ally's or
     * trade partner's town only when {@code t} asks abroad ({@link TownState#AUTO_ALLIES}) and {@code o} is set to share
     * (its own setting is "allies" too: the ally's consent)
     */
    public static boolean autoSource(WorldSnapshot w, TownRecord t, TownState st, TownRecord o, TownState so) {
        if (o.id().equals(t.id()) || o.nation() == null || t.nation() == null) return false;
        if (w.occupations.containsKey(o.id()) || w.occupations.containsKey(t.id())) return false;
        if (t.nation().equals(o.nation())) return true;
        return st.autoSupply == TownState.AUTO_ALLIES && so.autoSupply == TownState.AUTO_ALLIES && w.trades(o.nation(), t.nation());
    }

    /** asks the nation's other towns (and, if set to, its allies' and trade partners' open towns) for building supplies this town's sites are short of */
    private static void autoRequest(MinecraftServer server, WorldSnapshot w, TownData towns, OctoWorld world, TownRecord t, TownState st) {
        if (st.autoFrom != null) {                                        // a chosen depot: still there, still ours?
            TownRecord from = world.town(st.autoFrom).orElse(null);
            if (from == null || !t.nation().equals(from.nation())) {
                st.autoFrom = null;
                st.autoTerminal = SupplyLine.ANY;
                st.autoNote = "";
                TownService.sync(server, t, st);
            } else if (st.autoTerminal != SupplyLine.ANY && terminalBuilding(towns.state(from.id()), st.autoTerminal) == null) {
                st.autoTerminal = SupplyLine.ANY;
                TownService.sync(server, t, st);
            }
        }
        String note = "";
        Map<String, Integer> need = remainingNeeds(st);
        for (var n : need.entrySet()) {
            Defs.Supply s = Defs.SUPPLIES.server().get(n.getKey());
            if (s == null) continue;
            int shortage = n.getValue() - st.supply(s) - inTransitSupply(w, t.id(), s);
            if (shortage < MIN_AUTO) continue;
            List<TownRecord> sources = new ArrayList<>();
            for (TownRecord o : world.towns()) if ((st.autoFrom == null || o.id().equals(st.autoFrom)) && autoSource(w, t, st, o, towns.state(o.id()))) sources.add(o);
            if (sources.isEmpty() && st.autoFrom != null) note = "One of the two towns is under enemy occupation";
            // the nation's own towns first, then the nearest
            sources.sort(Comparator.comparing((TownRecord o) -> !t.nation().equals(o.nation()))
                    .thenComparingDouble(o -> o.centre().distSqr(t.centre())));
            for (TownRecord o : sources) {
                TownState so = towns.state(o.id());
                int surplus = so.supply(s) - remainingNeeds(so).getOrDefault(n.getKey(), 0);
                if (surplus < MIN_AUTO) {
                    if (st.autoFrom != null && note.isEmpty()) note = o.name() + " has no " + s.name().toLowerCase() + " to spare";
                    continue;
                }
                String bestKey = null;
                int bestUnits = 0;
                for (var e : so.stockpile.entrySet()) {
                    if (so.neverSpend.contains(e.getKey())) continue;
                    int u = s.value(TownState.item(e.getKey())) * so.spare(e.getKey());
                    if (u > bestUnits) {
                        bestUnits = u;
                        bestKey = e.getKey();
                    }
                }
                if (bestKey == null) continue;
                Item item = TownState.item(bestKey);
                int v = Math.max(1, s.value(item));
                int items = Math.min((Math.min(shortage, surplus) + v - 1) / v, so.spare(bestKey));
                if (items <= 0) continue;
                // the sender's own vehicles, over its roads (a foreign town's convoy is that nation's)
                Object pr = plan(server, w, o.nation(), o, so, t, st, "auto", st.autoFrom == null ? SupplyLine.ANY : st.autoTerminal);
                if (!(pr instanceof Plan p)) {
                    if (st.autoFrom != null && note.isEmpty()) note = String.valueOf(pr);
                    continue;
                }
                // worth the trip: a wagon for a little, else more of it than the sites need just now
                int worth = worth(p, List.of(bestKey));
                if (items < worth) {
                    Plan q = fuelless(server, w, o.nation(), o, so, t, st, st.autoFrom == null ? SupplyLine.ANY : st.autoTerminal);
                    if (q != null) p = q;
                    else items = Math.min(Math.min(surplus / v, so.spare(bestKey)), worth);
                    if (q == null && items < worth) {
                        if (st.autoFrom != null && note.isEmpty()) note = o.name() + " has too little " + s.name().toLowerCase() + " to be worth the trip";
                        continue;
                    }
                }
                if (items * v < shortage && items < Math.min(64, p.c.capacity() / 4)) continue;       // it gathers a little more first
                if (send(server, w, p, o.nation(), o, so, t, item, items, 0) > 0) break;
            }
        }
        if (!note.equals(st.autoNote)) {
            st.autoNote = note;
            TownService.sync(server, t, st);
        }
    }

    // ======== player requests ========

    public static void handle(ServerPlayer player, Op op, String a, String b, String c, int amount, int flag) {
        Component msg = switch (op) {
            case ADD_LINE -> addLine(player, a, b, c, amount, flag != 0);
            case REMOVE_LINE -> removeLine(player, amount);
            case SET_AUTO -> setAuto(player, a, flag, b, amount);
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
        // "item|carrier[|terminal]" (the amount given apart) or "item=n[:least],item=n[:least]|carrier[|terminal]"
        String[] parts = itemAndCarrier.split("\\|", 3);
        Map<String, Integer> items = new LinkedHashMap<>(), wait = new LinkedHashMap<>();
        for (String part : parts[0].split(",")) {
            String[] kv = part.split("=", 2);
            ResourceLocation item = ResourceLocation.tryParse(kv[0].trim());
            if (item == null || !BuiltInRegistries.ITEM.containsKey(item)) return Component.literal("Unknown item.");
            int n1, least = 0;
            try {
                String[] q = kv.length > 1 ? kv[1].trim().split(":", 2) : null;
                n1 = q != null ? Integer.parseInt(q[0]) : amount;
                if (q != null && q.length > 1) least = Integer.parseInt(q[1]);
            } catch (NumberFormatException e) { return Component.literal("Bad amount."); }
            if (n1 < 1 || n1 > 1_000_000) return Component.literal("Amount must be 1 to 1,000,000.");
            if (least < 0 || least > n1) return Component.literal("The load to wait for can't be more than the amount.");
            if (least > 0) wait.put(item.toString(), least);
            items.merge(item.toString(), n1, (x, y) -> Math.min(1_000_000, x + y));
        }
        if (items.size() > MAX_ITEMS) return Component.literal("A supply line carries at most " + MAX_ITEMS + " kinds of goods.");
        String carrier = parts.length > 1 && !parts[1].isEmpty() ? parts[1] : "auto";
        if (!carrier.equals("auto") && !Defs.CARRIERS.server().containsKey(carrier)) return Component.literal("Unknown carrier.");
        int terminal = SupplyLine.ANY;
        if (parts.length > 2 && !parts[2].isEmpty()) {
            try { terminal = Integer.parseInt(parts[2]); } catch (NumberFormatException e) { return Component.literal("Unknown terminal."); }
        }
        if (terminal != SupplyLine.ANY) {
            PlacedBuilding tb = terminalBuilding(TownData.get(player.server).state(a.get().id()), terminal);
            if (tb == null) return Component.literal("Pick a finished depot, station or port in " + a.get().name() + ".");
            Defs.Carrier c = Defs.CARRIERS.server().get(carrier);
            if (c != null && !c.terminal().equals(tb.type)) return Component.literal(c.name() + "s don't leave from a " + typeName(tb.type) + ".");
        }
        if (w.supplyLines.stream().filter(l -> l.nation.equals(n.id)).count() >= MAX_LINES) return Component.literal("Too many supply lines.");
        int id = 1;
        for (SupplyLine l : w.supplyLines) id = Math.max(id, l.id + 1);
        SupplyLine l = new SupplyLine(id, n.id, a.get().id(), b.get().id(), items, keep, carrier, terminal);
        l.wait.putAll(wait);
        l.status = "Starting";
        w.supplyLines.add(l);
        dirty = true;
        return null;
    }

    private static Component removeLine(ServerPlayer player, int id) {
        WorldSnapshot w = OctoWorldData.get(player.server).state;
        Nation n = w.nationOf(player.getUUID());
        if (n == null) return null;
        for (SupplyLine l : w.supplyLines)                                    // a tribute line is the overlord's term (C30)
            if (l.id == id && l.nation.equals(n.id) && l.locked()) return Component.literal("A tribute line can't be removed: it ends with independence or release.");
        w.supplyLines.removeIf(l -> l.id == id && l.nation.equals(n.id));      // freight already sent keeps going
        dirty = true;
        return null;
    }

    /** mode: {@link TownState#AUTO_OFF}, {@link TownState#AUTO_DOMESTIC} or {@link TownState#AUTO_ALLIES}; {@code from}: the one town to
     * be supplied from ("" any) and {@code terminal} its depot, station or port */
    private static Component setAuto(ServerPlayer player, String town, int mode, String from, int terminal) {
        WorldSnapshot w = OctoWorldData.get(player.server).state;
        Nation n = w.nationOf(player.getUUID());
        if (n == null) return null;
        Optional<TownRecord> t = myTown(player, n, town);
        if (t.isEmpty()) return null;
        TownState st = TownData.get(player.server).state(t.get().id());
        TownRecord src = from.isEmpty() ? null : myTown(player, n, from).orElse(null);
        if (!from.isEmpty() && (src == null || src.id().equals(t.get().id()))) return Component.literal("Pick a depot in another of your towns.");
        if (src != null && terminal != SupplyLine.ANY && terminalBuilding(TownData.get(player.server).state(src.id()), terminal) == null)
            return Component.literal("Pick a finished depot, station or port in " + src.name() + ".");
        st.autoFrom = src == null ? null : src.id();
        st.autoTerminal = src == null ? SupplyLine.ANY : terminal;
        st.autoNote = "";
        st.autoSupply = Math.max(TownState.AUTO_OFF, Math.min(TownState.AUTO_ALLIES, mode));
        TownService.sync(player.server, t.get(), st);
        return null;
    }

    /** a packed path point as block x/z (for the client) */
    public static int[] xz(long p) { return new int[] {Route.x(p), Route.z(p)}; }

    private LogisticsService() {}
}
