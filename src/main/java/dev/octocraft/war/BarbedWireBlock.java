package dev.octocraft.war;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;

/** Barbed wire: men and horses are held in it and torn by it; they look for another way if there is one. */
public class BarbedWireBlock extends Block {
    public BarbedWireBlock(Properties p) { super(p); }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity e) {
        if (!(e instanceof LivingEntity)) return;
        e.makeStuckInBlock(state, new Vec3(0.3, 0.6, 0.3));
        boolean moved = Math.abs(e.getX() - e.xOld) > 0.003 || Math.abs(e.getZ() - e.zOld) > 0.003;
        if (!level.isClientSide && moved && e.tickCount % 20 == 0) e.hurt(level.damageSources().cactus(), 1);
    }

    @Override
    public PathType getBlockPathType(BlockState state, BlockGetter level, BlockPos pos, Mob mob) { return PathType.DAMAGE_OTHER; }
}
