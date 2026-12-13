package dev.octocraft.town;

import net.minecraft.world.item.Item;

import java.util.HashMap;
import java.util.Map;

/**
 * Does anything in the game use an item up? The stockpile's "no use" flag (C9): an item counts as used when it is an
 * input of some production line, part of a building supply (wood, stone, food, luxuries...), military equipment
 * (anything a unit, a garrison, a vehicle or a ship is made of or draws: the equipment items, ammunition, guns,
 * wagons, ships) or a division's consumable (ammunition, shells, bread, fodder: war/Logistics). Rubbish such as
 * saplings, rotten flesh or spare dirt is not, and can be thrown out of the stockpile.
 */
public final class Uses {
    private static final Map<Item, Boolean> CACHE = new HashMap<>();
    private static Object cachedFor;

    /** true if something uses the item up, given the building types and supplies of this side (client or server) */
    public static boolean used(Item item, Map<net.minecraft.resources.ResourceLocation, BuildingTypes.Entry> types,
                               Map<String, Defs.Supply> supplies) {
        if (cachedFor != types) {                                 // new data from the server: work it out again
            CACHE.clear();
            cachedFor = types;
        }
        return CACHE.computeIfAbsent(item, i -> compute(i, types, supplies));
    }

    private static boolean compute(Item item, Map<net.minecraft.resources.ResourceLocation, BuildingTypes.Entry> types,
                                   Map<String, Defs.Supply> supplies) {
        if (item instanceof dev.octocraft.war.EquipmentItem) return true;     // units, garrisons, wagons, ships, guns, ammunition
        for (Defs.Supply s : supplies.values())
            if (s.value(item) > 0) return true;                               // construction, food, luxuries
        for (BuildingTypes.Entry e : types.values()) {
            var p = e.type().production().orElse(null);
            if (p == null) continue;
            for (ItemReq r : p.inputs().keySet()) if (r.matches(item)) return true;
            for (BuildingType.Recipe rc : p.recipes())
                for (ItemReq r : rc.inputs().keySet()) if (r.matches(item)) return true;
        }
        return false;
    }

    private Uses() {}
}
