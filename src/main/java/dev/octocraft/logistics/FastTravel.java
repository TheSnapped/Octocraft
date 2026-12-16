package dev.octocraft.logistics;

import dev.octocraft.Octocraft;
import dev.octocraft.OctoConfig;
import dev.octocraft.network.TravelPayload;
import dev.octocraft.registry.ModItems;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownState;
import dev.octocraft.world.MapScale;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Relation;
import dev.octocraft.world.Route;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.UUID;

/**
 * Fast travel for players (not armies): from a finished railway station or port of their nation, an ally or a trade
 * partner, a player takes the train over the actual connected rail network, a ship over the sea lanes the convoys use,
 * or both (rail to a port, sail, rail on). The journey takes real time (track length / train speed, sea lane length /
 * ship speed, times the config {@code travel.timeScale}); meanwhile the player's body waits on the platform where he
 * boarded, unhurt, unable to fall or be pushed off, behind a progress screen. On arrival the destination's chunks are
 * loaded with a ticket first, then he is set down on firm dry ground by the destination building. A logout keeps the
 * trip (in the player's saved data) and it carries on at the next login; a destination lost meanwhile leaves him
 * where he boarded.
 *
 * <p>Rules: the player belongs to a nation; stands within {@link #NEAR} blocks of the terminal; isn't riding; isn't in
 * combat (hurt in the last 10 s, an enemy soldier within {@link #SOLDIER_RANGE}) or by the front (an enemy division
 * within {@link #FRONT_RANGE}); and the destination isn't at the front. Stations and ports of nations he may trade
 * with ({@link WorldSnapshot#trades}: his own, allies, trade partners; never one at war or embargoing) can be used:
 * the same lines his nation's freight may use. An embassy alone doesn't open the lines. No cooldown. Mounts, pets
 * and companions don't come along.
 *
 * <p>Fares: free on his own nation's lines; a leg into another nation's station or port costs coins from his purse
 * (inventory), {@link #RAIL_KM_PER_COIN} km a coin by rail, {@link #SEA_KM_PER_COIN} by sea, at least 1, paid into
 * that nation's treasury. Stepping off while still at the platform refunds the fare.
 */
public final class FastTravel {
    /** blocks from the station or port building a player may board */
    public static final double NEAR = 16;
    /** passenger speeds, blocks per real second (the line's speed factor applies to trains) */
    public static final double RAIL_SPEED = 40, SEA_SPEED = 24;
    /** seconds at each boarding, and to change between a town's station and its port */
    public static final double BOARDING_SECONDS = 4, TRANSFER_SECONDS = 15;
    /** combat: an enemy soldier this near, an enemy division this near (the front), or hurt this recently */
    public static final double SOLDIER_RANGE = 48, FRONT_RANGE = 256;
    public static final int HURT_TICKS = 200;
    public static final double RAIL_KM_PER_COIN = 100, SEA_KM_PER_COIN = 200;
    /** after arriving: protected this long; the destination's chunk ticket released this long after */
    public static final int GRACE_TICKS = 100;
    /** how long before the arrival the destination's chunks are sent for: on a longer ride nobody waits for them at the end */
    public static final int LOAD_WAIT_TICKS = 200;
    public static final String SAVE_KEY = "octocraft_trip";

    /** devtests: a time scale over the config's (NaN: the config's) */
    public static double testScale = Double.NaN;

    private static final ResourceLocation STATION = Octocraft.id("railway_station"), PORT = Octocraft.id("port");
    private static final TicketType<ChunkPos> TICKET = TicketType.create("octocraft_travel", Comparator.comparingLong(ChunkPos::toLong));

    public enum Mode { RAIL, SEA, MIXED }

    /** a station or port, where trains or ships stop ({@code stop}: in front of its door) */
    public record Terminal(TownRecord town, PlacedBuilding b, boolean port, BlockPos stop) {
        public String key() { return town.id() + ":" + b.id; }

        public String name() {
            String kind = port ? "port" : "station";
            return b.name.isEmpty() ? town.name() + " " + kind : b.name + " (" + town.name() + " " + kind + ")";
        }
    }

    /** one train or ship ride (or the walk between a town's station and port: {@code transfer}) */
    public record Leg(boolean sea, boolean transfer, Terminal from, Terminal to, long[] path, double length, double seconds) {}

    /** a whole journey; seconds unscaled */
    public record Journey(Terminal from, Terminal to, List<Leg> legs, double seconds, double length, Mode mode) {
        public double km() { return length / MapScale.blocksPerKm(); }
    }

    /** a stop on the way where a traveller may get off: at {@code tick} of the trip */
    record Stop(String key, String name, int tick) {}

    static final class Trip {
        final UUID player;
        final String fromName, destName, destKey;
        final Mode mode;
        final List<Stop> stops;                       // in order, the last is the destination
        final List<String> legs;                      // "rail"/"sea" per ride, for the screen
        final Map<UUID, Integer> fares;               // nation -> coins paid (refunded on stepping off at the platform)
        int total, elapsed, boardTicks;
        String targetKey, targetName;                 // the destination, or the stop the traveller gets off at
        double ox, oy, oz;
        float yaw, pitch;
        String earlyKey = "";
        // arrival
        ChunkPos ticket;
        /** the chunks sent for while still under way */
        ChunkPos early;
        int waiting;

