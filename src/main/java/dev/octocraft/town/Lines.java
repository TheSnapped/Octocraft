package dev.octocraft.town;

import dev.octocraft.OctoConfig;
import dev.octocraft.world.SettlementTier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Production lines of a building (see {@link BuildingType.Production}). A building with one fixed recipe has one
 * line; a factory with a "recipes" list has up to {@code lines.size()} lines, each unlocked by a town level, and the
 * player picks a product per line. Switching a line's product retools it: its efficiency drops and ramps back up.
 */
public final class Lines {
    /** efficiency of a line that was just set to a new product */
    public static final double START = 0.25;
    /** share of the efficiency kept when switching to a product of the same family */
    public static final double FAMILY_KEEP = 0.6;

    /** a running line: its index, state and recipe */
    public record Active(int index, PlacedBuilding.Line line, BuildingType.Recipe recipe) {}

    public static boolean unlocked(BuildingType.Production p, int i, SettlementTier tier) {
        return tier.ordinal() >= p.lineTier(i).ordinal();
    }

    /** lines that have a product and are unlocked at the town's level (a fixed recipe: its one line) */
    public static List<Active> active(PlacedBuilding b, BuildingType.Production p, SettlementTier tier) {
        List<Active> out = new ArrayList<>();
        if (p.noRecipe()) return out;
        if (!p.selectable()) {
            out.add(new Active(0, b.line(0), p.fixed()));
            return out;
        }
        for (int i = 0; i < p.lineCount(); i++) {
            if (!unlocked(p, i, tier)) continue;
            PlacedBuilding.Line l = b.line(i);
            BuildingType.Recipe r = p.recipe(l.recipe);
            if (r != null) out.add(new Active(i, l, r));
        }
        return out;
    }

    /** workers the building employs: {@code workers} per running line (undecided recipe: its workers, as before) */
    public static int capacity(PlacedBuilding b, BuildingType.Production p, SettlementTier tier) {
        if (p.noRecipe()) return p.workers();
        return p.workers() * active(b, p, tier).size();
    }

    /** spreads the building's workers over its running lines, in line order */
    public static void staff(PlacedBuilding b, List<Active> act, int perLine) {
        for (PlacedBuilding.Line l : b.lines) l.staffed = 0;
        int left = b.staffed;
        for (Active a : act) {
            int n = Math.min(perLine, left);
            a.line().staffed = n;
            left -= n;
        }
    }

    /** what all running lines take per cycle, added up */
    public static Map<ItemReq, Integer> inputs(List<Active> act) {
        Map<ItemReq, Integer> out = new LinkedHashMap<>();
        for (Active a : act) a.recipe().inputs().forEach((k, v) -> out.merge(k, v, Integer::sum));
        return out;
    }

    /** armies that used imperial (lb) bombs; everyone else built metric (kg) ones */
    private static final java.util.Set<String> IMPERIAL = java.util.Set.of("british", "ottoman", "dutch", "south_american");

    /** whether a nation of this culture makes the product: aerial bombs follow the sizes its air force used */
    public static boolean allowed(String recipeId, String culture) {
        if (culture == null) return true;
        boolean imperial = IMPERIAL.contains(culture);
        return switch (recipeId) {
            case "bomb_1000lb", "bomb_2000lb" -> imperial;
            case "bomb_500kg" -> !imperial;
            default -> true;
        };
    }

    /** a new factory: its first line makes the first product (retooling from the start) */
    public static void init(PlacedBuilding b, BuildingType.Production p) {
        init(b, p, r -> 1);
    }

    /** as above, the first product that works here ({@code richness}: deposit richness at the building) */
    public static void init(PlacedBuilding b, BuildingType.Production p, java.util.function.ToDoubleFunction<String> richness) {
        if (!p.selectable()) return;
        PlacedBuilding.Line l = b.line(0);
        l.recipe = p.recipes().stream().filter(r -> r.usableAt(richness)).findFirst().orElse(p.recipes().getFirst()).id();
        l.efficiency = START;
    }

    /**
     * Sets line {@code i} to {@code recipeId} ("" = idle). Returns null when done, else why not.
     * A new product restarts the cycle at {@link #START} efficiency; one of the same family keeps 60 %.
     */
    public static String set(PlacedBuilding b, BuildingType.Production p, int i, String recipeId, SettlementTier tier) {
        return set(b, p, i, recipeId, tier, null);
    }

    public static String set(PlacedBuilding b, BuildingType.Production p, int i, String recipeId, SettlementTier tier, String culture) {
        if (!p.selectable()) return "This building makes one product only.";
        if (i < 0 || i >= p.lineCount()) return "No such production line.";
        if (!unlocked(p, i, tier)) return "Line " + (i + 1) + " opens when the town is a " + p.lineTier(i).getSerializedName() + ".";
        BuildingType.Recipe next = recipeId.isEmpty() ? null : p.recipe(recipeId);
        if (!recipeId.isEmpty() && next == null) return "This factory can't make " + recipeId + ".";
        if (!recipeId.isEmpty() && !allowed(recipeId, culture)) return "Your air force doesn't use bombs of that size.";
        PlacedBuilding.Line l = b.line(i);
        if (l.recipe.equals(recipeId)) return null;
        BuildingType.Recipe old = p.recipe(l.recipe);
        l.recipe = recipeId;
        l.cycle = 0;
        l.running = false;
        if (next != null) l.efficiency = next.sameFamily(old) ? Math.max(START, l.efficiency * FAMILY_KEEP) : START;
        l.status = next == null ? "Idle" : "Retooling";
        return null;
    }

    /** one second of work on a retooling line: efficiency climbs from START to 1 over production.retoolMinutes */
    public static void retool(PlacedBuilding.Line l, double staffShare) {
        retool(l, staffShare, 0);
    }

    /** {@code conversion}: the nation's factory-conversion modifier (+0.5 = retools half again as fast) */
    public static void retool(PlacedBuilding.Line l, double staffShare, double conversion) {
        if (l.efficiency >= 1) return;
        double seconds = OctoConfig.RETOOL_MINUTES.get() * 60 / Math.max(0.2, 1 + conversion);
        l.efficiency = seconds <= 0 ? 1 : Math.min(1, l.efficiency + (1 - START) / seconds * staffShare);
    }

    private Lines() {}
}
