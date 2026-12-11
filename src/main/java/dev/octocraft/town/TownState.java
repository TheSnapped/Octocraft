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
    /**
     * Things delivered that are more than their item: a worn or enchanted tool, a named or dyed piece. The stockpile
     * proper is item -> count (what the economy makes, hauls and uses), which would hand them back as new; these
     * are kept whole, stack by stack, until a player takes them out again. They take room like anything else.
     */
    public final List<net.minecraft.world.item.ItemStack> kept = new ArrayList<>();
    /** the registries item components are saved with: the server's (TownData.get), the client's (ClientTowns) */
    public static net.minecraft.core.HolderLookup.Provider registries;

    /** an item with nothing but its item's defaults: it can go into the plain stockpile */
    public static boolean plain(net.minecraft.world.item.ItemStack s) { return s.getComponentsPatch().isEmpty(); }

    /** keeps a stack whole (with any like it), up to the free room; returns how many went in */
    public int keep(net.minecraft.world.item.ItemStack stack) {
        int left = Math.min(stack.getCount(), freeSpace()), in = left;
        for (var k : kept) {
            if (left <= 0) break;
            if (!net.minecraft.world.item.ItemStack.isSameItemSameComponents(k, stack)) continue;
            int room = k.getMaxStackSize() - k.getCount();
            int n = Math.min(room, left);
            k.grow(n);
            left -= n;
        }
        while (left > 0) {
            int n = Math.min(left, stack.getMaxStackSize());
            kept.add(stack.copyWithCount(n));
            left -= n;
        }
        return in;
    }
    public final List<PlacedBuilding> buildings = new ArrayList<>();
    public final List<PlacedRoad> roads = new ArrayList<>();
    /** land work ordered in the town view: tree clearing, levelling, trenches */
    public final List<Earthwork> works = new ArrayList<>();
    /** Architectural style (a town_style id): buildings and citizens follow it. */
    public String style = Defs.DEFAULT_STYLE;
    /** The town's level, copied from its TownRecord every second (unlocks production lines). Synced, not saved. */
    public dev.octocraft.world.SettlementTier tier = dev.octocraft.world.SettlementTier.SETTLEMENT;
    public int population;
    /** bonded workers (slavery, world.Bondage): work, eat, need no housing, not counted for happiness or growth */
    public int enslaved;
    /** The owning nation's law modifiers (see world/law/Mod), refreshed every second by TownService. Not saved. */
    public final double[] law = new double[dev.octocraft.world.law.Mod.values().length];

    public double law(dev.octocraft.world.law.Mod m) { return law[m.ordinal()]; }

    /** the nation's treasury is empty and its budget laws went unpaid today. Not saved. */
    public boolean unpaid;
    public double growthTimer;
    public int nextBuildingId = 1;
    /** Derived numbers; recomputed every second, synced, not saved. */
    public TownStats stats = new TownStats();
    /** Jobs the player fixed: job key -> villagers (see {@link Labour}). Jobs not in here are filled automatically. Saved. */
    public final Map<String, Integer> assigned = new java.util.LinkedHashMap<>();
    /** Derived: villagers on each job right now. Synced, not saved. */
    public Map<String, Integer> workers = new java.util.LinkedHashMap<>();
    /** Derived: the job rows (server computes; the client receives them). Synced, not saved. */
    public List<Labour.Job> jobs = new ArrayList<>();
    /** Gathering: fractional items owed per resource, and why it stopped. Not saved. */
    public final Map<String, Double> gatherAcc = new java.util.HashMap<>();
    public String gatherStatus = "";
    /** Land richness per gather job (0.5 poor .. 2 rich, 1 = average); from {@link Labour#survey}. Saved. */
    public final Map<String, Double> richness = new java.util.HashMap<>();
    /** Construction: fractional block steps owed per site id. Not saved. */
    public final Map<Integer, Double> buildAcc = new java.util.HashMap<>();
    /** Gathered goods waiting at the gathering grounds for haulers (item key -> count). Saved. */
    public final Map<String, Integer> piles = new TreeMap<>();
    /** Haulers under way with their loads ({@link Hauling}). Saved. */
    public final List<Hauling.Trip> trips = new ArrayList<>();
    /** 0 fed .. 1 starving ({@link Food}); food owed (fraction of a unit, negative = credit). Saved. */
    public double hunger, foodAcc;
    /** luxuries: satisfaction 0..1 and what is owed (Luxuries) */
    public double luxury, luxAcc;
    /** Why hauling is stuck, if it is. Synced, not saved. */
    public String haulStatus = "";
    /** places in the hauling job: about the haulers the town's flows need ({@link Hauling#needed}). Not saved. */
    public int haulCapacity = 2;
    /** logistics: ask the nation's other towns for building supplies this town's construction is short of */
    public boolean autoSupply = true;
    private it.unimi.dsi.fastutil.longs.LongOpenHashSet roadCols;
    private int roadColsFor = -1;

    /** columns of completed town roads (x, z packed with y = 0), rebuilt when a road is finished or removed */
    public it.unimi.dsi.fastutil.longs.LongOpenHashSet roadColumns() {
        int done = 0;
        for (PlacedRoad r : roads) if (r.complete) done += r.id;
        if (roadCols == null || done != roadColsFor) {
            roadCols = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
            for (PlacedRoad r : roads)
                if (r.complete) for (PlacedRoad.Column c : r.columns()) roadCols.add(net.minecraft.core.BlockPos.asLong(c.x(), 0, c.z()));
            roadColsFor = done;
        }
        return roadCols;
    }

    public int workers(String job) { return workers.getOrDefault(job, 0); }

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
        for (var k : kept) n += k.getCount();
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
        if (n <= 0) return 0;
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
        if (n <= 0) return 0;                                  // never negative: that would add stock out of nothing
        String k = key(item);
        int have = stockpile.getOrDefault(k, 0);
        int t = Math.min(have, n);
        if (t == have) stockpile.remove(k);
        else stockpile.put(k, have - t);
        return t;
    }

    // ---- building supplies ----

    /** Supply units of one category in the stockpile. */
    public int supply(Defs.Supply s) {
        int n = 0;
        for (var e : stockpile.entrySet()) n += s.value(item(e.getKey())) * e.getValue();
        return n;
    }

    /**
     * Takes items worth at least {@code amount} supply units if possible (bigger items first, so a log can
     * pay for 4 wood). Returns the units actually taken, which can overshoot by less than one item.
     */
    public int takeSupply(Defs.Supply s, int amount) {
        int got = 0;
        List<Map.Entry<String, Integer>> matching = new ArrayList<>();
        for (var e : stockpile.entrySet()) if (s.value(item(e.getKey())) > 0) matching.add(e);
        matching.sort((a, b) -> s.value(item(b.getKey())) - s.value(item(a.getKey())));
        List<String> empty = new ArrayList<>();
        for (var e : matching) {
            int v = s.value(item(e.getKey()));
            int need = amount - got;
            if (need <= 0) break;
            // big items: only as many as fit without overshooting, unless it's the last resort
            int n = Math.min(e.getValue(), Math.max(need / v, 0));
            if (n == 0) continue;
            got += n * v;
            e.setValue(e.getValue() - n);
            if (e.getValue() <= 0) empty.add(e.getKey());
        }
        for (var e : matching) {                                  // remainder: smallest item that covers it
            if (got >= amount) break;
            if (e.getValue() <= 0) continue;
            int v = s.value(item(e.getKey()));
            int n = Math.min(e.getValue(), (amount - got + v - 1) / v);
            got += n * v;
            e.setValue(e.getValue() - n);
            if (e.getValue() <= 0) empty.add(e.getKey());
        }
        empty.forEach(stockpile::remove);
        return got;
    }

    /** true for a world-map route stretch while an earlier stretch of the same route (in this town) is unfinished */
    public boolean queuedBehind(PlacedRoad r) {
        if (r.route == 0) return false;
        for (PlacedRoad o : roads) {
            if (o == r) return false;
            if (o.route == r.route && !o.complete) return true;
        }
        return false;
    }

    public Optional<Earthwork> work(int id) {
        return works.stream().filter(w -> w.id == id).findFirst();
    }

    public Optional<PlacedRoad> road(int id) {
        return roads.stream().filter(r -> r.id == id).findFirst();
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
        ListTag rl = new ListTag();
        for (PlacedRoad r : roads) rl.add(r.save());
        t.put("roads", rl);
        if (registries != null && !kept.isEmpty()) {
            ListTag kl = new ListTag();
            for (var k : kept) if (!k.isEmpty()) kl.add(k.save(registries));
            t.put("kept", kl);
        }
        ListTag wl = new ListTag();
        for (Earthwork w : works) wl.add(w.save());
        t.put("works", wl);
        t.putString("style", style);
        t.putInt("population", population);
        t.putInt("enslaved", enslaved);
        t.putDouble("growth", growthTimer);
        t.putInt("nextId", nextBuildingId);
        t.putBoolean("noAutoSupply", !autoSupply);
        CompoundTag as = new CompoundTag();
        assigned.forEach(as::putInt);
        t.put("assigned", as);
        CompoundTag ri = new CompoundTag();
        richness.forEach(ri::putDouble);
        t.put("richness", ri);
        CompoundTag pi = new CompoundTag();
        piles.forEach(pi::putInt);
        t.put("piles", pi);
        ListTag tl = new ListTag();
        for (Hauling.Trip x : trips) tl.add(Hauling.saveTrip(x));
        t.put("trips", tl);
        t.putDouble("hunger", hunger);
        t.putDouble("luxury", luxury);
        t.putDouble("foodAcc", foodAcc);
        return t;
    }

    public static TownState load(CompoundTag t) {
        TownState s = new TownState(t.getUUID("town"));
        CompoundTag sp = t.getCompound("stockpile");
        for (String k : sp.getAllKeys()) s.stockpile.put(k, sp.getInt(k));
        for (Tag b : t.getList("buildings", Tag.TAG_COMPOUND)) s.buildings.add(PlacedBuilding.load((CompoundTag) b));
        for (Tag r : t.getList("roads", Tag.TAG_COMPOUND)) s.roads.add(PlacedRoad.load((CompoundTag) r));
        for (Tag r : t.getList("works", Tag.TAG_COMPOUND)) s.works.add(Earthwork.load((CompoundTag) r));
        if (registries != null)                              // (older saves have none: nothing to migrate)
            for (Tag k : t.getList("kept", Tag.TAG_COMPOUND))
                net.minecraft.world.item.ItemStack.parse(registries, k).ifPresent(s.kept::add);
        if (t.contains("style")) s.style = t.getString("style");
        s.population = t.getInt("population");
        s.enslaved = t.getInt("enslaved");
        s.growthTimer = t.getDouble("growth");
        s.nextBuildingId = Math.max(1, t.getInt("nextId"));
        s.autoSupply = !t.getBoolean("noAutoSupply");
        CompoundTag as = t.getCompound("assigned");
        for (String k : as.getAllKeys()) s.assigned.put(k, as.getInt(k));
        CompoundTag ri = t.getCompound("richness");
        for (String k : ri.getAllKeys()) s.richness.put(k, ri.getDouble(k));
        CompoundTag pi = t.getCompound("piles");
        for (String k : pi.getAllKeys()) s.piles.put(k, pi.getInt(k));
        for (Tag x : t.getList("trips", Tag.TAG_COMPOUND)) s.trips.add(Hauling.loadTrip((CompoundTag) x));
        s.hunger = t.getDouble("hunger");
        s.luxury = t.getDouble("luxury");
        s.foodAcc = t.getDouble("foodAcc");
        return s;
    }

    /** Save data plus the derived stats: what the owner's client receives. */
    public CompoundTag toClient() {
        CompoundTag t = save();
        t.put("stats", stats.save());
        ListTag jl = new ListTag();
        for (Labour.Job j : jobs) {
            CompoundTag jt = new CompoundTag();
            jt.putString("key", j.key());
            jt.putString("label", j.label());
            jt.putInt("cap", j.capacity());
            jt.putInt("kind", j.kind().ordinal());
            jt.putInt("on", workers(j.key()));
            jl.add(jt);
        }
        t.put("jobs", jl);
        t.putString("gatherStatus", gatherStatus);
        t.putString("haulStatus", haulStatus);
        t.putInt("tier", tier.ordinal());
        return t;
    }

    public static TownState fromClient(CompoundTag t) {
        TownState s = load(t);
        s.stats = TownStats.load(t.getCompound("stats"));
        for (Tag x : t.getList("jobs", Tag.TAG_COMPOUND)) {
            CompoundTag jt = (CompoundTag) x;
            s.jobs.add(new Labour.Job(jt.getString("key"), jt.getString("label"), jt.getInt("cap"),
                    Labour.Kind.values()[Math.min(jt.getInt("kind"), Labour.Kind.values().length - 1)]));
            s.workers.put(jt.getString("key"), jt.getInt("on"));
        }
        s.gatherStatus = t.getString("gatherStatus");
        s.haulStatus = t.getString("haulStatus");
        var tiers = dev.octocraft.world.SettlementTier.values();
        s.tier = tiers[Math.min(Math.max(0, t.getInt("tier")), tiers.length - 1)];
        return s;
    }
}