        Trip(UUID player, String fromName, String destKey, String destName, Mode mode, List<Stop> stops, List<String> legs,
             Map<UUID, Integer> fares, int total, int boardTicks) {
            this.player = player;
            this.fromName = fromName;
            this.destKey = destKey;
            this.destName = destName;
            this.mode = mode;
            this.stops = stops;
            this.legs = legs;
            this.fares = fares;
            this.total = total;
            this.boardTicks = boardTicks;
            this.targetKey = destKey;
            this.targetName = destName;
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("from", fromName);
            t.putString("destKey", destKey);
            t.putString("dest", destName);
            t.putString("mode", mode.name());
            t.putString("targetKey", targetKey);
            t.putString("target", targetName);
            t.putInt("total", total);
            t.putInt("elapsed", elapsed);
            t.putInt("board", boardTicks);
            ListTag st = new ListTag();
            for (Stop s : stops) {
                CompoundTag c = new CompoundTag();
                c.putString("key", s.key);
                c.putString("name", s.name);
                c.putInt("tick", s.tick);
                st.add(c);
            }
            t.put("stops", st);
            t.putString("legs", String.join(",", legs));
            CompoundTag f = new CompoundTag();
            fares.forEach((k, v) -> f.putInt(k.toString(), v));
            t.put("fares", f);
            return t;
        }

        static Trip load(UUID player, CompoundTag t) {
            List<Stop> stops = new ArrayList<>();
            for (Tag x : t.getList("stops", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) x;
                stops.add(new Stop(c.getString("key"), c.getString("name"), c.getInt("tick")));
            }
            Map<UUID, Integer> fares = new LinkedHashMap<>();
            CompoundTag f = t.getCompound("fares");
            for (String k : f.getAllKeys()) {
                try { fares.put(UUID.fromString(k), f.getInt(k)); } catch (IllegalArgumentException ignored) {}
            }
            Mode mode;
            try { mode = Mode.valueOf(t.getString("mode")); } catch (IllegalArgumentException e) { mode = Mode.RAIL; }
            String legs = t.getString("legs");
            Trip trip = new Trip(player, t.getString("from"), t.getString("destKey"), t.getString("dest"), mode, stops,
                    legs.isEmpty() ? List.of() : List.of(legs.split(",")), fares, t.getInt("total"), t.getInt("board"));
            trip.targetKey = t.getString("targetKey");
            trip.targetName = t.getString("target");
            trip.elapsed = t.getInt("elapsed");
            return trip;
        }
    }

    private static final Map<UUID, Trip> TRIPS = new HashMap<>();
    /** players just set down: protected until this game time */
    private static final Map<UUID, Long> GRACE = new HashMap<>();
    /** destination tickets to release: {level, chunk, release game time} */
    private static final List<Object[]> RELEASE = new ArrayList<>();
    /** the terminal name last sent to each player as "near" ("" none) */
    private static final Map<UUID, String> NEAR_SENT = new HashMap<>();

    private FastTravel() {}

    // ============================================================================ config

    public static boolean enabled() {
        try { return OctoConfig.TRAVEL_ENABLED.get(); } catch (IllegalStateException e) { return true; }
    }

    public static double scale() {
        if (!Double.isNaN(testScale)) return testScale;
        try { return OctoConfig.TRAVEL_TIME_SCALE.get(); } catch (IllegalStateException e) { return 1; }
    }

    /** the longest a journey takes, in real seconds */
    public static double maxSeconds() {
        int s = 30;
        try { s = OctoConfig.TRAVEL_MAX_SECONDS.get(); } catch (IllegalStateException e) { /* no config yet */ }
        return s <= 0 ? Double.MAX_VALUE : s;
    }

    /** real seconds of a journey: scaled, at least one, never over {@link #maxSeconds} however far it is */
    public static double realSeconds(Journey j) { return Math.min(maxSeconds(), Math.max(1, j.seconds * scale())); }

