package dev.octocraft.mixin;

import dev.octocraft.world.MapChunks;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

/** structures, biomes and decoration (trees, ores, lakes, structure pieces) are left off the Earth map's chunks: see {@link MapChunks} */
@Mixin(ChunkGenerator.class)
public abstract class ChunkGeneratorMixin {
    @Inject(method = "createStructures", at = @At("HEAD"), cancellable = true)
    private void octocraft$noStructures(RegistryAccess registryAccess, ChunkGeneratorStructureState state, StructureManager structureManager,
                                        ChunkAccess chunk, StructureTemplateManager templates, CallbackInfo ci) {
        if (MapChunks.fromMap(chunk)) ci.cancel();
    }

    @Inject(method = "createReferences", at = @At("HEAD"), cancellable = true)
    private void octocraft$noReferences(WorldGenLevel level, StructureManager structureManager, ChunkAccess chunk, CallbackInfo ci) {
        if (MapChunks.fromMap(chunk)) ci.cancel();
    }

    @Inject(method = "createBiomes", at = @At("HEAD"), cancellable = true)
    private void octocraft$keepBiomes(RandomState random, Blender blender, StructureManager structureManager, ChunkAccess chunk,
                                      CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        if (MapChunks.fromMap(chunk)) cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    @Inject(method = "applyBiomeDecoration", at = @At("HEAD"), cancellable = true)
    private void octocraft$noDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager, CallbackInfo ci) {
        if (MapChunks.fromMap(chunk)) ci.cancel();
    }
}
