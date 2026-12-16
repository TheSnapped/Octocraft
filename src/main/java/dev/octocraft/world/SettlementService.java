package dev.octocraft.world;

import dev.octocraft.OctoConfig;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.Defs;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
import dev.octocraft.world.law.LawService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The nation side of towns: who owns them, the capital, and founding new settlements.
 * <ul>
 *   <li>Towns belong to nations ({@link TownRecord#nation()} is the nation id); every member of the nation manages
 *       them, only the leader founds settlements and moves the capital.</li>
 *   <li>A nation's first town is its <b>capital</b>: founded on the spot, starting one level up (Town). No capital,
 *       no political power. Moving the capital costs political power and takes days.</li>
 *   <li>Later settlements are founded by a <b>settler convoy</b>: settlers and building supplies leave the nearest
 *       of the nation's towns that can spare them and travel to the site; the town hall goes up when they arrive.</li>
 *   <li>Settlements are founded in the nation's own territory or on unclaimed land (a colony); a town's land
 *       becomes the nation's territory and can't be released while the town stands.</li>
 * </ul>
 */
public final class SettlementService {
    /** PLACEHOLDER convoy speed until real vehicles drive the roads (1 block = 1 km at 1:1000) */
    public static final double CONVOY_BLOCKS_PER_SECOND = 3.2;
    public static final int MIN_TRAVEL_SECONDS = 30;
    /** people who leave the source town with a convoy, and the fewest the town must keep */
    public static final int SETTLERS = 8;
    public static final int MIN_LEFT_BEHIND = 4;
    /** building supplies a convoy carries (supply id -> units) */
    public static final Map<String, Integer> CONVOY_SUPPLIES = new TreeMap<>(Map.of("wood", 40, "stone", 30, "food", 40));    // provisions for the settlers
    public static final double MOVE_CAPITAL_PP = 50;
    public static final int MOVE_CAPITAL_DAYS = 3;

    public enum Op { MOVE_CAPITAL, CANCEL_MOVE, DISBAND_TOWN, DISBAND_NATION, SEND_SETTLERS,
        MOVE_BONDED }                 // town = "from|to|people": bonded workers between two of the nation's towns (BondedTrade)

    private SettlementService() {}

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, e -> tick(e.getServer()));
        OctoWorld.landChanged = SettlementService::townLand;
    }

    // ---- ownership -------------------------------------------------------------------------------------
    /** the id towns are owned under for this player: their nation's id, or their own id if they have none */
    public static UUID ownerId(MinecraftServer server, UUID player) {
        Nation n = OctoWorldData.get(server).state.nationOf(player);
        return n != null ? n.id : player;
    }

    /** true if the player belongs to the nation that owns the town (or owns it personally, from before nations) */
    public static boolean manages(MinecraftServer server, UUID player, TownRecord town) {
        UUID owner = town.nation();
        if (owner == null) return false;
        if (owner.equals(player)) return true;
        Nation n = OctoWorldData.get(server).state.nationOf(player);
        return n != null && owner.equals(n.id);
    }

    public static List<TownRecord> townsOfNation(MinecraftServer server, UUID nation) {
        List<TownRecord> out = new ArrayList<>();
        for (TownRecord t : OctoWorld.get(server).towns()) if (nation.equals(t.nation())) out.add(t);
        return out;
    }

    // ---- founding --------------------------------------------------------------------------------------
    /**
     * The Town Charter's "found here": the capital if the nation has no town yet, otherwise a settler convoy.
     * Returns an error, or null when done (the player has been told what happened).
     */
    public static Component found(ServerPlayer p, ServerLevel level, BlockPos ground, Direction front, String name, String style) {
        MinecraftServer server = p.server;
        OctoWorldData data = OctoWorldData.get(server);
        WorldSnapshot s = data.state;
        Nation n = s.nationOf(p.getUUID());
        if (n == null) {
            if (OctoConfig.TOWNS_NEED_NATION.get()) return Component.translatable("msg.octocraft.town.need_nation");
            var r = TownService.placeTown(level, ground, front, name, style, p.getUUID());
            if (r.error() != null) return r.error();
            p.displayClientMessage(Component.translatable("msg.octocraft.town.founded", name), false);
            return null;
        }
        if (!n.may(p.getUUID(), dev.octocraft.world.Council.Power.TOWNS)) return Component.translatable("msg.octocraft.town.leader_only");
        if (level.dimension() != Level.OVERWORLD) return Component.translatable("msg.octocraft.overworld_only");
        String st = styleFor(n, style);
        boolean capital = townsOfNation(server, n.id).isEmpty();
        Component bad = checkSite(server, level, s, n, ground, capital ? SettlementTier.TOWN : SettlementTier.SETTLEMENT, null);
        if (bad != null) return bad;

        if (capital) {
            var r = TownService.placeTown(level, ground, front, name, st, n.id);
            if (r.error() != null) return r.error();
            n.capital = r.town().id();
            OctoWorld.get(server).setTier(server, r.town(), SettlementTier.TOWN);
            // the founders' own provisions: enough bread to see them through until they forage or farm
            TownData.get(server).state(r.town().id()).stockpile.merge("minecraft:bread", 60, Integer::sum);
            changed(server);
            DiploBroadcast.all(server, Component.translatable("msg.octocraft.town.capital_founded", n.name, name));
            return null;
        }

        // settler convoy from the nearest town that can spare people and supplies (and, over the sea, has a port)
        List<TownRecord> sources = new ArrayList<>();
        String lacking = null;
        double best = Double.MAX_VALUE;
        for (TownRecord t : townsOfNation(server, n.id)) {
            String why = cannotSend(server, t, SETTLERS);
            double d = t.centre().distSqr(ground);
            if (why != null) {
                if (lacking == null || d < best) { lacking = t.name() + ": " + why; best = d; }
                continue;
            }
            sources.add(t);
        }
        if (sources.isEmpty()) return Component.translatable("msg.octocraft.town.no_source", lacking == null ? "-" : lacking);
        sources.sort(java.util.Comparator.comparingDouble(t -> t.centre().distSqr(ground)));
        Object first = null;
        for (TownRecord source : sources) {
            Object way = way(level, source, ground);
            if (way instanceof Way w) return dispatch(server, s, n, source, SETTLERS, ground, front, st, name, w);
            if (first == null) first = way;
        }
        return (Component) first;
    }

    // ---- settlers ----------------------------------------------------------------------------------
    /** blocks a second for settlers aboard ship (a clipper's pace; placeholder like the overland speed) */
    public static final double SHIP_BLOCKS_PER_SECOND = 6.0;
    /** the fewest settlers that can found a settlement */
    public static final int MIN_SETTLERS = 4;
    private static final ResourceLocation PORT = dev.octocraft.Octocraft.id("port");

    /** how settlers get from a town to a site: the points (Route.pack), the sea voyage's first and last, or straight overland */
    record Way(long[] path, int seaFrom, int seaTo) {
        boolean bySea() { return seaFrom >= 0; }
    }

    /** building supplies a convoy of this many settlers takes along (supply id -> units): the standard load per 8 people */
    public static Map<String, Integer> supplies(int settlers) {
        Map<String, Integer> out = new TreeMap<>();
        CONVOY_SUPPLIES.forEach((k, v) -> out.put(k, (int) Math.ceil(v * settlers / (double) SETTLERS)));
        return out;
    }

    /** the same for a nation's convoy: a landmark can make them cheaper (world/Landmarks SETTLER_COST) */
    public static Map<String, Integer> supplies(int settlers, @javax.annotation.Nullable Nation n) {
        double share = Math.max(0, 1 - Landmarks.value(n, Landmarks.SETTLER_COST));
        Map<String, Integer> out = new TreeMap<>();
        supplies(settlers).forEach((k, v) -> out.put(k, (int) Math.ceil(v * share)));
        return out;
    }

    /**
     * the way settlers take from {@code source} to {@code site}: overland in a straight line when that crosses no open
     * sea; otherwise aboard ship from the town's port along a sea lane to the coast nearest the site, then overland.
     * Where the line only clips a sea they could walk round, they go overland if that is quicker or no ship can take them.
     * A {@link Way}, or the reason there is none (a Component).
     */
    static Object way(ServerLevel level, TownRecord source, BlockPos site) {
        BlockPos a = source.centre();
        double len = Math.hypot(site.getX() - a.getX(), site.getZ() - a.getZ());
        int steps = Math.max(1, (int) Math.ceil(len / 8));
        // the sea point nearest the site along the straight line (where the ship puts them ashore)
        SeaChart chart = NavMask.at(a.getX(), a.getZ()) == null ? null : NavMask.at(site.getX(), site.getZ());
        if (chart != null) {
            int wet = 0;
            for (int i = 0; i <= steps; i++)
                if (chart.basin((int) Math.floor(a.getX() + (site.getX() - a.getX()) * i / (double) steps) >> 4,
                        (int) Math.floor(a.getZ() + (site.getZ() - a.getZ()) * i / (double) steps) >> 4) > 0) wet++;
            Way walk = new Way(new long[] {Route.pack(a.getX(), a.getZ()), Route.pack(site.getX(), site.getZ())}, -1, -1);
            if (wet == 0) return walk;
            Object ship = voyage(level, source, site, chart, steps, 0);
            if (wet * 4 <= steps && (!(ship instanceof Way s) || SettlerConvoy.seconds(s.path(), s.seaFrom(), s.seaTo()) > len / CONVOY_BLOCKS_PER_SECOND)
                    && chart.overland(new int[] {a.getX() >> 4, a.getZ() >> 4}, new int[] {site.getX() >> 4, site.getZ() >> 4})) return walk;
            return ship;
        }
        int landing = -1;
        for (int i = steps; i >= 0; i--) {
            int x = (int) Math.round(a.getX() + (site.getX() - a.getX()) * i / (double) steps), z = (int) Math.round(a.getZ() + (site.getZ() - a.getZ()) * i / (double) steps);
            if (Seas.isOpenSea(level, x >> 4, z >> 4)) { landing = i; break; }
        }
        if (landing < 0) return new Way(new long[] {Route.pack(a.getX(), a.getZ()), Route.pack(site.getX(), site.getZ())}, -1, -1);
        return voyage(level, source, site, null, steps, landing);
    }

    /** the way by ship: from the first of the town's ports with a way out, to the last of its sea on the line to the site */
    private static Object voyage(ServerLevel level, TownRecord source, BlockPos site, SeaChart chart, int steps, int landing) {
        BlockPos a = source.centre();
        int lx = (int) Math.round(a.getX() + (site.getX() - a.getX()) * landing / (double) steps);
        int lz = (int) Math.round(a.getZ() + (site.getZ() - a.getZ()) * landing / (double) steps);
        TownState st = TownData.get(level.getServer()).state(source.id());
        List<dev.octocraft.town.PlacedBuilding> ports = dev.octocraft.logistics.LogisticsService.terminals(source, st, PORT);
        if (ports.isEmpty()) return Component.translatable("msg.octocraft.town.need_port", source.name());
        BlockPos quay = null;
        for (var p : ports) {
            quay = dev.octocraft.logistics.Harbour.quay(level, dev.octocraft.logistics.LogisticsService.terminal(st, p));
            if (quay != null) break;
        }
        if (quay == null) return Component.translatable("msg.octocraft.town.port_shallow", source.name());
        long[] channel = dev.octocraft.logistics.Harbour.channel(level, quay);
        if (channel == null) return Component.translatable("msg.octocraft.town.port_shallow", source.name());
        long end = channel[channel.length - 1];
        if (chart != null) {
            int[] out = chart.nearest(Route.x(end) >> 4, Route.z(end) >> 4, 16, 0);
            int sea = out == null ? 0 : chart.basin(out[0], out[1]);
            if (sea == 0) return Component.translatable("msg.octocraft.town.port_shallow", source.name());
            landing = -1;
            for (int i = steps; i >= 0 && landing < 0; i--) {
                lx = (int) Math.floor(a.getX() + (site.getX() - a.getX()) * i / (double) steps);
                lz = (int) Math.floor(a.getZ() + (site.getZ() - a.getZ()) * i / (double) steps);
                if (chart.basin(lx >> 4, lz >> 4) == sea) landing = i;
            }
            if (landing < 0) return Component.translatable("msg.octocraft.town.no_sea_route", source.name());
        }
        long[] lane = dev.octocraft.logistics.SeaRoutes.lane(Route.x(end), Route.z(end), lx, lz);
        if (lane == null) return Component.translatable("msg.octocraft.town.no_sea_route", source.name());
        List<Long> pts = new ArrayList<>();
        pts.add(Route.pack(a.getX(), a.getZ()));
        int seaFrom = pts.size();
        for (long p : channel) pts.add(p);                                // from the quay out to sea
        for (int i = 1; i < lane.length; i++) pts.add(lane[i]);           // across to the coast by the site
        int seaTo = pts.size() - 1;
        pts.add(Route.pack(site.getX(), site.getZ()));                    // ashore and on to the site
        return new Way(pts.stream().mapToLong(Long::longValue).toArray(), seaFrom, seaTo);
    }

    /** takes the people and supplies from the source town and starts the convoy on its way */
    private static Component dispatch(MinecraftServer server, WorldSnapshot s, Nation n, TownRecord source, int settlers,
                                      BlockPos ground, Direction front, String style, String name, Way way) {
        TownState from = TownData.get(server).state(source.id());
        Map<String, Integer> taken = new TreeMap<>();
        for (var e : supplies(settlers, n).entrySet()) {
            Defs.Supply sup = Defs.SUPPLIES.server().get(e.getKey());
            if (sup != null) taken.put(e.getKey(), from.takeSupply(sup, e.getValue()));
        }
        from.population -= settlers;
        TownService.recompute(from);
        TownService.sync(server, source, from);
        long now = server.overworld().getGameTime();
        double dist = Math.sqrt(source.centre().distSqr(ground));
        long ticks = Math.max(MIN_TRAVEL_SECONDS, Math.round(SettlerConvoy.seconds(way.path(), way.seaFrom(), way.seaTo())
                / (1 + Landmarks.value(n, Landmarks.CONVOY_SPEED)))) * 20L;                  // a landmark: faster convoys
        s.convoys.add(new SettlerConvoy(UUID.randomUUID(), n.id, source.id(), source.centre(), ground,
                front.get2DDataValue(), style, name, settlers, taken, now, now + ticks,
                way.bySea() ? way.path() : new long[0], way.seaFrom(), way.seaTo()));
        changed(server);
        tellNation(server, n, Component.translatable(way.bySea() ? "msg.octocraft.town.convoy_sailed" : "msg.octocraft.town.convoy_left",
                source.name(), name, (int) dist, duration(ticks)));
        return null;
    }

    /**
     * "Send settlers" from the Towns screen: {@code settlers} people from one of the nation's towns found a settlement
     * at (x, z) called {@code name}; the town must keep {@link #MIN_LEFT_BEHIND} and spare the supplies. Error or null.
     */
    public static Component sendSettlers(ServerPlayer p, String sourceId, int settlers, int x, int z, String name) {
        MinecraftServer server = p.server;
        WorldSnapshot s = OctoWorldData.get(server).state;
        Nation n = s.nationOf(p.getUUID());
        if (n == null) return Component.translatable("msg.octocraft.no_nation");
        if (!n.may(p.getUUID(), dev.octocraft.world.Council.Power.TOWNS)) return Component.translatable("msg.octocraft.town.leader_only");
        TownRecord source;
        try {
            source = OctoWorld.get(server).town(UUID.fromString(sourceId)).orElse(null);
        } catch (IllegalArgumentException e) {
            source = null;
        }
        if (source == null || !n.id.equals(source.nation())) return Component.translatable("msg.octocraft.town.not_yours");
        return sendSettlers(server, s, n, source, settlers, x, z, name);
    }

    /** the same for a nation whoever leads it (the AI governors: world.StateAi) */
    static Component sendSettlers(MinecraftServer server, WorldSnapshot s, Nation n, TownRecord source, int settlers, int x, int z, String name) {
        if (s.occupations.containsKey(source.id())) return Component.literal(source.name() + " is under enemy occupation.");
        if (settlers < MIN_SETTLERS) return Component.translatable("msg.octocraft.town.min_settlers", MIN_SETTLERS);
        String why = cannotSend(server, source, settlers);
        if (why != null) return Component.literal(source.name() + ": " + why);
        name = name == null ? "" : name.strip();
        if (name.isEmpty()) name = source.name() + " Colony";
        if (name.length() > 32) name = name.substring(0, 32);
        ServerLevel level = server.overworld();
        if (!level.getWorldBorder().isWithinBounds(x, z)) return Component.literal("That is off the map.");
        if (Seas.isOpenSea(level, x >> 4, z >> 4)) return Component.translatable("msg.octocraft.town.sea");
        level.getChunk(x >> 4, z >> 4);                                   // picked on the map: not loaded, so its height isn't known
        BlockPos ground = new BlockPos(x, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        Component bad = checkSite(server, level, s, n, ground, SettlementTier.SETTLEMENT, null);
        if (bad != null) return bad;
        Object way = way(level, source, ground);
        if (!(way instanceof Way w)) return (Component) way;
        double dx = source.centre().getX() - x, dz = source.centre().getZ() - z;
        Direction front = Direction.getNearest(dx, 0, dz);                 // the hall faces the way they came
        if (front.getAxis().isVertical()) front = Direction.SOUTH;
        return dispatch(server, s, n, source, settlers, ground, front, styleFor(n, ""), name, w);
    }

    /** rules for taking over an abandoned town centre at `pos` (null = allowed) */
    public static Component canTakeOver(ServerPlayer p, BlockPos pos) {
        WorldSnapshot s = OctoWorldData.get(p.server).state;
        Nation n = s.nationOf(p.getUUID());
        if (n == null) return OctoConfig.TOWNS_NEED_NATION.get() ? Component.translatable("msg.octocraft.town.need_nation") : null;
        if (!n.may(p.getUUID(), dev.octocraft.world.Council.Power.TOWNS)) return Component.translatable("msg.octocraft.town.leader_only");
        UUID owner = s.claims.get(new ChunkPos(pos).toLong());
        if (owner != null && !owner.equals(n.id)) {
            Nation o = s.nations.get(owner);
            return Component.translatable("msg.octocraft.town.foreign_land", o == null ? "?" : o.name);
        }
        return null;
    }

    /** after a take-over: a nation's first town becomes its capital */
    public static void tookOver(ServerPlayer p, TownRecord t) {
        MinecraftServer server = p.server;
        Nation n = OctoWorldData.get(server).state.nationOf(p.getUUID());
        if (n != null) alignCulture(server, n, t);          // the desk's old hall keeps its looks; new building follows the nation
        if (n != null) Landmarks.acquired(server, n, t);    // a native state's wonder (the Taj Mahal) to its taker
        if (n != null && n.capital == null && townsOfNation(server, n.id).size() == 1) {
            n.capital = t.id();
            changed(server);
            DiploBroadcast.all(server, Component.translatable("msg.octocraft.town.capital_founded", n.name, t.name()));
        } else {
            p.displayClientMessage(Component.translatable("msg.octocraft.town.taken_over", t.name()), false);
        }
    }

    /** the culture's own town style if there is one, else the style the player picked (else the default) */
    static String styleFor(Nation n, String requested) {
        var styles = Defs.STYLES.server();
        if (n != null) {
            String native_ = Tribes.buildStyleOf(n);                     // a native state builds in its own style (Agra: indian)
            if (native_ != null && styles.containsKey(native_)) return native_;
            return styles.containsKey(n.culture) ? n.culture : Defs.DEFAULT_STYLE;    // never the player's pick
        }
        return styles.containsKey(requested) ? requested : Defs.DEFAULT_STYLE;
    }

    /** null if a town of `tier` can stand at `ground` for nation n (ignoring the convoy `self`) */
    private static Component checkSite(MinecraftServer server, ServerLevel level, WorldSnapshot s, Nation n, BlockPos ground,
                                       SettlementTier tier, SettlerConvoy self) {
        ChunkPos c = new ChunkPos(ground);
        if (Seas.isOpenSea(level, c.x, c.z)) return Component.translatable("msg.octocraft.town.sea");
        int r = tier.claimRadius;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                UUID owner = s.claims.get(ChunkPos.asLong(c.x + dx, c.z + dz));
                if (owner == null && StateAi.led(n)) return Component.literal(n.name + " settles only land its overlord has given it.");
                UUID people = s.nativeHeld(ChunkPos.asLong(c.x + dx, c.z + dz), n.id);
                if (people != null) return Component.translatable("msg.octocraft.town.native_land", s.nations.get(people).name);
                if (owner != null && !owner.equals(n.id)) {
                    Nation o = s.nations.get(owner);
                    return Component.translatable("msg.octocraft.town.foreign_land", o == null ? "?" : o.name);
                }
            }
        }
        int min = OctoConfig.MIN_CHUNKS_BETWEEN_TOWNS.get();
        int dist = OctoWorld.get(server).chunksToNearestTown(level.dimension(), ground);
        if (dist < min) return Component.translatable("msg.octocraft.town.too_close", dist, min);
        for (SettlerConvoy v : s.convoys) {
            if (v == self || v.bonded()) continue;        // bonded people go to a town, not a new site
            ChunkPos o = new ChunkPos(v.site());
            if (Math.max(Math.abs(o.x - c.x), Math.abs(o.z - c.z)) < min)
                return Component.translatable("msg.octocraft.town.convoy_site", v.name());
        }
        return null;
    }

    /** why this town can't send settlers (null = it can) */
    private static String cannotSend(MinecraftServer server, TownRecord t, int settlers) {
        TownState st = TownData.get(server).state(t.id());
        if (st.population < settlers + MIN_LEFT_BEHIND)
            return Component.translatable("msg.octocraft.town.need_people", st.population, settlers + MIN_LEFT_BEHIND, settlers, MIN_LEFT_BEHIND).getString();
        for (var e : supplies(settlers, t.nation() == null ? null : OctoWorldData.get(server).state.nations.get(t.nation())).entrySet()) {
            Defs.Supply sup = Defs.SUPPLIES.server().get(e.getKey());
            if (sup != null && st.supply(sup) < e.getValue())
                return Component.translatable("msg.octocraft.town.need_supply", sup.name(), st.supply(sup), e.getValue()).getString();
        }
        return null;
    }

    // ---- capital ---------------------------------------------------------------------------------------
    public static void handle(ServerPlayer p, Op op, String townId) {
        if (op == Op.DISBAND_TOWN) { Disband.town(p, townId); return; }
        if (op == Op.DISBAND_NATION) { Disband.nation(p); return; }
        if (op == Op.SEND_SETTLERS) {                                   // "town|settlers|x|z|name"
            String[] a = townId.split("\\|", 5);
            Component msg;
            try {
                msg = a.length < 4 ? Component.literal("Bad request.") : sendSettlers(p, a[0], Integer.parseInt(a[1]),
                        Integer.parseInt(a[2]), Integer.parseInt(a[3]), a.length > 4 ? a[4] : "");
            } catch (NumberFormatException e) {
                msg = Component.literal("Bad numbers.");
            }
            if (msg != null) OctoNetwork.feedback(p, msg);
            return;
        }
        if (op == Op.MOVE_BONDED) {                                     // "from|to|people"
            String[] a = townId.split("\\|", 3);
            Component msg;
            try {
                msg = a.length < 3 ? Component.literal("Bad request.") : BondedTrade.move(p, a[0], a[1], Integer.parseInt(a[2]));
            } catch (NumberFormatException e) {
                msg = Component.literal("Bad numbers.");
            }
            if (msg != null) OctoNetwork.feedback(p, msg);
            return;
        }
        MinecraftServer server = p.server;
        WorldSnapshot s = OctoWorldData.get(server).state;
        Nation n = s.nationOf(p.getUUID());
        if (n == null) { OctoNetwork.feedback(p, Component.translatable("msg.octocraft.no_nation")); return; }
        if (!n.may(p.getUUID(), dev.octocraft.world.Council.Power.TOWNS)) { OctoNetwork.feedback(p, Component.translatable("msg.octocraft.leader_only")); return; }
        switch (op) {
            case MOVE_CAPITAL -> {
                TownRecord t;
                try {
                    t = OctoWorld.get(server).town(UUID.fromString(townId)).orElse(null);
                } catch (IllegalArgumentException e) {
                    return;
                }
                if (t == null || !n.id.equals(t.nation())) return;
                if (t.id().equals(n.capital)) return;
                if (n.capitalMove != null) { OctoNetwork.feedback(p, Component.translatable("msg.octocraft.town.move_pending")); return; }
                if (n.politicalPower + 1e-9 < MOVE_CAPITAL_PP) {
                    OctoNetwork.feedback(p, Component.translatable("law.octocraft.req.pp", (int) MOVE_CAPITAL_PP));
                    return;
                }
                n.politicalPower -= MOVE_CAPITAL_PP;
                n.capitalMove = new Nation.CapitalMove(t.id(), server.overworld().getGameTime() + MOVE_CAPITAL_DAYS * LawService.DAY);
                tellNation(server, n, Component.translatable("msg.octocraft.town.move_started", t.name(), MOVE_CAPITAL_DAYS));
            }
            case CANCEL_MOVE -> {
                if (n.capitalMove == null) return;
                n.capitalMove = null;          // political power already spent is not refunded
                tellNation(server, n, Component.translatable("msg.octocraft.town.move_cancelled"));
            }
        }
        changed(server);
    }

    // ---- territory -------------------------------------------------------------------------------------
    /** a town was founded, grew or changed hands: its land becomes its nation's territory where free */
    private static void townLand(MinecraftServer server, TownRecord t) {
        if (t.nation() == null) return;
        WorldSnapshot s = OctoWorldData.get(server).state;
        Nation nation = s.nations.get(t.nation());
        if (nation == null) return;
        alignCulture(server, nation, t);
        if (t.dimension() != Level.OVERWORLD) return;
        boolean any = false, held = StateAi.led(nation);             // an AI-led state takes no free land: its overlord gives it
        int short_ = 0;
        var it = t.claims().iterator();
        while (it.hasNext()) {
            long k = it.next().toLong();
            UUID owner = s.claims.get(k);
            if (owner == null || !s.nations.containsKey(owner)) {      // free, or left by a nation that is gone
                if (held) { it.remove(); short_++; continue; }
                if (s.nativeHeld(k, t.nation()) != null) { it.remove(); continue; }     // a native people's land: only war takes it
                s.claims.put(k, t.nation());
                any = true;
            } else if (!owner.equals(t.nation())) {
                it.remove();                     // a growing town stops at another nation's border
            }
        }
        if (short_ > 0) {
            nation.charter.note(server.overworld().getDayTime() / 24000L, t.name() + " has no more land to grow into: its overlord can give it some.");
            OctoWorld.get(server).setDirty();
            any = true;
        }
        if (any) changed(server);
    }

    /**
     * a nation's towns are built and dressed in its culture: taken over, ceded or founded alike. A native people's village
     * keeps its own ways under any ruler
     */
    static void alignCulture(MinecraftServer server, Nation n, TownRecord t) {
        TownState st = TownData.get(server).state(t.id());
        var ways = Defs.STYLES.server().get(st.style);
        if (st.ownWays || ways != null && ways.isNative()) return;
        String want = styleFor(n, st.style);
        if (want.equals(st.style)) return;
        st.style = want;
        TownService.sync(server, t, st);
    }

    /** chunks of the nation's towns (they can't be released while the town stands) */
    public static it.unimi.dsi.fastutil.longs.LongOpenHashSet townChunks(MinecraftServer server, UUID nation) {
        var out = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        for (TownRecord t : townsOfNation(server, nation)) for (ChunkPos c : t.claims()) out.add(c.toLong());
        return out;
    }

    // ---- tick ------------------------------------------------------------------------------------------
    private static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (now % 20 != 0) return;
        OctoWorldData data = OctoWorldData.get(server);
        WorldSnapshot s = data.state;
        boolean dirty = false;

        for (SettlerConvoy v : new ArrayList<>(s.convoys)) {
            if (v.arrives() > now) continue;
            s.convoys.remove(v);
            dirty = true;
            if (v.bonded()) BondedTrade.arrive(server, s, v);
            else arrive(server, s, v);
        }
        for (Nation n : s.nations.values()) {
            OctoWorld world = OctoWorld.get(server);
            if (n.capital != null) {
                TownRecord c = world.town(n.capital).orElse(null);
                if (c == null || !n.id.equals(c.nation())) {
                    n.capital = null;
                    dirty = true;
                    DiploBroadcast.all(server, Component.translatable("msg.octocraft.town.capital_lost", n.name));
                }
            }
            if (n.capitalMove != null && n.capitalMove.readyAt() <= now) {
                TownRecord t = world.town(n.capitalMove.town()).orElse(null);
                n.capitalMove = null;
                dirty = true;
                if (t != null && n.id.equals(t.nation())) {
                    n.capital = t.id();
                    DiploBroadcast.all(server, Component.translatable("msg.octocraft.town.capital_moved", n.name, t.name()));
                }
            }
        }
        if (dirty) changed(server);
    }

    private static void arrive(MinecraftServer server, WorldSnapshot s, SettlerConvoy v) {
        Nation n = s.nations.get(v.nation());
        ServerLevel level = server.overworld();
        Component bad = n == null ? Component.literal("nation gone") : checkSite(server, level, s, n, v.site(), SettlementTier.SETTLEMENT, v);
        if (bad == null) {
            var r = TownService.placeTown(level, v.site(), Direction.from2DDataValue(v.facing()), v.name(), v.style(), v.nation());
            if (r.error() == null) {
                TownState st = TownData.get(server).state(r.town().id());
                st.population = Math.max(1, v.settlers());              // the new town starts with the settlers who came
                for (var e : v.supplies().entrySet()) refund(st, e.getKey(), e.getValue() / 2);   // half the load is left for building
                TownService.recompute(st);
                TownService.sync(server, r.town(), st);
                tellNation(server, n, Component.translatable("msg.octocraft.town.convoy_arrived", v.name()));
                return;
            }
            bad = r.error();
        }
        // failed: settlers and supplies go back to the source town if it is still theirs
        TownRecord src = OctoWorld.get(server).town(v.sourceTown()).orElse(null);
        if (src != null && v.nation().equals(src.nation())) {
            TownState st = TownData.get(server).state(src.id());
            st.population += v.settlers();
            v.supplies().forEach((k, u) -> refund(st, k, u));
            TownService.recompute(st);
            TownService.sync(server, src, st);
        }
        if (n != null) tellNation(server, n, Component.translatable("msg.octocraft.town.convoy_failed", v.name(), bad));
    }

    private static void refund(TownState st, String supplyId, int units) {
        Defs.Supply sup = Defs.SUPPLIES.server().get(supplyId);
        if (sup == null || units <= 0) return;
        st.stockpile.merge(TownState.key(sup.icon()), units / Math.max(1, sup.value(sup.icon())), Integer::sum);
    }

    // ---- helpers ---------------------------------------------------------------------------------------
    /** real time for a number of game ticks, e.g. "2m 30s" */
    public static String duration(long ticks) {
        long sec = ticks / 20;
        return sec >= 60 ? (sec / 60) + "m " + (sec % 60) + "s" : sec + "s";
    }

    private static void changed(MinecraftServer server) {
        OctoWorldData.get(server).setDirty();
        OctoNetwork.syncAll(server);
    }

    private static void tellNation(MinecraftServer server, Nation n, Component msg) {
        for (ServerPlayer o : server.getPlayerList().getPlayers()) {
            if (n.members.contains(o.getUUID())) {
                OctoNetwork.feedback(o, msg);
                o.sendSystemMessage(msg);
            }
        }
    }

    /** everyone: HUD line and chat */
    private static final class DiploBroadcast {
        static void all(MinecraftServer server, Component msg) {
            dev.octocraft.world.diplo.DiplomacyService.broadcast(server, msg);
        }
    }
}
