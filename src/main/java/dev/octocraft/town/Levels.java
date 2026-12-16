package dev.octocraft.town;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * The levels of a works, mill, foundry, armoury or mine (docs/TECH_TREE.md, "Building levels"): I by hand and water, II by steam,
 * III by electric motors, IV an assembly line. A technology allows a level; the building is then raised where it stands, for
 * materials its builders fetch and fit, and goes on at its old level until they are done. Short of coal, of power or of the right
 * to use it (a world held at an earlier age), it works at the level below, and nothing is lost.
 */
public final class Levels {
    private Levels() {}

    public static final int MAX = 4;
    private static final String[] NAMES = {"I Workshop", "II Steam", "III Electric", "IV Assembly line"};
    /** output against level I, and hands */
    private static final double[] OUTPUT = {1, 1.4, 1.9, 2.5}, HANDS = {1, 1, 0.9, 0.8};
    /** the supplies of the step to II, III and IV, as a share of what the building cost, and the metal that goes in on top */
    private static final double[] SHARE = {0.5, 0.6, 0.8};
    private static final int[] METAL = {60, 100, 180};
    /** builders' steps an upgrade takes (one is as much work as laying a block) */
    public static final int STEPS = 240;
    /** power a line of level III or IV draws, and seconds a lump of coal keeps a line of level II going */
    public static final int POWER = 2, COAL_SECONDS = 60;

    private static final Set<String> MINES = Set.of("mine"),
            SHOPS = Set.of("works", "mill", "foundry", "armoury", "textile_mill", "silk_mill", "brewery", "tobacco_factory", "kitchen");

    public static boolean has(String type) { return MINES.contains(type) || SHOPS.contains(type); }

    /** the key a technology gives for a level of this type of building */
    public static String key(String type, int level) { return level == 2 && MINES.contains(type) ? "level:2_mine" : "level:" + level; }

    public static String name(int level) { return NAMES[Math.max(1, Math.min(MAX, level)) - 1]; }

    public static double output(int level) { return OUTPUT[Math.max(1, Math.min(MAX, level)) - 1]; }

    /** the hands a line takes at this level */
    public static int hands(int level, int workers) { return Math.max(1, (int) Math.round(workers * HANDS[Math.max(1, Math.min(MAX, level)) - 1])); }

    /** the workers of one of its lines */
    public static int hands(PlacedBuilding b, BuildingType.Production p) { return b.level <= 1 ? p.workers() : hands(b.level, p.workers()); }

    /** supplies for the step up to {@code level} */
    public static Map<String, Integer> cost(BuildingType t, int level) {
        Map<String, Integer> m = new LinkedHashMap<>();
        int k = Math.max(2, Math.min(MAX, level)) - 2;
        t.cost().forEach((s, v) -> m.put(s, (int) Math.ceil(v * SHARE[k])));
        m.merge("metal", METAL[k], Integer::sum);
        return m;
    }

    /** the highest level {@code allowed} (the tech tree) lets a type of building have */
    public static int allowed(String type, java.util.function.Predicate<String> allowed) {
        int l = 1;
        while (l < MAX && allowed.test(key(type, l + 1))) l++;
        return l;
    }
}
