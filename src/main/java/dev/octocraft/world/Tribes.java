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
 *       {@code radius_km}, synced as circles, never as chunk claims). Nobody can claim or settle it but by taking the village in a
 *       war. A foreign town inside it, or claims inside it (from before that rule),
 *       is a grievance of 2, a foreign town within {@link #ENCROACH_KM} of a village a grievance of 1, counted every
 *       {@link #REVIEW_SECONDS} up to {@link #GRIEVANCE_MAX}. They resent it and won't trade, but a people never makes war
 *       on a nation that isn't native: only that nation can declare it (the user's rule, 2026-12-15);</li>
 *   <li><b>war:</b> each village has {@link #WARRIORS} warriors, spearmen and bowmen (no firearms), who turn out when an
 *       enemy comes near; with no player about, a division in the village fights them by the field maths and the pike
 *       rule ({@link Field#meleeEdge(Division)});</li>
 *   <li><b>conquest:</b> an enemy (a division, or an armed player of a nation at war with them) who holds a village with
 *       no warriors left for {@link #OCCUPY_SECONDS} takes it: its homeland becomes the conqueror's land (claims), its
 *       council house stands empty for the conqueror to take over, its people are carried off as captives by a
 *       slave-holding conqueror (world.Bondage) or scatter. A people whose last village falls is gone;</li>
 *   <li><b>peace:</b> a nation may go to war with a people, and they answer offers of peace, embassies and trade and take gifts by fixed rules (diplo.NativeDiplomacy); a peace brings a truce.</li>
 * </ul>
 * Minimal tech: no armies on the march, fleets or research; they don't expand.
 */
public final class Tribes {
    /**
     * A village: its real place, its {@code size} ("hamlet", "town" or "city": {@link #homes} dwellings round the council
     * house, a town's claim for a city) and the town {@code buildings} (ids of data/octocraft/town_building) built round
     * it with it, a bazaar or the Taj Mahal: real town buildings that pass to whoever takes the village.
     */
    public record Village(String name, double lon, double lat, String size, List<String> buildings) {
        public static final Codec<Village> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(Village::name),
                Codec.DOUBLE.fieldOf("lon").forGetter(Village::lon),
                Codec.DOUBLE.fieldOf("lat").forGetter(Village::lat),
                Codec.STRING.optionalFieldOf("size", "hamlet").forGetter(Village::size),
                Codec.STRING.listOf().optionalFieldOf("buildings", List.of()).forGetter(Village::buildings)
        ).apply(i, Village::new));

        public Village(String name, double lon, double lat) { this(name, lon, lat, "hamlet", List.of()); }

        /** where it stands on the map, blocks */
        public int x() { return (int) Math.floor(MapScale.x(lon)); }

        public int z() { return (int) Math.floor(MapScale.z(lat)); }

        /** dwellings round the council house */
        public int homes() {
            return switch (size) {
                case "city" -> 12;
                case "town" -> 8;
                default -> 5;
            };
        }

        /** its town's level (the claim it holds): a city a town's, room for its ring of buildings */
        public SettlementTier tier() { return "city".equals(size) ? SettlementTier.TOWN : SettlementTier.SETTLEMENT; }
    }

    /**
     * A native people. {@code style}: its native style (the nation's culture {@code native_<style>}, the warriors' dress);
     * {@code town_style}: for a native state (2026-12-13), the civilised town style its villages are built in (the Indian
     * princely states build "indian": its halls, havelis and bazaars), else its own {@code native_<style>} huts.
     * {@code sells_captives} (optional, default false): the people sell captives to slaveholding nations
     * (world/BondedTrade, diplo.NativeDiplomacy#buyCaptives), as the period's slave-trading states did.
     */
    public record People(String name, String style, String townStyle, String color, double radiusKm, List<Village> villages,
                         boolean sellsCaptives) {
        public static final Codec<People> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(People::name),
                Codec.STRING.fieldOf("style").forGetter(People::style),
                Codec.STRING.optionalFieldOf("town_style", "").forGetter(People::townStyle),
                Codec.STRING.optionalFieldOf("color", "#8A5A3A").forGetter(People::color),
                Codec.DOUBLE.optionalFieldOf("radius_km", 100.0).forGetter(People::radiusKm),
                Village.CODEC.listOf().fieldOf("villages").forGetter(People::villages),
                Codec.BOOL.optionalFieldOf("sells_captives", false).forGetter(People::sellsCaptives)
        ).apply(i, People::new));

        /** the nation's culture */
        public String culture() { return "native_" + style; }

        /** the town style its villages are built in */
        public String buildStyle() {
            if (!townStyle.isEmpty() && dev.octocraft.town.Defs.STYLES.server().containsKey(townStyle)) return townStyle;
            return culture();
        }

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
    public static int REVIEW_SECONDS = 300, GRIEVANCE_MAX = 2;
    /** a village's warriors at full strength; they come back one per review while no enemy is near */
    public static int WARRIORS = 8;
    /** blocks: an enemy this near a village at war calls out its warriors */
    public static int ALARM = 96;
    /** blocks: an enemy this near a village's centre holds it */
    public static int OCCUPY_RANGE = 96;
    /** a division holding it from further off than this is out of reach of the warriors: they fight by the numbers though somebody is watching */
    private static final int CONTACT = 48;
    /** an enemy holding a village with no warriors left this long takes it */
    public static int OCCUPY_SECONDS = 45;
    /** seconds between rounds of the field-maths fight for a village (no player about) */
    public static int SKIRMISH_SECONDS = 20;
    /** a village that couldn't be built is tried again after this long */
    public static int FAIL_RETRY_SECONDS = 1800;
    /** the people of a village never built (taken by a division far from every player) */
    public static int UNBUILT_PEOPLE = 20;
    /** a homeland circle is never wider than this, chunks (the synced state stays small) */
    public static int MAX_HOMELAND_CHUNKS = 10;
    /**
     * chunks between a native village and the next native village (a city's claim is 4 chunks round it, so two never
     * overlap); toward the players' towns the usual minChunksBetweenTowns holds both ways. India's cities stand thick.
     */
    public static int NATIVE_SPACING = 9;
    /** villages built in one round of the tick (every 2 s): a city is some twenty buildings put up at once */
    public static int FOUND_PER_ROUND = 1;

    /**
     * peoples taken out of the game (2026-12-14: Japan but for the Ainu and Ryukyu, and the Chinese heartland, left open
     * for players). Worlds that already have them lose their nation, land and homeland; buildings stay as plain blocks.
     */
    private static final List<String> RETIRED = List.of("qing_zhili", "qing_shandong", "qing_shanxi", "qing_shaanxi", "qing_gansu",
            "qing_henan", "qing_jiangsu", "qing_anhui", "qing_zhejiang", "qing_jiangxi", "qing_hubei", "qing_hunan", "qing_sichuan",
            "tokugawa", "kamigata", "satsuma", "choshu", "tosa", "ouetsu");

    /** a retired people's nation still in this world is dissolved (unless a datapack brings the people back) */
    private static boolean retire(MinecraftServer server, WorldSnapshot w) {
        boolean changed = false;
        for (String key : RETIRED) {
            Nation n = w.nations.get(nationId(key));
            if (n == null || DEFS.server().containsKey(key)) continue;
            Disband.removeNation(server, w, n);
            Octocraft.LOGGER.info("The {} are no longer a native people: removed from this world", n.name);
            changed = true;
        }
        if (changed) w.homelandChanged();
        return changed;
    }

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

    /** the style a native nation builds in (a native state's civilised style, else its huts), or null if not a people */
    public static String buildStyleOf(Nation n) {
        String k = n == null ? null : keyOf(n.id);
        People p = k == null ? null : DEFS.server().get(k);
        return p == null ? null : p.buildStyle();
    }

    static String villageKey(String people, String village) { return people + "/" + village; }

    /** builds a village (found, or a devtest's stand-in) */
    @FunctionalInterface
    interface Founder { boolean found(ServerLevel level, WorldSnapshot w, Nation n, People p, Village v, int x, int z); }

    /** a village as it stands now: where, its town if built */
    private record Site(String people, People p, Village v, String key, int x, int z, TownRecord town) {}

    /** once per world (the user's wish, 2026-12-15): every war between a people and another nation ends, all keep what they hold */
    private static boolean whitePeace(WorldSnapshot w, TribesData data) {
        data.whitePeace = true;
        data.setDirty();
        int ended = 0;
        for (Nation t : w.nations.values()) {
            if (!isTribe(t)) continue;
            for (Nation n : w.nations.values()) {
                if (isTribe(n) || w.relation(t.id, n.id) != Relation.WAR) continue;
                w.setRelation(t.id, n.id, Relation.NEUTRAL);
                String k = dev.octocraft.world.diplo.NativeDiplomacy.key(t.id, n.id);
                data.warSince.remove(k);
                data.warBegan.remove(k);
                data.gifted.remove(k);
                ended++;
                Octocraft.LOGGER.info("White peace between the {} and {}", t.name, n.name);
            }
        }
        Octocraft.LOGGER.info("White peace with the native peoples: {} wars ended", ended);
        return ended > 0;
    }

    public static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (now % 40 != 7 || DEFS.server().isEmpty()) return;
        WorldSnapshot w = OctoWorldData.get(server).state;
        TribesData data = TribesData.get(server);
        boolean changed = retire(server, w);
        if (!data.whitePeace) changed |= whitePeace(w, data);
        if (!data.handedOver) changed |= handOver(server, w, data);
        changed |= owed(server, w, data);
        // lazy: a village is only built when a player comes near (FOUND_RANGE), at most FOUND_PER_ROUND a round; until
        // then it is a homeland circle and a line of data. The rest of the round walks the villages once.
        Map<String, TownRecord> built = built(server);
        List<double[]> players = new ArrayList<>();
        for (ServerPlayer pl : server.getPlayerList().getPlayers()) if (pl.level() == server.overworld()) players.add(new double[]{pl.getX(), pl.getZ()});
        int[] budget = {FOUND_PER_ROUND};
        for (var e : DEFS.server().entrySet())
            changed |= people(server, w, data, e.getKey(), e.getValue(), now, built, players, budget, Tribes::found, true);
        if (budget[0] < FOUND_PER_ROUND) built = built(server);
        List<Site> sites = sites(data, built);
        changed |= homelands(w, sites);
        if (now % (REVIEW_SECONDS * 20L) < 40) changed |= review(server, w, data, now);
        warriors(server, w, data);
        changed |= conquest(server, w, data, now, sites);
        if (changed) {
            OctoWorldData.get(server).setDirty();
            data.setDirty();
            dev.octocraft.network.OctoNetwork.syncAll(server);
        }
    }

    /** the villages standing as towns, by village key */
    private static Map<String, TownRecord> built(MinecraftServer server) {
        Map<String, TownRecord> built = new HashMap<>();
        for (TownRecord t : OctoWorld.get(server).towns()) {
            String k = keyOf(t.nation());
            if (k != null) built.put(villageKey(k, t.name()), t);
        }
        return built;
    }

    /**
     * once per world: the villages taken while conquest left them empty become their takers' towns, where they still hold
     * the land, with the people who come back to them; those never built are owed ({@link #owed}). Villages taken in peace
     * had been given the ruler's looks: they get their own back.
     */
    private static boolean handOver(MinecraftServer server, WorldSnapshot w, TribesData data) {
        data.handedOver = true;
        data.setDirty();
        OctoWorld world = OctoWorld.get(server);
        TownData towns = TownData.get(server);
        int given = 0;
        for (var e : data.taken.entrySet()) {
            int cut = e.getKey().indexOf('/');
            People p = DEFS.server().get(e.getKey().substring(0, cut));
            if (p == null) continue;
            String name = e.getKey().substring(cut + 1);
            Village v = p.villages().stream().filter(x -> x.name().equals(name)).findFirst().orElse(null);
            if (v == null) continue;
            TownRecord town = null;
            for (TownRecord t : world.towns())
                if (t.name().equals(name) && Math.hypot(t.centre().getX() - v.x(), t.centre().getZ() - v.z()) < 400) town = t;
            if (town != null && town.nation() != null) {                  // taken in peace, or taken over with a charter
                TownState st = towns.state(town.id());
                if (!st.style.equals(p.buildStyle()) && !st.buildings.isEmpty() && st.buildings.getFirst().style.equals(p.buildStyle())) { st.style = p.buildStyle(); st.ownWays = true; }
                continue;
            }
            int x = town != null ? town.centre().getX() : v.x(), z = town != null ? town.centre().getZ() : v.z();
            Nation n = w.nations.get(w.claims.getOrDefault(ChunkPos.asLong(x >> 4, z >> 4), e.getValue()));
            if (n == null || isTribe(n)) continue;
            if (town == null) { data.owed.put(e.getKey(), n.id); continue; }
            TownState st = towns.state(town.id());
            st.style = p.buildStyle();
            st.ownWays = true;
            if (st.population <= 0) st.population = UNBUILT_PEOPLE / 2;
            world.setNation(server, town, n.id);
            if (n.capital == null) n.capital = town.id();
            tell(server, n, "§a" + name + " of the " + p.name() + " is one of your towns now, in its people's own ways. If you don't want it, right-click it on the map to disband it.");
            given++;
        }
        towns.setDirty();
        Octocraft.LOGGER.info("Conquered villages: {} handed to their takers, {} never built to go up as theirs", given, data.owed.size());
        return given > 0;
    }

    private static final net.minecraft.server.level.TicketType<ChunkPos> SITE = net.minecraft.server.level.TicketType.create("octocraft_village",
            java.util.Comparator.comparingLong(ChunkPos::toLong), 200);

    /** a village taken before it was ever built goes up as its taker's town: one at a time, its land loaded for it first */
    private static boolean owed(MinecraftServer server, WorldSnapshot w, TribesData data) {
        if (data.owed.isEmpty()) return false;
        var e = data.owed.entrySet().iterator().next();
        String vk = e.getKey();
        int cut = vk.indexOf('/');
        People p = DEFS.server().get(vk.substring(0, cut));
        Nation n = w.nations.get(e.getValue());
        Village v = p == null ? null : p.villages().stream().filter(x -> x.name().equals(vk.substring(cut + 1))).findFirst().orElse(null);
        if (v == null || n == null) { data.owed.remove(vk); data.setDirty(); return false; }
        ServerLevel level = server.overworld();
        ChunkPos c = new ChunkPos(v.x() >> 4, v.z() >> 4);
        level.getChunkSource().addRegionTicket(SITE, c, 6, c);
        for (int dx = -5; dx <= 5; dx++)
            for (int dz = -5; dz <= 5; dz++) if (level.getChunkSource().getChunkNow(c.x + dx, c.z + dz) == null) return false;
        data.owed.remove(vk);
        data.setDirty();
        java.util.Set<UUID> before = new java.util.HashSet<>();
        for (TownRecord t : OctoWorld.get(server).towns()) before.add(t.id());
        boolean ok = found(level, w, n, p, v, v.x(), v.z());
        for (TownRecord t : new ArrayList<>(OctoWorld.get(server).towns())) {
            if (before.contains(t.id()) || !n.id.equals(t.nation())) continue;
            TownData.get(server).state(t.id()).style = p.buildStyle();
            TownData.get(server).state(t.id()).ownWays = true;
            if (n.capital == null) n.capital = t.id();
            Landmarks.acquired(server, n, t);
            TownState st = TownData.get(server).state(t.id());
            st.population = Math.min(st.population, UNBUILT_PEOPLE);
            TownData.get(server).setDirty();
        }
        tell(server, n, ok ? "§a" + v.name() + " of the " + p.name() + " stands as one of your towns, in its people's own ways."
                : v.name() + " of the " + p.name() + " has no room for a village clear of other towns: its land is yours all the same.");
        return true;
    }

    /** every village of every people still standing, where it is now */
    private static List<Site> sites(MinecraftServer server, TribesData data) {
        return sites(data, built(server));
    }

    private static List<Site> sites(TribesData data, Map<String, TownRecord> built) {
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

    /** the people's nation, and any village a player has come near built ({@code budget}: villages still to build this round) */
    private static boolean people(MinecraftServer server, WorldSnapshot w, TribesData data, String key, People p, long now,
                                  Map<String, TownRecord> builtNow, List<double[]> players, int[] budget, Founder founder,
                                  boolean needLoaded) {
        UUID id = nationId(key);
        boolean changed = false;
        Nation n = w.nations.get(id);
        if (gone(p, key, data)) return false;
        if (n == null) {
            n = new Nation(id, p.name(), p.rgb(), UUID.nameUUIDFromBytes(("octocraft:chief:" + key).getBytes(StandardCharsets.UTF_8)));
            n.culture = p.culture();
            w.nations.put(id, n);
            changed = true;
        } else if (!p.culture().equals(n.culture)) {                  // the people's style changed in the data
            n.culture = p.culture();
            changed = true;
        }
        if (players.isEmpty() || budget[0] <= 0) return changed;
        ServerLevel level = server.overworld();
        OctoWorld world = OctoWorld.get(server);
        for (Village v : p.villages()) {
            String vk = villageKey(key, v.name());
            if (data.taken.containsKey(vk) || builtNow.containsKey(vk)) continue;
            int x = v.x(), z = v.z();
            boolean near = false;
            for (double[] pl : players)
                if (Math.abs(pl[0] - x) < FOUND_RANGE && Math.abs(pl[1] - z) < FOUND_RANGE
                        && Math.hypot(pl[0] - x, pl[1] - z) < FOUND_RANGE) { near = true; break; }
            if (!near) continue;
            Long failedAt = data.failed.get(vk);
            if (failedAt != null && now - failedAt < FAIL_RETRY_SECONDS * 20L) continue;
            if (needLoaded && !level.isLoaded(new BlockPos(x, 0, z))) continue;
            if (budget[0] <= 0) break;
            budget[0]--;
            if (founder.found(level, w, n, p, v, x, z)) {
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
        return homelands(w, sites(server, data));
    }

    private static boolean homelands(WorldSnapshot w, List<Site> sites) {
        Map<String, List<Integer>> circles = new HashMap<>();
        for (Site s : sites) {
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

    /** the council house at the village's place, its own buildings and its dwellings round it */
    static boolean found(ServerLevel level, WorldSnapshot w, Nation n, People p, Village v, int x, int z) {
        // the site: the real place if it is dry, gentle and clear of other towns, else the nearest spot that is,
        // searched in rings out to 256 blocks (villages on the Earth map sit on real, often steep ground)
        OctoWorld world = OctoWorld.get(level.getServer());
        int[] best = null;
        int bestSpread = Integer.MAX_VALUE;
        search:
        for (int r = 0; r <= 256; r += 16)
            for (int a = 0, steps = r == 0 ? 1 : 12; a < steps; a++) {
                int xx = x + (int) Math.round(r * Math.cos(a * Math.PI * 2 / steps)), zz = z + (int) Math.round(r * Math.sin(a * Math.PI * 2 / steps));
                if (r > 64 && !level.hasChunk(xx >> 4, zz >> 4)) continue;      // far rings: only what is loaded already (256 blocks round would stall the server)
                if (Seas.isOpenSea(level, xx >> 4, zz >> 4)) continue;
                if (!spaced(world, w, xx, zz)) continue;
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
        String style = p.buildStyle();
        var placed = TownService.placeTown(level, new BlockPos(x, y, z), Direction.SOUTH, v.name(), style, n.id, Math.min(NATIVE_SPACING,
                dev.octocraft.OctoConfig.MIN_CHUNKS_BETWEEN_TOWNS.get()));
        if (placed.town() == null) {
            Octocraft.LOGGER.info("Village {} of the {} not placed: {}", v.name(), p.name(), placed.error() == null ? "" : placed.error().getString());
            return false;
        }
        TownRecord town = placed.town();
        if (town.tier() != v.tier()) world.setTier(level.getServer(), town, v.tier());
        int[] got = buildRound(level, town, p, v, style);
        Octocraft.LOGGER.info("Village {} of the {} ({}, {}) built at {}, {} (ground {}, slope {}): {} of {} buildings, {} of {} dwellings",
                v.name(), p.name(), style, v.size(), x, z, y, bestSpread, got[0], v.buildings().size(), got[1], v.homes());
        return true;
    }

    /**
     * a native village may stand here: {@link #NATIVE_SPACING} chunks from every other native village, the usual
     * minChunksBetweenTowns from every other town (the players' and conquered villages)
     */
    static boolean spaced(OctoWorld world, WorldSnapshot w, int x, int z) {
        int need = dev.octocraft.OctoConfig.MIN_CHUNKS_BETWEEN_TOWNS.get();
        int cx = x >> 4, cz = z >> 4;
        for (TownRecord t : world.towns()) {
            if (!t.dimension().equals(Level.OVERWORLD)) continue;
            int d = Math.max(Math.abs((t.centre().getX() >> 4) - cx), Math.abs((t.centre().getZ() >> 4) - cz));
            boolean nativeTown = t.nation() != null && isTribe(w.nations.get(t.nation()));
            if (d < (nativeTown ? Math.min(NATIVE_SPACING, need) : need)) return false;
        }
        return true;
    }

    /** one building to put up round the council house: its type, design and the most the ground under it may vary */
    private record Item(BuildingTypes.Entry entry, int variant, int relief, boolean home) {}

    /**
     * the village's own buildings (the largest first: a Taj Mahal before a bazaar) and then its dwellings in rings round
     * the council house, each on the gentlest site near its place that the town's placement rules allow
     * ({@link dev.octocraft.town.Placement#site}: on the village's land, clear of the other buildings, not over water,
     * ground not too rough), facing in. A building with no such site is left out and logged. {built, dwellings}.
     */
    static int[] buildRound(ServerLevel level, TownRecord town, People p, Village v, String style) {
        MinecraftServer server = level.getServer();
        TownState st = TownData.get(server).state(town.id());
        var types = BuildingTypes.server();
        var land = dev.octocraft.town.Placement.land(level, c -> false);
        // the council house's footprint: the rings start outside it
        var hallEntry = BuildingTypes.get(BuildingTypes.TOWN_HALL).orElseThrow();
        var hall = st.buildings.getFirst();
        var hb = hall.template(hallEntry).box(hall.origin, hall.rotation);
        int cx = (hb.minX() + hb.maxX()) / 2, cz = (hb.minZ() + hb.maxZ()) / 2;
        int hallR = Math.max(hb.getXSpan(), hb.getZSpan()) / 2;
        int relief = Math.max(6, dev.octocraft.OctoConfig.BUILDING_MAX_RELIEF.get());
        List<Item> own = new ArrayList<>();
        for (String id : v.buildings()) {
            ResourceLocation rl = id.contains(":") ? ResourceLocation.tryParse(id) : Octocraft.id(id);
            var e = rl == null ? java.util.Optional.<BuildingTypes.Entry>empty() : BuildingTypes.get(rl);
            if (e.isEmpty()) {
                Octocraft.LOGGER.warn("Village {} of the {}: no building {}", v.name(), p.name(), id);
                continue;
            }
            own.add(new Item(e.get(), 0, relief, false));
        }
        own.sort((a, b) -> Integer.compare(area(b, style), area(a, style)));
        List<Item> items = new ArrayList<>(own);
        var housing = BuildingTypes.get(ResourceLocation.fromNamespaceAndPath(Octocraft.MOD_ID, "workers_housing"));
        if (housing.isPresent()) for (int i = 0; i < v.homes(); i++) items.add(new Item(housing.get(), i % 3, 6, true));
        int ownDone = 0, homesDone = 0, homeIndex = 0, ownIndex = 0;
        for (Item it : items) {
            // the village's own buildings spread round the front half first, the dwellings evenly all round
            double angle = it.home()
                    ? Math.PI * 2 * homeIndex++ / Math.max(1, v.homes()) + Math.PI / Math.max(1, v.homes())
                    : Math.PI / 2 + Math.PI * 2 * ownIndex++ / Math.max(1, own.size());
            var tpl = it.entry().template(style, it.variant());
            int half = Math.max(tpl.sizeX, tpl.sizeZ) / 2;
            int base = hallR + half + 4;
            Spot best = null;
            String why = "no ground";
            for (int ring = 0; ring < 8 && best == null; ring++) {
                int radius = base + ring * 6;
                for (double da : new double[] {0, 0.2, -0.2, 0.4, -0.4, 0.65, -0.65}) {
                    double a = angle + da;
                    int hx = cx + (int) Math.round(Math.cos(a) * radius), hz = cz + (int) Math.round(Math.sin(a) * radius);
                    Direction face = Math.abs(Math.cos(a)) > Math.abs(Math.sin(a)) ? (Math.cos(a) > 0 ? Direction.WEST : Direction.EAST)
                            : (Math.sin(a) > 0 ? Direction.NORTH : Direction.SOUTH);
                    var rot = TownService.rotationFacing(face);
                    int[] g = ground(level, hx, hz, Math.max(4, half));
                    if (g[2] > 0) { why = "water"; continue; }
                    if (g[1] > it.relief()) { why = "ground varies by " + g[1]; continue; }
                    BlockPos origin = tpl.originCentredOn(new BlockPos(hx, g[0], hz), rot);
                    String err = dev.octocraft.town.Placement.site(town, st, types, it.entry(), it.variant(), origin, rot, land);
                    if (err != null) { why = err; continue; }
                    if (best == null || g[1] < best.spread()) best = new Spot(new BlockPos(hx, g[0], hz), rot, g[1]);
                }
            }
            if (best == null) {
                if (!it.home()) Octocraft.LOGGER.info("Village {} of the {}: no room for its {} ({})", v.name(), p.name(), it.entry().type().name(), why);
                continue;
            }
            TownService.placeComplete(level, town, it.entry(), best.ground(), best.rot(), style, it.variant());
            if (it.home()) homesDone++; else ownDone++;
        }
        return new int[] {ownDone, homesDone};
    }

    private record Spot(BlockPos ground, net.minecraft.world.level.block.Rotation rot, int spread) {}

    private static int area(Item it, String style) {
        var t = it.entry().template(style, it.variant());
        return t.sizeX * t.sizeZ;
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
                level.getChunk(gx >> 4, gz >> 4);                        // not loaded, it would read as flat ground at the bottom of the world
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

    /** every few minutes: grievances over land taken, warriors back */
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
            if (tribe == null || data.ceded.contains(e.getLongKey())) continue;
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
            if (g == e.getValue()) tell(server, other, "§6The " + tribe.name + " say " + at[0] + " stands on their land. They won't trade with you while you press on them.");
            if (g > GRIEVANCE_MAX) data.grievance.put(e.getKey(), GRIEVANCE_MAX);     // resentment, never war
        }
        // wars the peoples began themselves under the old rule (only those are in warSince) end at once
        for (var it = data.warSince.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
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

    /** have at least half of this people's warriors fallen (over all its villages still standing)? */
    public static boolean broken(TribesData data, UUID tribe) {
        String key = keyOf(tribe);
        People p = key == null ? null : DEFS.server().get(key);
        if (p == null) return false;
        int left = 0, full = 0;
        for (Village v : p.villages()) {
            String vk = villageKey(key, v.name());
            if (data.taken.containsKey(vk)) continue;
            left += warriorsLeft(data, vk);
            full += WARRIORS;
        }
        return left * 2 <= full;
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
                    if (pn != null && w.fights(tribe.id, pn.id)) { alarm = true; break; }
                }
                if (!alarm) for (SoldierEntity s : level.getEntitiesOfClass(SoldierEntity.class, box)) {
                    if (s.nation() != null && w.fights(tribe.id, s.nation())) { alarm = true; break; }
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
            if (!w.fights(tribe, d.nation)) continue;
            double dx = d.x - s.x(), dz = d.z - s.z();
            if (dx * dx + dz * dz > r2) continue;
            if (best == null || d.men > best.men) best = d;
        }
        if (best != null) return new Occupier(best.nation, best);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.level().dimension() != Level.OVERWORLD || p.isSpectator() || !p.isAlive() || !armed(p)) continue;
            Nation n = w.nationOf(p.getUUID());
            if (n == null || !w.fights(tribe, n.id)) continue;
            double dx = p.getX() - s.x(), dz = p.getZ() - s.z();
            if (dx * dx + dz * dz <= r2) return new Occupier(n.id, null);
        }
        return null;
    }

    /** enemies holding villages: the field-maths fight while no player is about, then the village taken */
    private static boolean conquest(MinecraftServer server, WorldSnapshot w, TribesData data, long now, List<Site> sites) {
        ServerLevel level = server.overworld();
        boolean changed = false;
        // only a people at war can be attacked: the others' villages are passed by without a look at divisions and players
        java.util.Set<UUID> atWar = new java.util.HashSet<>();
        for (var e : w.relations.entrySet()) {
            if (e.getValue() != Relation.WAR) continue;
            for (String part : e.getKey().split("\\|")) {
                try { atWar.add(UUID.fromString(part)); } catch (IllegalArgumentException ignored) {}
            }
        }
        for (Site s : sites) {
            UUID tribe = nationId(s.people());
            if (!w.nations.containsKey(tribe)) continue;
            Occupier o = atWar.contains(tribe) ? occupier(server, w, tribe, s) : null;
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
                boolean apart = o.division() != null && Math.hypot(o.division().x - s.x(), o.division().z - s.z()) > CONTACT;
                if (o.division() != null && (!loaded && live == 0 || apart) && now % (SKIRMISH_SECONDS * 20L) < 40)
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
        List<SoldierEntity> out = s.town() == null ? null : OUT.get(s.town().id());        // those standing there fall with the numbers
        while (out != null && out.size() > left - kills) out.removeLast().discard();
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

    /** the village falls: it and its land are the conqueror's, its people live on in their own ways (or are carried off, or worse) */
    static void conquer(MinecraftServer server, WorldSnapshot w, TribesData data, Site s, Occupier o) { conquer(server, w, data, s, o, false); }

    /** every village of a people that gives itself up, in peace: nobody is carried off or killed, whatever the standing order */
    public static void annex(MinecraftServer server, WorldSnapshot w, UUID tribe, UUID nation) {
        TribesData data = TribesData.get(server);
        String key = keyOf(tribe);
        for (Site s : sites(server, data)) if (s.people().equals(key)) conquer(server, w, data, s, new Occupier(nation, null), true);
    }

    private static void conquer(MinecraftServer server, WorldSnapshot w, TribesData data, Site s, Occupier o, boolean surrender) {
        UUID tribe = nationId(s.people());
        Nation tribeN = w.nations.get(tribe), victor = w.nations.get(o.nation());
        ServerLevel level = server.overworld();
        // an AI-led state conquers for its overlord, who may give it the land; one without an overlord takes the village alone
        Nation lord = StateAi.led(victor) ? w.nations.get(w.overlordOf(victor.id)) : null;
        Nation ruler = lord != null ? lord : victor;
        UUID holder = ruler == null ? o.nation() : ruler.id;
        boolean round = lord != null || !StateAi.led(victor);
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
                if (round) { w.claims.put(c, holder); land++; } else w.claims.remove(c);
            }
        // the people: captives for a slave-holding conqueror (world.Bondage), else they scatter
        int people = UNBUILT_PEOPLE;
        TownData towns = TownData.get(server);
        Occupation.Policy policy = surrender ? Occupation.Policy.PEACEFUL : victor == null ? Occupation.Policy.REQUISITION : victor.villagePolicy;
        // the village is the conqueror's, in its own people's ways (SettlementService#alignCulture leaves them be). Its people
        // live on there, but for those a slave-holding conqueror carries off (half, unless it takes villages in peace) and a massacre
        boolean massacre = policy == Occupation.Policy.MASSACRE && victor != null;
        boolean enslave = !massacre && policy != Occupation.Policy.PEACEFUL && Bondage.holdsSlaves(victor);
        int plunder = 0;
        if (s.town() != null && o.division() != null && policy != Occupation.Policy.PEACEFUL) {       // the stores go with the column
            TownState st = towns.state(s.town().id());
            for (var e : new ArrayList<>(st.stockpile.entrySet())) {
                int k = st.take(TownState.item(e.getKey()), Math.min(e.getValue(), Occupation.room(o.division())));
                if (k > 0) { o.division().loot.merge(e.getKey(), k, Integer::sum); plunder += k; }
            }
        }
        int carried = 0;
        if (s.town() != null) {
            TownState st = towns.state(s.town().id());
            people = Math.max(0, st.population);
            carried = massacre ? 0 : enslave ? (people + 1) / 2 : 0;
            st.population = massacre ? 0 : people - carried;
            if (massacre) st.enslaved = 0;
            List<SoldierEntity> out = OUT.remove(s.town().id());
            if (out != null) out.forEach(SoldierEntity::discard);
            for (ChunkPos c : s.town().claims()) if (tribe.equals(w.claims.getOrDefault(c.toLong(), tribe))) w.claims.put(c.toLong(), holder);
            if (tribeN != null && s.town().id().equals(tribeN.capital)) tribeN.capital = null;
            st.ownWays = true;
            OctoWorld.get(server).setNation(server, s.town(), ruler == null ? null : ruler.id);
            if (ruler != null && ruler.capital == null) ruler.capital = s.town().id();
            if (ruler != null) Landmarks.acquired(server, ruler, s.town());      // its wonder with it (the Taj Mahal)
            if (massacre)
                for (var e : level.getAllEntities())
                    if (e instanceof dev.octocraft.citizen.CitizenEntity c && s.town().id().equals(c.town())) c.discard();
        } else {
            if (enslave) carried = people / 2;
            if (ruler != null) data.owed.put(s.key(), ruler.id);          // never built: it goes up as their town now
        }
        String fate;
        if (massacre) {
            fate = "its " + people + " people are dead.";
            Occupation.condemned(server, w, victor);
            victor.politicalPower = Math.max(0, victor.politicalPower - Occupation.MASSACRE_PP);
            dev.octocraft.world.diplo.DiplomacyService.broadcast(server, Component.literal("\u00a74" + victor.name + " has massacred the people of " + s.v().name() + ". " + victor.name + " is an outcast among nations."));
        } else if (carried > 0) {
            fate = (people - carried) + " people live on there in their own ways. ";
            if (o.division() != null) {
                o.division().captives += carried;                    // they march with the column (Bondage puts them to work)
                fate += carried + " are captives with " + o.division().name + ": march them to one of your towns.";
            } else {
                TownRecord home = nearestTown(server, o.nation(), s.x(), s.z());
                if (home != null) towns.state(home.id()).enslaved += carried;
                fate += home != null ? carried + " were taken to " + home.name() + " as bonded workers." : "The rest scattered: you have no town to take them to.";
            }
        } else fate = "its " + people + " people live on there in their own ways.";
        towns.setDirty();
        data.taken.put(s.key(), o.nation());
        data.holding.remove(s.key());
        data.warriors.remove(s.key());
        data.setDirty();
        w.homelandChanged();
        homelands(server, w, data);
        String who = victor == null ? "?" : victor.name;
        dev.octocraft.world.diplo.DiplomacyService.broadcast(server, Component.literal("§6" + who + " took " + s.v().name() + " of the " + s.p().name() + " (" + land + " chunks of land" + (lord != null ? ", held by " + lord.name : "") + ")."));
        if (victor != null) tell(server, ruler, "§a" + s.v().name() + " is yours: " + land + " chunks of land, and " + fate
                + (plunder > 0 ? " Your troops carry " + plunder + " goods from its stores." : "")
                + " It is one of your towns now. If you don't want it, right-click it on the map to disband it.");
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
            n.culture = p.culture();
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

    /**
     * devtest: one founding round of the lazy rule for a people, without building (the villages it would build are
     * returned): a player stands at every village of the people if {@code near}, else nowhere near any
     */
    public static List<String> lazyRound(MinecraftServer server, String key, boolean near) {
        People p = DEFS.server().get(key);
        if (p == null) return List.of("no people " + key);
        List<double[]> players = new ArrayList<>();
        if (near) for (Village v : p.villages()) players.add(new double[]{v.x() + 0.5, v.z() + 0.5});
        else players.add(new double[]{1e8, 1e8});
        List<String> chosen = new ArrayList<>();
        TribesData data = TribesData.get(server);
        Map<String, Long> failed = new HashMap<>(data.failed);
        people(server, OctoWorldData.get(server).state, data, key, p, server.overworld().getGameTime(), built(server), players,
                new int[]{FOUND_PER_ROUND}, (level, w, n, pp, v, x, z) -> chosen.add(v.name()), false);
        data.failed.clear();
        data.failed.putAll(failed);
        return chosen;
    }

    /** devtest: the nation takes a built village of a people at once (as a column holding it would) */
    public static boolean conquerNow(MinecraftServer server, String key, String village, UUID nation) {
        TribesData data = TribesData.get(server);
        for (Site s : sites(server, data))
            if (s.people().equals(key) && s.v().name().equals(village)) {
                conquer(server, OctoWorldData.get(server).state, data, s, new Occupier(nation, null));
                return true;
            }
        return false;
    }

    /** devtest: the village key of a people's first village */
    public static String firstVillage(String key) {
        People p = DEFS.server().get(key);
        return p == null ? null : villageKey(key, p.villages().get(0).name());
    }

    private Tribes() {}
}
