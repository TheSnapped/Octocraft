package dev.octocraft.vehicle;

import dev.octocraft.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * What a round looks and sounds like where it lands, by what it hit: earth sprays up as dust and clods, stone
 * and metal throw sparks, wood splinters, water spouts, people and animals bleed, armour rings with sparks (or
 * a flash and smoke when it is holed). Bullets make small effects, shells large ones.
 */
public final class Impacts {
    public enum Size { BULLET, SHELL, BOMB }

    private static final DustParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.45f, 0.02f, 0.02f), 1.1f);
    private static final DustParticleOptions DUST = new DustParticleOptions(new Vector3f(0.45f, 0.38f, 0.28f), 2.2f);

    /** a round striking the ground or a building at p (moving along dir) */
    public static void block(ServerLevel level, Vec3 p, Vec3 dir, Size size) {
        BlockPos at = BlockPos.containing(p.add(dir.normalize().scale(0.05)));
        BlockState st = level.getBlockState(at);
        if (level.getFluidState(at).is(FluidTags.WATER) || level.getFluidState(BlockPos.containing(p)).is(FluidTags.WATER)) {
            water(level, p, size);
            return;
        }
        if (st.isAir()) return;
        Vec3 up = new Vec3(0, 1, 0);
        boolean hard = st.is(BlockTags.BASE_STONE_OVERWORLD) || st.getSoundType() == SoundType.STONE || st.getSoundType() == SoundType.METAL
                || st.getSoundType() == SoundType.DEEPSLATE || st.getSoundType() == SoundType.COPPER;
        boolean soft = st.is(BlockTags.DIRT) || st.is(BlockTags.SAND) || st.getSoundType() == SoundType.GRAVEL || st.getSoundType() == SoundType.GRASS
                || st.getSoundType() == SoundType.SNOW;
        BlockParticleOption bits = new BlockParticleOption(ParticleTypes.BLOCK, st);
        switch (size) {
            case BULLET -> {
                level.sendParticles(bits, p.x, p.y, p.z, 6, 0.05, 0.05, 0.05, 0.12);
                if (hard) level.sendParticles(ParticleTypes.CRIT, p.x, p.y, p.z, 4, 0.02, 0.02, 0.02, 0.35);
                if (soft) level.sendParticles(DUST, p.x, p.y + 0.1, p.z, 3, 0.1, 0.1, 0.1, 0.01);
                else level.sendParticles(ParticleTypes.SMOKE, p.x, p.y, p.z, 1, 0.02, 0.02, 0.02, 0.01);
                level.playSound(null, p.x, p.y, p.z, st.getSoundType().getBreakSound(), SoundSource.BLOCKS, 0.4f, 1.6f + level.random.nextFloat() * 0.3f);
            }
            case SHELL -> {                                    // a fountain of earth (or chips and sparks off stone)
                for (int i = 0; i < 24; i++)
                    level.sendParticles(bits, p.x, p.y + 0.2, p.z, 0, (level.random.nextDouble() - 0.5) * 0.6, 0.6 + level.random.nextDouble() * 0.8,
                            (level.random.nextDouble() - 0.5) * 0.6, 1.0);
                level.sendParticles(soft ? DUST : ParticleTypes.LARGE_SMOKE, p.x, p.y + 0.5, p.z, 14, 0.5, 0.8, 0.5, 0.02);
                if (hard) level.sendParticles(ParticleTypes.CRIT, p.x, p.y, p.z, 16, 0.1, 0.1, 0.1, 0.6);
                level.playSound(null, p.x, p.y, p.z, st.getSoundType().getBreakSound(), SoundSource.BLOCKS, 2f, 0.6f);
            }
            case BOMB -> {                                     // clods thrown high all round
                for (int i = 0; i < 60; i++)
                    level.sendParticles(bits, p.x, p.y + 0.5, p.z, 0, (level.random.nextDouble() - 0.5) * 1.6, 0.9 + level.random.nextDouble() * 1.2,
                            (level.random.nextDouble() - 0.5) * 1.6, 1.0);
                level.sendParticles(DUST, p.x, p.y + 2, p.z, 40, 3, 2.5, 3, 0.03);
            }
        }
    }

    /** a round into the water: a spout for shells and bombs, a flick of spray for bullets */
    public static void water(ServerLevel level, Vec3 p, Size size) {
        int n = size == Size.BULLET ? 6 : size == Size.SHELL ? 40 : 120;
        double spread = size == Size.BULLET ? 0.05 : size == Size.SHELL ? 0.5 : 2.2;
        double lift = size == Size.BULLET ? 0.3 : size == Size.SHELL ? 1.4 : 2.4;
        for (int i = 0; i < n; i++)
            level.sendParticles(ParticleTypes.SPLASH, p.x + level.random.nextGaussian() * spread, p.y + 0.2, p.z + level.random.nextGaussian() * spread,
                    0, level.random.nextGaussian() * 0.1, lift * (0.5 + level.random.nextDouble()), level.random.nextGaussian() * 0.1, 1.0);
        level.sendParticles(ParticleTypes.BUBBLE, p.x, p.y - 0.3, p.z, n / 3, spread, 0.3, spread, 0.05);
        if (size != Size.BULLET) level.sendParticles(ParticleTypes.CLOUD, p.x, p.y + 1, p.z, n / 4, spread, lift, spread, 0.02);
        level.playSound(null, p.x, p.y, p.z, size == Size.BULLET ? net.minecraft.sounds.SoundEvents.GENERIC_SPLASH : net.minecraft.sounds.SoundEvents.PLAYER_SPLASH_HIGH_SPEED,
                SoundSource.HOSTILE, size == Size.BULLET ? 0.3f : size == Size.SHELL ? 2.5f : 5f, size == Size.BULLET ? 1.6f : 0.7f);
    }

    private static final DustParticleOptions STRAFE_DUST = new DustParticleOptions(new Vector3f(0.5f, 0.42f, 0.3f), 3.8f);

    /**
     * an aircraft's cannon or heavy machine-gun round striking: a tall spout of earth and dust a pilot can see from
     * the air (on stone, chips and sparks; on water, a tall thin column of spray)
     */
    public static void strafe(ServerLevel level, Vec3 p, Vec3 dir) {
                BlockPos at = BlockPos.containing(p.add(dir.normalize().scale(0.05)));
        BlockState st = level.getBlockState(at);
        var r = level.random;
        if (level.getFluidState(at).is(FluidTags.WATER) || level.getFluidState(BlockPos.containing(p)).is(FluidTags.WATER)) {
            for (int i = 0; i < 14; i++)
                far(level, ParticleTypes.SPLASH, p.x + r.nextGaussian() * 0.15, p.y + 0.2, p.z + r.nextGaussian() * 0.15,
                        0, r.nextGaussian() * 0.04, 0.9 + r.nextDouble() * 0.9, r.nextGaussian() * 0.04, 1.0);
            far(level, ParticleTypes.CLOUD, p.x, p.y + 0.8, p.z, 3, 0.15, 0.6, 0.15, 0.01);
            if (r.nextInt(3) == 0) level.playSound(null, p.x, p.y, p.z, net.minecraft.sounds.SoundEvents.GENERIC_SPLASH, SoundSource.HOSTILE, 0.6f, 1.3f);
            return;
        }
        if (st.isAir()) return;
        boolean hard = st.is(BlockTags.BASE_STONE_OVERWORLD) || st.getSoundType() == SoundType.STONE || st.getSoundType() == SoundType.METAL
                || st.getSoundType() == SoundType.DEEPSLATE;
        BlockParticleOption bits = new BlockParticleOption(ParticleTypes.BLOCK, st);
        // the spout: the ground's own dust kicked up as a pillar (what a mace smash throws), a man-high or more
        BlockParticleOption pillar = new BlockParticleOption(ParticleTypes.DUST_PILLAR, st);
        for (int i = 0; i < 10; i++)
            far(level, pillar, p.x + r.nextGaussian() * 0.3, p.y + 0.2, p.z + r.nextGaussian() * 0.3, 0,
                    r.nextGaussian() * 0.08, 0.5 + r.nextDouble() * 0.6, r.nextGaussian() * 0.08, 1.0);
        // earth thrown up and forward the way the round was going
        Vec3 fw = new Vec3(dir.x, 0, dir.z).normalize().scale(0.25);
        for (int i = 0; i < 12; i++)
            far(level, bits, p.x, p.y + 0.15, p.z, 0, fw.x + r.nextGaussian() * 0.15, 0.5 + r.nextDouble() * 0.7, fw.z + r.nextGaussian() * 0.15, 1.0);
        if (hard) {
            far(level, ParticleTypes.CRIT, p.x, p.y, p.z, 8, 0.05, 0.05, 0.05, 0.5);
            far(level, ParticleTypes.SMOKE, p.x, p.y + 0.3, p.z, 4, 0.2, 0.3, 0.2, 0.02);
        } else {
            // the dust: a column that hangs and drifts
            for (int k = 0; k < 3; k++)
                far(level, STRAFE_DUST, p.x + fw.x * k * 2, p.y + 0.4 + k * 0.6, p.z + fw.z * k * 2, 5, 0.35, 0.45, 0.35, 0.02);
            far(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, p.x, p.y + 0.3, p.z, 0, 0, 0.02, 0, 1.0);
        }
        if (r.nextInt(3) == 0)
            level.playSound(null, p.x, p.y, p.z, st.getSoundType().getBreakSound(), SoundSource.BLOCKS, 0.8f, 0.8f + r.nextFloat() * 0.3f);
    }

    /**
     * particles sent to everyone within 400 blocks (the game's own range is 32: a pilot strafing from 150 blocks
     * out would see nothing of where the rounds land)
     */
    static <T extends net.minecraft.core.particles.ParticleOptions> void far(ServerLevel level, T opt, double x, double y, double z,
                                                                             int count, double dx, double dy, double dz, double speed) {
        for (net.minecraft.server.level.ServerPlayer pl : level.players())
            if (pl.distanceToSqr(x, y, z) < 400 * 400) level.sendParticles(pl, opt, true, x, y, z, count, dx, dy, dz, speed);
    }

    /** a person or animal hit */
    public static void flesh(ServerLevel level, Vec3 p, Entity e, Size size) {
        level.sendParticles(BLOOD, p.x, p.y, p.z, size == Size.BULLET ? 6 : 20, 0.12, 0.12, 0.12, 0.05);
        if (e instanceof LivingEntity) level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, p.x, p.y + 0.2, p.z, 1, 0.1, 0.1, 0.1, 0.1);
    }

    /** a vehicle struck: what the armour did with the round */
    public static void armour(ServerLevel level, Vec3 p, Vec3 dir, Armour.Outcome outcome, Size size) {
        boolean big = size != Size.BULLET;
        switch (outcome) {
            case RICOCHET -> {                                 // glances off: sparks thrown on along the new path
                Vec3 out = new Vec3(dir.x, Math.abs(dir.y) + 0.4, dir.z).normalize();
                for (int i = 0; i < (big ? 10 : 4); i++) {
                    Vec3 q = p.add(out.scale(i * (big ? 1.2 : 0.6)));
                    level.sendParticles(ParticleTypes.ELECTRIC_SPARK, q.x, q.y, q.z, 1, 0.02, 0.02, 0.02, 0);
                }
                level.sendParticles(ParticleTypes.CRIT, p.x, p.y, p.z, big ? 14 : 5, 0.05, 0.05, 0.05, 0.5);
                level.playSound(null, p.x, p.y, p.z, ModSounds.RICOCHET.get(), SoundSource.HOSTILE, big ? 3f : 1.4f, 0.8f + level.random.nextFloat() * 0.3f);
            }
            case NO_PENETRATION -> {                           // rings off the plate: a burst of sparks, a scorch
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, big ? 18 : 5, 0.1, 0.1, 0.1, big ? 0.4 : 0.2);
                level.sendParticles(ParticleTypes.CRIT, p.x, p.y, p.z, big ? 10 : 3, 0.05, 0.05, 0.05, 0.4);
                if (big) level.sendParticles(ParticleTypes.SMOKE, p.x, p.y, p.z, 8, 0.15, 0.15, 0.15, 0.03);
                level.playSound(null, p.x, p.y, p.z, net.minecraft.sounds.SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, big ? 1.6f : 0.35f, big ? 0.55f : 1.7f);
            }
            case PENETRATION, HIT -> {                         // holed: a flash, sparks out of the hole, smoke
                level.sendParticles(ParticleTypes.FLASH, p.x, p.y, p.z, 1, 0, 0, 0, 0);
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, big ? 24 : 4, 0.15, 0.15, 0.15, big ? 0.6 : 0.2);
                if (big) level.sendParticles(ParticleTypes.LAVA, p.x, p.y, p.z, 4, 0.1, 0.1, 0.1, 0);
                level.sendParticles(big ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE, p.x, p.y, p.z, big ? 12 : 2, 0.2, 0.2, 0.2, 0.04);
                level.playSound(null, p.x, p.y, p.z, net.minecraft.sounds.SoundEvents.ANVIL_PLACE, SoundSource.HOSTILE, big ? 2f : 0.4f, big ? 0.5f : 1.5f);
            }
        }
    }

    private Impacts() {}
}
