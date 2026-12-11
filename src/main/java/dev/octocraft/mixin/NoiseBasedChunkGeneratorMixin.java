package dev.octocraft.mixin;

import dev.octocraft.world.MapChunks;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

/** no vanilla biomes, terrain, surface or caves over the Earth map's chunks: see {@link MapChunks} */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class NoiseBasedChunkGeneratorMixin {
    @Inject(method = "createBiomes", at = @At("HEAD"), cancellable = true)
    private void octocraft$keepBiomes(RandomState random, Blender blender, StructureManager structureManager, ChunkAccess chunk,
                                      CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        if (MapChunks.fromMap(chunk)) cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    @Inject(method = "fillFromNoise", at = @At("HEAD"), cancellable = true)
    private void octocraft$noTerrain(Blender blender, RandomState random, StructureManager structureManager, ChunkAccess chunk,
                                     CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        if (!MapChunks.fromMap(chunk)) return;
        // vanilla would then swap the map's bedrock floor for deepslate (below-zero retrogen): keep the bedrock
        if (chunk instanceof net.minecraft.world.level.chunk.ProtoChunk p) p.setBelowZeroRetrogen(null);
        cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    @Inject(method = "buildSurface(Lnet/minecraft/server/level/WorldGenRegion;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/chunk/ChunkAccess;)V",
            at = @At("HEAD"), cancellable = true)
    private void octocraft$noSurface(WorldGenRegion level, StructureManager structureManager, RandomState random, ChunkAccess chunk, CallbackInfo ci) {
        if (MapChunks.fromMap(chunk)) ci.cancel();
    }

    @Inject(method = "applyCarvers", at = @At("HEAD"), cancellable = true)
    private void octocraft$noCaves(WorldGenRegion level, long seed, RandomState random, BiomeManager biomeManager, StructureManager structureManager,
                                   ChunkAccess chunk, GenerationStep.Carving step, CallbackInfo ci) {
        if (MapChunks.fromMap(chunk)) ci.cancel();
    }
}
