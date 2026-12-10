package dev.octocraft.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.octocraft.Octocraft;
import dev.octocraft.registry.ModEntities;
import dev.octocraft.registry.ModItems;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.Deposits;
import dev.octocraft.town.JsonDefs;
import dev.octocraft.town.TownService;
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
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The native peoples, run by the game (decision 4 of the 1830s conversion: the one exception to "no AI nations").
 * Each people (data/octocraft/native_people/*.json, written by tools/natives.py) is a nation of its own with the
 * culture {@code native_<style>}, and its villages stand at their real places on the Earth map. A village is built
 * the first time a player comes near (so the world isn't stamped full of them at once): a council house and a ring
 * of dwellings in the people's own style, with its people living there like any town's.
 *
 * <p>Their whole policy, deliberately simple:
 * <ul>
 *   <li><b>land:</b> a foreign town founded within {@link #ENCROACH} blocks of a village is a grievance, counted
 *       every {@link #REVIEW_SECONDS}; at {@link #WAR_AT} the people go to war with that nation;</li>
 *   <li><b>war:</b> warriors with trade muskets stand to round every village that has an enemy near, firing on the
 *       enemy's men; a warrior killed is one of the village's people lost;</li>
 *   <li><b>peace:</b> after {@link #WAR_SECONDS} of war the people make peace and the grievance starts again from
 *       nothing. A nation may also go to war or make peace with a people by diplomacy like with any nation.</li>
 * </ul>
 * Minimal tech: no armies, fleets or research; they don't expand.
 */
public final class Tribes {
    public record Village(String name, double lon, double lat) {
        public static final Codec<Village> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(Village::name),
                Codec.DOUBLE.fieldOf("lon").forGetter(Village::lon),
                Codec.DOUBLE.fieldOf("lat").forGetter(Village::lat)
        ).apply(i, Village::new));
    }

    public record People(String name, String style, String color, List<Village> villages) {
        public static final Codec<People> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(People::name),
                Codec.STRING.fieldOf("style").forGetter(People::style),
                Codec.STRING.optionalFieldOf("color", "#8A5A3A").forGetter(People::color),
                Village.CODEC.listOf().fieldOf("villages").forGetter(People::villages)
        ).apply(i, People::new));

        int rgb() {
            try { return Integer.parseInt(color.replace("#", ""), 16); } catch (NumberFormatException e) { return 0x8A5A3A; }
        }
    }

    public static final JsonDefs<People> DEFS = new JsonDefs<>("native_people", People.CODEC);

    /** a player this near a village's place has it built */
    public static int FOUND_RANGE = 160;
    /** blocks: a foreign town this near a village is on its people's land */
    public static int ENCROACH = 600;
    public static int REVIEW_SECONDS = 300, WAR_AT = 3, WAR_SECONDS = 1800;
    /** warriors standing to at a village at war with an enemy in sight */
    public static int WARRIORS = 6;
    /** blocks: an enemy this near a village at war calls out its warriors */
    public static int ALARM = 64;

    /** grievance per (people nation, foreign nation); the tick each war began */
    private static final Map<String, Integer> GRIEVANCE = new HashMap<>();
    private static final Map<String, Long> WAR_SINCE = new HashMap<>();
    /** warriors out per village (town id) */
    private static final Map<UUID, List<SoldierEntity>> OUT = new HashMap<>();
    /** villages that could not be built (open sea, too near a town): not tried again until the server restarts */
    private static final java.util.Set<String> FAILED = new java.util.HashSet<>();

    public static UUID nationId(String people) {
        return UUID.nameUUIDFromBytes(("octocraft:tribe:" + people).getBytes(StandardCharsets.UTF_8));
    }

    public static boolean isTribe(Nation n) { return n != null && n.culture != null && n.culture.startsWith("native_"); }

    public static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (now % 40 != 7 || DEFS.server().isEmpty()) return;
        WorldSnapshot w = OctoWorldData.get(server).state;
        boolean changed = false;
        for (var e : DEFS.server().entrySet()) changed |= people(server, w, e.getKey(), e.getValue(), now);
        if (now % (REVIEW_SECONDS * 20L) < 40) changed |= review(server, w, now);
        warriors(server, w);
        if (changed) {
            OctoWorldData.get(server).setDirty();
            dev.octocraft.network.OctoNetwork.syncAll(server);
        }
    }

    /** the people's nation, and any village a player has come near built */
    private static boolean people(MinecraftServer server, WorldSnapshot w, String key, People p, long now) {
        UUID id = nationId(key);
        boolean changed = false;
        Nation n = w.nations.get(id);
        if (n == null) {
            n = new Nation(id, p.name(), p.rgb(), UUID.nameUUIDFromBytes(("octocraft:chief:" + key).getBytes(StandardCharsets.UTF_8)));
            n.culture = "native_" + p.style();
            w.nations.put(id, n);
            changed = true;
        }
        ServerLevel level = server.overworld();
        OctoWorld world = OctoWorld.get(server);
        for (Village v : p.villages()) {
            Deposits.Deposit at = new Deposits.Deposit(v.name(), v.lon(), v.lat(), 1, 1, 0);
            int x = (int) Math.floor(at.x()), z = (int) Math.floor(at.z());
            boolean built = false;
            for (TownRecord t : world.towns()) if (id.equals(t.nation()) && t.name().equals(v.name())) { built = true; break; }
            if (built || FAILED.contains(key + "/" + v.name())) continue;
            ServerPlayer near = null;
            for (ServerPlayer pl : server.getPlayerList().getPlayers())
                if (pl.level() == level && Math.hypot(pl.getX() - x, pl.getZ() - z) < FOUND_RANGE) { near = pl; break; }
            if (near == null || !level.isLoaded(new BlockPos(x, 0, z))) continue;
            if (found(level, w, n, p, v, x, z)) changed = true;
            else FAILED.add(key + "/" + v.name());
        }
        if (changed && n.capital == null) {
            for (TownRecord t : world.towns()) if (id.equals(t.nation())) { n.capital = t.id(); break; }
        }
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

    /** every few minutes: grievances over land taken, wars begun, wars ended */
    private static boolean review(MinecraftServer server, WorldSnapshot w, long now) {
        boolean changed = false;
        OctoWorld world = OctoWorld.get(server);
        List<TownRecord> towns = new ArrayList<>(world.towns());
        for (TownRecord village : towns) {
            Nation tribe = w.nations.get(village.nation());
            if (!isTribe(tribe)) continue;
            for (TownRecord t : towns) {
                if (t.nation() == null || t.nation().equals(tribe.id)) continue;
                Nation other = w.nations.get(t.nation());
                if (other == null || isTribe(other)) continue;
                if (village.centre().distSqr(t.centre()) > (double) ENCROACH * ENCROACH) continue;
                if (w.relation(tribe.id, other.id) == Relation.WAR) continue;
                String k = tribe.id + ">" + other.id;
                int g = GRIEVANCE.merge(k, 1, Integer::sum);
                if (g == 1) tell(server, other, "The " + tribe.name + " say " + t.name() + " stands on their land.");
                if (g >= WAR_AT) {
                    w.setRelation(tribe.id, other.id, Relation.WAR);
                    WAR_SINCE.put(k, now);
                    GRIEVANCE.remove(k);
                    tell(server, other, "The " + tribe.name + " have taken up arms over the land round " + village.name() + ".");
                    changed = true;
                }
            }
        }
        for (var it = WAR_SINCE.entrySet().iterator(); it.hasNext(); ) {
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
            it.remove();
        }
        return changed;
    }

    /** warriors out round villages at war with an enemy near; sent home when the enemy has gone */
    private static void warriors(MinecraftServer server, WorldSnapshot w) {
        ServerLevel level = server.overworld();
        for (TownRecord village : OctoWorld.get(server).towns()) {
            Nation tribe = w.nations.get(village.nation());
            if (!isTribe(tribe)) continue;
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
            for (int i = out.size(); i < WARRIORS; i++) {
                SoldierEntity s = ModEntities.SOLDIER.get().create(level);
                if (s == null) break;
                double a = Math.PI * 2 * i / WARRIORS;
                int x = c.getX() + (int) Math.round(Math.cos(a) * 12), z = c.getZ() + (int) Math.round(Math.sin(a) * 12);
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                ItemStack gun = new ItemStack(i % 3 == 2 ? ModItems.RIFLE.get() : ModItems.MUSKET.get());
                s.garrison(tribe.id, village.id() + ":tribe:" + i, new Vec3(x + 0.5, y, z + 0.5), (float) Math.toDegrees(a) + 90, tribe.culture,
                        i % 3 == 2 ? GunItem.Spec.RIFLE : GunItem.Spec.MUSKET, gun);
                s.moveTo(x + 0.5, y, z + 0.5, (float) Math.toDegrees(a) + 90, 0);
                level.addFreshEntity(s);
                out.add(s);
            }
        }
    }

    private static void tell(MinecraftServer server, Nation n, String msg) {
        Component c = Component.literal(msg);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (n.members.contains(p.getUUID())) p.sendSystemMessage(c);
    }

    /** devtest: build a people's first village now, wherever it is */
    public static String foundNow(MinecraftServer server, String key, int x, int z) {
        People p = DEFS.server().get(key);
        if (p == null) return "no people " + key;
        WorldSnapshot w = OctoWorldData.get(server).state;
        people(server, w, key, new People(p.name(), p.style(), p.color(), List.of()), 0);
        Nation n = w.nations.get(nationId(key));
        Village v = p.villages().get(0);
        return found(server.overworld(), w, n, p, new Village(v.name() + " (test)", v.lon(), v.lat()), x, z) ? "built" : "not built";
    }

    private Tribes() {}
}
