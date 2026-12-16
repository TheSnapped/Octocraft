package dev.octocraft.world;

import dev.octocraft.network.OctoNetwork;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/**
 * Server-side rules for nations and territory. Every request from a client goes through here and is validated;
 * clients only ever see the result through a state sync.
 *
 * Current rules (placeholders until laws/towns exist, see docs/NATIONS.md):
 *  - one nation per player; only the leader claims, unclaims and does diplomacy;
 *  - native peoples' homelands are theirs: a nation gets them by war, taking the village (see {@link Tribes});
 *  - claims are overworld chunks that nobody owns and that are not open sea (see {@link Seas}); territory need not
 *    be connected, so overseas colonies are allowed; the client sends whole lassoed regions;
 *  - claim cap = BASE_CLAIMS + CLAIMS_PER_RESIDENT for every resident of the nation's towns.
 */
public final class TerritoryService {
    // tripled for the 0.3 playtest (was 400 + 2 per resident): a nation can hold a real country's worth of land
    // before its towns grow. At 1:1000 a chunk is 16 x 16 km, so 1200 chunks ~ 307,000 km2 (at 1:500, ~77,000 km2)
    public static final int BASE_CLAIMS = 1200;
    public static final int CLAIMS_PER_RESIDENT = 6;
    public static final int MAX_BATCH = 4096;
    public static final int NAME_MIN = 3, NAME_MAX = 32;

    public enum DiploAction { DECLARE_WAR, MAKE_PEACE, OFFER_ALLIANCE, BREAK_ALLIANCE }

    private TerritoryService() {}

