package dev.octocraft.war;

import dev.octocraft.logistics.Sites;
import dev.octocraft.town.Defs;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

/**
 * Feeding divisions in the field out of real stockpiles: a division within reach of one of its nation's towns
 * (further if the town has a supply depot) draws from that town's store to refill what it carries, then replacement
 * equipment and men for its losses. Nothing is conjured: if the store is short the division stays short.
 *
 * <p>Three loads, kept apart (playtest B7, C26):
 * <ul>
 *   <li><b>ammunition</b> ({@link Division#supply}): cartridges and shells ({@link #fullLoad});</li>
 *   <li><b>food</b> ({@link Division#food}): any food the towns count as food (the {@code food} building supply: bread,
 *   the period dishes, meat, fish...), by its food value ({@link #foodLoad});</li>
 *   <li><b>fodder</b> ({@link Division#fodder}): for every horse of its cavalry, guns, staff and wagons (the remounts in
 *   its equipment): hay, wheat, oats or barley ({@link #FODDER}, {@link #fodderLoad}).</li>
 * </ul>
 * One running short no longer holds the others up. Out of food the men waste away and lose heart (Field); out of
 * fodder the horses can't charge or pull, and the ammunition comes up at half the rate.
 */
public final class Logistics {
    /** the experience a replacement brings: fresh from training */
    static final double REPLACEMENT_XP = 0.2;
    /** fodder items and what each is worth (a bale of hay is nine sheaves) */
    public static final Map<String, Integer> FODDER = Map.of("minecraft:hay_block", 9, "minecraft:wheat", 1,
            "octocraft:oats", 1, "octocraft:barley", 1);
    /** a second's use of a full load of food and of fodder (a full load lasts about half an hour) */
    public static double FOOD_USE = 0.0005, FODDER_USE = 0.0005;
    /** the share of its men a starving division loses every 10 seconds */
    public static double STARVE_LOSS = 0.02;

    private Logistics() {}

    /** the horses it has: the remounts its units were raised with (cavalry, gun teams, staff, wagons) */
    public static int horses(Division d) {
        int n = 0;
        for (String slot : d.slots) {
            UnitType u = UnitType.get(slot.startsWith("+") ? slot.substring(1) : slot);
            if (u != null) n += u.equipment().getOrDefault("octocraft:cavalry_horse", 0);
        }
        return n;
    }

    /** the ammunition a division burns through between full and empty, per item */
    public static Map<String, Integer> fullLoad(Division d) {
        Map<String, Integer> m = new LinkedHashMap<>();
        int guns = 0;
        for (String id : d.slots) {
            UnitType u = UnitType.get(id);
            if (u == null) continue;
            if (u.has(UnitType.Tag.ARTILLERY) || u.has(UnitType.Tag.ANTI_TANK) || u.has(UnitType.Tag.TANK)) guns++;
        }
        m.put("octocraft:small_arms_ammo", Math.max(1, (d.menRaised + 19) / 20));
        if (guns > 0) m.put("octocraft:artillery_shells", guns * 4);
        return m;
    }

    /** food value of a full load of rations (a quarter of a food unit a man) */
    public static int foodLoad(Division d) { return Math.max(1, (d.menRaised + 3) / 4); }

    /** fodder units (sheaves of wheat) of a full load: one for every two horses; 0 without horses */
    public static int fodderLoad(Division d) {
        int h = horses(d);
        return h == 0 ? 0 : Math.max(1, (h + 1) / 2);
    }

    /** the food value of an item key (0: not food) */
    public static int foodValue(String key) {
        Defs.Supply food = Defs.SUPPLIES.server().get("food");
        return food == null ? 0 : food.value(TownState.item(key));
    }

    public static int fodderValue(String key) { return FODDER.getOrDefault(key, 0); }

    /** 0.75..1: what hunger leaves of the men's fighting (full strength above a tenth of a load) */
    public static double foodFactor(Division d) { return 0.75 + 0.25 * Math.min(1, Math.max(0, d.food) * 10); }

    /** 0..1: how well its horses are fed (1 above a tenth of a load, or with no horses) */
    public static double fodderFactor(Division d) {
        if (horses(d) == 0) return 1;
        return Math.min(1, Math.max(0, d.fodder) * 10);
    }

