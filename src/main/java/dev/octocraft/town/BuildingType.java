package dev.octocraft.town;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.octocraft.world.SettlementTier;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.Optional;

/**
 * A building the town can construct, loaded from {@code data/<namespace>/town_building/<name>.json}.
 * Everything a designer tunes lives in that JSON: no Java change needed to add or rebalance a building.
 *
 * <pre>
 * {
 *   "name": "Workers' Housing",          shown in the build menu
 *   "category": "housing",               menu group (any string; see BuildingCategories for the order)
 *   "structure": "octocraft:housing_block", data/octocraft/structure/housing_block.nbt
 *   "description": "...",                optional one-liner
 *   "placeable": true,                   false = only placed by the game (e.g. the town hall)
 *   "unique": false,                     true = at most one per town
 *   "min_tier": "camp",                  camp | village | town | city
 *   "cost": { "minecraft:bricks": 120, "#minecraft:planks": 40 },
 *   "effects": { "housing": 24 },        see TownStats for the known keys
 *   "production": {                      optional: a production line run by workers
 *     "workers": 4, "cycle_seconds": 20,
 *     "inputs":  { "#minecraft:logs_that_burn": 4 },
 *     "outputs": { "minecraft:charcoal": 4 }
 *   }
 * }
 * </pre>
 */
public record BuildingType(
        String name,
        String category,
        ResourceLocation structure,
        String description,
        boolean placeable,
        boolean unique,
        SettlementTier minTier,
        Map<ItemReq, Integer> cost,
        Map<String, Double> effects,
        Optional<Production> production) {

    public record Production(int workers, double cycleSeconds, Map<ItemReq, Integer> inputs, Map<ItemReq, Integer> outputs) {
        public static final Codec<Production> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.optionalFieldOf("workers", 1).forGetter(Production::workers),
                Codec.DOUBLE.optionalFieldOf("cycle_seconds", 20.0).forGetter(Production::cycleSeconds),
                Codec.unboundedMap(ItemReq.CODEC, Codec.INT).optionalFieldOf("inputs", Map.of()).forGetter(Production::inputs),
                Codec.unboundedMap(ItemReq.CODEC, Codec.INT).optionalFieldOf("outputs", Map.of()).forGetter(Production::outputs)
        ).apply(i, Production::new));
    }

    public static final Codec<BuildingType> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("name").forGetter(BuildingType::name),
            Codec.STRING.optionalFieldOf("category", "misc").forGetter(BuildingType::category),
            ResourceLocation.CODEC.fieldOf("structure").forGetter(BuildingType::structure),
            Codec.STRING.optionalFieldOf("description", "").forGetter(BuildingType::description),
            Codec.BOOL.optionalFieldOf("placeable", true).forGetter(BuildingType::placeable),
            Codec.BOOL.optionalFieldOf("unique", false).forGetter(BuildingType::unique),
            SettlementTier.CODEC.optionalFieldOf("min_tier", SettlementTier.CAMP).forGetter(BuildingType::minTier),
            Codec.unboundedMap(ItemReq.CODEC, Codec.INT).optionalFieldOf("cost", Map.of()).forGetter(BuildingType::cost),
            Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("effects", Map.of()).forGetter(BuildingType::effects),
            Production.CODEC.optionalFieldOf("production").forGetter(BuildingType::production)
    ).apply(i, BuildingType::new));

    public double effect(String key) {
        return effects.getOrDefault(key, 0.0);
    }
}
