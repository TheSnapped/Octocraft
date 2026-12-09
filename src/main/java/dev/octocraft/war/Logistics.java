package dev.octocraft.war;

import dev.octocraft.logistics.Sites;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.server.MinecraftServer;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Feeding divisions in the field out of real stockpiles: a division within reach of one of its nation's towns
 * (further if the town has a supply depot) draws ammunition, shells, fuel and food from that town's store to
 * refill what it carries, then replacement equipment and men for its losses. Nothing is conjured: if the store
 * is short the division stays short.
 */
public final class Logistics {
    /** the experience a replacement brings: fresh from training */
    static final double REPLACEMENT_XP = 0.2;

    private Logistics() {}

    public static final String GRENADES = "octocraft:hand_grenade";

    /** what a division burns through between full and empty, per item */
    public static Map<String, Integer> fullLoad(Division d) {
        Map<String, Integer> m = new LinkedHashMap<>();
        int vehicles = 0, guns = 0;
        for (String id : d.slots) {
            UnitType u = UnitType.get(id);
            if (u == null) continue;
            if (u.vehicle()) vehicles++;
            if (u.has(UnitType.Tag.ARTILLERY) || u.has(UnitType.Tag.ANTI_TANK) || u.has(UnitType.Tag.TANK)) guns++;
        }
        m.put("octocraft:small_arms_ammo", Math.max(1, (d.menRaised + 19) / 20));
        if (guns > 0) m.put("octocraft:artillery_shells", guns * 4);
        if (vehicles > 0) m.put("octocraft:fuel", vehicles * 3);
        m.put("minecraft:bread", Math.max(1, (d.menRaised + 9) / 10));
        return m;
    }

    private static boolean depot(TownState st) {
        for (PlacedBuilding b : st.buildings) if (b.complete && b.type.getPath().equals("supply_depot")) return true;
        return false;
    }

    /** the town that supplies d, or null when it is out of reach of all of them */
    public static TownRecord source(MinecraftServer server, Division d, List<TownRecord> towns) {
        TownRecord best = null;
        double bestD = Double.MAX_VALUE;
        for (TownRecord t : towns) {
            if (!d.nation.equals(t.nation())) continue;
            TownState st = TownData.get(server).state(t.id());
            double reach = Field.SUPPLY_RANGE * (depot(st) ? 2 : 1);
            double dd = Math.hypot(t.centre().getX() - d.x, t.centre().getZ() - d.z);
            if (dd <= reach && dd < bestD) { bestD = dd; best = t; }
        }
        return best;
    }

    /** a remote supply depot of d's nation within reach and nearer than any town that could supply it, or null */
    public static Sites.Remote forwardDepot(MinecraftServer server, Division d, List<TownRecord> towns) {
        TownRecord t = source(server, d, towns);
        double townD = t == null ? Double.MAX_VALUE : Math.hypot(t.centre().getX() - d.x, t.centre().getZ() - d.z);
        Sites.Remote best = null;
        double bd = Math.min(townD, Field.SUPPLY_RANGE);
        for (Sites.Remote r : Sites.remotes(server, d.nation)) {
            if (r.airfield() || Sites.total(r.b()) == 0) continue;      // empty: the town's stock still reaches it
            double dd = Math.hypot(r.door().getX() - d.x, r.door().getZ() - d.z);
            if (dd <= bd) { bd = dd; best = r; }
        }
        return best;
    }

    /** every 10 seconds out of battle: top up supplies, then replace lost equipment and men */
    public static void resupply(MinecraftServer server, WorldSnapshot w, Division d, List<TownRecord> towns) {
        Sites.Remote depot = forwardDepot(server, d, towns);
        if (depot != null) { fromDepot(server, d, depot); return; }
        TownRecord t = source(server, d, towns);
        if (t == null) return;
        TownState st = TownData.get(server).state(t.id());
        boolean changed = false;
        double need = 1 - d.supply;
        if (need > 0.02) {
            double got = 1;
            for (var e : fullLoad(d).entrySet()) {
                int want = (int) Math.ceil(e.getValue() * need);
                int took = want <= 0 ? 0 : st.take(TownState.item(e.getKey()), want);
                if (want > 0) got = Math.min(got, took / (double) want);
            }
            d.supply = Math.min(1, d.supply + need * got);
            changed = true;
        }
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
        // hand grenades, if the town has them
        if (d.grenades < d.grenadesFull()) {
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
        boolean changed = false;
        double need = 1 - d.supply;
        if (need > 0.02) {
            double got = 1;
            for (var e : fullLoad(d).entrySet()) {
                int want = (int) Math.ceil(e.getValue() * need);
                int took = want <= 0 ? 0 : Sites.take(r.b(), TownState.item(e.getKey()), want);
                if (want > 0) got = Math.min(got, took / (double) want);
            }
            d.supply = Math.min(1, d.supply + need * got);
            changed = true;
        }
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
        if (d.grenades < d.grenadesFull()) {
            int got = Sites.take(r.b(), TownState.item(GRENADES), Math.min(16, d.grenadesFull() - d.grenades));
            if (got > 0) { d.grenades += got; changed = true; }
        }
        if (changed) TownService.sync(server, r.town(), TownData.get(server).state(r.town().id()));
    }
}
