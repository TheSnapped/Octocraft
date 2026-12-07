package dev.octocraft.rail;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The centre line of a railway: a ballast block whose block entity knows the exact line it lies on, so the
 * track (sleepers and two rails at standard gauge) is drawn along the true line at any angle.
 */
public class TrackBedBlock extends BaseEntityBlock {
    public static final MapCodec<TrackBedBlock> CODEC = simpleCodec(TrackBedBlock::new);

    public TrackBedBlock(Properties p) {
        super(p);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new TrackBedBlockEntity(pos, state); }

    @Override
    protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
}
