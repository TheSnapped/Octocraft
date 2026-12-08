package dev.octocraft.registry;

import dev.octocraft.Octocraft;
import dev.octocraft.rail.TrackBedBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Octocraft.MOD_ID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TrackBedBlockEntity>> TRACK_BED = BLOCK_ENTITIES.register("track_bed",
            () -> BlockEntityType.Builder.of(TrackBedBlockEntity::new, ModBlocks.TRACK_BED.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.octocraft.vehicle.SearchlightBlockEntity>> SEARCHLIGHT = BLOCK_ENTITIES.register("searchlight",
            () -> BlockEntityType.Builder.of(dev.octocraft.vehicle.SearchlightBlockEntity::new, ModBlocks.SEARCHLIGHT.get()).build(null));

    private ModBlockEntities() {}
}
