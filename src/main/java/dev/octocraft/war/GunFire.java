package dev.octocraft.war;

import dev.octocraft.registry.ModItems;
import dev.octocraft.registry.ModSounds;
import dev.octocraft.vehicle.Armour;
import dev.octocraft.vehicle.Impacts;
import dev.octocraft.vehicle.VehicleEntity;
import dev.octocraft.vehicle.VehiclePart;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * The server side of the hand-held weapons: the client asks to fire or reload, the server checks the rate of fire,
 * the magazine and the ammunition it is carrying, then traces the round (hitscan, like the vehicles' machine guns).
 */
public final class GunFire {
    private static final Random RND = new Random();
    /** when each player may next fire (game time) */
    private static final Map<UUID, Long> NEXT = new HashMap<>();
    private static final Armour.Gun RIFLE_ROUND = new Armour.Gun("rifle", 8, 6, 0, 0, 0, 760);

    public static final int FIRE = 0, RELOAD = 1, BAYONET = 2, THRUST = 3;
    /** how far the point reaches from the eye (blocks), and without a bayonet the butt */
    public static final double THRUST_REACH = 3.6, BUTT_REACH = 2.6;

    public static void handle(ServerPlayer p, int op, int arg) {
        ItemStack stack = p.getMainHandItem();
        if (!(stack.getItem() instanceof GunItem gun) || p.isSpectator() || !p.isAlive()) return;
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        if (now < NEXT.getOrDefault(p.getUUID(), 0L)) return;
        GunItem.Spec s = gun.spec(stack);
        if (op == BAYONET) {
            if (gun.bayonetKind(stack) == null) return;
            boolean on = !GunItem.bayonet(stack);
            GunItem.setBayonet(stack, on);
            NEXT.put(p.getUUID(), now + 16);
            sound(level, p, ModSounds.BOLT.get(), 0.8f, on ? 1.35f : 1.1f);
            return;
        }
        if (op == THRUST) {
            thrust(level, p, GunItem.bayonet(stack));
            NEXT.put(p.getUUID(), now + 14);
            return;
        }
        if (op == RELOAD) {
            int have = GunItem.rounds(stack);
            if (have >= s.magazine) return;
            var ammo = ModItems.SMALL_ARMS_AMMO.get();
            if (!p.isCreative()) {
                int slot = find(p, ammo);
                if (slot < 0) {
                    p.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.octocraft.gun.no_ammo",
                            new ItemStack(ammo).getHoverName()), true);
                    return;
                }
                p.getInventory().getItem(slot).shrink(1);                 // one item of ammunition: one full magazine
            }
            GunItem.setRounds(stack, s.magazine);
            NEXT.put(p.getUUID(), now + s.reload);
            sound(level, p, ModSounds.MAG_OUT.get(), 0.8f, 1f);
            return;
        }
        if (op != FIRE) return;
        int rounds = GunItem.rounds(stack);
        if (rounds <= 0) {
            sound(level, p, ModSounds.DRY_FIRE.get(), 0.6f, 1f);
            NEXT.put(p.getUUID(), now + 6);
            return;
        }
        GunItem.setRounds(stack, rounds - 1);
        NEXT.put(p.getUUID(), now + Math.max(1, s.interval - 1));            // a tick's grace for the client's timing
        boolean aimed = arg == 1;
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        if (s == GunItem.Spec.FLAME) {
            flame(level, p, eye, look, s);
            return;
        }
        float spread = (aimed ? s.aimSpread : s.hipSpread) * dev.octocraft.item.Drink.spread(p);
        if (p.getDeltaMovement().horizontalDistanceSqr() > 0.004) spread += aimed ? 0.6f : 1.5f;      // moving
        if (p.isCrouching()) spread *= 0.7f;
        shot(level, p, eye, spread(look, spread), s.damage, s.range, rounds);
        Vec3 muzzle = eye.add(look.scale(1.0)).add(0, -0.15, 0);
        level.sendParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, 2, 0.02, 0.02, 0.02, 0.01);
        SoundEvent snd = s.muzzle() ? ModSounds.MUSKET.get() : ModSounds.RIFLE.get();
        sound(level, p, snd, 4f, 0.95f + RND.nextFloat() * 0.1f);
        if ((s == GunItem.Spec.RIFLE || s == GunItem.Spec.MAGAZINE || s == GunItem.Spec.MARKSMAN) && rounds > 1) sound(level, p, ModSounds.BOLT.get(), 0.7f, 1f);
    }

    /** hand to hand: a thrust with the bayonet, harder at a run, or a blow with the butt */
    private static void thrust(ServerLevel level, ServerPlayer p, boolean point) {
        p.swing(InteractionHand.MAIN_HAND, true);
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        double reach = point ? THRUST_REACH : BUTT_REACH;
        BlockHitResult wall = level.clip(new ClipContext(eye, eye.add(look.scale(reach)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 end = wall.getType() == HitResult.Type.MISS ? eye.add(look.scale(reach)) : wall.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(level, p, eye, end, new AABB(eye, end).inflate(1),
                e -> e != p && e != p.getVehicle() && e.isAlive() && e.isPickable() && !e.isSpectator() && !(e instanceof net.minecraft.world.entity.Display), 0.3f);
        sound(level, p, net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_SWEEP, 0.5f, point ? 1.5f : 0.9f);
        if (hit == null || hit.getEntity() instanceof VehicleEntity || hit.getEntity() instanceof VehiclePart) return;
        Entity e = hit.getEntity();
        float dmg = (point ? 10 : 4) * (p.isSprinting() ? 1.5f : 1);
        if (point && e instanceof SoldierEntity so && so.mounted()) dmg *= 1.25f;       // it reaches the rider
        e.invulnerableTime = 0;
        e.hurt(level.damageSources().playerAttack(p), dmg);
        if (e instanceof LivingEntity le) le.knockback(point ? 0.25 : 0.6, p.getX() - e.getX(), p.getZ() - e.getZ());
        Impacts.flesh(level, hit.getLocation(), e, Impacts.Size.BULLET);
        sound(level, p, net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_STRONG, 0.8f, 0.9f);
    }

    private static int find(ServerPlayer p, net.minecraft.world.item.Item item) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).is(item)) return i;
        return -1;
    }

    private static void sound(ServerLevel level, ServerPlayer p, SoundEvent e, float vol, float pitch) {
        level.playSound(null, p.getX(), p.getEyeY(), p.getZ(), e, SoundSource.PLAYERS, vol, pitch);
    }

    public static Vec3 spread(Vec3 d, float deg) {
        double r = Math.toRadians(deg) * Math.sqrt(RND.nextDouble()), a = RND.nextDouble() * Math.PI * 2;
        Vec3 side = d.cross(new Vec3(0, 1, 0));
        if (side.lengthSqr() < 1e-6) side = new Vec3(1, 0, 0);
        side = side.normalize();
        Vec3 up = side.cross(d).normalize();
        return d.add(side.scale(Math.cos(a) * Math.tan(r))).add(up.scale(Math.sin(a) * Math.tan(r))).normalize();
    }

    /** one round, traced: damage falls off past the effective range to half at twice it; head hits do double */
    public static void shot(ServerLevel level, LivingEntity p, Vec3 from, Vec3 dir, float damage, double range, int ray) {
        Vec3 to = from.add(dir.scale(range * 2));
        BlockHitResult bh = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 end = bh.getType() == HitResult.Type.MISS ? to : bh.getLocation();
        EntityHitResult eh = ProjectileUtil.getEntityHitResult(level, p, from, end, new AABB(from, end).inflate(1),
                e -> e != p && e != p.getVehicle() && e.isAlive() && e.isPickable() && !e.isSpectator()
                        && !(p instanceof SoldierEntity me && e instanceof SoldierEntity them && me.nation() != null && me.nation().equals(them.nation()))   // no fire through his own ranks
                        && !(e instanceof net.minecraft.world.entity.Display), 0.1f);
        Vec3 hit = eh != null ? eh.getLocation() : end;
        Tactics.shotPast(level, from, hit, p);                  // the crack of a near miss keeps heads down
        double dist = hit.distanceTo(from);
        float dmg = damage * (float) Math.max(0.5, 1 - Math.max(0, dist - range) / range * 0.5);
        if (ray % 5 == 0) {                                     // a tracer now and then
            for (double t = 3; t < dist; t += 3) {
                Vec3 q = from.add(dir.scale(t));
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, q.x, q.y, q.z, 1, 0, 0, 0, 0);
            }
        }
        var src = p instanceof ServerPlayer sp ? level.damageSources().playerAttack(sp) : level.damageSources().mobAttack(p);
        if (eh != null) {
            Entity target = eh.getEntity() instanceof VehiclePart vp ? vp.getParent() : eh.getEntity();
            if (target instanceof VehicleEntity tv) {
                Armour.Result res = Armour.strike(tv, hit, dir, Armour.atRange(RIFLE_ROUND.ap(), dist), dmg, false, RND);
                if (res.outcome() == Armour.Outcome.PENETRATION || res.outcome() == Armour.Outcome.HIT) tv.hurt(src, dmg);
                Impacts.armour(level, hit, dir, res.outcome(), Impacts.Size.BULLET);
            } else {
                if (target instanceof LivingEntity le && hit.y > le.getEyeY() - 0.22) dmg *= 2;      // a head hit
                target.invulnerableTime = 0;                    // automatic fire: every round counts
                target.hurt(src, dmg);
                if (target instanceof LivingEntity) Impacts.flesh(level, hit, target, Impacts.Size.BULLET);
                else Impacts.block(level, hit, dir, Impacts.Size.BULLET);
            }
        } else if (bh.getType() != HitResult.Type.MISS) {
            var bs = level.getBlockState(bh.getBlockPos());
            if (bs.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_BLOCKS) || bs.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_PANES)) {
                if (dev.octocraft.world.Truce.barred(level, bh.getBlockPos(), p)) return;
                level.destroyBlock(bh.getBlockPos(), false, p);          // a round through a window pane shatters it
                return;
            }
            Impacts.block(level, hit, dir, Impacts.Size.BULLET);
            if (RND.nextInt(10) == 0)
                level.playSound(null, hit.x, hit.y, hit.z, ModSounds.RICOCHET.get(), SoundSource.PLAYERS, 0.8f, 0.8f + RND.nextFloat() * 0.4f);
        }
    }

    /** a jet of burning oil: sets fire to what it reaches within the range and the cone */
    private static void flame(ServerLevel level, ServerPlayer p, Vec3 eye, Vec3 look, GunItem.Spec s) {
        Vec3 from = eye.add(look.scale(0.9)).add(0, -0.2, 0);
        BlockHitResult bh = level.clip(new ClipContext(from, from.add(look.scale(s.range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, p));
        double reach = bh.getType() == HitResult.Type.MISS ? s.range : bh.getLocation().distanceTo(from);
        for (int i = 0; i < 6; i++) {
            Vec3 d = spread(look, 4f);
            double t = RND.nextDouble() * reach;
            Vec3 q = from.add(d.scale(t));
            Vec3 v = d.scale(0.5 + RND.nextDouble() * 0.3);
            level.sendParticles(ParticleTypes.FLAME, q.x, q.y, q.z, 0, v.x, v.y, v.z, 1);
            if (RND.nextInt(3) == 0) level.sendParticles(ParticleTypes.LARGE_SMOKE, q.x, q.y + 0.3, q.z, 1, 0.1, 0.1, 0.1, 0.02);
        }
        if (bh.getType() != HitResult.Type.MISS && RND.nextInt(4) == 0) {
            var at = bh.getBlockPos().relative(bh.getDirection());
            if (level.getBlockState(at).isAir() && !dev.octocraft.world.Truce.guarded(level, at) && net.minecraft.world.level.block.BaseFireBlock.canBePlacedAt(level, at, bh.getDirection()))
                level.setBlockAndUpdate(at, net.minecraft.world.level.block.BaseFireBlock.getState(level, at));
        }
        var src = level.damageSources().inFire();
        for (Entity e : level.getEntities(p, new AABB(from, from.add(look.scale(reach))).inflate(2), Entity::isAlive)) {
            Vec3 c = e.getBoundingBox().getCenter().subtract(from);
            double along = c.dot(look);
            if (along < 0 || along > reach || c.subtract(look.scale(along)).length() > 1.2 + along * 0.08) continue;
            e.igniteForSeconds(6);
            e.invulnerableTime = 0;
            e.hurt(src, s.damage);
        }
        if (level.getGameTime() % 6 == 0) sound(level, p, ModSounds.FLAME.get(), 1.5f, 0.9f + RND.nextFloat() * 0.2f);
    }

    private GunFire() {}
}
