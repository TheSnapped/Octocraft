package dev.octocraft.town;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/** City-builder state of one town (keyed by the shared TownRecord id): stockpile, buildings, people. */
public final class TownState {
    public final UUID town;
    /** Item id string -> count. Sorted so the UI order is stable. */
    public final Map<String, Integer> stockpile = new TreeMap<>();
    public final List<PlacedBuilding> buildings = new ArrayList<>();
    public int population;
    public double growthTimer;
    public int nextBuildingId = 1;
    /** Derived numbers; recomputed every second, synced, not saved. */
    public TownStats stats = new TownStats();

    public TownState(UUID town) {
        this.town = town;
    }

    // ---- stockpile ----

    public static String key(Item item) { return BuiltInRegistries.ITEM.getKey(item).toString(); }

    public static Item item(String key) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(key)); }

    public int count(Item item) { return stockpile.getOrDefault(key(item), 0); }

    public int count(ItemReq req) {
        if (req.item() != null) return count(req.item());
        int n = 0;
        for (var e : stockpile.entrySet()) if (req.matches(item(e.getKey()))) n += e.getValue();
        return n;
    }

    public int total() {
        int n = 0;
        for (int v : stockpile.values()) n += v;
        return n;
    }

    public int freeSpace() { return Math.max(0, stats.storage - total()); }

    /** Adds up to {@code n} items (limited by storage); returns how many were added. */
    public int add(Item item, int n) {
        int added = Math.min(n, freeSpace());
        if (added > 0) stockpile.merge(key(item), added, Integer::sum);
        return added;
    }

    /** Removes up to {@code n} matching items; returns how many were removed. */
    public int take(ItemReq req, int n) {
        int left = n;
        for (var it = stockpile.entrySet().iterator(); it.hasNext() && left > 0; ) {
            var e = it.next();
            if (!req.matches(item(e.getKey()))) continue;
            int t = Math.min(left, e.getValue());
            left -= t;
            if (e.getValue() == t) it.remove();
            else e.setValue(e.getValue() - t);
        }
        return n - left;
    }

    public int take(Item item, int n) {
        String k = key(item);
        int have = stockpile.getOrDefault(k, 0);
        int t = Math.min(have, n);
        if (t == have) stockpile.remove(k);
        else stockpile.put(k, have - t);
        return t;
    }

    public Optional<PlacedBuilding> building(int id) {
        return buildings.stream().filter(b -> b.id == id).findFirst();
    }

    // ---- save / sync ----

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("town", town);
        CompoundTag sp = new CompoundTag();
        stockpile.forEach(sp::putInt);
        t.put("stockpile", sp);
        ListTag bl = new ListTag();
        for (PlacedBuilding b : buildings) bl.add(b.save());
        t.put("buildings", bl);
        t.putInt("population", population);
        t.putDouble("growth", growthTimer);
        t.putInt("nextId", nextBuildingId);
        return t;
    }

    public static TownState load(CompoundTag t) {
        TownState s = new TownState(t.getUUID("town"));
        CompoundTag sp = t.getCompound("stockpile");
        for (String k : sp.getAllKeys()) s.stockpile.put(k, sp.getInt(k));
        for (Tag b : t.getList("buildings", Tag.TAG_COMPOUND)) s.buildings.add(PlacedBuilding.load((CompoundTag) b));
        s.population = t.getInt("population");
        s.growthTimer = t.getDouble("growth");
        s.nextBuildingId = Math.max(1, t.getInt("nextId"));
        return s;
    }

    /** Save data plus the derived stats: what the owner's client receives. */
    public CompoundTag toClient() {
        CompoundTag t = save();
        t.put("stats", stats.save());
        return t;
    }

    public static TownState fromClient(CompoundTag t) {
        TownState s = load(t);
        s.stats = TownStats.load(t.getCompound("stats"));
        return s;
    }
}
