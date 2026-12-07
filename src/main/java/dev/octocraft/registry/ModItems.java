package dev.octocraft.registry;

import dev.octocraft.Octocraft;
import dev.octocraft.town.TownCharterItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** All Octocraft items. Add new ones here. */
public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Octocraft.MOD_ID);

    public static final DeferredItem<TownCharterItem> TOWN_CHARTER =
            ITEMS.register("town_charter", () -> new TownCharterItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<BlockItem> TOWN_REGISTRY = ITEMS.registerSimpleBlockItem(ModBlocks.TOWN_REGISTRY);
    public static final DeferredItem<BlockItem> SUPPLY_CRATE = ITEMS.registerSimpleBlockItem(ModBlocks.SUPPLY_CRATE);
    public static final DeferredItem<BlockItem> OIL_SEEP = ITEMS.registerSimpleBlockItem(ModBlocks.OIL_SEEP);
    public static final DeferredItem<BlockItem> BAUXITE_EARTH = ITEMS.registerSimpleBlockItem(ModBlocks.BAUXITE_EARTH);

    // strategic materials (see docs/RESOURCES.md): made from deposits and processed by heavy industry
    public static final DeferredItem<Item> COKE = ITEMS.registerSimpleItem("coke", new Item.Properties());
    public static final DeferredItem<Item> STEEL_INGOT = ITEMS.registerSimpleItem("steel_ingot", new Item.Properties());
    public static final DeferredItem<Item> ALUMINIUM_INGOT = ITEMS.registerSimpleItem("aluminium_ingot", new Item.Properties());
    public static final DeferredItem<Item> BAUXITE = ITEMS.registerSimpleItem("bauxite", new Item.Properties());
    public static final DeferredItem<Item> ALUMINA = ITEMS.registerSimpleItem("alumina", new Item.Properties());
    public static final DeferredItem<Item> CRUDE_OIL = ITEMS.registerSimpleItem("crude_oil", new Item.Properties());
    public static final DeferredItem<Item> FUEL = ITEMS.registerSimpleItem("fuel", new Item.Properties());
    public static final DeferredItem<Item> LATEX = ITEMS.registerSimpleItem("latex", new Item.Properties());
    public static final DeferredItem<Item> RUBBER = ITEMS.registerSimpleItem("rubber", new Item.Properties());

    /** the strategic materials, in chain order (creative tab, docs) */
    public static java.util.List<DeferredItem<Item>> materials() {
        return java.util.List.of(COKE, STEEL_INGOT, CRUDE_OIL, FUEL, BAUXITE, ALUMINA, ALUMINIUM_INGOT, LATEX, RUBBER);
    }

    private ModItems() {}
}
