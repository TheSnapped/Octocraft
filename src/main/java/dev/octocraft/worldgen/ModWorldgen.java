package dev.octocraft.worldgen;

import dev.octocraft.Octocraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModWorldgen {
    public static final DeferredRegister<StructureType<?>> STRUCTURE_TYPES = DeferredRegister.create(Registries.STRUCTURE_TYPE, Octocraft.MOD_ID);
    public static final DeferredRegister<StructurePieceType> PIECES = DeferredRegister.create(Registries.STRUCTURE_PIECE, Octocraft.MOD_ID);

    public static final DeferredHolder<StructureType<?>, StructureType<TownCentreStructure>> TOWN_CENTRE =
            STRUCTURE_TYPES.register("town_centre", () -> () -> TownCentreStructure.CODEC);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> TOWN_CENTRE_PIECE =
            PIECES.register("town_centre", () -> TownCentrePiece::new);

    public static void register(IEventBus bus) {
        STRUCTURE_TYPES.register(bus);
        PIECES.register(bus);
    }

    private ModWorldgen() {}
}
