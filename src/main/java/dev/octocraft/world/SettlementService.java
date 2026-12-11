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
    public static final double CONVOY_BLOCKS_PER_SECOND = 2.0;
    public static final int MIN_TRAVEL_SECONDS = 30;
    /** people who leave the source town with a convoy, and the fewest the town must keep */
    public static final int SETTLERS = 8;
    public static final int MIN_LEFT_BEHIND = 4;
    /** building supplies a convoy carries (supply id -> units) */
    public static final Map<String, Integer> CONVOY_SUPPLIES = new TreeMap<>(Map.of("wood", 40, "stone", 30, "food", 40));    // provisions for the settlers
    public static final double MOVE_CAPITAL_PP = 50;
    public static final int MOVE_CAPITAL_DAYS = 3;

    public enum Op { MOVE_CAPITAL, CANCEL_MOVE, DISBAND_TOWN, DISBAND_NATION }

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
        if (!n.isLeader(p.getUUID())) return Component.translatable("msg.octocraft.town.leader_only");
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

        // settler convoy from the nearest town that can spare people and supplies
        TownRecord source = null;
        String lacking = null;
        double best = Double.MAX_VALUE;
        for (TownRecord t : townsOfNation(server, n.id)) {
            String why = cannotSend(server, t);
            double d = t.centre().distSqr(ground);
            if (why != null) {
                if (lacking == null || d < best) lacking = t.name() + ": " + why;
                continue;
            }
            if (source == null || d < source.centre().distSqr(ground)) source = t;
        }
        if (source == null) return Component.translatable("msg.octocraft.town.no_source", lacking == null ? "-" : lacking);
        TownState from = TownData.get(server).state(source.id());
        Map<String, Integer> taken = new TreeMap<>();
        for (var e : CONVOY_SUPPLIES.entrySet()) {
            Defs.Supply sup = Defs.SUPPLIES.server().get(e.getKey());
            if (sup != null) taken.put(e.getKey(), from.takeSupply(sup, e.getValue()));
        }
        from.population -= SETTLERS;
        TownService.recompute(from);
        TownService.sync(server, source, from);
        long now = server.overworld().getGameTime();
        double dist = Math.sqrt(source.centre().distSqr(ground));
        long ticks = Math.max(MIN_TRAVEL_SECONDS, Math.round(dist / CONVOY_BLOCKS_PER_SECOND)) * 20L;
        s.convoys.add(new SettlerConvoy(UUID.randomUUID(), n.id, source.id(), source.centre(), ground,
                front.get2DDataValue(), st, name, SETTLERS, taken, now, now + ticks));
        changed(server);
        tellNation(server, n, Component.translatable("msg.octocraft.town.convoy_left", source.name(), name,
                (int) dist, duration(ticks)));
        return null;
    }

    /** rules for taking over an abandoned town centre at `pos` (null = allowed) */
    public static Component canTakeOver(ServerPlayer p, BlockPos pos) {
        WorldSnapshot s = OctoWorldData.get(p.server).state;
        Nation n = s.nationOf(p.getUUID());
        if (n == null) return OctoConfig.TOWNS_NEED_NATION.get() ? Component.translatable("msg.octocraft.town.need_nation") : null;
        if (!n.isLeader(p.getUUID())) return Component.translatable("msg.octocraft.town.leader_only");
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
        if (n != null) return styles.containsKey(n.culture) ? n.culture : Defs.DEFAULT_STYLE;    // never the player's pick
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
            if (v == self) continue;
            ChunkPos o = new ChunkPos(v.site());
            if (Math.max(Math.abs(o.x - c.x), Math.abs(o.z - c.z)) < min)
                return Component.translatable("msg.octocraft.town.convoy_site", v.name());
        }
        return null;
    }

    /** why this town can't send settlers (null = it can) */
    private static String cannotSend(MinecraftServer server, TownRecord t) {
        TownState st = TownData.get(server).state(t.id());
        if (st.population < SETTLERS + MIN_LEFT_BEHIND)
            return Component.translatable("msg.octocraft.town.need_people", st.population, SETTLERS + MIN_LEFT_BEHIND).getString();
        for (var e : CONVOY_SUPPLIES.entrySet()) {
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
        MinecraftServer server = p.server;
        WorldSnapshot s = OctoWorldData.get(server).state;
        Nation n = s.nationOf(p.getUUID());
        if (n == null) { OctoNetwork.feedback(p, Component.translatable("msg.octocraft.no_nation")); return; }
        if (!n.isLeader(p.getUUID())) { OctoNetwork.feedback(p, Component.translatable("msg.octocraft.leader_only")); return; }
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
        boolean any = false;
        var it = t.claims().iterator();
        while (it.hasNext()) {
            long k = it.next().toLong();
            UUID owner = s.claims.get(k);
            if (owner == null || !s.nations.containsKey(owner)) {      // free, or left by a nation that is gone
                s.claims.put(k, t.nation());
                any = true;
            } else if (!owner.equals(t.nation())) {
                it.remove();                     // a growing town stops at another nation's border
            }
        }
        if (any) changed(server);
    }

    /** a nation's towns are built, dressed and garrisoned in its culture: taken over, ceded or founded alike */
    private static void alignCulture(MinecraftServer server, Nation n, TownRecord t) {
        TownState st = TownData.get(server).state(t.id());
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
            arrive(server, s, v);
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
                st.population = Math.max(st.population, v.settlers());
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
