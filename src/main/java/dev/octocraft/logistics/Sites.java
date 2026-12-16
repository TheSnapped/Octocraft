package dev.octocraft.logistics;

import dev.octocraft.Octocraft;
import dev.octocraft.town.Hauling;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownState;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.TownRecord;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Remote sites: a supply depot built out in the nation's territory, more than {@link #REMOTE} blocks from its
 * town. It doesn't reach into the town's stockpile; it keeps its own store ({@link PlacedBuilding#store}), which
 * the town's wagons keep filled to a standing level ({@link #targets}) by road, as real convoys. Vehicles filling
 * up there and divisions supplied from a forward depot draw on that store. Each site has a stable id ({@link #key}).
 */
public final class Sites {
    /** blocks from the town's centre beyond which a depot keeps its own store */
    public static final double REMOTE = 192;
    /** most items a remote site holds */
    public static final int CAPACITY = 25000;

    public static final ResourceLocation DEPOT = Octocraft.id("supply_depot"), AIRFIELD = Octocraft.id("airfield");

    public record Remote(TownRecord town, PlacedBuilding b, UUID key, BlockPos door) {
        public boolean airfield() { return b.type.equals(AIRFIELD); }

        public String title() { return (airfield() ? "airfield" : "supply depot") + " out from " + town.name(); }
    }

    private Sites() {}

    public static boolean kind(PlacedBuilding b) { return b.type.equals(DEPOT) || b.type.equals(AIRFIELD); }

    /** a finished depot this far out from its town */
    public static boolean remote(TownRecord t, PlacedBuilding b) {
        if (!b.complete || !kind(b)) return false;
        BlockPos c = t.centre();
        return Math.hypot(b.origin.getX() - c.getX(), b.origin.getZ() - c.getZ()) > REMOTE;
    }

    /** the same by town id, on the running server (false off it) */
    public static boolean remote(UUID town, PlacedBuilding b) {
        if (!b.complete || !kind(b)) return false;
        MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return false;
        var t = OctoWorld.get(server).town(town);
        return t.isPresent() && remote(t.get(), b);
    }

    /** the remote site whose door is within {@code r} blocks of pos, or null */
    public static Remote near(MinecraftServer server, BlockPos pos, double r) {
        for (Remote x : remotes(server, null))
            if (Math.hypot(x.door.getX() - pos.getX(), x.door.getZ() - pos.getZ()) <= r) return x;
        return null;
    }

    public static UUID key(UUID town, int building) {
        return UUID.nameUUIDFromBytes(("octocraft-site:" + town + ":" + building).getBytes(StandardCharsets.UTF_8));
    }

    /** every remote site of the nation (null: of every nation) */
    public static List<Remote> remotes(MinecraftServer server, UUID nation) {
        List<Remote> out = new ArrayList<>();
        for (TownRecord t : new ArrayList<>(OctoWorld.get(server).towns())) {
            if (t.nation() == null || nation != null && !nation.equals(t.nation())) continue;
            TownState st = TownData.get(server).state(t.id());
            for (PlacedBuilding b : st.buildings)
                if (remote(t, b)) out.add(new Remote(t, b, key(t.id(), b.id), Hauling.door(st, b)));
        }
        return out;
    }

    /** the remote site with this key, or null */
    public static Remote find(MinecraftServer server, UUID key) {
        if (key == null) return null;
        for (Remote r : remotes(server, null)) if (r.key.equals(key)) return r;
        return null;
    }

    /** the remote site of this building, or null when it is a town one */
    public static Remote of(MinecraftServer server, UUID town, PlacedBuilding b) {
        var t = OctoWorld.get(server).town(town);
        if (t.isEmpty() || !remote(t.get(), b)) return null;
        return new Remote(t.get(), b, key(town, b.id), Hauling.door(TownData.get(server).state(town), b));
    }

    /** where vehicles stop at the town's own (not remote) building of this type, or null */
    public static BlockPos homeTerminal(MinecraftServer server, UUID town, ResourceLocation type) {
        var t = OctoWorld.get(server).town(town);
        if (t.isEmpty()) return null;
        TownState st = TownData.get(server).state(town);
        for (PlacedBuilding b : st.buildings) {
            if (!b.complete || !b.type.equals(type) || remote(t.get(), b)) continue;
            return LogisticsService.terminal(st, b);
        }
        return null;
    }

    /** the stock a remote site is kept at: the defaults, as changed by its owner */
    public static Map<String, Integer> targets(Remote r) { return targets(r.b()); }

    public static Map<String, Integer> targets(PlacedBuilding b) {
        Map<String, Integer> m = defaults(b);
        m.replaceAll((k, v) -> !holds(b, k) ? 0 : b.levels.getOrDefault(k, v));
        return m;
    }

    /** does the depot take this item? all it stocks, unless its owner limited it to some ({@link PlacedBuilding#only}) */
    public static boolean holds(PlacedBuilding b, String item) {
        return b.only.isEmpty() || b.only.contains(item);
    }

    /** the standing levels a new remote site starts with */
    public static Map<String, Integer> defaults(PlacedBuilding b) {
        Map<String, Integer> m = new LinkedHashMap<>();
        if (b.type.equals(AIRFIELD)) {                    // what a squadron or two use (war.air)
            m.put(dev.octocraft.war.air.AirWar.PETROL, 192);
            m.put(dev.octocraft.war.air.AirWar.BOMBS, 64);
            return m;
        }
        m.put("octocraft:small_arms_ammo", 96);
        m.put("octocraft:artillery_shells", 64);
        m.put("octocraft:ap_shells", 32);
        m.put("minecraft:bread", 64);
        m.put("minecraft:hay_block", 16);                 // fodder for the divisions' horses (war.Logistics)
        return m;
    }

    // ---------------------------------------------------------------- the store

    public static int total(PlacedBuilding b) { return b.store.values().stream().mapToInt(Integer::intValue).sum(); }

    public static int count(PlacedBuilding b, Item item) { return b.store.getOrDefault(TownState.key(item), 0); }

    public static int add(PlacedBuilding b, String key, int n) {
        int added = Math.max(0, Math.min(n, CAPACITY - total(b)));
        if (added > 0) b.store.merge(key, added, Integer::sum);
        return added;
    }

    public static int take(PlacedBuilding b, Item item, int n) {
        if (n <= 0) return 0;
        String k = TownState.key(item);
        int have = b.store.getOrDefault(k, 0), t = Math.min(have, n);
        if (t == have) b.store.remove(k); else b.store.put(k, have - t);
        return t;
    }

    /** a one-line summary of the store against its standing level, for the building's status */
    public static String summary(Remote r) {
        StringBuilder s = new StringBuilder(r.airfield() ? "Remote airfield:" : "Remote depot:");
        for (var e : targets(r).entrySet())
            if (holds(r.b, e.getKey())) s.append(' ').append(e.getKey().replaceAll(".*:", "").replace('_', ' ')).append(' ')
                    .append(r.b.store.getOrDefault(e.getKey(), 0)).append('/').append(e.getValue()).append(',');
        s.setLength(s.length() - 1);
        return s.toString();
    }
}
