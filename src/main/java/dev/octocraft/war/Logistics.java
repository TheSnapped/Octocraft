package dev.octocraft.war;

import dev.octocraft.logistics.LogisticsService;
import dev.octocraft.world.Route;
import dev.octocraft.logistics.Sites;
import dev.octocraft.town.Defs;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
import dev.octocraft.world.Freight;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Relation;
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

    /** how far from a town the division is supplied (a depot doubles it, so do its own supply wagons, a Logistician general adds a quarter) */
    static double reach(Division d, boolean depot) {
        return Field.SUPPLY_RANGE * (depot ? 2 : 1) * (wagons(d) ? WAGON_REACH : 1) * (d.general == null ? 1 : d.general.reachMul());
    }

    /** what its own supply wagons (the commissariat train) add to its reach: they run out to the magazines and back */
    public static double WAGON_REACH = 2;
    /** blocks: a wagon or lorry parked as a supply hub serves the divisions this near */
    public static double HUB_REACH = 64;

    private static boolean wagons(Division d) { return d.slots.contains("supply_company"); }

    /** the town that supplies d, or null when it is out of reach of all of them */
    public static TownRecord source(MinecraftServer server, Division d, List<TownRecord> towns) {
        TownRecord best = null;
        double bestD = Double.MAX_VALUE;
        for (TownRecord t : towns) {
            if (!d.nation.equals(t.nation()) || OctoWorldData.get(server).state.occupations.containsKey(t.id())) continue;
            TownState st = TownData.get(server).state(t.id());
            double dd = Math.hypot(t.centre().getX() - d.x, t.centre().getZ() - d.z);
            if (dd <= reach(d, depot(st)) && dd < bestD) { bestD = dd; best = t; }
        }
        return best;
    }

    /** a place to draw from: a town's stockpile (with its never-spend list), a forward depot's store or a parked supply wagon's load */
    private record Store(String name, double x, double z, double reach, Map<String, Integer> items, java.util.Set<String> never,
                         TownRecord town, Sites.Remote depot) {
        double away(Division d) { return Math.hypot(x - d.x, z - d.z); }
        boolean near(Division d) { return away(d) <= reach; }
    }

    /** every store of d's nation (and the parked supply wagons of its allies), nearest first */
    private static List<Store> stores(MinecraftServer server, WorldSnapshot w, Division d, List<TownRecord> towns, boolean nearOnly) {
        List<Store> out = new ArrayList<>();
        double far = reach(d, true);
        for (TownRecord t : towns) {
            if (!d.nation.equals(t.nation()) || w.occupations.containsKey(t.id())) continue;
            double x = t.centre().getX(), z = t.centre().getZ();
            if (nearOnly && Math.hypot(x - d.x, z - d.z) > far) continue;
            TownState st = TownData.get(server).state(t.id());
            out.add(new Store(t.name(), x, z, reach(d, depot(st)), st.stockpile, st.neverSpend, t, null));
        }
        for (Sites.Remote r : Sites.remotes(server, d.nation))
            if (Sites.total(r.b()) > 0 && !w.occupations.containsKey(r.town().id()))
                out.add(new Store("the depot of " + r.town().name(), r.door().getX(), r.door().getZ(), reach(d, false), r.b().store, null, null, r));
        for (Freight f : w.freight)                                       // (a division's own wagon, shown: its load is the division's)
            if (f.hub && !f.shown && f.path.length > 0 && !f.cargo.isEmpty() && (d.nation.equals(f.nation) || w.relation(d.nation, f.nation) == Relation.ALLIANCE))
                out.add(new Store("the supply wagon", Route.x(f.path[0]), Route.z(f.path[0]), HUB_REACH, f.cargo, null, null, null));
        if (nearOnly) out.removeIf(x -> !x.near(d));
        out.sort(java.util.Comparator.comparingDouble(x -> x.away(d)));
        return out;
    }

    /** the share of its firepower each kind of ammunition feeds: shells its guns, cartridges the rest */
    private static double share(Division d, String item) {
        int guns = 0, units = 0;
        for (String id : d.slots) {
            UnitType u = UnitType.get(id);
            if (u == null || u.support()) continue;
            units++;
            if (u.has(UnitType.Tag.ARTILLERY) || u.has(UnitType.Tag.ANTI_TANK) || u.has(UnitType.Tag.TANK)) guns++;
        }
        if (!fullLoad(d).containsKey("octocraft:artillery_shells")) return 1;
        double g = Math.min(0.9, Math.max(0.1, guns / (double) Math.max(1, units)));
        return item.equals("octocraft:artillery_shells") ? g : 1 - g;
    }

    /** how full the ammunition can get with what this store has: one kind missing leaves its share of the load empty */
    private static double ceiling(Division d, Map<String, Integer> items) {
        double c = 0;
        for (String k : fullLoad(d).keySet()) if (items.getOrDefault(k, 0) > 0) c += share(d, k);
        return Math.min(1, c);
    }

    private static boolean hasValued(Store s, ToIntFunction<String> value) {
        for (var e : s.items().entrySet())
            if (e.getValue() > 0 && value.applyAsInt(e.getKey()) > 0 && (s.never() == null || !s.never().contains(e.getKey()))) return true;
        return false;
    }

    /** the store has ammunition, food or fodder that d is short of, or the equipment to make good its losses */
    private static boolean helps(Division d, Store s) {
        return ceiling(d, s.items()) - d.supply > 0.02 || d.food < 0.98 && hasValued(s, Logistics::foodValue)
                || d.fodder < 0.98 && fodderLoad(d) > 0 && hasValued(s, Logistics::fodderValue)
                || (s.town() != null || s.depot() != null) && d.equipment < 0.995 && replacements(d, s) != null;
    }

    /** ammunition, food and fodder from a store, each on its own; true if anything came */
    private static boolean refill(Division d, Store s) {
        boolean changed = false;
        double need = Math.min(1, ceiling(d, s.items())) - d.supply;
        if (need > 0.02) {
            Map<String, Integer> full = fullLoad(d);
            double got = need;                                            // as far as the scarcest kind it has goes
            for (var e : full.entrySet()) {
                int have = s.items().getOrDefault(e.getKey(), 0);
                if (have > 0) got = Math.min(got, have / (double) e.getValue());
            }
            if (fodderFactor(d) < 0.5) got *= 0.5;                        // starving teams pull the ammunition wagons up at half the pace
            for (var e : full.entrySet()) {
                int have = s.items().getOrDefault(e.getKey(), 0);
                if (have > 0) take(s.items(), e.getKey(), Math.min(have, (int) Math.ceil(e.getValue() * got)));
            }
            d.supply = Math.min(1, d.supply + got);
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

    /** the next 5% of its lost equipment, if the store has all of it; null if not */
    private static Map<String, Integer> replacements(Division d, Store s) {
        Map<String, Integer> take = new LinkedHashMap<>();
        for (var e : d.stats().equipment.entrySet()) {
            int n = (int) Math.ceil(e.getValue() * Math.min(0.05, 1 - d.equipment) * Math.max(0.3, 1 + d.lawUpkeep));
            if (n <= 0) continue;
            if (s.items().getOrDefault(e.getKey(), 0) < n) return null;
            take.put(e.getKey(), n);
        }
        return take.isEmpty() ? null : take;
    }

    /** what it is short of, in words: "ammunition, food" ("" when it lacks nothing) */
    public static String lacks(Division d) {
        List<String> l = new ArrayList<>();
        if (d.supply < 0.98) l.add("ammunition");
        if (d.food < 0.98) l.add("food");
        if (d.fodder < 0.98 && fodderLoad(d) > 0) l.add("fodder");
        if (d.equipment < 0.995) l.add("equipment");
        return String.join(", ", l);
    }

    // ------------------------------------------------------------------------------------------- the resupply order

    /**
     * the Resupply order: it marches toward the nearest store that has something it is short of, only until that store
     * reaches it, fills up there, marches back to where it stood and takes up what it was doing. Null when ordered, else why not.
     */
    static String order(MinecraftServer server, WorldSnapshot w, Division d, List<TownRecord> towns, boolean queue) {
        if (lacks(d).isEmpty() && !queue) return d.name + " is fully supplied.";
        Order o = new Order(Order.Type.RESUPPLY);
        if (queue) { Command.give(d, o, true); return null; }
        Store to = null;
        for (Store s : stores(server, w, d, towns, false)) if (helps(d, s)) { to = s; break; }
        if (to == null) return d.name + " is short of " + lacks(d) + ", and no town, depot or parked supply wagon of yours has any.";
        Order was = d.order;
        if (was.type == Order.Type.RESUPPLY) return null;                     // on its way already
        if (!to.near(d) && (was.next() == null || !was.type.moves())) {      // back to where it stands now
            Order back = new Order(Order.Type.MOVE);
            back.points.add(new double[] {d.x, d.z});
            back.face = d.facing;
            o.then.add(back);
        }
        if (was.type != Order.Type.HOLD || !was.then.isEmpty()) {
            o.then.addAll(was.chain());
            was.then.clear();
        }
        Command.give(d, o, false);
        return null;
    }

    /** where it is going, for the message: "draws from London" or "marches to London (820 blocks)" */
    static String heading(MinecraftServer server, WorldSnapshot w, Division d, List<TownRecord> towns) {
        for (Store s : stores(server, w, d, towns, false))
            if (helps(d, s)) return s.near(d) ? "draws from " + s.name() : "marches to " + s.name() + " (" + Math.round(s.away(d)) + " blocks away) and comes back";
        return "has nowhere to go";
    }

    /** a step of the order, every 5 seconds; true when it is done */
    static boolean step(MinecraftServer server, WorldSnapshot w, Division d, List<TownRecord> towns) {
        Order o = d.order;
        Store to = null;
        for (Store s : stores(server, w, d, towns, false)) if (helps(d, s)) { to = s; break; }
        if (to != null && !to.near(d)) {
            o.points.clear();
            o.points.add(new double[] {to.x(), to.z()});
            o.at = 0;
            return false;
        }
        o.points.clear();
        o.at = 0;
        boolean came = resupply(server, w, d, towns);
        if (came && ++o.secs < REFIT_STEPS) return false;
        String left = lacks(d);
        Field.report(server, w, d, d.name + " has resupplied. " + readout(d.supply, d.food, d.fodder, horses(d))
                + (left.isEmpty() ? "." : ". Still short of " + left + ": the stores it can reach have no more."));
        return true;
    }

    /** the longest it stays at a store, in steps of 5 seconds */
    private static final int REFIT_STEPS = 36;

    /** every 10 seconds out of battle: top up supplies, then replace lost equipment and men */
    public static final String GRENADES = "octocraft:hand_grenade";

    /** true if anything came */
    public static boolean resupply(MinecraftServer server, WorldSnapshot w, Division d, List<TownRecord> towns) {
        List<Store> near = stores(server, w, d, towns, true);
        boolean any = false, refitted = d.equipment >= 0.995;
        Store home = null;
        for (Store s : near) {                                               // the nearest first; what it lacks, from the next
            if (home == null && s.town() != null) home = s;
            boolean changed = helps(d, s) && refill(d, s);
            if (!refitted && (s.town() != null || s.depot() != null)) {     // replacements: 5% of its equipment at a time, all of it or none
                Map<String, Integer> take = replacements(d, s);
                if (take != null) {
                    take.forEach((k, n) -> take(s.items(), k, n));
                    d.equipment = Math.min(1, d.equipment + 0.05);
                    refitted = changed = true;
                }
            }
            if (!changed) continue;
            any = true;
            TownRecord t = s.town() != null ? s.town() : s.depot() != null ? s.depot().town() : null;
            if (t == null) { LogisticsService.changed(); continue; }
            TownState st = TownData.get(server).state(t.id());
            if (s.town() != null) TownService.recompute(st);
            TownService.sync(server, t, st);
        }
        if (home == null) return any;
        TownRecord t = home.town();
        TownState st = TownData.get(server).state(t.id());
        boolean changed = false;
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
        return any || changed;
    }
}
