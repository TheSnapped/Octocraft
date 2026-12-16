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
    /** a conquered native people's village: built and dressed in its own ways, whoever rules it */
    public boolean ownWays;
    /** The town's level, copied from its TownRecord every second (unlocks production lines). Synced, not saved. */
    public dev.octocraft.world.SettlementTier tier = dev.octocraft.world.SettlementTier.SETTLEMENT;
    public int population;
    /** bonded workers (slavery, world.Bondage): work plantations and mines only, eat (with their guards' share), need
     *  no housing, not counted for happiness or growth */
    public int enslaved;
    /** of them, how many have a place on a plantation or in a mine (Labour.allocate). Not saved. */
    public int bondedWorking;
    /** The owning nation's law modifiers (see world/law/Mod), refreshed every second by TownService. Not saved. */
    public final double[] law = new double[dev.octocraft.world.law.Mod.values().length];

    public double law(dev.octocraft.world.law.Mod m) { return law[m.ordinal()]; }

    /** cover the nation's landmarks add to each happiness need (TownStats.NEEDS order, 0.25 = a quarter of the town),
     *  refreshed every second by TownService with the laws (world/Landmarks). Not saved. */
    public final double[] needBonus = new double[TownStats.NEEDS.size()];
    /** how much larger the town may grow before its services are expected (world/Landmarks: 1.25 = a quarter larger). Not saved. */
    public double expectScale = 1;
    /** happiness lost to enemy occupation (world.Occupation) */
    public double gloom;
    /** until when its builders work overtime and its festival lasts (world.Market); {@code now}: the game time, not saved */
    public long overtime, festival, now;
    /** the nation's landmark bonuses that aren't law modifiers (world/Landmarks keys: "mine_output"...). Not saved. */
    public final Map<String, Double> landmark = new java.util.HashMap<>();

    public double landmark(String key) { return landmark.getOrDefault(key, 0.0); }

    /** the highest level (Levels) the nation's technologies allow its shops and its mines; refreshed with the laws. Not saved. */
    public int shopLevel = 1, mineLevel = 1;

    public int levelCap(String type) { return type.equals("mine") ? mineLevel : shopLevel; }

    /** its farms may use tractors; its houses may go up higher (the tech tree); refreshed with the laws. Not saved. */
    public boolean tractors, tall;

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
    /** explorers called back and still on their way home (world.Explorers). Not saved. */
    public int away;
    /** Gathering: fractional items owed per resource, and why it stopped. Not saved. */
    public final Map<String, Double> gatherAcc = new java.util.HashMap<>();
    public String gatherStatus = "";
    /** Land richness per gather job (0.5 poor .. 2 rich, 1 = average); from {@link Labour#survey}. Saved. */
    public final Map<String, Double> richness = new java.util.HashMap<>();
    /** Construction: fractional block steps owed per site id. Not saved. */
    public final Map<Integer, Double> buildAcc = new java.util.HashMap<>();
    /** Building sites whose builders are out fetching supplies: site id -> seconds until they're back
     *  ({@link Hauling#supplySites}). Nothing is carried meanwhile (the goods are taken on arrival). Not saved. */
    public final Map<Integer, Double> fetching = new java.util.HashMap<>();
    /** seconds the server has run this town (production's walking times are refreshed by it). Not saved. */
    public long clock;
    /** 0 fed .. 1 starving ({@link Food}); food owed (fraction of a unit, negative = credit). Saved. */
    public double hunger, foodAcc;
    /** luxuries: satisfaction 0..1 and what is owed (Luxuries). Saved. */
    public double luxury, luxAcc;
    /** Foods eaten lately: item key -> units, fading by a share a minute ({@link Food#variety}). Saved. */
    public final Map<String, Double> eaten = new TreeMap<>();
    /** whose turn it is among the foods in stock (Food.serve). Not saved. */
    public int foodTurn;
    /** the stockpile was cleaned of unknown keys after loading (once per server start). Not saved. */
    public boolean cleaned;
    /** today's number (overworld day), set every second; the ledger's rows are per day */
    public long day;
    /** Per-day ledger: day -> item key -> {produced, used}. The last {@link #LEDGER_DAYS} days are kept. Saved, synced
     *  every {@link #LEDGER_SYNC} seconds. */
    public final java.util.TreeMap<Long, Map<String, int[]>> ledger = new java.util.TreeMap<>();
    public static final int LEDGER_DAYS = 5, LEDGER_SYNC = 10;
    /**
     * logistics: ask other towns for building supplies this town's construction is short of: {@link #AUTO_OFF}, from the
     * nation's own towns ({@link #AUTO_DOMESTIC}), or from allies' and trade partners' towns as well ({@link #AUTO_ALLIES};
     * this also opens this town's own stock to theirs: only towns set to it share)
     */
    public int autoSupply = AUTO_DOMESTIC;
    /** auto-supply from one chosen town only (null: the nearest that can spare it), and its depot, station or port (-1: any) */
    public java.util.UUID autoFrom;
    public int autoTerminal = -1;
    /** why the chosen depot isn't sending ("" when it is, or nothing is needed) */
    public String autoNote = "";
    public static final int AUTO_OFF = 0, AUTO_DOMESTIC = 1, AUTO_ALLIES = 2;
    /** items the town never spends to pay a generic building supply (C21: no gold for "metal"), item keys. Saved, synced. */
    public final java.util.Set<String> neverSpend = new java.util.TreeSet<>();
    /** foods and luxuries the people may not use, so the town can lay up a stock of them (builders, factories, the army and trade
     *  still may), item keys. Saved, synced. */
    public final java.util.Set<String> keptFromPeople = new java.util.TreeSet<>();
    /** the stock ledger, item key -> count: what the people, builders, workshops and shipments must leave in stock ({@link #spare}),
     *  and the stock at which workshops and gatherers stop making more ({@link #full}). Saved, synced. */
    public final Map<String, Integer> reserve = new TreeMap<>(), limit = new TreeMap<>();
    /** goods at their limit: made again once a tenth has gone. Not saved. */
    private final java.util.Set<String> atLimit = new java.util.HashSet<>();
    /** lay pathways from finished buildings' doors to the nearest road (C35, TownPaths); costs builders and supplies. Saved. */
    public boolean autoPaths = true;
    /** the production facilities make what the town is short of by themselves ({@link Automation}). Saved, synced. */
    public boolean automate;
    /** what the automation is about: "+item|count|for what", "-item|..." (nobody on it yet), "!good" (nobody here can make it). Synced only */
    public final List<String> automateNote = new ArrayList<>();
    /** not saved: jobs the automation wants filled first */
    public final java.util.Set<String> autoWanted = new java.util.HashSet<>();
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

    // ---- ledger ----

    private Map<String, int[]> today() {
        var m = ledger.computeIfAbsent(day, d -> new TreeMap<>());
        while (ledger.size() > LEDGER_DAYS) ledger.pollFirstEntry();
        return m;
    }

    /** {@code n} of an item made (production, gathering, land work) */
    public void produced(String key, int n) {
        if (n > 0) today().computeIfAbsent(key, k -> new int[2])[0] += n;
    }

    /** {@code n} of an item used up (production inputs, food, luxuries, construction) */
    public void consumed(String key, int n) {
        if (n > 0) today().computeIfAbsent(key, k -> new int[2])[1] += n;
    }

    private static CompoundTag ledgerTag(java.util.TreeMap<Long, Map<String, int[]>> ledger) {
        CompoundTag t = new CompoundTag();
        ledger.forEach((d, m) -> {
            CompoundTag dt = new CompoundTag();
            m.forEach((k, v) -> dt.putIntArray(k, v));
            t.put(Long.toString(d), dt);
        });
        return t;
    }

    private static void readLedger(java.util.TreeMap<Long, Map<String, int[]>> into, CompoundTag t) {
        for (String d : t.getAllKeys()) {
            long day;
            try {
                day = Long.parseLong(d);
            } catch (NumberFormatException e) {
                continue;
            }
            CompoundTag dt = t.getCompound(d);
            Map<String, int[]> m = new TreeMap<>();
            for (String k : dt.getAllKeys()) {
                int[] v = dt.getIntArray(k);
                if (v.length == 2) m.put(k, v);
            }
            into.put(day, m);
        }
    }

    public TownState(UUID town) {
        this.town = town;
    }

    // ---- stockpile ----

    public static String key(Item item) { return BuiltInRegistries.ITEM.getKey(item).toString(); }

    /** goods taken out of the mod since they were first made */
    private static final java.util.Set<String> GONE = java.util.Set.of("octocraft:bomber_plane", "octocraft:aerial_bombs", "octocraft:gun_parts", "octocraft:gun_barrel", "octocraft:sea_mines");

    /** an item a save may still name though the mod has it no more */
    public static boolean gone(String item) { return GONE.contains(item); }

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
    /** food units a store takes in even when it is full */
    public static final int LARDER = 120;

    public int add(Item item, int n) {
        int room = freeSpace();
        // a full store still takes in food for the larder, or a town full of stone would starve
        if (room < n && stats.food < LARDER && Defs.SUPPLIES.server().get(Food.SUPPLY) instanceof Defs.Supply f && f.value(item) > 0) room = Math.max(room, LARDER);
        int added = Math.min(n, room);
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

    /** how many of the good may be used: the stock above what the ledger keeps back */
    public int spare(String key) { return Math.max(0, stockpile.getOrDefault(key, 0) - reserve.getOrDefault(key, 0)); }

    public int spare(ItemReq req) {
        if (req.item() != null) return spare(key(req.item()));
        int n = 0;
        for (String k : stockpile.keySet()) if (req.matches(item(k))) n += spare(k);
        return n;
    }

    /** is there as much of the good as the ledger wants? */
    public boolean full(String key) {
        int max = limit.getOrDefault(key, 0), have = stockpile.getOrDefault(key, 0);
        boolean full = max > 0 && have >= (atLimit.contains(key) ? max * 0.9 : max);
        if (full) atLimit.add(key);
        else atLimit.remove(key);
        return full;
    }

    /** may the people use this good (eat it, enjoy it)? */
    public boolean peopleMayUse(String key) { return !keptFromPeople.contains(key) && !neverSpend.contains(key); }

    /** units of a supply the people may use (Food, Luxuries) */
    public int peopleSupply(Defs.Supply s) {
        int n = 0;
        for (var e : stockpile.entrySet()) if (peopleMayUse(e.getKey())) n += s.value(item(e.getKey())) * spare(e.getKey());
        return n;
    }

    /** Supply units of one category in the stockpile (items on the never-spend list left out). */
    public int supply(Defs.Supply s) {
        int n = 0;
        for (var e : stockpile.entrySet())
            if (!neverSpend.contains(e.getKey())) n += s.value(item(e.getKey())) * spare(e.getKey());
        return n;
    }

    /**
     * Takes items worth at least {@code amount} supply units if possible (bigger items first, so a log can
     * pay for 4 wood). Returns the units actually taken, which can overshoot by less than one item.
     */
    public int takeSupply(Defs.Supply s, int amount) {
        return takeSupply(s, amount, null);
    }

    /** the same, telling {@code taken} each item key and count used */
    public int takeSupply(Defs.Supply s, int amount, java.util.function.ObjIntConsumer<String> taken) {
        return takeSupply(s, amount, taken, k -> !neverSpend.contains(k));
    }

    /** the same, of the goods {@code may} allows */
    public int takeSupply(Defs.Supply s, int amount, java.util.function.ObjIntConsumer<String> taken, java.util.function.Predicate<String> may) {
        int got = 0;
        List<Map.Entry<String, Integer>> matching = new ArrayList<>();
        for (var e : stockpile.entrySet())
            if (s.value(item(e.getKey())) > 0 && may.test(e.getKey())) matching.add(e);
        matching.sort((a, b) -> s.value(item(b.getKey())) - s.value(item(a.getKey())));
        List<String> empty = new ArrayList<>();
        for (var e : matching) {
            int v = s.value(item(e.getKey()));
            int need = amount - got;
            if (need <= 0) break;
            // big items: only as many as fit without overshooting, unless it's the last resort
            int n = Math.min(spare(e.getKey()), Math.max(need / v, 0));
            if (n == 0) continue;
            got += n * v;
            e.setValue(e.getValue() - n);
            if (taken != null) taken.accept(e.getKey(), n);
            if (e.getValue() <= 0) empty.add(e.getKey());
        }
        for (var e : matching) {                                  // remainder: smallest item that covers it
            if (got >= amount) break;
            if (spare(e.getKey()) <= 0) continue;
            int v = s.value(item(e.getKey()));
            int n = Math.min(spare(e.getKey()), (amount - got + v - 1) / v);
            got += n * v;
            e.setValue(e.getValue() - n);
            if (taken != null && n > 0) taken.accept(e.getKey(), n);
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
        if (ownWays) t.putBoolean("ownWays", true);
        t.putInt("population", population);
        if (overtime > 0) t.putLong("overtime", overtime);
        if (festival > 0) t.putLong("festival", festival);
        t.putInt("enslaved", enslaved);
        t.putDouble("growth", growthTimer);
        t.putInt("nextId", nextBuildingId);
        t.putBoolean("noAutoSupply", autoSupply == AUTO_OFF);
        t.putInt("autoSupply", autoSupply);
        if (autoFrom != null) {
            t.putUUID("autoFrom", autoFrom);
            t.putInt("autoTerminal", autoTerminal);
            t.putString("autoNote", autoNote);
        }
        if (!autoPaths) t.putBoolean("noAutoPaths", true);
        if (automate) t.putBoolean("automate", true);
        if (!neverSpend.isEmpty()) {
            ListTag ns = new ListTag();
            for (String k : neverSpend) ns.add(net.minecraft.nbt.StringTag.valueOf(k));
            t.put("neverSpend", ns);
        }
        if (!keptFromPeople.isEmpty()) {
            ListTag ks = new ListTag();
            for (String k : keptFromPeople) ks.add(net.minecraft.nbt.StringTag.valueOf(k));
            t.put("keptFromPeople", ks);
        }
        if (!reserve.isEmpty()) {
            CompoundTag rt = new CompoundTag();
            reserve.forEach(rt::putInt);
            t.put("reserve", rt);
        }
        if (!limit.isEmpty()) {
            CompoundTag lt = new CompoundTag();
            limit.forEach(lt::putInt);
            t.put("limit", lt);
        }
        CompoundTag as = new CompoundTag();
        assigned.forEach(as::putInt);
        t.put("assigned", as);
        CompoundTag ri = new CompoundTag();
        richness.forEach(ri::putDouble);
        t.put("richness", ri);
        t.putDouble("hunger", hunger);
        t.putDouble("luxury", luxury);
        t.putDouble("luxAcc", luxAcc);
        t.putDouble("foodAcc", foodAcc);
        CompoundTag ea = new CompoundTag();
        eaten.forEach(ea::putDouble);
        t.put("eaten", ea);
        t.put("ledger", ledgerTag(ledger));
        return t;
    }

    public static TownState load(CompoundTag t) {
        TownState s = new TownState(t.getUUID("town"));
        CompoundTag sp = t.getCompound("stockpile");
        for (String k : sp.getAllKeys()) if (!gone(k)) s.stockpile.put(k, sp.getInt(k));
        int parts = sp.getInt("octocraft:gun_parts");                  // what they were made of goes back on the shelves
        if (parts > 0) {
            s.stockpile.merge("minecraft:iron_ingot", parts, Integer::sum);
            if (parts > 1) s.stockpile.merge("octocraft:steel_ingot", parts / 2, Integer::sum);
        }
        int barrels = sp.getInt("octocraft:gun_barrel");
        if (barrels > 0) s.stockpile.merge("octocraft:steel_ingot", barrels * 3, Integer::sum);
        for (Tag b : t.getList("buildings", Tag.TAG_COMPOUND)) s.buildings.add(PlacedBuilding.load((CompoundTag) b));
        for (Tag r : t.getList("roads", Tag.TAG_COMPOUND)) s.roads.add(PlacedRoad.load((CompoundTag) r));
        for (Tag r : t.getList("works", Tag.TAG_COMPOUND)) s.works.add(Earthwork.load((CompoundTag) r));
        if (registries != null)                              // (older saves have none: nothing to migrate)
            for (Tag k : t.getList("kept", Tag.TAG_COMPOUND))
                net.minecraft.world.item.ItemStack.parse(registries, k).ifPresent(s.kept::add);
        if (t.contains("style")) s.style = t.getString("style");
        s.ownWays = t.getBoolean("ownWays");
        s.population = t.getInt("population");
        s.overtime = t.getLong("overtime");
        s.festival = t.getLong("festival");
        s.enslaved = t.getInt("enslaved");
        s.growthTimer = t.getDouble("growth");
        s.nextBuildingId = Math.max(1, t.getInt("nextId"));
        if (t.hasUUID("autoFrom")) {
            s.autoFrom = t.getUUID("autoFrom");
            s.autoTerminal = t.getInt("autoTerminal");
            s.autoNote = t.getString("autoNote");
        }
        s.autoSupply = t.contains("autoSupply") ? Math.max(AUTO_OFF, Math.min(AUTO_ALLIES, t.getInt("autoSupply")))
                : t.getBoolean("noAutoSupply") ? AUTO_OFF : AUTO_DOMESTIC;     // the on / off switch from before
        s.autoPaths = !t.getBoolean("noAutoPaths");
        s.automate = t.getBoolean("automate");
        for (Tag x : t.getList("neverSpend", Tag.TAG_STRING)) s.neverSpend.add(x.getAsString());
        for (Tag x : t.getList("keptFromPeople", Tag.TAG_STRING)) s.keptFromPeople.add(x.getAsString());
        CompoundTag rt = t.getCompound("reserve"), lt = t.getCompound("limit");
        for (String k : rt.getAllKeys()) if (!gone(k)) s.reserve.put(k, rt.getInt(k));
        for (String k : lt.getAllKeys()) if (!gone(k)) s.limit.put(k, lt.getInt(k));
        CompoundTag as = t.getCompound("assigned");
        for (String k : as.getAllKeys()) s.assigned.put(k, as.getInt(k));
        CompoundTag ri = t.getCompound("richness");
        for (String k : ri.getAllKeys()) s.richness.put(k, ri.getDouble(k));
        // saves from before 0.3 (haulers): goods at the gathering grounds, in the factories' bins and in haulers'
        // arms go back into the stockpile, so nothing is lost (a supply id from a site trip is turned back into
        // its item by the cleanup at the first tick, see TownService.cleanStockpile)
        CompoundTag pi = t.getCompound("piles");
        for (String k : pi.getAllKeys()) s.stockpile.merge(k, pi.getInt(k), Integer::sum);
        for (Tag x : t.getList("trips", Tag.TAG_COMPOUND)) {
            CompoundTag tr = (CompoundTag) x;
            if (tr.getBoolean("dropped") || tr.getInt("count") <= 0) continue;     // delivered already
            s.stockpile.merge(tr.getString("what"), tr.getInt("count"), Integer::sum);
        }
        for (PlacedBuilding b : s.buildings) {
            b.oldBins.forEach((k, n) -> s.stockpile.merge(k, n, Integer::sum));
            b.oldBins.clear();
        }
        s.hunger = t.getDouble("hunger");
        s.luxury = t.getDouble("luxury");
        s.luxAcc = t.getDouble("luxAcc");
        s.foodAcc = t.getDouble("foodAcc");
        CompoundTag ea = t.getCompound("eaten");
        for (String k : ea.getAllKeys()) s.eaten.put(k, ea.getDouble(k));
        readLedger(s.ledger, t.getCompound("ledger"));
        return s;
    }

    /** Save data plus the derived stats: what the owner's client receives. */
    public CompoundTag toClient() {
        return toClient(true);
    }

    /** {@code withLedger} false: the ledger is left out (it goes every {@link #LEDGER_SYNC} seconds; the client keeps its last) */
    public CompoundTag toClient(boolean withLedger) {
        CompoundTag t = save();
        if (!withLedger) t.remove("ledger");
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
        ListTag an = new ListTag();
        for (String k : automateNote) an.add(net.minecraft.nbt.StringTag.valueOf(k));
        t.put("automateNote", an);
        CompoundTag fe = new CompoundTag();
        fetching.forEach((k, v) -> fe.putDouble(Integer.toString(k), v));
        t.put("fetching", fe);
        t.putInt("tier", tier.ordinal());
        return t;
    }

    /** client side: this sync carried the ledger (else ClientTowns keeps the one it had) */
    public boolean hasLedger = true;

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
        for (Tag x : t.getList("automateNote", Tag.TAG_STRING)) s.automateNote.add(x.getAsString());
        CompoundTag fe = t.getCompound("fetching");
        for (String k : fe.getAllKeys()) {
            try {
                s.fetching.put(Integer.parseInt(k), fe.getDouble(k));
            } catch (NumberFormatException ignored) {
            }
        }
        s.hasLedger = t.contains("ledger");
        var tiers = dev.octocraft.world.SettlementTier.values();
        s.tier = tiers[Math.min(Math.max(0, t.getInt("tier")), tiers.length - 1)];
        return s;
    }
}
