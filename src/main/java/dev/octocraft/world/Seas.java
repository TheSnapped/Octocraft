package dev.octocraft.world;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

/** Shared (client preview + server rule) test for chunks that are open sea and so cannot be claimed. */
public final class Seas {
    private Seas() {}

    /**
     * Open sea = every sample point across the chunk (4x4 grid) is an ocean biome with water on top. Coasts, islands,
     * lakes and rivers stay claimable. If the chunk isn't loaded, the {@link SeaMask} decides (or, without one, the biome).
     */
    public static boolean isOpenSea(Level level, int cx, int cz) {
        boolean loaded = level.hasChunk(cx, cz);
        if (!loaded) {
            // an unloaded chunk's biome would come from the world generator, not the map: use the sea mask
            Boolean mask = SeaMask.isSea(cx, cz);
            if (mask != null) return mask;
        }
        for (int i = 2; i < 16; i += 4) {
            for (int j = 2; j < 16; j += 4) {
                int x = cx * 16 + i, z = cz * 16 + j;
                int y = loaded ? level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1 : level.getSeaLevel() - 1;
                BlockPos pos = new BlockPos(x, y, z);
                if (!level.getBiome(pos).is(BiomeTags.IS_OCEAN)) return false;
                if (loaded && !level.getFluidState(pos).is(FluidTags.WATER)) return false;
            }
        }
        return true;
    }

    /**
     * Coastal water a nation may claim: an open-sea chunk within {@code depth} chunks (in each direction) of a land
     * chunk of the nation, already held ({@code claims}) or being claimed with it ({@code newLand}). Further out the
     * sea stays open. {@code seaCache} keeps {@link #isOpenSea} answers for the one request.
     */
    public static boolean coastal(Level level, it.unimi.dsi.fastutil.longs.Long2ObjectMap<java.util.UUID> claims, java.util.UUID nation,
                                  it.unimi.dsi.fastutil.longs.LongSet newLand, int cx, int cz, int depth,
                                  it.unimi.dsi.fastutil.longs.Long2BooleanMap seaCache) {
        if (depth <= 0 || nation == null) return false;
        for (int dx = -depth; dx <= depth; dx++)
            for (int dz = -depth; dz <= depth; dz++) {
                if (dx == 0 && dz == 0) continue;
                long k = net.minecraft.world.level.ChunkPos.asLong(cx + dx, cz + dz);
                if (!newLand.contains(k) && !nation.equals(claims.get(k))) continue;
                int x = cx + dx, z = cz + dz;
                if (!seaCache.computeIfAbsent(k, kk -> isOpenSea(level, x, z))) return true;
            }
        return false;
    }

    /** how far out to sea a nation's coast reaches (the seaClaimDepth config; 3 when not loaded) */
    public static int depth() {
        try {
            return dev.octocraft.OctoConfig.SEA_CLAIM_DEPTH.get();
        } catch (IllegalStateException e) {
            return 3;
        }
    }
}
