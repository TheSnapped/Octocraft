package dev.octocraft.war;

import dev.octocraft.world.TownRecord;
import dev.octocraft.town.TownState;
import dev.octocraft.world.Nation;
import dev.octocraft.world.WorldSnapshot;
import dev.octocraft.world.tech.TechService;
import net.minecraft.server.MinecraftServer;

import java.util.HashMap;
import java.util.Map;

/**
 * Re-arming: when a nation learns a better arm, its standing regiments change over out of the stock of the town that
 * supplies them, a company at a time, and hand the old arms in. Only out of battle and in supply (Logistics calls it
 * with the other replacements), and only as fast as the armouries turn the new arms out. Regiments whose design asks
 * for old arms keep them.
 */
public final class Rearm {
    /** the steps a whole regiment takes (one each 10 seconds) */
    public static final int STEPS = 12;

    /** one step for this division out of {@code st}; true if any arms changed hands */
    static boolean step(MinecraftServer server, WorldSnapshot w, Division d, TownRecord town, TownState st) {
        Nation n = w.nations.get(d.nation);
        if (n == null || d.training()) return false;
        if (d.meant != null) return rifles(server, w, d, n, town, st);
        if (d.magazine >= 1 || !TechService.allowed(w, n, "recipe:magazine_rifle")) return false;
        int rifles = d.stats().equipment.getOrDefault("octocraft:rifle", 0), had = d.stats().equipment.getOrDefault("octocraft:magazine_rifle", 0);
        if (rifles == 0) return false;
        int all = rifles + had, company = Math.max(1, (all + STEPS - 1) / STEPS);
        int take = Math.min(Math.min(company, rifles), st.stockpile.getOrDefault("octocraft:magazine_rifle", 0));
        if (take <= 0) return false;
        change(st, "octocraft:magazine_rifle", -take);
        change(st, "octocraft:rifle", (int) Math.floor(take * d.equipment));            // (what was lost in the field can't be handed in)
        d.magazine = take == rifles ? 1 : (had + take) / (double) all;
        d.restat();
        Soldiers.reissue(server, d);
        if (d.magazine >= 1) Field.report(server, w, d, "§6" + d.name + "§r has its magazine rifles, all of them, from " + town.name() + ".");
        return true;
    }

    /** from muskets to the rifles its design asked for: the whole bill in equal parts, its quality when the last is in */
    private static boolean rifles(MinecraftServer server, WorldSnapshot w, Division d, Nation n, TownRecord town, TownState st) {
        if (!TechService.allowed(w, n, "recipe:rifle")) return false;
        int line = Math.min(DivisionTemplate.LINE, d.slots.size());
        Map<String, Integer> diff = new HashMap<>();
        DivisionStats.of(d.slots.subList(0, line), d.slots.subList(line, d.slots.size()), ArmyQuality.parse(d.meant)).equipment.forEach((k, c) -> diff.merge(k, c, Integer::sum));
        d.stats().equipment.forEach((k, c) -> diff.merge(k, -c, Integer::sum));
        double next = Math.min(1, d.rifled + 1.0 / STEPS);
        Map<String, Integer> now = new HashMap<>();
        for (var e : diff.entrySet()) {
            int c = part(e.getValue(), next) - part(e.getValue(), d.rifled);
            if (c > 0 && st.stockpile.getOrDefault(e.getKey(), 0) < c) return false;
            if (c != 0) now.put(e.getKey(), c);
        }
        now.forEach((k, c) -> change(st, k, c > 0 ? -c : (int) Math.floor(-c * d.equipment)));
        d.rifled = next > 0.999 ? 1 : next;
        if (d.rifled >= 1) {
            d.quality = d.meant;
            d.meant = null;
            d.rifled = 0;
            d.restat();
            Soldiers.reissue(server, d);
            Field.report(server, w, d, "§6" + d.name + "§r has handed in its muskets and carries rifles.");
        }
        return true;
    }

    private static int part(int n, double share) { return (int) Math.round(n * share); }

    private static void change(TownState st, String item, int n) {
        int left = st.stockpile.getOrDefault(item, 0) + n;
        if (left > 0) st.stockpile.put(item, left); else st.stockpile.remove(item);
    }

    /** how far it has come, for its owner ("" when there is nothing to tell) */
    public static String readout(Division d) {
        if (d.meant != null) return d.rifled <= 0 ? "muskets, until rifles come" : "changing to rifles, " + Math.round(d.rifled * 100) + "%";
        return d.magazine <= 0 ? "" : d.magazine >= 1 ? "magazine rifles" : "magazine rifles, " + Math.round(d.magazine * 100) + "%";
    }

    private Rearm() {}
}
