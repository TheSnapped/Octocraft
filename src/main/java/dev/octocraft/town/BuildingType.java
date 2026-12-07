package dev.octocraft.town;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.octocraft.world.SettlementTier;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A building the town can construct, loaded from {@code data/<namespace>/town_building/<name>.json}.
 * Everything a designer tunes lives in that JSON: no Java change needed to add or rebalance a building.
 *
 * <pre>
 * {
 *   "name": "Workers' Housing",          shown in the build menu
 *   "category": "housing",               menu group: civic, housing, services, industry, military, logistics...
 *   "structure": "octocraft:x",          structure used for any style without its own entry
 *   "structures": {                      optional: structures per town style; a list = several designs
 *     "french": ["octocraft:french/housing_0", "octocraft:french/housing_1"],   (one is picked per placement)
 *     "east_asian": "octocraft:east_asian/housing_0"
 *   },
 *   "description": "...",                optional one-liner
 *   "placeable": true,                   false = only placed by the game (e.g. the town hall)
 *   "unique": false,                     true = at most one per town
 *   "min_tier": "settlement",            settlement | town | city | metropolis
 *   "cost": { "brick": 220, "wood": 90 }, building supplies (see data/.../building_supply/)
 *   "effects": { "housing": 24 },        see TownStats for the known keys
" *   "deposit": "oil",                    optional: only on a deposit of this resource (resource_deposit/), output x richness
 *   "national": false,                   true = may be built anywhere in the nation's territory (airfields, ports)
 *   "needs_water": 0.0,                  share of the footprint that must be open water (ports: piers)
 *   "production": {                      optional: a production line run by workers
 *     "workers": 4, "cycle_seconds": 20, (no inputs/outputs = recipe not decided yet)
 *     "inputs":  { "#minecraft:logs_that_burn": 4 },
 *     "outputs": { "minecraft:charcoal": 4 },
 *     "power": 0                         megawatts the line needs while running (town power: "power" effects)
 *   }
 * }
 * </pre>
 */
public record BuildingType(
        String name,
        String category,
        Optional<ResourceLocation> structure,
        Map<String, List<ResourceLocation>> structures,
        String description,
        boolean placeable,
        boolean unique,
        SettlementTier minTier,
        Map<String, Integer> cost,
        Map<String, Double> effects,
        Optional<Production> production,
        boolean national,
        double needsWater,
        Optional<String> deposit) {

    public record Production(int workers, double cycleSeconds, Map<ItemReq, Integer> inputs, Map<ItemReq, Integer> outputs,
                             int power) {
        public static final Codec<Production> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.optionalFieldOf("workers", 1).forGetter(Production::workers),
                Codec.DOUBLE.optionalFieldOf("cycle_seconds", 20.0).forGetter(Production::cycleSeconds),
                Codec.unboundedMap(ItemReq.CODEC, Codec.INT).optionalFieldOf("inputs", Map.of()).forGetter(Production::inputs),
                Codec.unboundedMap(ItemReq.CODEC, Codec.INT).optionalFieldOf("outputs", Map.of()).forGetter(Production::outputs),
                Codec.INT.optionalFieldOf("power", 0).forGetter(Production::power)
        ).apply(i, Production::new));

        /** True while the production chain for this building is still undecided. */
        public boolean noRecipe() { return inputs.isEmpty() && outputs.isEmpty(); }
    }

    /** One structure id, or a list of design variants. */
    public static final Codec<List<ResourceLocation>> ONE_OR_MANY = Codec.either(ResourceLocation.CODEC, ResourceLocation.CODEC.listOf())
            .xmap(e -> e.map(List::of, l -> l), l -> l.size() == 1 ? Either.left(l.getFirst()) : Either.right(l));

    public static final Codec<BuildingType> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("name").forGetter(BuildingType::name),
            Codec.STRING.optionalFieldOf("category", "misc").forGetter(BuildingType::category),
            ResourceLocation.CODEC.optionalFieldOf("structure").forGetter(BuildingType::structure),
            Codec.unboundedMap(Codec.STRING, ONE_OR_MANY).optionalFieldOf("structures", Map.of()).forGetter(BuildingType::structures),
            Codec.STRING.optionalFieldOf("description", "").forGetter(BuildingType::description),
            Codec.BOOL.optionalFieldOf("placeable", true).forGetter(BuildingType::placeable),
            Codec.BOOL.optionalFieldOf("unique", false).forGetter(BuildingType::unique),
            SettlementTier.CODEC.optionalFieldOf("min_tier", SettlementTier.SETTLEMENT).forGetter(BuildingType::minTier),
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("cost", Map.of()).forGetter(BuildingType::cost),
            Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("effects", Map.of()).forGetter(BuildingType::effects),
            Production.CODEC.optionalFieldOf("production").forGetter(BuildingType::production),
            Codec.BOOL.optionalFieldOf("national", false).forGetter(BuildingType::national),
            Codec.DOUBLE.optionalFieldOf("needs_water", 0.0).forGetter(BuildingType::needsWater),
            Codec.STRING.optionalFieldOf("deposit").forGetter(BuildingType::deposit)
    ).apply(i, BuildingType::new));

    public double effect(String key) {
        return effects.getOrDefault(key, 0.0);
    }
}