    // ============================================================================ events

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, e -> tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer p) suspend(p);
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer p) resume(p);
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerRespawnEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer p) drop(p, "");
        });
        NeoForge.EVENT_BUS.addListener(LivingDeathEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer p && TRIPS.containsKey(p.getUUID())) drop(p, "");
        });
        NeoForge.EVENT_BUS.addListener(LivingIncomingDamageEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer p && safe(p)) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(LivingFallEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer p && safe(p)) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, e -> {
            TRIPS.clear();
            GRACE.clear();
            RELEASE.clear();
            NEAR_SENT.clear();
        });
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.RightClickBlock.class, FastTravel::rightClick);
    }

    /** travelling, or just set down */
    public static boolean safe(ServerPlayer p) {
        if (TRIPS.containsKey(p.getUUID())) return true;
        Long until = GRACE.get(p.getUUID());
        return until != null && p.serverLevel().getGameTime() < until;
    }

    public static boolean travelling(ServerPlayer p) { return TRIPS.containsKey(p.getUUID()); }

    /** sneak + right click with an empty hand on a station or port: the travel list */
    private static void rightClick(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || e.getHand() != InteractionHand.MAIN_HAND) return;
        if (!p.isShiftKeyDown() || !p.getMainHandItem().isEmpty() || !enabled()) return;
        Terminal t = terminalAt(p.server, e.getPos(), 1);
        if (t == null) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        sendOffer(p, null);
    }

    // ============================================================================ terminals

    private static boolean kind(PlacedBuilding b) { return b.type.equals(STATION) || b.type.equals(PORT); }

    /** every finished station and port of a nation the given one may trade with (null: of every nation) */
    public static List<Terminal> terminals(MinecraftServer server, UUID nation) {
        WorldSnapshot w = OctoWorldData.get(server).state;
        List<Terminal> out = new ArrayList<>();
        for (TownRecord t : new ArrayList<>(OctoWorld.get(server).towns())) {
            if (t.nation() == null || !t.dimension().equals(Level.OVERWORLD)) continue;
            if (nation != null && !w.trades(nation, t.nation())) continue;
            TownState st = TownData.get(server).state(t.id());
            for (PlacedBuilding b : st.buildings)
                if (b.complete && kind(b)) out.add(new Terminal(t, b, b.type.equals(PORT), LogisticsService.terminal(st, b)));
        }
        return out;
    }

    private static BoundingBox box(PlacedBuilding b) {
        var e = BuildingTypes.get(b.type);
        if (e.isEmpty()) return new BoundingBox(b.origin);
        return b.template(e.get()).box(b.origin, b.rotation);
    }

    private static double distance(BoundingBox box, double x, double y, double z) {
        double dx = Math.max(0, Math.max(box.minX() - x, x - (box.maxX() + 1)));
        double dz = Math.max(0, Math.max(box.minZ() - z, z - (box.maxZ() + 1)));
        double dy = Math.max(0, Math.max(box.minY() - 8 - y, y - (box.maxY() + 8)));
        return Math.max(Math.hypot(dx, dz), dy);
    }

    /** the finished station or port (of any nation) within {@code reach} blocks of pos, nearest first, or null */
    public static Terminal terminalAt(MinecraftServer server, BlockPos pos, double reach) {
        Terminal best = null;
        double bd = Double.MAX_VALUE;
        for (Terminal t : terminals(server, null)) {
            double d = distance(box(t.b), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            if (d <= reach && d < bd) { bd = d; best = t; }
        }
        return best;
    }

    /** the terminals the player may board at here: every usable one within {@link #NEAR} blocks */
    public static List<Terminal> origins(ServerPlayer p, UUID nation) {
        List<Terminal> out = new ArrayList<>();
        if (!p.level().dimension().equals(Level.OVERWORLD)) return out;
        for (Terminal t : terminals(p.server, nation))
            if (distance(box(t.b), p.getX(), p.getY(), p.getZ()) <= NEAR) out.add(t);
        return out;
    }

    // ============================================================================ rules

    /** why the player can't set out now (null: he can) */
    public static String refusal(ServerPlayer p) {
        if (!enabled()) return "Fast travel is turned off on this server.";
        WorldSnapshot w = OctoWorldData.get(p.server).state;
        Nation n = w.nationOf(p.getUUID());
        if (n == null) return "Only citizens of a nation can travel on the railways and shipping lines.";
        if (TRIPS.containsKey(p.getUUID())) return "You are already travelling.";
        if (p.isPassenger() || p.getVehicle() != null) return "Get out of the vehicle (or off the horse) first.";
        if (p.isSpectator() || !p.isAlive()) return "You can't travel now.";
        String danger = danger(p.server, w, n.id, p.getX(), p.getZ(), p);
        if (danger != null) return danger;
        if (origins(p, n.id).isEmpty())
            return "Stand at (within " + (int) NEAR + " blocks of) a finished railway station or port of your nation, an ally or a trade partner.";
        return null;
    }

    /** combat or the front at (x, z) for the nation (and, when given, the player hurt lately), else null */
    public static String danger(MinecraftServer server, WorldSnapshot w, UUID nation, double x, double z, ServerPlayer p) {
        if (p != null && p.getLastHurtByMob() != null && p.tickCount - p.getLastHurtByMobTimestamp() < HURT_TICKS)
            return "You are in a fight: no trains or ships until you've been left alone for a while.";
        for (var d : w.divisions)
            if (d.placed && w.fights(nation, d.nation) && Math.hypot(d.x - x, d.z - z) <= FRONT_RANGE) {
                Nation en = w.nations.get(d.nation);
                return "The front is too near: " + (en == null ? "an enemy" : en.name + "'s") + " " + d.name + " is "
                        + (int) Math.hypot(d.x - x, d.z - z) + " blocks away.";
            }
        if (p != null) {
            AABB area = p.getBoundingBox().inflate(SOLDIER_RANGE);
            for (var s : p.serverLevel().getEntitiesOfClass(dev.octocraft.war.SoldierEntity.class, area))
                if (s.isAlive() && s.nation() != null && w.fights(nation, s.nation()))
                    return "Enemy soldiers are near: you are in combat.";
        }
        return null;
    }

    // ============================================================================ planning

    private record State(int node, int via) {}          // via: 0 start, 1 rail, 2 sea, 3 transfer

    /**
     * the fastest journeys from the origins to every terminal reachable, with the allowed means ({@code rail},
     * {@code sea}); a rail leg is never followed by another (the train runs through), nor a sea leg by another
     */
    static Map<String, Journey> plan(MinecraftServer server, UUID nation, List<Terminal> origins, List<Terminal> all,
                                     boolean rail, boolean sea) {
        int n = all.size();
        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < n; i++) index.put(all.get(i).key(), i);
        double[][] dist = new double[n][4];
        for (double[] r : dist) Arrays.fill(r, Double.MAX_VALUE);
        Leg[][] prevLeg = new Leg[n][4];
        State[][] prev = new State[n][4];
        PriorityQueue<double[]> q = new PriorityQueue<>(Comparator.comparingDouble(a -> a[0]));
        for (Terminal o : origins) {
            Integer i = index.get(o.key());
            if (i == null) continue;
            dist[i][0] = 0;
            q.add(new double[] {0, i, 0});
        }
        Map<Long, Leg> memo = new HashMap<>();
        ServerLevel level = server.overworld();
        WorldSnapshot w = OctoWorldData.get(server).state;
        while (!q.isEmpty()) {
            double[] top = q.poll();
            int u = (int) top[1], via = (int) top[2];
            if (top[0] > dist[u][via]) continue;
            Terminal tu = all.get(u);
            for (int v = 0; v < n; v++) {
                if (v == u) continue;
                Terminal tv = all.get(v);
                Leg leg;
                int nvia;
                if (tu.town.id().equals(tv.town.id()) && tu.port != tv.port) {          // change between station and port
                    if (via == 3) continue;
                    if (!(rail && sea)) continue;
                    leg = new Leg(false, true, tu, tv, new long[] {pack(tu.stop), pack(tv.stop)},
                            Math.hypot(tv.stop.getX() - tu.stop.getX(), tv.stop.getZ() - tu.stop.getZ()), TRANSFER_SECONDS);
                    nvia = 3;
                } else if (!tu.port && !tv.port) {
                    if (!rail || via == 1) continue;
                    long key = (long) u * 100_003L + v;
                    leg = memo.containsKey(key) ? memo.get(key) : railLeg(server, nation, tu, tv);
                    memo.put(key, leg);
                    nvia = 1;
                } else if (tu.port && tv.port) {
                    if (!sea || via == 2) continue;
                    long key = (long) u * 100_003L + v;
                    leg = memo.containsKey(key) ? memo.get(key) : seaLeg(level, w, nation, tu, tv);
                    memo.put(key, leg);
                    nvia = 2;
                } else continue;
                if (leg == null) continue;
                double d = top[0] + leg.seconds;
                if (d < dist[v][nvia]) {
                    dist[v][nvia] = d;
                    prev[v][nvia] = new State(u, via);
                    prevLeg[v][nvia] = leg;
                    q.add(new double[] {d, v, nvia});
                }
            }
        }
        Map<String, Journey> out = new LinkedHashMap<>();
        for (int v = 0; v < n; v++) {
            int best = -1;
            for (int k = 1; k <= 2; k++) if (dist[v][k] != Double.MAX_VALUE && (best < 0 || dist[v][k] < dist[v][best])) best = k;
            if (best < 0) continue;
            List<Leg> legs = new ArrayList<>();
            State s = new State(v, best);
            Terminal from = null;
            while (s != null && s.via != 0) {
                Leg l = prevLeg[s.node][s.via];
                legs.add(0, l);
                from = l.from;
                s = prev[s.node][s.via];
            }
            if (legs.isEmpty() || from == null) continue;
            boolean anyRail = false, anySea = false;
            double len = 0;
            for (Leg l : legs) {
                if (l.transfer) continue;
                if (l.sea) anySea = true; else anyRail = true;
                len += l.length;
            }
            Mode mode = anyRail && anySea ? Mode.MIXED : anySea ? Mode.SEA : Mode.RAIL;
            out.put(all.get(v).key(), new Journey(from, all.get(v), legs, dist[v][best], len, mode));
        }
        return out;
    }

    private static Leg railLeg(MinecraftServer server, UUID nation, Terminal a, Terminal b) {
        Network net = LogisticsService.net(server, nation, true);
        if (net.isEmpty()) return null;
        Network.Path p = net.route(a.stop.getX(), a.stop.getZ(), b.stop.getX(), b.stop.getZ(), RAIL_SPEED,
                LogisticsService.RAIL_REACH, RAIL_SPEED * 0.3);
        if (p == null) return null;
        return new Leg(false, false, a, b, p.points(), p.length(), p.seconds() + BOARDING_SECONDS);
    }

    private static Leg seaLeg(ServerLevel level, WorldSnapshot w, UUID nation, Terminal a, Terminal b) {
        BlockPos qa = Harbour.quay(level, a.stop), qb = Harbour.quay(level, b.stop);
        if (qa == null || qb == null) return null;
        if (dev.octocraft.war.navy.Fleets.blockade(w, nation, qa, a.town.name()) != null
                || dev.octocraft.war.navy.Fleets.blockade(w, nation, qb, b.town.name()) != null) return null;
        long[] lane = Harbour.route(level, qa, qb);
        if (lane == null) return null;
        double len = SeaRoutes.length(lane);
        return new Leg(true, false, a, b, lane, len, len / SEA_SPEED + BOARDING_SECONDS);
    }

    private static long pack(BlockPos p) { return Route.pack(p.getX(), p.getZ()); }

    /** every journey on offer from where the player stands: per destination town and kind (rail, sea, mixed), the fastest */
    public static List<Journey> offers(ServerPlayer p) {
        WorldSnapshot w = OctoWorldData.get(p.server).state;
        Nation n = w.nationOf(p.getUUID());
        if (n == null) return List.of();
        List<Terminal> origins = origins(p, n.id);
        if (origins.isEmpty()) return List.of();
        List<Terminal> all = terminals(p.server, n.id);
        Map<String, Journey> best = new LinkedHashMap<>();
        java.util.Set<UUID> here = new java.util.HashSet<>();
        for (Terminal o : origins) here.add(o.town.id());
        for (int pass = 0; pass < 3; pass++) {
            Map<String, Journey> got = plan(p.server, n.id, origins, all, pass != 1, pass != 0);
            for (Journey j : got.values()) {
                if (here.contains(j.to.town.id())) continue;
                if (pass == 2 && j.mode != Mode.MIXED) continue;
                if (pass < 2 && j.mode == Mode.MIXED) continue;
                String k = j.to.town.id() + "|" + j.mode;
                Journey had = best.get(k);
                if (had == null || j.seconds < had.seconds) best.put(k, j);
            }
        }
        // a mixed journey slower than a plain one to the same town isn't worth offering
        best.values().removeIf(j -> j.mode == Mode.MIXED && (faster(best, j, Mode.RAIL) || faster(best, j, Mode.SEA)));
        List<Journey> out = new ArrayList<>(best.values());
        out.sort(Comparator.comparingDouble(Journey::seconds));
        return out;
    }

    private static boolean faster(Map<String, Journey> best, Journey j, Mode m) {
        Journey o = best.get(j.to.town.id() + "|" + m);
        return o != null && o.seconds <= j.seconds;
    }

    /** coins per nation the journey costs the player (own nation's legs free) */
    public static Map<UUID, Integer> fares(Journey j, UUID nation) {
        Map<UUID, Integer> out = new LinkedHashMap<>();
        for (Leg l : j.legs) {
            if (l.transfer || nation.equals(l.to.town.nation())) continue;
            double km = l.length / MapScale.blocksPerKm();
            int coins = Math.max(1, (int) Math.round(km / (l.sea ? SEA_KM_PER_COIN : RAIL_KM_PER_COIN)));
            out.merge(l.to.town.nation(), coins, Integer::sum);
        }
        return out;
    }

    public static int fare(Journey j, UUID nation) { return fares(j, nation).values().stream().mapToInt(Integer::intValue).sum(); }

    /** the journey in the period's terms: about how long the real trip would take (trains 40 km/h, steamers 15 km/h) */
    public static String eraTime(Journey j) {
        double hours = 0;
        for (Leg l : j.legs) {
            double km = l.length / MapScale.blocksPerKm();
            hours += l.transfer ? 2 : km / (l.sea ? 15 : 40);
        }
        if (hours < 1.5) return "about an hour";
        if (hours < 36) return "about " + Math.round(hours) + " hours";
        return "about " + Math.round(hours / 24) + " days";
    }

    // ============================================================================ the offer (to the screen)

    /** sends the player the journeys on offer here (or why there are none); {@code focus}: a town to show first */
    public static void sendOffer(ServerPlayer p, String focus) {
        CompoundTag t = new CompoundTag();
        t.putString("focus", focus == null ? "" : focus);
        String why = refusal(p);
        WorldSnapshot w = OctoWorldData.get(p.server).state;
        Nation n = w.nationOf(p.getUUID());
        if (why != null) t.putString("error", why);
        else {
            List<Terminal> origins = origins(p, n.id);
            StringBuilder from = new StringBuilder();
            for (Terminal o : origins) from.append(from.isEmpty() ? "" : " · ").append(o.name());
            t.putString("from", from.toString());
            ListTag list = new ListTag();
            java.util.Set<UUID> reached = new java.util.HashSet<>();
            for (Journey j : offers(p)) {
                reached.add(j.to.town.id());
                CompoundTag o = new CompoundTag();
                o.putString("town", j.to.town.id().toString());
                o.putString("townName", j.to.town.name());
                Nation tn = w.nations.get(j.to.town.nation());
                o.putString("nation", tn == null ? "" : tn.name);
                o.putBoolean("own", n.id.equals(j.to.town.nation()));
                o.putString("dest", j.to.name());
                o.putString("mode", j.mode.name());
                o.putDouble("km", j.km());
                o.putDouble("secs", realSeconds(j));
                o.putString("era", eraTime(j));
                o.putInt("fare", fare(j, n.id));
                String front = danger(p.server, w, n.id, j.to.stop.getX(), j.to.stop.getZ(), null);
                if (front != null) o.putString("blocked", "The destination is at the front. " + front);
                ListTag legs = new ListTag();
                for (Leg l : j.legs) {
                    if (l.transfer) continue;
                    CompoundTag lt = new CompoundTag();
                    lt.putBoolean("sea", l.sea);
                    lt.putString("from", l.from.name());
                    lt.putString("to", l.to.name());
                    lt.putDouble("km", l.length / MapScale.blocksPerKm());
                    lt.put("pts", new LongArrayTag(thin(l.path, 96)));
                    legs.add(lt);
                }
                o.put("legs", legs);
                list.add(o);
            }
            t.put("options", list);
            ListTag none = new ListTag();                 // own towns with a station or port that can't be reached from here
            java.util.Set<UUID> listed = new java.util.HashSet<>();
            for (Terminal o : origins) listed.add(o.town.id());
            for (Terminal x : terminals(p.server, n.id)) {
                if (!n.id.equals(x.town.nation()) || reached.contains(x.town.id()) || !listed.add(x.town.id())) continue;
                CompoundTag c = new CompoundTag();
                c.putString("town", x.town.id().toString());
                c.putString("townName", x.town.name());
                c.putString("why", "Not connected to here by rail or sea");
                none.add(c);
            }
            t.put("unreachable", none);
        }
        PacketDistributor.sendToPlayer(p, new TravelPayload(TravelPayload.OFFER, t));
    }

    private static long[] thin(long[] pts, int max) {
        if (pts.length <= max) return pts;
        long[] out = new long[max];
        for (int i = 0; i < max; i++) out[i] = pts[(int) Math.round(i * (pts.length - 1) / (double) (max - 1))];
        return out;
    }

    // ============================================================================ setting out

    /** client requests: {@link TravelPayload} ops */
    public static void handle(ServerPlayer p, int op, String arg) {
        switch (op) {
            case TravelPayload.LIST -> sendOffer(p, arg);
            case TravelPayload.GO -> {
                int bar = arg.indexOf('|');
                String err = bar < 0 ? "Pick a journey." : go(p, arg.substring(0, bar), arg.substring(bar + 1));
                if (err != null) {
                    p.displayClientMessage(Component.literal(err), false);
                    sendOffer(p, bar < 0 ? "" : arg.substring(0, bar));
                }
            }
            case TravelPayload.CANCEL -> {
                String msg = getOff(p);
                if (msg != null) p.displayClientMessage(Component.literal(msg), false);
            }
            default -> {}
        }
    }

    /** sets out for {@code town} by {@code mode} (RAIL, SEA, MIXED); null when under way, else why not */
    public static String go(ServerPlayer p, String town, String mode) {
        String why = refusal(p);
        if (why != null) return why;
        WorldSnapshot w = OctoWorldData.get(p.server).state;
        Nation n = w.nationOf(p.getUUID());
        Journey j = null;
        for (Journey o : offers(p))
            if (o.to.town.id().toString().equals(town) && o.mode.name().equals(mode)) { j = o; break; }
        if (j == null) {
            var t = parse(town) == null ? null : OctoWorld.get(p.server).town(parse(town)).orElse(null);
            if (t != null && t.nation() != null && !w.trades(n.id, t.nation()))
                return "You can't travel into " + t.name() + ": its stations and ports are closed to your nation.";
            return (t == null ? "That place" : t.name()) + " can't be reached from here by "
                    + (mode.equals("SEA") ? "sea" : mode.equals("MIXED") ? "rail and sea" : "rail") + ".";
        }
        String front = danger(p.server, w, n.id, j.to.stop.getX(), j.to.stop.getZ(), null);
        if (front != null) return "The destination is at the front. " + front;
        Map<UUID, Integer> fares = fares(j, n.id);
        int coins = fares.values().stream().mapToInt(Integer::intValue).sum();
        if (coins > 0 && p.getInventory().countItem(ModItems.COIN.get()) < coins)
            return "The fare is " + coins + " coin" + (coins == 1 ? "" : "s") + "; you carry " + p.getInventory().countItem(ModItems.COIN.get()) + ".";
        if (coins > 0) {
            p.getInventory().clearOrCountMatchingItems(s -> s.is(ModItems.COIN.get()), coins, p.inventoryMenu.getCraftSlots());
            fares.forEach((nation, c) -> {
                Nation to = w.nations.get(nation);
                if (to != null) to.treasury += c;
            });
            OctoWorldData.get(p.server).setDirty();
        }
        start(p, j, fares);
        return null;
    }

    private static UUID parse(String s) {
        try { return UUID.fromString(s); } catch (IllegalArgumentException e) { return null; }
    }

    private static void start(ServerPlayer p, Journey j, Map<UUID, Integer> fares) {
        double scale = j.seconds <= 0 ? 1 : realSeconds(j) / j.seconds;
        List<Stop> stops = new ArrayList<>();
        List<String> legs = new ArrayList<>();
        List<Terminal> all = terminals(p.server, OctoWorldData.get(p.server).state.nationOf(p.getUUID()).id);
        double at = 0;
        for (Leg l : j.legs) {
            double ticks = l.seconds * scale * 20;
            if (!l.transfer) {
                legs.add(l.sea ? "sea" : "rail");
                // stations (ports) the line passes on the way, where a traveller can get off early
                double run = (l.seconds - BOARDING_SECONDS) * scale * 20, board = BOARDING_SECONDS * scale * 20;
                List<double[]> passed = new ArrayList<>();
                for (int i = 0; i < all.size(); i++) {
                    Terminal t = all.get(i);
                    if (t.port != l.sea || t.key().equals(l.from.key()) || t.key().equals(l.to.key())) continue;
                    double f = along(l.path, t.stop, l.sea ? 64 : LogisticsService.RAIL_REACH + 8);
                    if (f > 0.02 && f < 0.98) passed.add(new double[] {f, i});
                }
                passed.sort(Comparator.comparingDouble(x -> x[0]));
                for (double[] x : passed) {
                    Terminal t = all.get((int) x[1]);
                    stops.add(new Stop(t.key(), t.name(), (int) Math.round(at + board + run * x[0])));
                }
            }
            at += ticks;
            stops.add(new Stop(l.to.key(), l.to.name(), (int) Math.round(at)));
        }
        int total = Math.max(20, (int) Math.round(at));
        stops.set(stops.size() - 1, new Stop(j.to.key(), j.to.name(), total));
        Trip trip = new Trip(p.getUUID(), j.from.name(), j.to.key(), j.to.name(), j.mode, stops, legs, fares, total,
                (int) Math.round(BOARDING_SECONDS * scale * 20));
        trip.ox = p.getX();
        trip.oy = p.getY();
        trip.oz = p.getZ();
        trip.yaw = p.getYRot();
        trip.pitch = p.getXRot();
        TRIPS.put(p.getUUID(), trip);
        p.getPersistentData().put(SAVE_KEY, trip.save());
        p.displayClientMessage(Component.literal((j.mode == Mode.SEA ? "Aboard for " : j.mode == Mode.MIXED ? "Under way to " : "All aboard for ")
                + j.to.name() + ": " + Math.round(total / 20.0) + " s."), true);
        status(p, trip);
    }

    /** how far along the path (0..1) the point lies, if within {@code reach} of it; else -1 */
    private static double along(long[] pts, BlockPos p, double reach) {
        double total = 0, best = Double.MAX_VALUE, bestAt = -1;
        for (int i = 1; i < pts.length; i++) {
            double ax = Route.x(pts[i - 1]), az = Route.z(pts[i - 1]), bx = Route.x(pts[i]), bz = Route.z(pts[i]);
            double dx = bx - ax, dz = bz - az, l2 = dx * dx + dz * dz, l = Math.sqrt(l2);
            double t = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((p.getX() - ax) * dx + (p.getZ() - az) * dz) / l2));
            double d = Math.hypot(ax + t * dx - p.getX(), az + t * dz - p.getZ());
            if (d < best) { best = d; bestAt = total + t * l; }
            total += l;
        }
        return best <= reach && total > 0 ? bestAt / total : -1;
    }

    /** get off at the next stop (or, still at the platform, don't go at all: fare back); a message, or null */
    public static String getOff(ServerPlayer p) {
        Trip t = TRIPS.get(p.getUUID());
        if (t == null) return null;
        if (t.ticket != null) return "Arriving at " + t.targetName + ".";
        if (t.elapsed < t.boardTicks) {
            int back = 0;
            WorldSnapshot w = OctoWorldData.get(p.server).state;
            for (var e : t.fares.entrySet()) {
                Nation to = w.nations.get(e.getKey());
                if (to != null) to.treasury -= e.getValue();
                back += e.getValue();
            }
            if (back > 0) {
                ItemStack coins = new ItemStack(ModItems.COIN.get(), back);
                if (!p.getInventory().add(coins)) p.drop(coins, false);
            }
            drop(p, "You step off before it leaves" + (back > 0 ? "; your " + back + " coin fare is returned." : "."));
            return null;
        }
        for (Stop s : t.stops)
            if (s.tick > t.elapsed + 10 && s.tick < t.total) {
                t.total = s.tick;
                t.targetKey = s.key;
                t.targetName = s.name;
                status(p, t);
                return "You'll get off at " + s.name + ".";
            }
        return "No stop before " + t.targetName + ".";
    }

    // ============================================================================ under way

    private static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        for (Iterator<Object[]> it = RELEASE.iterator(); it.hasNext(); ) {
            Object[] r = it.next();
            if (now < (long) r[2]) continue;
            ((ServerLevel) r[0]).getChunkSource().removeRegionTicket(TICKET, (ChunkPos) r[1], 2, (ChunkPos) r[1]);
            it.remove();
        }
        GRACE.values().removeIf(until -> until < now);
        for (UUID id : List.copyOf(TRIPS.keySet())) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            Trip t = TRIPS.get(id);
            if (p == null) { TRIPS.remove(id); continue; }
            hold(p, t);
            t.elapsed++;
            if (t.elapsed % 20 == 0) {
                p.getPersistentData().put(SAVE_KEY, t.save());
                status(p, t);
            }
            if (t.elapsed >= t.total) arrive(p, t);
            else if (t.total - t.elapsed <= LOAD_WAIT_TICKS && t.elapsed >= t.boardTicks) sendFor(p, t);
        }
        if (server.getTickCount() % 20 == 0) near(server);
    }

    /** the body stays where it boarded: no falling, no drifting, no being pushed off the platform */
    private static void hold(ServerPlayer p, Trip t) {
        p.fallDistance = 0;
        p.setDeltaMovement(Vec3.ZERO);
        if (p.distanceToSqr(t.ox, t.oy, t.oz) > 0.25) p.connection.teleport(t.ox, t.oy, t.oz, p.getYRot(), p.getXRot());
    }

    private static Terminal find(MinecraftServer server, String key) {
        for (Terminal t : terminals(server, null)) if (t.key().equals(key)) return t;
        return null;
    }

    /** has the chunks at the next stop of this traveller loaded on the way */
    private static void sendFor(ServerPlayer p, Trip t) {
        t.waiting++;
        if (t.early != null && t.earlyKey.equals(t.targetKey)) return;
        letGo(p, t);
        t.waiting = 0;
        Terminal dest = find(p.server, t.targetKey);
        if (dest == null) return;
        t.early = new ChunkPos(dest.stop);
        t.earlyKey = t.targetKey;
        p.server.overworld().getChunkSource().addRegionTicket(TICKET, t.early, 2, t.early);
    }

    /** gives up the chunks sent for on the way */
    private static void letGo(ServerPlayer p, Trip t) {
        if (t.early != null) p.server.overworld().getChunkSource().removeRegionTicket(TICKET, t.early, 2, t.early);
        t.early = null;
    }

    private static void arrive(ServerPlayer p, Trip t) {
        ServerLevel level = p.server.overworld();
        Terminal dest = find(p.server, t.targetKey);
        WorldSnapshot w = OctoWorldData.get(p.server).state;
        Nation n = w.nationOf(p.getUUID());
        if (dest == null || n == null || !w.trades(n.id, dest.town.nation())) {
            drop(p, "The line to " + t.targetName + " is closed: you are still at " + t.fromName + ".");
            return;
        }
        ChunkPos c = new ChunkPos(dest.stop);
        if (t.ticket == null) {                       // first the chunks there, then the traveller
            t.ticket = c;
            if (!t.earlyKey.equals(t.targetKey)) t.waiting = 0;
            letGo(p, t);                                 // first: the arrival's own ticket is the same one
            level.getChunkSource().addRegionTicket(TICKET, c, 2, c);
            status(p, t);
        }
        t.waiting++;
        boolean ready = true;
        for (int dx = -1; dx <= 1 && ready; dx++)
            for (int dz = -1; dz <= 1; dz++)
                if (level.getChunkSource().getChunkNow(c.x + dx, c.z + dz) == null) { ready = false; break; }
        if (!ready && t.waiting < LOAD_WAIT_TICKS) return;
        if (!ready) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) level.getChunk(c.x + dx, c.z + dz);
        BlockPos at = stand(level, dest.stop);
        TRIPS.remove(p.getUUID());
        p.getPersistentData().remove(SAVE_KEY);
        GRACE.put(p.getUUID(), level.getGameTime() + GRACE_TICKS);
        RELEASE.add(new Object[] {level, c, level.getGameTime() + GRACE_TICKS});
        p.stopRiding();
        p.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, t.yaw, t.pitch);
        p.fallDistance = 0;
        p.setDeltaMovement(Vec3.ZERO);
        p.displayClientMessage(Component.literal("Arrived at " + dest.name() + "."), true);
        PacketDistributor.sendToPlayer(p, new TravelPayload(TravelPayload.STATUS, new CompoundTag()));
    }

    /** firm dry ground with room to stand, nearest the spot (chunks loaded) */
    public static BlockPos stand(ServerLevel level, BlockPos spot) {
        for (int r = 0; r <= 8; r++)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int x = spot.getX() + dx, z = spot.getZ() + dz;
                    int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                    BlockPos feet = new BlockPos(x, y, z), below = feet.below();
                    var ground = level.getBlockState(below);
                    if (!ground.getFluidState().isEmpty() || ground.getCollisionShape(level, below).isEmpty()) continue;
                    if (!level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()) continue;
                    if (!level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()) continue;
                    if (!level.getFluidState(feet).isEmpty()) continue;
                    return feet;
                }
        return new BlockPos(spot.getX(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spot.getX(), spot.getZ()), spot.getZ());
    }

    /** ends the trip where the traveller is (the platform he boarded at) */
    private static void drop(ServerPlayer p, String msg) {
        Trip t = TRIPS.remove(p.getUUID());
        p.getPersistentData().remove(SAVE_KEY);
        if (t != null) letGo(p, t);
        if (t != null && t.ticket != null) p.server.overworld().getChunkSource().removeRegionTicket(TICKET, t.ticket, 2, t.ticket);
        if (t == null) return;
        GRACE.put(p.getUUID(), p.serverLevel().getGameTime() + 40);
        if (!msg.isEmpty()) p.displayClientMessage(Component.literal(msg), false);
        PacketDistributor.sendToPlayer(p, new TravelPayload(TravelPayload.STATUS, new CompoundTag()));
    }

    /** logout (or server stop): the trip goes into the player's saved data; it carries on at the next login */
    public static void suspend(ServerPlayer p) {
        Trip t = TRIPS.remove(p.getUUID());
        NEAR_SENT.remove(p.getUUID());
        if (t == null) return;
        letGo(p, t);
        if (t.ticket != null) {
            p.server.overworld().getChunkSource().removeRegionTicket(TICKET, t.ticket, 2, t.ticket);
            t.ticket = null;
            t.waiting = 0;
        }
        p.getPersistentData().put(SAVE_KEY, t.save());
    }

    /** login: a trip under way when he left carries on from where it was (his body is still on the platform) */
    public static void resume(ServerPlayer p) {
        CompoundTag d = p.getPersistentData();
        if (!d.contains(SAVE_KEY, Tag.TAG_COMPOUND)) return;
        Trip t = Trip.load(p.getUUID(), d.getCompound(SAVE_KEY));
        t.ox = p.getX();
        t.oy = p.getY();
        t.oz = p.getZ();
        t.yaw = p.getYRot();
        t.pitch = p.getXRot();
        TRIPS.put(p.getUUID(), t);
        status(p, t);
    }

    /** the progress screen's state (an empty tag: the trip is over) */
    private static void status(ServerPlayer p, Trip t) {
        CompoundTag c = new CompoundTag();
        c.putString("from", t.fromName);
        c.putString("to", t.targetName);
        c.putString("dest", t.destName);
        c.putString("mode", t.mode.name());
        c.putInt("total", t.total);
        c.putInt("elapsed", t.elapsed);
        c.putInt("board", t.boardTicks);
        c.putBoolean("arriving", t.ticket != null);
        c.putString("legs", String.join(",", t.legs));
        String next = "";
        for (Stop s : t.stops) if (s.tick > t.elapsed + 10 && s.tick < t.total) { next = s.name; break; }
        c.putString("next", next);
        PacketDistributor.sendToPlayer(p, new TravelPayload(TravelPayload.STATUS, c));
    }

    /** tells each player (on change) which station or port he stands at, for the map's "Travel here" entries */
    private static void near(MinecraftServer server) {
        WorldSnapshot w = OctoWorldData.get(server).state;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Nation n = w.nationOf(p.getUUID());
            String name = "";
            if (n != null && enabled() && !TRIPS.containsKey(p.getUUID())) {
                StringBuilder b = new StringBuilder();
                for (Terminal t : origins(p, n.id)) b.append(b.isEmpty() ? "" : " · ").append(t.name());
                name = b.toString();
            }
            if (name.equals(NEAR_SENT.get(p.getUUID()))) continue;
            NEAR_SENT.put(p.getUUID(), name);
            CompoundTag c = new CompoundTag();
            c.putString("at", name);
            PacketDistributor.sendToPlayer(p, new TravelPayload(TravelPayload.NEAR, c));
        }
    }

    // ============================================================================ tests

    /** devtests: the trip's {total, elapsed} ticks, or null */
    public static int[] progress(ServerPlayer p) {
        Trip t = TRIPS.get(p.getUUID());
        return t == null ? null : new int[] {t.total, t.elapsed};
    }

    /** /octocraft travel: the list on screen */
    public static void registerCommand(com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack> d) {
        d.register(net.minecraft.commands.Commands.literal("octocraft").then(net.minecraft.commands.Commands.literal("travel")
                .executes(c -> {
                    sendOffer(c.getSource().getPlayerOrException(), "");
                    return 1;
                })));
    }
}
