package dev.octocraft.town;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.octocraft.world.SettlementTier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The small data-driven definitions of the city builder. Each lives in its own data folder:
 * <ul>
 *   <li>{@code building_supply/}: supply categories (wood, stone...) that building costs are paid in</li>
 *   <li>{@code town_level/}: what a town needs to develop to that level</li>
 *   <li>{@code town_road/}: road types for the road tool</li>
 *   <li>{@code town_style/}: architectural styles (buildings and citizens follow the town's style)</li>
 * </ul>
 */
public final class Defs {

    /**
     * A building supply category. {@code items}: which stockpile items count and how many supply units
     * each is worth, e.g. {"#minecraft:planks": 1, "#minecraft:logs": 4}.
     */
    public record Supply(String name, Item icon, Map<ItemReq, Integer> items, int order) {
        public static final Codec<Supply> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(Supply::name),
                BuiltInRegistries.ITEM.byNameCodec().fieldOf("icon").forGetter(Supply::icon),
                Codec.unboundedMap(ItemReq.CODEC, Codec.INT).fieldOf("items").forGetter(Supply::items),
                Codec.INT.optionalFieldOf("order", 0).forGetter(Supply::order)
        ).apply(i, Supply::new));

        /** Supply units one of this item is worth (0 = doesn't count). */
        public int value(Item item) {
            int best = 0;
            for (var e : items.entrySet()) if (e.getKey().matches(item)) best = Math.max(best, e.getValue());
            return best;
        }

        public ItemStack iconStack() { return new ItemStack(icon); }
    }

    /** Requirements to develop a town TO this level (file name = level name: town.json, city.json...). */
    public record Level(String description, int population, Map<ResourceLocation, Integer> buildings, Map<String, Integer> cost) {
        public static final Codec<Level> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.optionalFieldOf("description", "").forGetter(Level::description),
                Codec.INT.optionalFieldOf("population", 0).forGetter(Level::population),
                Codec.unboundedMap(ResourceLocation.CODEC, Codec.INT).optionalFieldOf("buildings", Map.of()).forGetter(Level::buildings),
                Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("cost", Map.of()).forGetter(Level::cost)
        ).apply(i, Level::new));
    }

    /** supplies for 10 columns of road tunnel on top of the road's own: brick lining and timbering */
    public static final Map<String, Integer> TUNNEL_COST = Map.of("stone", 12, "wood", 4);

    /**
     * A road type. {@code edge}: block for the outer lane on roads at least {@code edge_min_width} wide
     * (kerb / pavement). {@code cost_per_10_blocks}: supplies per 10 road columns. {@code national}: may be laid
     * anywhere in the town's nation's territory, not only on town land. {@code track}: block laid on the centre
     * line on top of the surface (a railway: "minecraft:rail" on a gravel bed). {@code width}: fixed width.
     * {@code max_length}: longest segment (default 64).
     */
    public record Road(String name, Block surface, Optional<Block> edge, int edgeMinWidth, Map<String, Integer> costPer10,
                       SettlementTier minTier, int order, boolean national, Optional<Block> track, Optional<Integer> width,
                       int maxLength, Optional<Block> bridgeDeck, Optional<Block> bridgePier, Optional<Block> bridgeRailing,
                       Map<String, Integer> bridgeCostPer10, double speed) {
        public static final Codec<Road> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(Road::name),
                BuiltInRegistries.BLOCK.byNameCodec().fieldOf("surface").forGetter(Road::surface),
                BuiltInRegistries.BLOCK.byNameCodec().optionalFieldOf("edge").forGetter(Road::edge),
                Codec.INT.optionalFieldOf("edge_min_width", 4).forGetter(Road::edgeMinWidth),
                Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("cost_per_10_blocks", Map.of()).forGetter(Road::costPer10),
                SettlementTier.CODEC.optionalFieldOf("min_tier", SettlementTier.SETTLEMENT).forGetter(Road::minTier),
                Codec.INT.optionalFieldOf("order", 0).forGetter(Road::order),
                Codec.BOOL.optionalFieldOf("national", false).forGetter(Road::national),
                BuiltInRegistries.BLOCK.byNameCodec().optionalFieldOf("track").forGetter(Road::track),
                Codec.INT.optionalFieldOf("width").forGetter(Road::width),
                Codec.INT.optionalFieldOf("max_length", PlacedRoad.MAX_LENGTH).forGetter(Road::maxLength),
                BuiltInRegistries.BLOCK.byNameCodec().optionalFieldOf("bridge_deck").forGetter(Road::bridgeDeck),
                BuiltInRegistries.BLOCK.byNameCodec().optionalFieldOf("bridge_pier").forGetter(Road::bridgePier),
                BuiltInRegistries.BLOCK.byNameCodec().optionalFieldOf("bridge_railing").forGetter(Road::bridgeRailing),
                Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("bridge_cost_per_10_blocks", Map.of("wood", 10))
                        .forGetter(Road::bridgeCostPer10),
                Codec.DOUBLE.optionalFieldOf("speed", 1.0).forGetter(Road::speed)
        ).apply(i, Road::new));

        /** bridge blocks (over water): deck, piers, railings; timber unless the road's JSON says otherwise */
        public Block deck() { return bridgeDeck.orElse(net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS); }
        public Block pier() { return bridgePier.orElse(net.minecraft.world.level.block.Blocks.SPRUCE_LOG); }
        public Block railing() { return bridgeRailing.orElse(net.minecraft.world.level.block.Blocks.SPRUCE_FENCE); }

        /** total supplies for a stretch: the road's cost for its length plus its bridges and tunnels as surveyed */
        public Map<String, Integer> cost(PlacedRoad r) { return cost(r.columns().size(), r.bridgeCols, r.tunnelCols); }

        /** the supplies for {@code n} road columns, so many of them on bridges and viaducts and in tunnels */
        public Map<String, Integer> cost(int n, int bridge, int tunnel) {
            Map<String, Integer> total = new java.util.HashMap<>();
            costPer10.forEach((k, v) -> total.put(k, (int) Math.ceil(v * n / 10.0)));
            if (bridge > 0)
                bridgeCostPer10.forEach((k, v) -> total.merge(k, (int) Math.ceil(v * bridge / 10.0), Integer::sum));
            if (tunnel > 0)
                TUNNEL_COST.forEach((k, v) -> total.merge(k, (int) Math.ceil(v * tunnel / (track.isPresent() ? 20.0 : 10.0)), Integer::sum));   // a railway's at half price
            return total;
        }

        /** the width actually built: fixed for roads that set "width" (railways), else the player's choice */
        public int widthFor(int requested) {
            return width.orElse(requested);
        }

        public Block blockFor(boolean edgeColumn, int width) {
            return edgeColumn && width >= edgeMinWidth && edge.isPresent() ? edge.get() : surface;
        }
    }

    /**
     * A freight carrier for logistics between towns (logistics_carrier/*.json). {@code mode}: road, rail or sea.
     * Speeds in blocks per second on the best surface (road types scale it by their "speed"); {@code offroad}:
     * speed on the short legs between a terminal and the road. {@code capacity}: items per vehicle. Fuel per
     * vehicle per 1000 blocks travelled. Each finished {@code terminal} building gives {@code fleet} vehicles;
     * a shipment needs the terminal at both ends. {@code vehicle}: an item every one of them is (a lorry): the town has as
     * many as it owns, up to {@code fleet} a terminal; they stay on its books while they are out, and a wreck comes off them.
     */
    public record Carrier(String name, String mode, double speed, double offroad, int capacity, Optional<ItemReq> fuel,
                          double fuelPer1000, ResourceLocation terminal, int fleet, int order, int colour, String vehicle) {
        public static final Codec<Carrier> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(Carrier::name),
                Codec.STRING.fieldOf("mode").forGetter(Carrier::mode),
                Codec.DOUBLE.fieldOf("speed").forGetter(Carrier::speed),
                Codec.DOUBLE.optionalFieldOf("offroad_speed", 0.0).forGetter(Carrier::offroad),
                Codec.INT.fieldOf("capacity").forGetter(Carrier::capacity),
                ItemReq.CODEC.optionalFieldOf("fuel").forGetter(Carrier::fuel),
                Codec.DOUBLE.optionalFieldOf("fuel_per_1000_blocks", 0.0).forGetter(Carrier::fuelPer1000),
                ResourceLocation.CODEC.fieldOf("terminal").forGetter(Carrier::terminal),
                Codec.INT.optionalFieldOf("fleet", 1).forGetter(Carrier::fleet),
                Codec.INT.optionalFieldOf("order", 0).forGetter(Carrier::order),
                Codec.INT.optionalFieldOf("colour", 0xFFFFFF).forGetter(Carrier::colour),
                Codec.STRING.optionalFieldOf("vehicle", "").forGetter(Carrier::vehicle)
        ).apply(i, Carrier::new));

        /** how many {@code terminals} of these the town's own vehicles come to */
        public int owned(TownState st, int terminals) {
            int n = terminals * fleet;
            return vehicle.isEmpty() ? n : Math.min(n, st.stockpile.getOrDefault(vehicle, 0));
        }

        /** fuel for a round trip of {@code length} blocks each way by {@code vehicles} vehicles */
        public int fuelFor(double length, int vehicles) {
            return fuel.isEmpty() ? 0 : (int) Math.ceil(fuelPer1000 * length * 2 / 1000.0 * vehicles);
        }
    }

    /** An architectural style. {@code citizen_skins}: how many citizen skin variants exist for it. */
    /** {@code hidden}: kept only so old towns keep their looks (the Indian style since 2026-12-13), never offered */
    public record Style(String name, String description, int order, int citizenSkins, boolean isNative, boolean hidden) {
        public static final Codec<Style> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(Style::name),
                Codec.STRING.optionalFieldOf("description", "").forGetter(Style::description),
                Codec.INT.optionalFieldOf("order", 0).forGetter(Style::order),
                Codec.INT.optionalFieldOf("citizen_skins", 4).forGetter(Style::citizenSkins),
                Codec.BOOL.optionalFieldOf("native", false).forGetter(Style::isNative),
                Codec.BOOL.optionalFieldOf("hidden", false).forGetter(Style::hidden)
        ).apply(i, Style::new));
    }

    public static final JsonDefs<Supply> SUPPLIES = new JsonDefs<>("building_supply", Supply.CODEC);
    public static final JsonDefs<Level> LEVELS = new JsonDefs<>("town_level", Level.CODEC);
    public static final JsonDefs<Road> ROADS = new JsonDefs<>("town_road", Road.CODEC);
    public static final JsonDefs<Carrier> CARRIERS = new JsonDefs<>("logistics_carrier", Carrier.CODEC);
    public static final JsonDefs<Style> STYLES = new JsonDefs<>("town_style", Style.CODEC);

    public static final List<JsonDefs<?>> ALL = List.of(SUPPLIES, LEVELS, ROADS, CARRIERS, STYLES, Deposits.DEFS,
            dev.octocraft.world.Tribes.DEFS);

    public static final String DEFAULT_STYLE = "german";

    private Defs() {}
}