    /** "Ammunition 80%  Food 60%  Fodder 40%" (fodder left out without horses) */
    public static String readout(double supply, double food, double fodder, int horses) {
        return "Ammunition " + Math.round(supply * 100) + "%  Food " + Math.round(food * 100) + "%"
                + (horses > 0 ? "  Fodder " + Math.round(fodder * 100) + "% (" + horses + " horses)" : "");
    }

    /** takes items worth up to {@code amount} from a store, biggest first; the value actually taken */
    static int takeValued(Map<String, Integer> store, ToIntFunction<String> value, int amount, java.util.Set<String> never) {
        if (amount <= 0) return 0;
        List<String> keys = new ArrayList<>();
        for (var e : store.entrySet())
            if (e.getValue() > 0 && value.applyAsInt(e.getKey()) > 0 && (never == null || !never.contains(e.getKey()))) keys.add(e.getKey());
        keys.sort((a, b) -> value.applyAsInt(b) - value.applyAsInt(a));
        int got = 0;
        for (String k : keys) {                                   // whole items that don't overshoot
            int v = value.applyAsInt(k), n = Math.min(store.get(k), (amount - got) / v);
            if (n <= 0) continue;
            got += n * v;
            take(store, k, n);
        }
        for (int i = keys.size() - 1; i >= 0 && got < amount; i--) {   // the rest: the smallest item that covers it
            String k = keys.get(i);
            int have = store.getOrDefault(k, 0);
            if (have <= 0) continue;
            int v = value.applyAsInt(k), n = Math.min(have, (amount - got + v - 1) / v);
            got += n * v;
            take(store, k, n);
        }
        return got;
    }

    private static void take(Map<String, Integer> store, String k, int n) {
        int left = store.getOrDefault(k, 0) - n;
        if (left <= 0) store.remove(k); else store.put(k, left);
    }

    private static boolean depot(TownState st) {
        for (PlacedBuilding b : st.buildings) if (b.complete && b.type.getPath().equals("supply_depot")) return true;
        return false;
    }

    /** how far from a town the division is supplied (a depot doubles it, a Logistician general adds a quarter) */
    static double reach(Division d, boolean depot) {
        return Field.SUPPLY_RANGE * (depot ? 2 : 1) * (d.general == null ? 1 : d.general.reachMul());
    }

    /** the town that supplies d, or null when it is out of reach of all of them */
    public static TownRecord source(MinecraftServer server, Division d, List<TownRecord> towns) {
        TownRecord best = null;
        double bestD = Double.MAX_VALUE;
        for (TownRecord t : towns) {
            if (!d.nation.equals(t.nation())) continue;
            TownState st = TownData.get(server).state(t.id());
            double dd = Math.hypot(t.centre().getX() - d.x, t.centre().getZ() - d.z);
            if (dd <= reach(d, depot(st)) && dd < bestD) { bestD = dd; best = t; }
        }
        return best;
    }

    /** a remote supply depot of d's nation within reach and nearer than any town that could supply it, or null */
    public static Sites.Remote forwardDepot(MinecraftServer server, Division d, List<TownRecord> towns) {
        TownRecord t = source(server, d, towns);
        double townD = t == null ? Double.MAX_VALUE : Math.hypot(t.centre().getX() - d.x, t.centre().getZ() - d.z);
        Sites.Remote best = null;
        double bd = Math.min(townD, reach(d, false));
        for (Sites.Remote r : Sites.remotes(server, d.nation)) {
            if (Sites.total(r.b()) == 0) continue;      // empty: the town's stock still reaches it
            double dd = Math.hypot(r.door().getX() - d.x, r.door().getZ() - d.z);
            if (dd <= bd) { bd = dd; best = r; }
        }
        return best;
    }

    /** a store to draw from: a town's stockpile (with its never-spend list) or a forward depot's */
    private record Store(Map<String, Integer> items, java.util.Set<String> never) {}

