package dev.octocraft;

import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** All Octocraft items. Add new ones here. */
public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Octocraft.MOD_ID);

    /** Placeholder item: proves the mod loads. Later it can found a town / open the RTS map. */
    public static final DeferredItem<Item> TOWN_CHARTER =
            ITEMS.registerSimpleItem("town_charter", new Item.Properties().stacksTo(1));

    private ModItems() {}
}
