package dev.octocraft.world.tech;

import dev.octocraft.world.law.Mod;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A technology: the year it costs its plain price, what it needs, and what it gives (docs/TECH_TREE.md). What it gives is
 * either a share ({@link Mod}, added up with the laws), or leave to use something: a key such as "recipe:rifle",
 * "building:railway_station", "road:railway", "unit:rifle_company" ({@link TechService#allowed}).
 */
public final class Tech {
    public enum Branch {
        INDUSTRY("Industry"), MINING("Mining and oil"), FARMING("Farming and food"), TRANSPORT("Transport"), TOWNS("Towns"),
        SCIENCE("Science and state"), POLITICS("Politics and ideas"), INFANTRY("Infantry"), ARTILLERY("Artillery and works"), NAVY("Navy"),
        MOTOR("Motor war and air"), DRESS("Uniforms and dress");
        public final String title;

        Branch(String title) { this.title = title; }
    }

    /** the ages an operator can hold a world at */
    public enum Age {
        SAIL("Muskets and sail", 1849), IRON("Rifles and iron", 1880), STEEL("Steel and oil", 1913), WAR("The Great War", 1918);
        public final String title;
        public final int until;

        Age(String title, int until) { this.title = title; this.until = until; }

        public static Age of(int year) {
            for (Age a : values()) if (year <= a.until) return a;
            return WAR;
        }
    }

    public final String id, title, what;
    public final Branch branch;
    public final int year;
    public final Map<Mod, Double> mods = new EnumMap<>(Mod.class);
    public final Set<String> needs = new LinkedHashSet<>(), gives = new LinkedHashSet<>();
    /** the mod had what it gives before there was a tree: with the tree off everyone may use it */
    public boolean had;
    /** every nation knows it from the start */
    public boolean start;
    /** what it gives isn't in the mod yet: shown as coming, can't be researched */
    public boolean coming;

    Tech(Branch branch, String id, int year, String title, String what) {
        this.branch = branch;
        this.id = id;
        this.year = year;
        this.title = title;
        this.what = what;
    }

    Tech needs(String... ids) { needs.addAll(List.of(ids)); return this; }

    Tech gives(String... keys) { gives.addAll(List.of(keys)); return this; }

    /** gives things the mod had already */
    Tech had(String... keys) { had = true; return gives(keys); }

    Tech start(String... keys) { start = true; return had(keys); }

    Tech mod(Mod m, double v) { mods.put(m, v); return this; }

    Tech coming() { coming = true; return this; }

    public Age age() { return Age.of(year); }
}