    /** ammunition, food and fodder from a store, each on its own; true if anything came */
    private static boolean refill(Division d, Store s) {
        boolean changed = false;
        double need = 1 - d.supply;
        if (need > 0.02) {
            double got = 1;
            for (var e : fullLoad(d).entrySet()) {
                int want = (int) Math.ceil(e.getValue() * need);
                int took = 0;
                if (want > 0) {
                    int have = s.items().getOrDefault(e.getKey(), 0);
                    took = Math.min(have, want);
                    take(s.items(), e.getKey(), took);
                }
                if (want > 0) got = Math.min(got, took / (double) want);
            }
            // starving teams pull the ammunition wagons up at half the pace
            double pace = fodderFactor(d) < 0.5 ? 0.5 : 1;
            d.supply = Math.min(1, d.supply + need * got * pace);
            changed = got > 0;
        }
        double fneed = 1 - d.food;
        if (fneed > 0.02) {
            int load = foodLoad(d), took = takeValued(s.items(), Logistics::foodValue, (int) Math.ceil(load * fneed), s.never());
            if (took > 0) { d.food = Math.min(1, d.food + took / (double) load); changed = true; }
        }
        int fl = fodderLoad(d);
        double hneed = 1 - d.fodder;
        if (fl > 0 && hneed > 0.02) {
            int took = takeValued(s.items(), Logistics::fodderValue, (int) Math.ceil(fl * hneed), s.never());
            if (took > 0) { d.fodder = Math.min(1, d.fodder + took / (double) fl); changed = true; }
        } else if (fl == 0) d.fodder = 1;
        return changed;
    }

    /** every 10 seconds out of battle: top up supplies, then replace lost equipment and men */
    public static final String GRENADES = "octocraft:hand_grenade";

    public static void resupply(MinecraftServer server, WorldSnapshot w, Division d, List<TownRecord> towns) {
        Sites.Remote depot = forwardDepot(server, d, towns);
        if (depot != null) { fromDepot(server, d, depot); return; }
        TownRecord t = source(server, d, towns);
        if (t == null) return;
        TownState st = TownData.get(server).state(t.id());
        boolean changed = refill(d, new Store(st.stockpile, st.neverSpend));
        // replacements: 5% of its equipment at a time, all of it or none
        if (d.equipment < 0.995) {
            Map<String, Integer> take = new LinkedHashMap<>();
            boolean all = true;
            for (var e : d.stats().equipment.entrySet()) {
                int n = (int) Math.ceil(e.getValue() * Math.min(0.05, 1 - d.equipment) * Math.max(0.3, 1 + d.lawUpkeep));
                if (n <= 0) continue;
                take.put(e.getKey(), n);
                if (st.stockpile.getOrDefault(e.getKey(), 0) < n) { all = false; break; }
            }
            if (all && !take.isEmpty()) {
                take.forEach((k, n) -> st.take(TownState.item(k), n));
                d.equipment = Math.min(1, d.equipment + 0.05);
                changed = true;
            }
        }
        if (d.equipment > 0.6 && Rearm.step(server, w, d, t, st)) changed = true;
        if (d.grenades < d.grenadesFull() && st.stockpile.getOrDefault(GRENADES, 0) > 0) {                   // hand grenades, if the town has them
            int got = st.take(TownState.item(GRENADES), Math.min(16, d.grenadesFull() - d.grenades));
            if (got > 0) { d.grenades += got; changed = true; }
        }
        // men from the town, if it can spare them
        int short_ = d.menRaised - d.men;
        if (short_ > 0 && st.population - 4 >= ArmyService.MIN_CIVILIANS) {
            int n = Math.min(4, short_);
            st.population -= n;
            // replacements come straight from training: they water the division's experience down in proportion
            if (d.xp > REPLACEMENT_XP && d.men + n > 0) d.xp = (d.xp * d.men + REPLACEMENT_XP * n) / (d.men + n);
            d.men += n;
            changed = true;
        }
        if (changed) {
            TownService.recompute(st);
            TownService.sync(server, t, st);
        }
    }

    /** the same from a forward depot's store (what the lorries have brought out); no men: recruits come from towns */
    private static void fromDepot(MinecraftServer server, Division d, Sites.Remote r) {
        boolean changed = refill(d, new Store(r.b().store, null));
        if (d.equipment < 0.995) {
            Map<String, Integer> take = new LinkedHashMap<>();
            boolean all = true;
            for (var e : d.stats().equipment.entrySet()) {
                int n = (int) Math.ceil(e.getValue() * Math.min(0.05, 1 - d.equipment) * Math.max(0.3, 1 + d.lawUpkeep));
                if (n <= 0) continue;
                take.put(e.getKey(), n);
                if (r.b().store.getOrDefault(e.getKey(), 0) < n) { all = false; break; }
            }
            if (all && !take.isEmpty()) {
                take.forEach((k, n) -> Sites.take(r.b(), TownState.item(k), n));
                d.equipment = Math.min(1, d.equipment + 0.05);
                changed = true;
            }
        }
        if (changed) TownService.sync(server, r.town(), TownData.get(server).state(r.town().id()));
    }
}
