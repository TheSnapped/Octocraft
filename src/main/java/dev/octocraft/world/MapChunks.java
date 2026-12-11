package dev.octocraft.world;

import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;

/**
 * The Earth map was made for Minecraft 1.12 and every one of its chunks is marked "terrain not populated". Brought
 * up to 1.21 they load as chunks still to be generated, so the world generator (vanilla noise) would run over them:
 * vanilla mountains, caves, ores, trees, trial chambers and villages put on top of the map. Chunks that came from an
 * older world carry blending data (and, until carving, a below-zero retrogen) for the rest of their generation;
 * for those the shaping steps (structures, biomes, noise, surface, carvers) are skipped so the map's land stays as
 * it is. Decoration still runs: the map has no trees of its own and, as in 1.12, its forests come from population.
 * Chunks generated fresh (outside the map, or any other world) have neither and generate normally.
 */
public final class MapChunks {
    private MapChunks() {}

    public static boolean fromMap(ChunkAccess chunk) {
        if (chunk == null) return false;
        if (chunk.getBlendingData() != null) return true;
        return chunk instanceof ProtoChunk p && p.getBelowZeroRetrogen() != null;
    }
}
