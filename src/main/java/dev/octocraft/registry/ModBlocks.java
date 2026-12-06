package dev.octocraft.registry;

import dev.octocraft.Octocraft;
import dev.octocraft.town.SupplyCrateBlock;
import dev.octocraft.town.TownRegistryBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/** All Octocraft blocks. Block items are registered in ModItems. */
public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Octocraft.MOD_ID);

    public static final DeferredBlock<TownRegistryBlock> TOWN_REGISTRY = BLOCKS.register("town_registry",
            () -> new TownRegistryBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BROWN)
                    .strength(-1.0F, 3600000.0F).sound(SoundType.WOOD).noOcclusion()));   // unbreakable: the heart of the town

    public static final DeferredBlock<SupplyCrateBlock> SUPPLY_CRATE = BLOCKS.register("supply_crate",
            () -> new SupplyCrateBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
                    .strength(2.0F).sound(SoundType.WOOD)));

    private ModBlocks() {}
}
