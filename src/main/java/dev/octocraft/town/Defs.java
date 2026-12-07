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

    /**
     * A road type. {@code edge}: block for the outer lane on roads at least {@code edge_min_width} wide
     * (kerb / pavement). {@code cost_per_10_blocks}: supplies per 10 road columns. {@code national}: may be laid
     * anywhere in the town's nation's territory, not only on town land. {@code track}: block laid on the centre
     * line on top of the surface (a railway: "minecraft:rail" on a gravel bed). {@code width}: fixed width.
     * {@code max_length}: longest segment (default 64).
     */
    public record Road(String name, Block surface, Optional<Block> edge, int edgeMinWidth, Map<String, Integer> costPer10,
                       SettlementTier minTier, int order, boolean national, Optional<Block> track, Optional<Integer> width,
                       int maxLength) {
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
                Codec.INT.optionalFieldOf("max_length", PlacedRoad.MAX_LENGTH).forGetter(Road::maxLength)
        ).apply(i, Road::new));

        /** the width actually built: fixed for roads that set "width" (railways), else the player's choice */
        public int widthFor(int requested) {
            return width.orElse(requested);
        }

        public Block blockFor(boolean edgeColumn, int width) {
            return edgeColumn && width >= edgeMinWidth && edge.isPresent() ? edge.get() : surface;
        }
    }

    /** An architectural style. {@code citizen_skins}: how many citizen skin variants exist for it. */
    public record Style(String name, String description, int order, int citizenSkins) {
        public static final Codec<Style> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(Style::name),
                Codec.STRING.optionalFieldOf("description", "").forGetter(Style::description),
                Codec.INT.optionalFieldOf("order", 0).forGetter(Style::order),
                Codec.INT.optionalFieldOf("citizen_skins", 4).forGetter(Style::citizenSkins)
        ).apply(i, Style::new));
    }

    public static final JsonDefs<Supply> SUPPLIES = new JsonDefs<>("building_supply", Supply.CODEC);
    public static final JsonDefs<Level> LEVELS = new JsonDefs<>("town_level", Level.CODEC);
    public static final JsonDefs<Road> ROADS = new JsonDefs<>("town_road", Road.CODEC);
    public static final JsonDefs<Style> STYLES = new JsonDefs<>("town_style", Style.CODEC);

    public static final List<JsonDefs<?>> ALL = List.of(SUPPLIES, LEVELS, ROADS, STYLES, Deposits.DEFS);

    public static final String DEFAULT_STYLE = "central_european";

    private Defs() {}
}
