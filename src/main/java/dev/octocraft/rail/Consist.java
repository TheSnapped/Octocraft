package dev.octocraft.rail;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a goods train looks like for its cargo: the wagon type follows the goods (liquids in tank wagons, coal,
 * ore, stone and sand in open wagons with that load, vehicles on flats, troops in coaches, everything else in
 * covered wagons), about {@link #ITEMS_PER_WAGON} items a wagon, up to {@link #MAX_WAGONS}, a brake van last.
 * The locomotive is the nation's culture's engine (models in assets/octocraft/train_models, made by
 * tools/trains.py).
 */
public final class Consist {
    public static final int ITEMS_PER_WAGON = 1500, MAX_WAGONS = 40;

    private static final Set<String> LIQUID = Set.of("octocraft:fuel", "octocraft:crude_oil", "octocraft:latex",
            "minecraft:water_bucket", "minecraft:lava_bucket", "minecraft:milk_bucket");
    private static final Set<String> COAL = Set.of("minecraft:coal", "minecraft:charcoal", "minecraft:coal_block", "octocraft:coke");
    private static final Set<String> ORE = Set.of("minecraft:raw_iron", "minecraft:raw_copper", "minecraft:raw_gold", "minecraft:iron_ore",
            "minecraft:copper_ore", "minecraft:gold_ore", "minecraft:deepslate_iron_ore", "octocraft:bauxite", "octocraft:wolframite", "minecraft:redstone");
    private static final Set<String> STONE = Set.of("minecraft:cobblestone", "minecraft:stone", "minecraft:gravel", "minecraft:andesite",
            "minecraft:diorite", "minecraft:granite", "minecraft:deepslate", "minecraft:cobbled_deepslate", "minecraft:clay",
            "minecraft:clay_ball", "minecraft:flint");
    private static final Set<String> SAND = Set.of("minecraft:sand", "minecraft:red_sand");

    /** the wagon model for one item */
    public static String wagon(String item) {
        if (LIQUID.contains(item)) return "wagon_tank";
        if (COAL.contains(item)) return "wagon_open_coal";
        if (ORE.contains(item)) return "wagon_open_ore";
        if (STONE.contains(item)) return "wagon_open_stone";
        if (SAND.contains(item)) return "wagon_open_sand";
        return "wagon_covered";
    }

    /** the wagons for a cargo, as "model:count,model:count" (stored with the shipment) */
    public static String of(Map<String, Integer> cargo) {
        Map<String, Integer> items = new LinkedHashMap<>();
        cargo.forEach((k, n) -> items.merge(wagon(k), n, Integer::sum));
        StringBuilder sb = new StringBuilder();
        int left = MAX_WAGONS;
        for (var e : items.entrySet()) {
            int n = Math.min(left, Math.max(1, (e.getValue() + ITEMS_PER_WAGON - 1) / ITEMS_PER_WAGON));
            if (n <= 0) break;
            left -= n;
            sb.append(sb.length() == 0 ? "" : ",").append(e.getKey()).append(':').append(n);
        }
        return sb.toString();
    }

    /** the cars behind the engine, in order; empty variants when the train runs home */
    public static List<String> wagons(String consist, boolean empty) {
        List<String> out = new ArrayList<>();
        if (consist != null && !consist.isEmpty())
            for (String part : consist.split(",")) {
                String[] kv = part.split(":");
                String model = kv[0];
                if (empty && model.startsWith("wagon_open_")) model = "wagon_open";
                if (empty && model.startsWith("wagon_flat_")) model = "wagon_flat";
                int n = kv.length > 1 ? Integer.parseInt(kv[1]) : 1;
                for (int i = 0; i < n; i++) out.add(model);
            }
        out.add("brake_van");
        return out;
    }

    private Consist() {}
}
