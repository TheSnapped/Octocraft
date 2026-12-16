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
 *     "japanese": "octocraft:japanese/housing_0"
 *   },
 *   "description": "...",                optional one-liner
 *   "placeable": true,                   false = only placed by the game (e.g. the town hall)
 *   "unique": false,                     true = at most one per town
 *   "min_tier": "settlement",            settlement | town | city | metropolis
 *   "cost": { "brick": 220, "wood": 90 }, building supplies (see data/.../building_supply/)
 *   "effects": { "housing": 24 },        see TownStats for the known keys
" *   "deposit": "oil",                    optional: only on a deposit of this resource (resource_deposit/), output x richness
 *                                        (a recipe can carry its own "deposit" instead: that product only works on that
 *                                        deposit, output x its richness; if every recipe has one, the building must stand
 *                                        on at least one of them: one Mine or Plantation for every ore or crop)
 *   "national": false,                   true = may be built anywhere in the nation's territory (airfields, ports)
 *   "cultures": ["british"],             optional: only towns of these cultures may build it (the nation's culture,
 *                                        or the town's style for a town without a nation); empty = everyone
 *   "service_as": ["pub"],               optional: also counts as these building ids for the happiness needs it
 *                                        serves (TownStats.NEEDS: a hamam as a "clinic", an opera house as a "pub")
 *   "landmark": false,                   true = a national landmark (world/Landmarks): one per nation, only in the
 *                                        capital once it is a city; while it stands the whole nation has its bonus
 *   "needs_water": 0.0,                  share of the footprint that must be open water (ports: piers)
 *   "production": {                      optional: a production line run by workers
 *     "workers": 4, "cycle_seconds": 20, (no inputs/outputs/recipes = recipe not decided yet)
 *     "inputs":  { "#minecraft:logs_that_burn": 4 },
 *     "outputs": { "minecraft:charcoal": 4 },
 *     "power": 0                         megawatts the line needs while running (town power: "power" effects)
 *   }
 *   or, for a factory with selectable production lines (the player picks a product per line):
 *   "production": {
 *     "workers": 6,                      workers per running line
 *     "lines": ["town", "city", "metropolis"],   one entry per line: the town level that unlocks it
 *     "recipes": [                       the products to choose from, in menu order
 *       { "id": "rifle", "name": "Rifles", "family": "small_arms", "cycle_seconds": 20, "power": 0,
 *         "inputs": { "octocraft:steel_ingot": 2 }, "outputs": { "octocraft:rifle": 4 } }
 *     ]
 *   }
 *   Switching a line to another product retools it: output starts at 25 % and ramps up to 100 % over
 *   production.retoolMinutes of work (a product of the same "family" keeps 60 % of the line's efficiency).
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
        Optional<String> deposit,
        Extra extra) {

    /** the culture, service and landmark fields (kept apart: a record codec takes at most 16 fields) */
    public record Extra(List<String> cultures, List<String> serviceAs, boolean landmark) {
        public static final com.mojang.serialization.MapCodec<Extra> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.listOf().optionalFieldOf("cultures", List.of()).forGetter(Extra::cultures),
                Codec.STRING.listOf().optionalFieldOf("service_as", List.of()).forGetter(Extra::serviceAs),
                Codec.BOOL.optionalFieldOf("landmark", false).forGetter(Extra::landmark)
        ).apply(i, Extra::new));
    }

    /** the cultures that may build it; empty = every culture */
    public List<String> cultures() { return extra.cultures(); }

    /** building ids (paths) it also counts as for the happiness needs */
    public List<String> serviceAs() { return extra.serviceAs(); }

    /** a national landmark (world/Landmarks) */
    public boolean landmark() { return extra.landmark(); }

    /** may a town of this culture build it? */
    public boolean allowedFor(String culture) {
        return extra.cultures().isEmpty() || culture != null && extra.cultures().contains(culture);
    }

    /** does a building of this type (its id's path {@code ownPath}) cover a need met by {@code needTypes}? */
    public boolean serves(String ownPath, java.util.Set<String> needTypes) {
        if (needTypes.contains(ownPath)) return true;
        for (String s : extra.serviceAs()) if (needTypes.contains(s)) return true;
        return false;
    }

    /** One product a line can make. {@code id} is unique within its building. */
    public record Recipe(String id, String name, String family, double cycleSeconds, Map<ItemReq, Integer> inputs,
                         Map<ItemReq, Integer> outputs, int power, Optional<String> deposit, int design) {
        public static final Codec<Recipe> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("id").forGetter(Recipe::id),
                Codec.STRING.optionalFieldOf("name", "").forGetter(Recipe::name),
                Codec.STRING.optionalFieldOf("family", "").forGetter(Recipe::family),
                Codec.DOUBLE.optionalFieldOf("cycle_seconds", 20.0).forGetter(Recipe::cycleSeconds),
                Codec.unboundedMap(ItemReq.CODEC, Codec.INT).optionalFieldOf("inputs", Map.of()).forGetter(Recipe::inputs),
                Codec.unboundedMap(ItemReq.CODEC, Codec.INT).optionalFieldOf("outputs", Map.of()).forGetter(Recipe::outputs),
                Codec.INT.optionalFieldOf("power", 0).forGetter(Recipe::power),
                Codec.STRING.optionalFieldOf("deposit").forGetter(Recipe::deposit),
                Codec.INT.optionalFieldOf("design", -1).forGetter(Recipe::design)
        ).apply(i, Recipe::new));

        /** true when this product can be made at a spot ({@code richness}: the deposit's richness there) */
        public boolean usableAt(java.util.function.ToDoubleFunction<String> richness) {
            return deposit.isEmpty() || richness.applyAsDouble(deposit.get()) > 0;
        }

        /** the name to show: the given one, else the first output's item name */
        public String label() {
            if (!name.isEmpty()) return name;
            return outputs.isEmpty() ? id : outputs.keySet().iterator().next().label();
        }

        /** true when switching between the two keeps part of the line's efficiency */
        public boolean sameFamily(Recipe o) { return o != null && !family.isEmpty() && family.equals(o.family); }
    }

    public record Production(int workers, double cycleSeconds, Map<ItemReq, Integer> inputs, Map<ItemReq, Integer> outputs,
                             int power, List<SettlementTier> lines, List<Recipe> recipes) {
        public static final Codec<Production> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.optionalFieldOf("workers", 1).forGetter(Production::workers),
                Codec.DOUBLE.optionalFieldOf("cycle_seconds", 20.0).forGetter(Production::cycleSeconds),
                Codec.unboundedMap(ItemReq.CODEC, Codec.INT).optionalFieldOf("inputs", Map.of()).forGetter(Production::inputs),
                Codec.unboundedMap(ItemReq.CODEC, Codec.INT).optionalFieldOf("outputs", Map.of()).forGetter(Production::outputs),
                Codec.INT.optionalFieldOf("power", 0).forGetter(Production::power),
                SettlementTier.CODEC.listOf().optionalFieldOf("lines", List.of()).forGetter(Production::lines),
                Recipe.CODEC.listOf().optionalFieldOf("recipes", List.of()).forGetter(Production::recipes)
        ).apply(i, Production::new));

        /** True while the production chain for this building is still undecided. */
        public boolean noRecipe() { return inputs.isEmpty() && outputs.isEmpty() && recipes.isEmpty(); }

        /** True for a factory whose lines the player sets (a "recipes" list); false for one fixed recipe. */
        public boolean selectable() { return !recipes.isEmpty(); }

        public int lineCount() { return selectable() ? Math.max(1, lines.size()) : 1; }

        /** the town level that unlocks line {@code i} */
        public SettlementTier lineTier(int i) { return i < lines.size() ? lines.get(i) : SettlementTier.SETTLEMENT; }

        /** the fixed recipe of a building without a recipes list */
        public Recipe fixed() { return new Recipe("", "", "", cycleSeconds, inputs, outputs, power, Optional.empty(), -1); }

        /** true when every product needs a deposit (a mine or plantation: it must stand on at least one) */
        public boolean depositBound() {
            return selectable() && recipes.stream().allMatch(r -> r.deposit().isPresent());
        }

        /** the deposits its products can use, in menu order */
        public List<String> recipeDeposits() {
            return recipes.stream().map(Recipe::deposit).flatMap(Optional::stream).distinct().toList();
        }

        /** a recipe by id ("" = the fixed recipe); null if unknown or idle */
        public Recipe recipe(String id) {
            if (!selectable()) return noRecipe() ? null : fixed();
            for (Recipe r : recipes) if (r.id().equals(id)) return r;
            return null;
        }

        public int recipeIndex(String id) {
            for (int k = 0; k < recipes.size(); k++) if (recipes.get(k).id().equals(id)) return k;
            return -1;
        }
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
            Codec.STRING.optionalFieldOf("deposit").forGetter(BuildingType::deposit),
            Extra.MAP_CODEC.forGetter(BuildingType::extra)
    ).apply(i, BuildingType::new));

    public double effect(String key) {
        return effects.getOrDefault(key, 0.0);
    }

    /** works off deposits: one fixed deposit, or recipes that carry their own */
    public boolean usesDeposits() {
        return deposit.isPresent() || production.map(p -> !p.recipeDeposits().isEmpty()).orElse(false);
    }
}
