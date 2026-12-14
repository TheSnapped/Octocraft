package dev.octocraft.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.octocraft.Octocraft;
import dev.octocraft.registry.ModEntities;
import dev.octocraft.registry.ModItems;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.JsonDefs;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
import dev.octocraft.war.Division;
import dev.octocraft.war.Field;
import dev.octocraft.war.GunItem;
import dev.octocraft.war.SoldierEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The native peoples, run by the game (decision 4 of the 1830s conversion: the one exception to "no AI nations"; since
 * decision 20, 2026-12-13, the game's "barbarians"). Each people (data/octocraft/native_people/*.json, written by
 * tools/natives.py) is a nation of its own with the culture {@code native_<style>}, and its villages stand at their real
 * places on the Earth map (placed through {@link MapScale}). A village is built the first time a player comes near: a
 * council house and a ring of dwellings in the people's own style.
 *
 * <p>Their whole policy, deliberately simple:
 * <ul>
 *   <li><b>land:</b> every village holds a homeland round it ({@link Nation#homeland}: a circle of the people's
 *       {@code radius_km}, synced as circles, never as chunk claims). A foreign town inside it, or claims inside it,
 *       is a grievance of 2, a foreign town within {@link #ENCROACH_KM} of a village a grievance of 1, counted every
 *       {@link #REVIEW_SECONDS}; at {@link #WAR_AT} the people go to war with that nation. Settling there is allowed;
 *       it just means war;</li>
 *   <li><b>war:</b> each village has {@link #WARRIORS} warriors, spearmen and bowmen (no firearms), who turn out when an
 *       enemy comes near; with no player about, a division in the village fights them by the field maths and the pike
 *       rule ({@link Field#meleeEdge(Division)});</li>
 *   <li><b>conquest:</b> an enemy (a division, or an armed player of a nation at war with them) who holds a village with
 *       no warriors left for {@link #OCCUPY_SECONDS} takes it: its homeland becomes the conqueror's land (claims), its
 *       council house stands empty for the conqueror to take over, its people are carried off as captives by a
 *       slave-holding conqueror (world.Bondage) or scatter. A people whose last village falls is gone;</li>
 *   <li><b>peace:</b> after {@link #WAR_SECONDS} of a war they started, the people make peace and the grievance starts
 *       again from nothing. A nation may also go to war with a people, and they answer offers of peace, embassies and trade and take gifts by fixed rules (diplo.NativeDiplomacy); a peace brings a truce in which grievance waits.</li>
 * </ul>
 * Minimal tech: no armies on the march, fleets or research; they don't expand.
 */
public final class Tribes {
    public record Village(String name, double lon, double lat) {
        public static final Codec<Village> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(Village::name),
                Codec.DOUBLE.fieldOf("lon").forGetter(Village::lon),
                Codec.DOUBLE.fieldOf("lat").forGetter(Village::lat)
        ).apply(i, Village::new));

        /** where it stands on the map, blocks */
        public int x() { return (int) Math.floor(MapScale.x(lon)); }

        public int z() { return (int) Math.floor(MapScale.z(lat)); }
    }

    /**
     * A people. {@code sells_captives} (optional, default false): the people sell captives to slaveholding nations
     * (world/BondedTrade, diplo.NativeDiplomacy#buyCaptives), as the period's coastal and inland slave-trading states
     * did (Asante, Dahomey, Oyo, the Aro, Kongo, the Wolof and Bambara states, the Ovimbundu, the Yao, the Sakalava).
     */
    public record People(String name, String style, String color, double radiusKm, List<Village> villages, boolean sellsCaptives) {
        public static final Codec<People> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(People::name),
                Codec.STRING.fieldOf("style").forGetter(People::style),
                Codec.STRING.optionalFieldOf("color", "#8A5A3A").forGetter(People::color),
                Codec.DOUBLE.optionalFieldOf("radius_km", 100.0).forGetter(People::radiusKm),
                Village.CODEC.listOf().fieldOf("villages").forGetter(People::villages),
                Codec.BOOL.optionalFieldOf("sells_captives", false).forGetter(People::sellsCaptives)
        ).apply(i, People::new));

        int rgb() {
            try { return Integer.parseInt(color.replace("#", ""), 16); } catch (NumberFormatException e) { return 0x8A5A3A; }
        }

        /** a village's homeland radius in chunks, at the map's scale (never more than {@link #MAX_HOMELAND_CHUNKS} at 1:1000, the same
         *  160 km on larger maps) */
        int homelandChunks() {
            return Math.min((int) Math.round(MAX_HOMELAND_CHUNKS * MapScale.blocksPerKm()), MapScale.chunks(radiusKm));
        }
    }

    public static final JsonDefs<People> DEFS = new JsonDefs<>("native_people", People.CODEC);

    /** blocks: a player this near a village's place has it built (gameplay range, not geography) */
    public static int FOUND_RANGE = 160;
    /** km: a foreign town this near a village is a grievance even outside the homeland (600 blocks at 1:1000) */
    public static double ENCROACH_KM = 600;
    public static int REVIEW_SECONDS = 300, WAR_AT = 3, WAR_SECONDS = 1800;
    /** a village's warriors at full strength; they come back one per review while no enemy is near */
    public static int WARRIORS = 8;
    /** blocks: an enemy this near a village at war calls out its warriors */
    public static int ALARM = 64;
    /** blocks: an enemy this near a village's centre holds it */
    public static int OCCUPY_RANGE = 48;
    /** an enemy holding a village with no warriors left this long takes it */
    public static int OCCUPY_SECONDS = 120;
    /** seconds between rounds of the field-maths fight for a village (no player about) */
    public static int SKIRMISH_SECONDS = 20;
    /** a village that couldn't be built is tried again after this long */
    public static int FAIL_RETRY_SECONDS = 1800;
    /** the people of a village never built (taken by a division far from every player) */
    public static int UNBUILT_PEOPLE = 20;
    /** a homeland circle is never wider than this, chunks (the synced state stays small) */
    public static int MAX_HOMELAND_CHUNKS = 10;

    /** warriors out per village (town id): not saved, they're sent home on a restart */
    private static final Map<UUID, List<SoldierEntity>> OUT = new HashMap<>();
    /** nation id -> people key */
    private static Map<String, People> keyedFor;
    private static final Map<UUID, String> KEYS = new HashMap<>();

    public static UUID nationId(String people) {
        return UUID.nameUUIDFromBytes(("octocraft:tribe:" + people).getBytes(StandardCharsets.UTF_8));
    }

    public static boolean isTribe(Nation n) { return n != null && n.culture != null && n.culture.startsWith("native_"); }

    /** the people key of a native nation, or null */
    public static String keyOf(UUID nation) {
        if (keyedFor != DEFS.server()) {
            KEYS.clear();
            for (String k : DEFS.server().keySet()) KEYS.put(nationId(k), k);
            keyedFor = DEFS.server();
        }
        return nation == null ? null : KEYS.get(nation);
    }

    static String villageKey(String people, String village) { return people + "/" + village; }

    /** a village as it stands now: where, its town if built */
    private record Site(String people, People p, Village v, String key, int x, int z, TownRecord town) {}

    public static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (now % 40 != 7 || DEFS.server().isEmpty()) return;
        WorldSnapshot w = OctoWorldData.get(server).state;
        TribesData data = TribesData.get(server);
        boolean changed = false;
        for (var e : DEFS.server().entrySet()) changed |= people(server, w, data, e.getKey(), e.getValue(), now);
        changed |= homelands(server, w, data);
        if (now % (REVIEW_SECONDS * 20L) < 40) changed |= review(server, w, data, now);
        warriors(server, w, data);
        changed |= conquest(server, w, data, now);
        if (changed) {
            OctoWorldData.get(server).setDirty();
            data.setDirty();
            dev.octocraft.network.OctoNetwork.syncAll(server);
        }
    }

    /** every village of every people still standing, where it is now */
    private static List<Site> sites(MinecraftServer server, TribesData data) {
        Map<String, TownRecord> built = new HashMap<>();
        for (TownRecord t : OctoWorld.get(server).towns()) {
            String k = keyOf(t.nation());
            if (k != null) built.put(villageKey(k, t.name()), t);
        }
        List<Site> out = new ArrayList<>();
        for (var e : DEFS.server().entrySet())
            for (Village v : e.getValue().villages()) {
                String vk = villageKey(e.getKey(), v.name());
                if (data.taken.containsKey(vk)) continue;
                TownRecord t = built.get(vk);
                int x = t != null ? t.centre().getX() : v.x(), z = t != null ? t.centre().getZ() : v.z();
                out.add(new Site(e.getKey(), e.getValue(), v, vk, x, z, t));
            }
        return out;
    }

    private static boolean gone(People p, String key, TribesData data) {
        for (Village v : p.villages()) if (!data.taken.containsKey(villageKey(key, v.name()))) return false;
        return true;
    }

    /** the people's nation, and any village a player has come near built */
    private static boolean people(MinecraftServer server, WorldSnapshot w, TribesData data, String key, People p, long now) {
        UUID id = nationId(key);
        boolean changed = false;
        Nation n = w.nations.get(id);
        if (gone(p, key, data)) return false;
        if (n == null) {
            n = new Nation(id, p.name(), p.rgb(), UUID.nameUUIDFromBytes(("octocraft:chief:" + key).getBytes(StandardCharsets.UTF_8)));
            n.culture = "native_" + p.style();
            w.nations.put(id, n);
            changed = true;
        }
        ServerLevel level = server.overworld();
        OctoWorld world = OctoWorld.get(server);
        for (Village v : p.villages()) {
            String vk = villageKey(key, v.name());
            if (data.taken.containsKey(vk)) continue;
            Long failedAt = data.failed.get(vk);
            if (failedAt != null && now - failedAt < FAIL_RETRY_SECONDS * 20L) continue;
            int x = v.x(), z = v.z();
            boolean built = false;
            for (TownRecord t : world.towns()) if (id.equals(t.nation()) && t.name().equals(v.name())) { built = true; break; }
            if (built) continue;
            ServerPlayer near = null;
            for (ServerPlayer pl : server.getPlayerList().getPlayers())
                if (pl.level() == level && Math.hypot(pl.getX() - x, pl.getZ() - z) < FOUND_RANGE) { near = pl; break; }
            if (near == null || !level.isLoaded(new BlockPos(x, 0, z))) continue;
            if (found(level, w, n, p, v, x, z)) {
                changed = true;
                data.failed.remove(vk);
            } else {
                data.failed.put(vk, now);
                data.setDirty();
            }
        }
        if (changed && n.capital == null) {
            for (TownRecord t : world.towns()) if (id.equals(t.nation())) { n.capital = t.id(); break; }
        }
        return changed;
    }

    /** every people's homeland circles from its villages still standing; true if any changed */
    private static boolean homelands(MinecraftServer server, WorldSnapshot w, TribesData data) {
        Map<String, List<Integer>> circles = new HashMap<>();
        for (Site s : sites(server, data)) {
            List<Integer> c = circles.computeIfAbsent(s.people(), k -> new ArrayList<>());
            c.add(Math.floorDiv(s.x(), 16));
            c.add(Math.floorDiv(s.z(), 16));
            c.add(s.p().homelandChunks());
        }
        boolean changed = false;
        for (String key : DEFS.server().keySet()) {
            Nation n = w.nations.get(nationId(key));
            if (n == null) continue;
            List<Integer> c = circles.getOrDefault(key, List.of());
            int[] h = c.stream().mapToInt(Integer::intValue).toArray();
            if (!Arrays.equals(h, n.homeland)) {
                n.homeland = h;
                changed = true;
            }
        }
        if (changed) w.homelandChanged();
        return changed;
    }

    /** the council house at the village's place and its dwellings round it */
    static boolean found(ServerLevel level, WorldSnapshot w, Nation n, People p, Village v, int x, int z) {
        // the site: the real place if it is dry, gentle and clear of other towns, else the nearest spot that is,
        // searched in rings out to 256 blocks (villages on the Earth map sit on real, often steep ground)
        int need = dev.octocraft.OctoConfig.MIN_CHUNKS_BETWEEN_TOWNS.get();
        OctoWorld world = OctoWorld.get(level.getServer());
        int[] best = null;
        int bestSpread = Integer.MAX_VALUE;
        search:
        for (int r = 0; r <= 256; r += 16)
            for (int a = 0, steps = r == 0 ? 1 : 12; a < steps; a++) {
                int xx = x + (int) Math.round(r * Math.cos(a * Math.PI * 2 / steps)), zz = z + (int) Math.round(r * Math.sin(a * Math.PI * 2 / steps));
                if (Seas.isOpenSea(level, xx >> 4, zz >> 4)) continue;
                if (world.chunksToNearestTown(level.dimension(), new BlockPos(xx, 0, zz)) < need) continue;
                int[] g = ground(level, xx, zz, 9);
                if (g[2] > 0) continue;                                  // water under the council house
                if (g[1] < bestSpread) { best = new int[] {xx, zz, g[0]}; bestSpread = g[1]; }
                if (bestSpread <= 4) break search;
            }
        if (best == null) {
            Octocraft.LOGGER.info("Village {} of the {}: no dry site clear of other towns within 256 blocks", v.name(), p.name());
            return false;
        }
        x = best[0];
        z = best[1];
        int y = best[2];
        String style = "native_" + p.style();
        var placed = TownService.placeTown(level, new BlockPos(x, y, z), Direction.SOUTH, v.name(), style, n.id);
        if (placed.town() == null) {
            Octocraft.LOGGER.info("Village {} of the {} not placed: {}", v.name(), p.name(), placed.error() == null ? "" : placed.error().getString());
            return false;
        }
        // the dwellings in a ring round the council house, facing in, each on the gentlest dry spot near its place
        var housing = BuildingTypes.get(ResourceLocation.fromNamespaceAndPath(Octocraft.MOD_ID, "workers_housing"));
        if (housing.isPresent()) {
            int homes = 5;
            for (int i = 0; i < homes; i++) {
                int[] spot = null;
                int spread = Integer.MAX_VALUE;
                for (int radius : new int[] {24, 28, 20, 32})
                    for (double da : new double[] {0, 0.25, -0.25}) {
                        double a = Math.PI * 2 * i / homes + Math.PI / homes + da;
                        int hx = x + (int) Math.round(Math.cos(a) * radius), hz = z + (int) Math.round(Math.sin(a) * radius);
                        int[] g = ground(level, hx, hz, 4);
                        if (g[2] > 0 || g[1] >= spread) continue;
                        spot = new int[] {hx, hz, g[0], (int) Math.round(Math.toDegrees(a))};
                        spread = g[1];
                    }
                if (spot == null || spread > 6) continue;                // nothing but water or cliff: one dwelling fewer
                double a = Math.toRadians(spot[3]);
                Direction face = Math.abs(Math.cos(a)) > Math.abs(Math.sin(a)) ? (Math.cos(a) > 0 ? Direction.WEST : Direction.EAST)
                        : (Math.sin(a) > 0 ? Direction.NORTH : Direction.SOUTH);
                TownService.placeComplete(level, placed.town(), housing.get(), new BlockPos(spot[0], spot[2], spot[1]),
                        TownService.rotationFacing(face), style, i % 3);
            }
        }
        Octocraft.LOGGER.info("Village {} of the {} ({}) built at {}, {} (ground {}, slope {})", v.name(), p.name(), style, x, z, y, bestSpread);
        return true;
    }

    /**
     * the ground under an r-block square round (x, z), trees and plants ignored: {median height, highest - lowest,
     * 1 if a quarter or more of it is water}
     */
    static int[] ground(ServerLevel level, int x, int z, int r) {
        List<Integer> hs = new ArrayList<>();
        int wet = 0;
        for (int dx = -r; dx <= r; dx += 3)
            for (int dz = -r; dz <= r; dz += 3) {
                int gx = x + dx, gz = z + dz;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, gx, gz);
                BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(gx, y - 1, gz);
                while (m.getY() > level.getMinBuildHeight()) {
                    var st = level.getBlockState(m);
                    if (st.is(net.minecraft.tags.BlockTags.LOGS) || st.is(net.minecraft.tags.BlockTags.LEAVES)
                            || (st.canBeReplaced() && st.getFluidState().isEmpty())) m.move(0, -1, 0);
                    else break;
                }
                if (!level.getBlockState(m).getFluidState().isEmpty()) wet++;
                hs.add(m.getY() + 1);
            }
        java.util.Collections.sort(hs);
        return new int[] {hs.get(hs.size() / 2), hs.getLast() - hs.getFirst(), wet * 4 >= hs.size() ? 1 : 0};
    }

    /** every few minutes: grievances over land taken, wars begun, wars ended, warriors back */
    private static boolean review(MinecraftServer server, WorldSnapshot w, TribesData data, long now) {
        boolean changed = false;
        OctoWorld world = OctoWorld.get(server);
        double encroach = MapScale.blocks(ENCROACH_KM);
        List<Site> sites = sites(server, data);
        // how hard each foreign nation presses on each people: 2 = settled or claimed inside the homeland, 1 = near
        Map<String, Integer> pressure = new HashMap<>();
        Map<String, String> where = new HashMap<>();
        for (TownRecord t : world.towns()) {
            if (t.nation() == null || !t.dimension().equals(Level.OVERWORLD)) continue;
            Nation other = w.nations.get(t.nation());
            if (other == null || isTribe(other)) continue;
            UUID inside = w.nativeOwner(new ChunkPos(t.centre()).toLong());
            for (Site s : sites) {
                UUID tribe = nationId(s.people());
                if (!w.nations.containsKey(tribe)) continue;
                int p = tribe.equals(inside) ? 2 : Math.hypot(t.centre().getX() - s.x(), t.centre().getZ() - s.z()) <= encroach ? 1 : 0;
                if (p == 0) continue;
                String k = tribe + ">" + other.id;
                if (pressure.merge(k, p, Math::max) == p) where.put(k, t.name() + "|" + s.v().name());
            }
        }
        for (var e : w.claims.long2ObjectEntrySet()) {              // claims staked inside a homeland
            UUID tribe = w.nativeOwner(e.getLongKey());
            if (tribe == null) continue;
            Nation other = w.nations.get(e.getValue());
            if (other == null || isTribe(other)) continue;
            String k = tribe + ">" + other.id;
            if (pressure.merge(k, 2, Math::max) == 2) where.putIfAbsent(k, "their claims|their land");
        }
        for (var e : pressure.entrySet()) {
            String[] ids = e.getKey().split(">");
            Nation tribe = w.nations.get(UUID.fromString(ids[0])), other = w.nations.get(UUID.fromString(ids[1]));
            if (tribe == null || other == null) continue;
            data.encroached.put(e.getKey(), now);                    // remembered for trade (diplo.NativeDiplomacy)
            if (w.relation(tribe.id, other.id) == Relation.WAR) continue;
            String[] at = where.getOrDefault(e.getKey(), "?|?").split("\\|");
            int g = data.grievance.merge(e.getKey(), e.getValue(), Integer::sum);
            if (g == e.getValue()) tell(server, other, "§6The " + tribe.name + " say " + at[0] + " stands on their land. Stay and it means war.");
            if (g >= WAR_AT && dev.octocraft.world.diplo.NativeDiplomacy.truce(data, e.getKey(), now)) {
                data.grievance.put(e.getKey(), WAR_AT - 1);           // a truce holds: grievance waits at the brink
                continue;
            }
            if (g >= WAR_AT) {
                w.setRelation(tribe.id, other.id, Relation.WAR);
                data.warSince.put(e.getKey(), now);
                dev.octocraft.world.diplo.NativeDiplomacy.warBegun(server, tribe.id, other.id);
                data.grievance.remove(e.getKey());
                tell(server, other, "§cThe " + tribe.name + " have taken up arms over the land round " + at[1] + ".");
                changed = true;
            }
        }
        for (var it = data.warSince.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (now - e.getValue() < WAR_SECONDS * 20L) continue;
            String[] ids = e.getKey().split(">");
            UUID a = UUID.fromString(ids[0]), b = UUID.fromString(ids[1]);
            if (w.relation(a, b) == Relation.WAR) {
                w.setRelation(a, b, Relation.NEUTRAL);
                Nation tribe = w.nations.get(a), other = w.nations.get(b);
                if (tribe != null && other != null) tell(server, other, "The " + tribe.name + " have made peace.");
                changed = true;
            }
            data.warBegan.remove(e.getKey());
            data.gifted.remove(e.getKey());
            it.remove();
        }
        // goodwill drifts back toward nothing, a point a review
        data.goodwill.replaceAll((k, v) -> v > 0 ? v - 1 : v < 0 ? v + 1 : 0);
        data.goodwill.values().removeIf(v -> v == 0);
        dev.octocraft.world.diplo.NativeDiplomacy.refresh(server, w);
        changed = true;                                              // the synced stances
        // warriors come back to villages with no enemy at the gates
        for (Site s : sites) {
            Integer left = data.warriors.get(s.key());
            if (left == null || data.holding.containsKey(s.key())) continue;
            if (s.town() != null && !OUT.getOrDefault(s.town().id(), List.of()).isEmpty()) continue;
            if (left + 1 >= WARRIORS) data.warriors.remove(s.key()); else data.warriors.put(s.key(), left + 1);
        }
        data.setDirty();
        return changed;
    }

    /** the warriors a village has left */
    public static int warriorsLeft(TribesData data, String villageKey) {
        return data.warriors.getOrDefault(villageKey, WARRIORS);
    }

    /** a warrior fell (war.SoldierEntity#die): one fewer for his village */
    public static void fallen(MinecraftServer server, String garrisonKey) {
        try {
            UUID town = UUID.fromString(garrisonKey.split(":")[0]);
            TownRecord t = OctoWorld.get(server).town(town).orElse(null);
            String k = t == null ? null : keyOf(t.nation());
            if (k == null) return;
            TribesData data = TribesData.get(server);
            String vk = villageKey(k, t.name());
            data.warriors.put(vk, Math.max(0, warriorsLeft(data, vk) - 1));
            data.setDirty();
        } catch (IllegalArgumentException ignored) {
        }
    }

    /** warriors out round villages at war with an enemy near; sent home when the enemy has gone */
    private static void warriors(MinecraftServer server, WorldSnapshot w, TribesData data) {
        ServerLevel level = server.overworld();
        for (TownRecord village : OctoWorld.get(server).towns()) {
            Nation tribe = w.nations.get(village.nation());
            if (!isTribe(tribe)) continue;
            String key = keyOf(tribe.id);
            BlockPos c = village.centre();
            List<SoldierEntity> out = OUT.computeIfAbsent(village.id(), k -> new ArrayList<>());
            out.removeIf(s -> !s.isAlive());
            boolean alarm = false;
            if (level.isLoaded(c)) {
                AABB box = new AABB(c).inflate(ALARM);
                for (ServerPlayer pl : level.getEntitiesOfClass(ServerPlayer.class, box)) {
                    Nation pn = w.nationOf(pl.getUUID());
                    if (pn != null && w.relation(tribe.id, pn.id) == Relation.WAR) { alarm = true; break; }
                }
                if (!alarm) for (SoldierEntity s : level.getEntitiesOfClass(SoldierEntity.class, box)) {
                    if (s.nation() != null && w.relation(tribe.id, s.nation()) == Relation.WAR) { alarm = true; break; }
                }
            }
            if (!alarm) {
                for (SoldierEntity s : out) s.discard();
                out.clear();
                continue;
            }
            // a mix of spearmen and bowmen (two spears to a bow), as many as the village has left
            int left = key == null ? WARRIORS : warriorsLeft(data, villageKey(key, village.name()));
            int slot = 0;
            while (out.size() < left && slot < WARRIORS * 3) {
                int i = slot++;
                String gkey = village.id() + ":tribe:" + i;
                if (out.stream().anyMatch(s -> s.isAlive() && gkey.equals(s.garrisonKey()))) continue;
                SoldierEntity s = ModEntities.SOLDIER.get().create(level);
                if (s == null) break;
                double a = Math.PI * 2 * i / WARRIORS;
                int x = c.getX() + (int) Math.round(Math.cos(a) * 12), z = c.getZ() + (int) Math.round(Math.sin(a) * 12);
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                boolean bow = i % 3 == 1;
                ItemStack arm = new ItemStack(bow ? Items.BOW : ModItems.NATIVE_SPEAR.get());
                s.garrison(tribe.id, gkey, new Vec3(x + 0.5, y, z + 0.5), (float) Math.toDegrees(a) + 90, tribe.culture,
                        bow ? GunItem.Spec.BOW : GunItem.Spec.SPEAR, arm);
                s.moveTo(x + 0.5, y, z + 0.5, (float) Math.toDegrees(a) + 90, 0);
                level.addFreshEntity(s);
                out.add(s);
            }
        }
    }

    // ---- conquest ------------------------------------------------------------------------------------------

    /** an enemy at a village: the nation, and its division if it's a division (null for armed players) */
    private record Occupier(UUID nation, Division division) {}

    private static boolean armed(ServerPlayer p) {
        var it = p.getMainHandItem().getItem();
        return it instanceof GunItem || it instanceof net.minecraft.world.item.SwordItem || it instanceof net.minecraft.world.item.AxeItem
                || it instanceof net.minecraft.world.item.ProjectileWeaponItem || it instanceof net.minecraft.world.item.TridentItem;
    }

    private static Occupier occupier(MinecraftServer server, WorldSnapshot w, UUID tribe, Site s) {
        double r2 = (double) OCCUPY_RANGE * OCCUPY_RANGE;
        Division best = null;
        for (Division d : w.divisions) {
            if (d.training() || !d.placed || !d.embarked.isEmpty() || d.men <= 0) continue;
            if (w.relation(tribe, d.nation) != Relation.WAR) continue;
            double dx = d.x - s.x(), dz = d.z - s.z();
            if (dx * dx + dz * dz > r2) continue;
            if (best == null || d.men > best.men) best = d;
        }
        if (best != null) return new Occupier(best.nation, best);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.level().dimension() != Level.OVERWORLD || p.isSpectator() || !p.isAlive() || !armed(p)) continue;
            Nation n = w.nationOf(p.getUUID());
            if (n == null || w.relation(tribe, n.id) != Relation.WAR) continue;
            double dx = p.getX() - s.x(), dz = p.getZ() - s.z();
            if (dx * dx + dz * dz <= r2) return new Occupier(n.id, null);
        }
        return null;
    }

    /** enemies holding villages: the field-maths fight while no player is about, then the village taken */
    private static boolean conquest(MinecraftServer server, WorldSnapshot w, TribesData data, long now) {
        ServerLevel level = server.overworld();
        boolean changed = false;
        for (Site s : sites(server, data)) {
            UUID tribe = nationId(s.people());
            if (!w.nations.containsKey(tribe)) continue;
            Occupier o = occupier(server, w, tribe, s);
            if (o == null) {
                if (data.holding.remove(s.key()) != null) data.setDirty();
                continue;
            }
            int left = warriorsLeft(data, s.key());
            int live = s.town() == null ? 0 : (int) OUT.getOrDefault(s.town().id(), List.of()).stream().filter(SoldierEntity::isAlive).count();
            boolean loaded = s.town() != null && level.isLoaded(s.town().centre());
            if (left > 0) {
                data.holding.remove(s.key());
                // nobody about to see it: the division and the warriors fight it out by the numbers
                if (o.division() != null && !loaded && live == 0 && now % (SKIRMISH_SECONDS * 20L) < 40)
                    changed |= skirmish(server, w, data, s, o.division(), left);
                continue;
            }
            if (live > 0) continue;
            Long since = data.holding.get(s.key());
            if (since == null) {
                data.holding.put(s.key(), now);
                data.setDirty();
                Nation n = w.nations.get(o.nation());
                if (n != null) tell(server, n, "§6" + s.v().name() + " of the " + s.p().name() + " has no warriors left. Hold it "
                        + OCCUPY_SECONDS + " seconds to take it and its land.");
                continue;
            }
            if (now - since >= OCCUPY_SECONDS * 20L) {
                conquer(server, w, data, s, o);
                changed = true;
            }
        }
        return changed;
    }

    /** one round of a division against a village's warriors, by the numbers and the pike rule */
    private static boolean skirmish(MinecraftServer server, WorldSnapshot w, TribesData data, Site s, Division d, int left) {
        int kills = Math.max(1, (int) Math.round(d.men * 0.02 * d.equipment));
        int losses = (int) Math.round(left * 0.6 * Field.meleeEdge(d));
        kills = Math.min(kills, left);
        data.warriors.put(s.key(), left - kills);
        d.men = Math.max(1, d.men - losses);
        if (s.town() != null) {
            TownState st = TownData.get(server).state(s.town().id());
            st.population = Math.max(0, st.population - kills);
            TownData.get(server).setDirty();
        }
        data.setDirty();
        Nation n = w.nations.get(d.nation);
        if (n != null) tell(server, n, d.name + " fought the warriors of " + s.v().name() + ": " + kills + " of them fell, "
                + losses + " of ours. " + (left - kills) + " warriors left.");
        return true;
    }

    /** the village falls: its land to the conqueror, its people carried off or scattered, the council house empty */
    static void conquer(MinecraftServer server, WorldSnapshot w, TribesData data, Site s, Occupier o) {
        UUID tribe = nationId(s.people());
        Nation tribeN = w.nations.get(tribe), victor = w.nations.get(o.nation());
        ServerLevel level = server.overworld();
        // the homeland round this village, where it isn't another standing village's of the same people, nor claimed
        int cx = Math.floorDiv(s.x(), 16), cz = Math.floorDiv(s.z(), 16), r = s.p().homelandChunks();
        List<Site> others = sites(server, data).stream().filter(x -> x.people().equals(s.people()) && !x.key().equals(s.key())).toList();
        int land = 0;
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > r * r + r) continue;
                long c = ChunkPos.asLong(cx + dx, cz + dz);
                UUID had = w.claims.get(c);
                if (had != null && !had.equals(tribe)) continue;
                boolean theirs = false;
                for (Site x : others) {
                    int ox = cx + dx - Math.floorDiv(x.x(), 16), oz = cz + dz - Math.floorDiv(x.z(), 16), orr = x.p().homelandChunks();
                    if (ox * ox + oz * oz <= orr * orr + orr) { theirs = true; break; }
                }
                if (theirs) continue;
                if (Seas.isOpenSea(level, cx + dx, cz + dz)) continue;
                w.claims.put(c, o.nation());
                land++;
            }
        // the people: captives for a slave-holding conqueror (world.Bondage), else they scatter
        int people = UNBUILT_PEOPLE;
        TownData towns = TownData.get(server);
        if (s.town() != null) {
            TownState st = towns.state(s.town().id());
            people = Math.max(0, st.population) + Math.max(0, st.enslaved);
            st.population = 0;
            st.enslaved = 0;
            List<SoldierEntity> out = OUT.remove(s.town().id());
            if (out != null) out.forEach(SoldierEntity::discard);
            for (ChunkPos c : s.town().claims()) {
                long k = c.toLong();
                if (tribe.equals(w.claims.get(k))) w.claims.put(k, o.nation());
            }
            if (tribeN != null && s.town().id().equals(tribeN.capital)) tribeN.capital = null;
            OctoWorld.get(server).setNation(server, s.town(), null);   // the council house stands empty: take it over
            for (var e : level.getAllEntities())
                if (e instanceof dev.octocraft.citizen.CitizenEntity c && s.town().id().equals(c.town())) c.discard();
        }
        String fate;
        if (victor != null && Bondage.holdsSlaves(victor) && people > 0) {
            int carried = people;
            if (o.division() != null) {
                o.division().captives += carried;                    // they march with the column (Bondage puts them to work)
                fate = carried + " of its people are captives with " + o.division().name + ". March them to one of your towns.";
            } else {
                TownRecord home = nearestTown(server, o.nation(), s.x(), s.z());
                if (home != null) {
                    towns.state(home.id()).enslaved += carried;
                    fate = carried + " of its people were taken to " + home.name() + " as bonded workers.";
                } else fate = "its people scattered: you have no town to take them to.";
            }
        } else fate = "its people scattered into the hills.";
        towns.setDirty();
        data.taken.put(s.key(), o.nation());
        data.holding.remove(s.key());
        data.warriors.remove(s.key());
        data.setDirty();
        w.homelandChanged();
        homelands(server, w, data);
        String who = victor == null ? "?" : victor.name;
        dev.octocraft.world.diplo.DiplomacyService.broadcast(server, Component.literal("§6" + who + " took " + s.v().name() + " of the " + s.p().name() + " (" + land + " chunks of land)."));
        if (victor != null) tell(server, victor, "§a" + s.v().name() + " is yours: " + land + " chunks of land, and " + fate
                + " Its council house stands empty for you to take over.");
        Octocraft.LOGGER.info("Village {} of the {} taken by {}: {} chunks, {} people", s.v().name(), s.p().name(), who, land, people);
        if (gone(s.p(), s.people(), data) && tribeN != null) {         // the last village: the people are gone
            Disband.removeNation(server, w, tribeN);
            data.grievance.keySet().removeIf(k -> k.startsWith(tribe.toString()));
            data.warSince.keySet().removeIf(k -> k.startsWith(tribe.toString()));
            dev.octocraft.world.diplo.DiplomacyService.broadcast(server, Component.literal("§6The " + s.p().name() + " are no more: their last village has fallen."));
        }
        OctoWorldData.get(server).setDirty();
    }

    private static TownRecord nearestTown(MinecraftServer server, UUID nation, int x, int z) {
        TownRecord best = null;
        double bd = Double.MAX_VALUE;
        for (TownRecord t : OctoWorld.get(server).towns()) {
            if (!nation.equals(t.nation())) continue;
            double d = Math.hypot(t.centre().getX() - x, t.centre().getZ() - z);
            if (d < bd) { bd = d; best = t; }
        }
        return best;
    }

    private static void tell(MinecraftServer server, Nation n, String msg) {
        Component c = Component.literal(msg);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (n.members.contains(p.getUUID())) p.sendSystemMessage(c);
    }

    // ---- the trade in captives (BondedTrade) --------------------------------------------------------------

    /** does this native nation sell captives ({@code sells_captives} in its data)? clientSide: from the synced copy */
    public static boolean sellsCaptives(UUID nation, boolean clientSide) {
        if (nation == null) return false;
        if (!clientSide) {
            String k = keyOf(nation);
            People p = k == null ? null : DEFS.server().get(k);
            return p != null && p.sellsCaptives();
        }
        for (var e : DEFS.client().entrySet())
            if (nationId(e.getKey()).equals(nation)) return e.getValue().sellsCaptives();
        return false;
    }

    /** a village still standing: where it is, and its town if built */
    public record Place(String name, int x, int z, @javax.annotation.Nullable TownRecord town) {}

    /** the people's village still standing nearest (x, z), or null */
    @javax.annotation.Nullable
    public static Place villageNear(MinecraftServer server, UUID tribe, int x, int z) {
        String key = keyOf(tribe);
        if (key == null) return null;
        Place best = null;
        double bd = Double.MAX_VALUE;
        for (Site s : sites(server, TribesData.get(server))) {
            if (!s.people().equals(key)) continue;
            double d = Math.hypot(s.x() - x, s.z() - z);
            if (d < bd) { bd = d; best = new Place(s.v().name(), s.x(), s.z(), s.town()); }
        }
        return best;
    }

    // ---- devtests ------------------------------------------------------------------------------------------

    /** devtest: build a people's first village (the first one not built yet) now at (x, z) under its own name, so its homeland moves there with it */
    public static String foundNow(MinecraftServer server, String key, int x, int z) {
        People p = DEFS.server().get(key);
        if (p == null) return "no people " + key;
        WorldSnapshot w = OctoWorldData.get(server).state;
        Nation n = w.nations.get(nationId(key));
        if (n == null) {
            n = new Nation(nationId(key), p.name(), p.rgb(), UUID.nameUUIDFromBytes(("octocraft:chief:" + key).getBytes(StandardCharsets.UTF_8)));
            n.culture = "native_" + p.style();
            w.nations.put(n.id, n);
        }
        UUID id = n.id;
        Village v = null;                                            // one village of a name: the first not built yet
        for (Village c : p.villages())                               // (an earlier test may have built the first)
            if (OctoWorld.get(server).towns().stream().noneMatch(t -> id.equals(t.nation()) && t.name().equals(c.name()))) { v = c; break; }
        if (v == null) return "already built";
        boolean ok = found(server.overworld(), w, n, p, v, x, z);
        if (ok) homelands(server, w, TribesData.get(server));
        return ok ? "built" : "not built";
    }

    /** devtest: the village key of a people's first village */
    public static String firstVillage(String key) {
        People p = DEFS.server().get(key);
        return p == null ? null : villageKey(key, p.villages().get(0).name());
    }

    private Tribes() {}
}
