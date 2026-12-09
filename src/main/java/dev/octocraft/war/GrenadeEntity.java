package dev.octocraft.war;

import dev.octocraft.registry.ModEntities;
import dev.octocraft.registry.ModItems;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A thrown hand grenade: it flies, bounces off what it hits and rolls to a stop, and bursts when its fuse burns
 * down (about four seconds from the throw). The burst hurts everyone within a few blocks who isn't behind something
 * solid; it doesn't break blocks.
 */
public class GrenadeEntity extends ThrowableItemProjectile {
    /** ticks from the throw to the burst */
    public static int FUSE = 80;
    /** burst strength (explosion power: about 4 blocks of harm) */
    public static float POWER = 2.2f;

    private int fuse = FUSE;

    public GrenadeEntity(EntityType<? extends GrenadeEntity> type, Level level) {
        super(type, level);
    }

    public GrenadeEntity(Level level, LivingEntity thrower) {
        super(ModEntities.GRENADE.get(), thrower, level);
    }

    @Override
    protected Item getDefaultItem() { return ModItems.HAND_GRENADE.get(); }

    @Override
    protected double getDefaultGravity() { return 0.05; }

    /** throws it at a point on the ground in a lob: a 40 degree arc, the speed for that distance */
    public void lob(Vec3 from, Vec3 at) {
        double dx = at.x - from.x, dz = at.z - from.z, flat = Math.max(1, Math.hypot(dx, dz)), dy = at.y - from.y;
        double ang = Math.toRadians(40), g = getDefaultGravity(), drag = 0.99;
        // flight with gravity g per tick (drag ignored, a little extra for it): v² = g·x² / (2·cos²θ·(x·tanθ − y))
        double den = 2 * Math.cos(ang) * Math.cos(ang) * (flat * Math.tan(ang) - dy);
        double v = den <= 0 ? 1.2 : Math.min(1.6, Math.sqrt(g * flat * flat / den) * (1 + (1 - drag) * flat / 4));
        setDeltaMovement(dx / flat * v * Math.cos(ang), v * Math.sin(ang), dz / flat * v * Math.cos(ang));
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            if (tickCount % 3 == 0) level().addParticle(ParticleTypes.SMOKE, getX(), getY() + 0.1, getZ(), 0, 0.02, 0);
            return;
        }
        if (onGround()) setDeltaMovement(getDeltaMovement().multiply(0.7, 1, 0.7));      // rolling to a stop
        if (--fuse <= 0) burst();
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        // bounce: the component into the face reversed and most of the speed lost
        Vec3 v = getDeltaMovement();
        v = switch (hit.getDirection().getAxis()) {
            case X -> new Vec3(-v.x * 0.3, v.y * 0.5, v.z * 0.5);
            case Y -> new Vec3(v.x * 0.45, -v.y * 0.25, v.z * 0.45);
            case Z -> new Vec3(v.x * 0.5, v.y * 0.5, -v.z * 0.3);
        };
        setDeltaMovement(v.lengthSqr() < 0.002 ? Vec3.ZERO : v);
        if (hit.getDirection() == net.minecraft.core.Direction.UP) setOnGround(true);
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.CHAIN_HIT, SoundSource.HOSTILE, 0.5f, 1.6f);
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        setDeltaMovement(getDeltaMovement().scale(-0.2));               // knocks off whoever it hits and drops
    }

    @Override
    protected void onHit(net.minecraft.world.phys.HitResult hit) {
        super.onHit(hit);                                                // no discard: it lies there till it bursts
    }

    private void burst() {
        if (!(level() instanceof ServerLevel sl)) return;
        sl.explode(this, getOwner() == null ? null : sl.damageSources().explosion(this, getOwner()), null,
                getX(), getY() + 0.2, getZ(), POWER, false, Level.ExplosionInteraction.NONE);
        sl.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.4, getZ(), 12, 0.6, 0.3, 0.6, 0.02);
        discard();
    }
}
