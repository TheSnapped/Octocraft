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

    /**
     * The level of a building's pad centred on (cx, cz): the median ground height under its footprint (open water
     * aside), so it is cut into the high side and built up on the low side by about the same. {@code fallback} if
     * the footprint is all water.
     */
    public static int padY(Level level, BuildingTemplate tpl, int cx, int cz, net.minecraft.world.level.block.Rotation rot, int fallback) {
        BlockPos o = tpl.originCentredOn(new BlockPos(cx, 0, cz), rot);
        int w = tpl.width(rot), d = tpl.depth(rot);
        java.util.List<Integer> hs = new java.util.ArrayList<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = o.getX(); x < o.getX() + w; x++)
            for (int z = o.getZ(); z < o.getZ() + d; z++) {
                int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
                if (!level.getFluidState(p.set(x, top, z)).isEmpty()) continue;
                hs.add(groundY(level, x, z));
            }
        if (hs.isEmpty()) return fallback;
        java.util.Collections.sort(hs);
        return hs.get(hs.size() / 2);
    }

    private Ground() {}
}
