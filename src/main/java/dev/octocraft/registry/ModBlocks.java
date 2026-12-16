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
                    .strength(4.0F, 3600000.0F).sound(SoundType.WOOD).noOcclusion()));   // only its own town breaks it (see TownRegistryBlock); shells never

    public static final DeferredBlock<SupplyCrateBlock> SUPPLY_CRATE = BLOCKS.register("supply_crate",
            () -> new SupplyCrateBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
                    .strength(2.0F).sound(SoundType.WOOD)));


    /** a railway's centre line: ballast that draws the track along the true line (rail.TrackBedBlock) */
    public static final DeferredBlock<dev.octocraft.rail.TrackBedBlock> TRACK_BED = BLOCKS.register("track_bed",
            () -> new dev.octocraft.rail.TrackBedBlock(BlockBehaviour.Properties.of().mapColor(MapColor.STONE)
                    .strength(0.8F).sound(SoundType.GRAVEL)));

    // ---- trenches (war.TrenchGround; textures by tools/bld_trench.py)
    /** the low bank of thrown earth before a trench */
    public static final DeferredBlock<net.minecraft.world.level.block.SlabBlock> EARTH_BANK = BLOCKS.register("earth_bank",
            () -> new net.minecraft.world.level.block.SlabBlock(BlockBehaviour.Properties.of().mapColor(MapColor.DIRT).strength(0.5F).sound(SoundType.GRAVEL)));
    public static final DeferredBlock<net.minecraft.world.level.block.Block> SANDBAGS = BLOCKS.registerSimpleBlock("sandbags",
            BlockBehaviour.Properties.of().mapColor(MapColor.SAND).strength(1.2F, 8F).sound(SoundType.SAND));
    public static final DeferredBlock<net.minecraft.world.level.block.Block> CORRUGATED_IRON = BLOCKS.registerSimpleBlock("corrugated_iron",
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(1.5F, 6F).sound(SoundType.LANTERN));
    public static final DeferredBlock<net.minecraft.world.level.block.Block> TRENCH_PLANKS = BLOCKS.registerSimpleBlock("trench_planks",
            BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(1.5F, 3F).sound(SoundType.WOOD));
    public static final DeferredBlock<net.minecraft.world.level.block.Block> WATTLE = BLOCKS.registerSimpleBlock("wattle",
            BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(1F, 2F).sound(SoundType.WOOD));
    public static final DeferredBlock<net.minecraft.world.level.block.CarpetBlock> DUCKBOARD = BLOCKS.register("duckboard",
            () -> new net.minecraft.world.level.block.CarpetBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(0.6F).sound(SoundType.WOOD).noOcclusion()));
    public static final DeferredBlock<dev.octocraft.war.BarbedWireBlock> BARBED_WIRE = BLOCKS.register("barbed_wire",
            () -> new dev.octocraft.war.BarbedWireBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(1.5F, 0.6F).sound(SoundType.CHAIN).noCollission().noOcclusion()));

    /** the blocks trenches are built of, for the item list and the creative tab */
    public static java.util.List<DeferredBlock<? extends net.minecraft.world.level.block.Block>> trench() {
        return java.util.List.of(EARTH_BANK, SANDBAGS, CORRUGATED_IRON, TRENCH_PLANKS, WATTLE, DUCKBOARD, BARBED_WIRE);
    }

    private ModBlocks() {}
}
