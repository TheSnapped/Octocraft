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

    // deposit surface signs (world/DepositMarks): tar seeping out of an oil field, red earth over bauxite
    public static final DeferredBlock<net.minecraft.world.level.block.Block> OIL_SEEP = BLOCKS.registerSimpleBlock("oil_seep",
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(0.6F).sound(SoundType.MUD).speedFactor(0.5F));
    public static final DeferredBlock<net.minecraft.world.level.block.Block> BAUXITE_EARTH = BLOCKS.registerSimpleBlock("bauxite_earth",
            BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_RED).strength(0.6F).sound(SoundType.GRAVEL));
    /** dark bladed wolframite in quartz, cropping out over a tungsten district */
    public static final DeferredBlock<net.minecraft.world.level.block.Block> WOLFRAMITE_ORE = BLOCKS.registerSimpleBlock("wolframite_ore",
            BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(3.0F).requiresCorrectToolForDrops().sound(SoundType.STONE));

    /** a railway's centre line: ballast that draws the track along the true line (rail.TrackBedBlock) */
    public static final DeferredBlock<dev.octocraft.rail.TrackBedBlock> TRACK_BED = BLOCKS.register("track_bed",
            () -> new dev.octocraft.rail.TrackBedBlock(BlockBehaviour.Properties.of().mapColor(MapColor.STONE)
                    .strength(0.8F).sound(SoundType.GRAVEL)));

    // city defences
    public static final DeferredBlock<dev.octocraft.vehicle.SearchlightBlock> SEARCHLIGHT = BLOCKS.register("searchlight",
            () -> new dev.octocraft.vehicle.SearchlightBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(3.0F, 6.0F).sound(SoundType.METAL).noOcclusion().lightLevel(s -> 6)));
    public static final DeferredBlock<dev.octocraft.vehicle.MineBlock> AP_MINE = BLOCKS.register("ap_mine",
            () -> new dev.octocraft.vehicle.MineBlock(BlockBehaviour.Properties.of().mapColor(MapColor.DIRT)
                    .strength(0.4F).sound(SoundType.GRAVEL).noOcclusion().noCollission(), false));
    public static final DeferredBlock<dev.octocraft.vehicle.MineBlock> AT_MINE = BLOCKS.register("at_mine",
            () -> new dev.octocraft.vehicle.MineBlock(BlockBehaviour.Properties.of().mapColor(MapColor.DIRT)
                    .strength(0.4F).sound(SoundType.GRAVEL).noOcclusion().noCollission(), true));

    private ModBlocks() {}
}
