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
}
