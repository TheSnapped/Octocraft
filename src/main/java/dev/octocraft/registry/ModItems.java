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

    private ModItems() {}
}