    public static void init() {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                net.neoforged.neoforge.event.server.ServerStartedEvent.class, e -> regrowTowns(e.getServer()));
    }

    /**
     * On server load: every town grows to its tier's claim square (radii were raised in 0.3, so older towns are
     * smaller than their tier). Only grows, never takes land: a chunk is added only if nobody claims it (or the town's
     * own nation does), no other town holds it, and it isn't another people's native homeland (that would be a
     * grievance, see Tribes). Returns the chunks added.
     */
    public static int regrowTowns(net.minecraft.server.MinecraftServer server) { return regrowTowns(server, null); }

    /** the same for the towns of one nation (null: all). An AI-led state's towns grow only into land it was given. */
    public static int regrowTowns(net.minecraft.server.MinecraftServer server, @javax.annotation.Nullable UUID only) {
        OctoWorldData data = OctoWorldData.get(server);
        WorldSnapshot s = data.state;
        OctoWorld world = OctoWorld.get(server);
        var natives = s.nativeLand();
        it.unimi.dsi.fastutil.longs.LongOpenHashSet held = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        for (TownRecord t : world.towns()) for (ChunkPos c : t.claims()) held.add(c.toLong());
        int added = 0;
        for (TownRecord t : world.towns()) {
            if (t.nation() == null || !t.dimension().equals(Level.OVERWORLD) || only != null && !only.equals(t.nation())) continue;
            boolean given = StateAi.led(s.nations.get(t.nation()));
            ChunkPos c = new ChunkPos(t.centre());
            int r = t.tier().claimRadius;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    long k = ChunkPos.asLong(c.x + dx, c.z + dz);
                    if (held.contains(k)) continue;
                    UUID owner = s.claims.get(k);
                    if (owner == null ? given : !owner.equals(t.nation())) continue;
                    UUID people = natives.get(k);
                    if (people != null && !people.equals(t.nation())) continue;
                    t.claims().add(new ChunkPos(k));
                    held.add(k);
                    s.claims.put(k, t.nation());
                    added++;
                }
            }
        }
        if (added > 0) {
            world.setDirty();
            data.setDirty();
            dev.octocraft.Octocraft.LOGGER.info("Octocraft: towns regrown to their claim radius, {} chunks added", added);
        }
        return added;
    }

    /** the nation's claims that count toward the cap: all but open-sea water off its coasts */
    public static int landClaims(Level level, WorldSnapshot s, UUID nation) {
        int c = 0;
        for (var e : s.claims.long2ObjectEntrySet()) {
            if (!nation.equals(e.getValue())) continue;
            ChunkPos cp = new ChunkPos(e.getLongKey());
            if (!Seas.isOpenSea(level, cp.x, cp.z)) c++;
        }
        return c;
    }

    /** the chunks of {@code list} nobody claims that {@code to} could hold: land, and water off its coast ({@code with}: land it gets too) */
    public static long[] free(Level level, WorldSnapshot s, UUID to, List<Long> list, long[] with) {
        LongOpenHashSet land = new LongOpenHashSet(with), water = new LongOpenHashSet();
        LongArrayList out = new LongArrayList();
        var sea = new it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap();
        for (long c : list.size() > MAX_BATCH ? list.subList(0, MAX_BATCH) : list) {
            if (s.claims.containsKey(c) || s.nativeHeld(c, to) != null) continue;
            ChunkPos p = new ChunkPos(c);
            boolean open = Seas.isOpenSea(level, p.x, p.z);
            sea.put(c, open);
            if (open) water.add(c);
            else if (land.add(c)) out.add(c);
        }
        for (long c : water) if (Seas.coastal(level, s.claims, to, land, ChunkPos.getX(c), ChunkPos.getZ(c), Seas.depth(), sea)) out.add(c);
        return out.toLongArray();
    }

    /** how many of these chunks count toward a claim limit (open sea doesn't) */
    public static int dry(Level level, long[] chunks) {
        int k = 0;
        for (long c : chunks) if (!Seas.isOpenSea(level, ChunkPos.getX(c), ChunkPos.getZ(c))) k++;
        return k;
    }

    public static int claimCap(Nation n) {
        return BASE_CLAIMS + CLAIMS_PER_RESIDENT * Math.max(0, n.population);
    }

    /** recounts every nation's population from its towns */
    public static void refreshPopulation(net.minecraft.server.MinecraftServer server, WorldSnapshot s) {
        java.util.Map<java.util.UUID, Integer> pop = new java.util.HashMap<>();
        var towns = dev.octocraft.town.TownData.get(server);
        for (var t : OctoWorld.get(server).towns())
            if (t.nation() != null) pop.merge(t.nation(), towns.state(t.id()).population, Integer::sum);
        for (Nation n : s.nations.values()) n.population = pop.getOrDefault(n.id, 0);
    }

    /** the leader raises another flag over the nation */
    public static void setFlag(ServerPlayer p, String flag) {
        OctoWorldData data = OctoWorldData.get(p.server);
        Nation n = data.state.nationOf(p.getUUID());
        Flag f = Flag.parse(flag);
        if (n == null || f == null) return;
        if (!n.isLeader(p.getUUID())) { reply(p, Component.translatable("msg.octocraft.leader_only")); return; }
        n.flag = f.text();
        changed(data, p);
    }

    /** the leader gives the nation another name; everybody is told */
    public static void renameNation(ServerPlayer p, String rawName) {
        OctoWorldData data = OctoWorldData.get(p.server);
        Nation n = data.state.nationOf(p.getUUID());
        if (n == null) { reply(p, Component.translatable("msg.octocraft.no_nation")); return; }
        if (!n.isLeader(p.getUUID())) { reply(p, Component.translatable("msg.octocraft.leader_only")); return; }
        String name = rawName.strip().replaceAll("\\s+", " ");
        if (name.equals(n.name)) return;
        if (name.length() < NAME_MIN || name.length() > NAME_MAX || !name.matches("[\\p{L}\\p{N} '\\-.]+")) {
            reply(p, Component.translatable("msg.octocraft.bad_name", NAME_MIN, NAME_MAX));
            return;
        }
        for (Nation o : data.state.nations.values())
            if (o != n && o.name.equalsIgnoreCase(name)) { reply(p, Component.translatable("msg.octocraft.name_taken", name)); return; }
        String was = n.name;
        n.name = name;
        changed(data, p);
        p.server.getPlayerList().broadcastSystemMessage(Component.literal("\u00a76" + was + " is now called " + name + "."), false);
    }

    public static void createNation(ServerPlayer p, String rawName, int colour, String culture) { createNation(p, rawName, colour, culture, ""); }

    public static void createNation(ServerPlayer p, String rawName, int colour, String culture, String flag) {
        OctoWorldData data = OctoWorldData.get(p.server);
        WorldSnapshot s = data.state;
        String name = rawName.strip().replaceAll("\\s+", " ");
        if (s.nationOf(p.getUUID()) != null) {
            reply(p, Component.translatable("msg.octocraft.already_in_nation"));
            return;
        }
        if (name.length() < NAME_MIN || name.length() > NAME_MAX || !name.matches("[\\p{L}\\p{N} '\\-.]+")) {
            reply(p, Component.translatable("msg.octocraft.bad_name", NAME_MIN, NAME_MAX));
            return;
        }
        for (Nation n : s.nations.values()) {
            if (n.name.equalsIgnoreCase(name)) {
                reply(p, Component.translatable("msg.octocraft.name_taken", name));
                return;
            }
        }
        Nation n = new Nation(UUID.randomUUID(), name, colour, p.getUUID());
        n.culture = Culture.byId(culture).id();
        Flag f = Flag.parse(flag);
        if (f != null) n.flag = f.text();
        s.nations.put(n.id, n);
        changed(data, p);
        reply(p, Component.translatable("msg.octocraft.nation_founded", name));
    }

    public static void claim(ServerPlayer p, List<Long> requested, boolean claim) {
        OctoWorldData data = OctoWorldData.get(p.server);
        WorldSnapshot s = data.state;
        Nation n = s.nationOf(p.getUUID());
        if (n == null) {
            reply(p, Component.translatable("msg.octocraft.no_nation"));
            return;
        }
        if (!n.may(p.getUUID(), Council.Power.TOWNS)) {
            reply(p, Component.translatable("msg.octocraft.leader_only"));
            return;
        }
        if (p.level().dimension() != Level.OVERWORLD) {
            reply(p, Component.translatable("msg.octocraft.overworld_only"));
            return;
        }
        List<Long> req = requested.size() > MAX_BATCH ? requested.subList(0, MAX_BATCH) : requested;

        if (!claim) {
            int removed = 0;
            var towns = SettlementService.townChunks(p.server, n.id);    // town land stays while the town stands
            for (long c : req) {
                if (n.id.equals(s.claims.get(c)) && !towns.contains(c)) {
                    s.claims.remove(c);
                    removed++;
                }
            }
            if (removed > 0) changed(data, p);
            reply(p, Component.translatable("msg.octocraft.unclaimed", removed));
            return;
        }

        // free land, and coastal water up to seaClaimDepth chunks off the nation's land (its own or claimed with it);
        // never open sea further out, never anyone's claim (first come, first served). Claims need not touch existing
        // territory (colonies are allowed).
        Level level = p.level();
        LongArrayList accepted = new LongArrayList();
        LongArrayList water = new LongArrayList();
        LongOpenHashSet seen = new LongOpenHashSet(), land = new LongOpenHashSet();
        var seaCache = new it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap();
        int taken = 0, sea = 0;
        java.util.Map<UUID, Integer> theirs = new java.util.LinkedHashMap<>();       // native land in the loop
        for (long c : req) {
            if (!seen.add(c)) continue;
            if (s.claims.containsKey(c)) { taken++; continue; }
            UUID people = s.nativeHeld(c, n.id);
            if (people != null) { theirs.merge(people, 1, Integer::sum); continue; }
            ChunkPos cp = new ChunkPos(c);
            boolean open = Seas.isOpenSea(level, cp.x, cp.z);
            seaCache.put(c, open);
            if (open) water.add(c);
            else {
                accepted.add(c);
                land.add(c);
            }
        }
        int depth = Seas.depth();
        LongArrayList coast = new LongArrayList();
        for (long c : water) {
            ChunkPos cp = new ChunkPos(c);
            if (Seas.coastal(level, s.claims, n.id, land, cp.x, cp.z, depth, seaCache)) coast.add(c);
            else sea++;
        }
        // all or nothing against the cap, so a lassoed region never ends up half claimed; coastal water is free
        refreshPopulation(p.server, s);
        int room = claimCap(n) - landClaims(level, s, n.id);
        accepted.addAll(coast);
        if (accepted.size() - coast.size() > room) {
            reply(p, Component.translatable("msg.octocraft.claimed_cap", accepted.size() - coast.size(), Math.max(room, 0), claimCap(n)));
            return;
        }
        for (long c : accepted) s.claims.put(c, n.id);
        if (!accepted.isEmpty()) changed(data, p);
        var told = Component.translatable("msg.octocraft.claimed", accepted.size(), taken, sea);
        if (!theirs.isEmpty()) {
            String who = theirs.keySet().stream().limit(3).map(u -> s.nations.get(u).name).collect(java.util.stream.Collectors.joining(", ")) + (theirs.size() > 3 ? "…" : "");
            told.append(" ").append(Component.translatable("msg.octocraft.claimed_native", theirs.values().stream().mapToInt(Integer::intValue).sum(), who));
        }
        reply(p, told);
    }

    public static void diplomacy(ServerPlayer p, UUID targetId, DiploAction action) {
        OctoWorldData data = OctoWorldData.get(p.server);
        WorldSnapshot s = data.state;
        Nation n = s.nationOf(p.getUUID());
        Nation t = s.nations.get(targetId);
        if (n == null || t == null || n == t) return;
        if (!n.may(p.getUUID(), Council.Power.DIPLOMACY)) {
            reply(p, Component.translatable("msg.octocraft.leader_only"));
            return;
        }
        Relation r = s.relation(n.id, t.id);
        Faction f = s.factionOf(n.id);
        if (f != null && f.members.contains(t.id) && (action == DiploAction.DECLARE_WAR || action == DiploAction.BREAK_ALLIANCE)) {
            reply(p, Component.translatable("msg.octocraft.faction_mate", f.name));
            return;
        }
        switch (action) {
            case DECLARE_WAR -> {
                Component why = dev.octocraft.world.diplo.DiplomacyService.declareWar(p.server, s, n, t, false);
                if (why != null) { reply(p, why); return; }
            }
            case MAKE_PEACE -> {                    // a white peace offer: the other leader has to accept it
                if (r != Relation.WAR) return;
                dev.octocraft.world.diplo.DiplomacyService.handle(p, dev.octocraft.world.diplo.DiplomacyService.Op.PROPOSE,
                        t.id.toString(), "PEACE", "", List.of(), List.of(), "", 0, 48);
                return;
            }
            case OFFER_ALLIANCE -> {                 // now an offer like the rest of diplomacy
                dev.octocraft.world.diplo.DiplomacyService.handle(p, dev.octocraft.world.diplo.DiplomacyService.Op.PROPOSE,
                        t.id.toString(), "ALLIANCE", "", List.of(), List.of(), "", 0, 48);
                return;
            }
            case BREAK_ALLIANCE -> {
                if (r != Relation.ALLIANCE) return;
                s.setRelation(n.id, t.id, Relation.NEUTRAL);
                s.agreements.removeIf(g -> g.type() == dev.octocraft.world.diplo.AgreementType.ALLIANCE && g.between(n.id, t.id));
                broadcast(p, Component.translatable("msg.octocraft.alliance_broken", n.name, t.name));
            }
        }
        changed(data, p);
    }

    private static void changed(OctoWorldData data, ServerPlayer p) {
        data.setDirty();
        OctoNetwork.syncAll(p.server);
    }

    private static void reply(ServerPlayer p, Component msg) {
        OctoNetwork.feedback(p, msg);
    }

    private static void broadcast(ServerPlayer p, Component msg) {
        for (ServerPlayer o : p.server.getPlayerList().getPlayers()) OctoNetwork.feedback(o, msg);
    }
}
