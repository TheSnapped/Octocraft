package dev.octocraft.war.air;

import dev.octocraft.vehicle.Impacts;
import dev.octocraft.vehicle.VehicleEntity;
import dev.octocraft.vehicle.VehiclePart;
import dev.octocraft.vehicle.VehicleSizes;
import dev.octocraft.war.SoldierEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** The machine guns carried in the air, and in tanks and armoured cars: one traced round at a time, harmless to the side that fires it */
public final class AirGuns {
    private AirGuns() {}

    static final double RANGE = 160;

    public static Vec3 spread(Vec3 d, double deg) {
        var r = java.util.concurrent.ThreadLocalRandom.current();
        double s = Math.toRadians(deg);
        return d.normalize().add(r.nextGaussian() * s, r.nextGaussian() * s, r.nextGaussian() * s).normalize();
    }

    public static void shot(ServerLevel level, VehicleEntity from, UUID nation, Vec3 at, Vec3 dir, float damage, boolean tracer) {
        Vec3 to = at.add(dir.scale(RANGE));
        BlockHitResult bh = level.clip(new ClipContext(at, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, from));
        Vec3 end = bh.getType() == HitResult.Type.MISS ? to : bh.getLocation();
        EntityHitResult eh = ProjectileUtil.getEntityHitResult(level, from, at, end, new AABB(at, end).inflate(1), e -> {
            Entity root = e instanceof VehiclePart p ? p.getParent() : e;
            return root != from && e.isAlive() && e.isPickable() && !e.isSpectator() && !(e instanceof net.minecraft.world.entity.Display)
                    && !nation.equals(Pilots.side(level, dev.octocraft.world.OctoWorldData.get(level.getServer()).state, root));
        }, 0.3f);
        Vec3 hit = eh != null ? eh.getLocation() : end;
        if (tracer) for (double t = 3, len = hit.distanceTo(at); t < len; t += 3) {
            Vec3 q = at.add(dir.scale(t));
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, q.x, q.y, q.z, 1, 0, 0, 0, 0);
        }
        if (eh == null) {
            if (bh.getType() != HitResult.Type.MISS) Impacts.block(level, hit, dir, Impacts.Size.BULLET);
            return;
        }
        Entity target = eh.getEntity() instanceof VehiclePart p ? p.getParent() : eh.getEntity();
        var src = level.damageSources().mobProjectile(from, null);
        if (target instanceof VehicleEntity v && VehicleSizes.armoured(v.model())) {          // bullets on plate
            Impacts.armour(level, hit, dir, dev.octocraft.vehicle.Armour.Outcome.RICOCHET, Impacts.Size.BULLET);
        } else if (target instanceof VehicleEntity v) {
            if (VehicleSizes.plane(v.model()) || VehicleSizes.kind(v.model()).equals("balloon") || v.model().startsWith("horse_") || v.model().startsWith("lorry_")) v.hurt(src, damage);
            Impacts.block(level, hit, dir, Impacts.Size.BULLET);
        } else {
            target.invulnerableTime = 0;
            target.hurt(src, target instanceof SoldierEntity ? damage * 1.5f : damage);
            if (target instanceof LivingEntity) Impacts.flesh(level, hit, target, Impacts.Size.BULLET);
        }
    }
}
