package dev.octocraft.town;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Terrain height helpers shared by client (ghosts, camera) and server (construction). */
public final class Ground {
    /** Top of the actual ground at a column: skips air, leaves, logs and plants. */
    public static int groundY(Level level, int x, int z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
        int min = level.getMinBuildHeight();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        while (y > min) {
            BlockState s = level.getBlockState(p.set(x, y, z));
            if (s.isAir() || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.canBeReplaced()) {
                y--;
                continue;
            }
            break;
        }
        return y;
    }

    private Ground() {}
}
