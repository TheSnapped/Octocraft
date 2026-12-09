package dev.octocraft.vehicle;

import dev.octocraft.Octocraft;
import dev.octocraft.registry.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Rounds in flight: tank and light-gun shells (armour-piercing or high-explosive) fly at their muzzle velocity
 * and drop under gravity, leaving a tracer; aircraft bombs fall from the bomber's own speed, whistle as they
 * come down and burst. Stepped on the server each tick, so travel time and drop are real (shells at 600-900 m/s
 * take a second to cross a kilometre and drop several metres).
 */
@EventBusSubscriber(modid = Octocraft.MOD_ID)
public final class Ballistics {
    /** metres (blocks) a tick squared */
    public static final double GRAVITY = 9.81 / 400.0;

    static final class Round {
        Vec3 pos, vel;
        final VehicleEntity from;
        final Entity shooter;
        final Armour.Gun gun;
        final boolean he, bomb;
        final Vec3 start;
        int age;
        /** high-angle shells (mortars, howitzers) fly longer, whistle down and leave no tracer */
        boolean indirect;
        boolean whistled;
        /** an anti-aircraft shell: bursts when its time fuze runs out (ticks, 0 none) or close by an aircraft */
        int fuze;
        boolean aa;
        /** a bomb's crater (explosion power) */
        float crater = 4.5f;
        Entity shown;                                           // a bomb's falling body (an item display)

        Round(Vec3 pos, Vec3 vel, VehicleEntity from, Entity shooter, Armour.Gun gun, boolean he, boolean bomb) {
            this.pos = pos; this.vel = vel; this.from = from; this.shooter = shooter; this.gun = gun; this.he = he; this.bomb = bomb;
            this.start = pos;
        }
    }

    private static final Map<Level, List<Round>> ROUNDS = new WeakHashMap<>();
    private static final Random RND = new Random();
    /** a 250 kg bomb */
    public static final Armour.Gun BOMB = new Armour.Gun("250 kg bomb", 60, 600, 60, 380, 9, 0);

    /** muzzle velocity in blocks a tick */
    public static double speed(Armour.Gun g, boolean he) { return g.velocity() / 20.0 * (he ? 0.85 : 1.0); }

    public static void shell(ServerLevel level, VehicleEntity from, Entity shooter, Vec3 muzzle, Vec3 dir, Armour.Gun g, boolean he) {
        Round r = new Round(muzzle, dir.scale(speed(g, he)), from, shooter, g, he, false);
        // an AA gun's high explosive: its fuze set to burst among the aircraft (a player's rounds burst when close to one)
        r.aa = he && from != null && (from.model().startsWith("aagun_") || from.model().startsWith("haa_") || from.model().startsWith("spaa_"));
        if (r.aa) r.fuze = fuzeFor(level, from, muzzle, dir, speed(g, he));
        ROUNDS.computeIfAbsent(level, k -> new ArrayList<>()).add(r);
    }

    /** a time-fuzed flak shell fired by a gun's crew (vehicle.Garrisons): bursts after {@code fuze} ticks */
    public static void flak(ServerLevel level, VehicleEntity from, Vec3 dir, Vec3 muzzle, Armour.Gun g, int fuze) {
        Round r = new Round(muzzle, dir.scale(speed(g, true)), from, null, g, true, false);
        r.aa = true;
        r.fuze = fuze;
        ROUNDS.computeIfAbsent(level, k -> new ArrayList<>()).add(r);
    }

    /**
     * the fuze a gunner sets: the time to reach the enemy aircraft nearest the line of fire (within 12 degrees),
     * so a miss still bursts where it can be seen and corrected; with none in sight, the shell's self-destroying
     * tracer goes off at the end of its flight (about 4 s)
     */
    static int fuzeFor(ServerLevel level, VehicleEntity from, Vec3 muzzle, Vec3 dir, double speed) {
        Vec3 d = dir.normalize();
        double best = -1, bestCos = Math.cos(Math.toRadians(12));
        for (VehicleEntity v : level.getEntitiesOfClass(VehicleEntity.class, new AABB(muzzle, muzzle).inflate(400),
                x -> VehicleSizes.aircraft(x.model()) && !x.wrecked() && !own(from, x))) {
            Vec3 to = v.position().add(0, 1, 0).subtract(muzzle);
            double cos = to.normalize().dot(d);
            if (cos > bestCos) { bestCos = cos; best = to.length(); }
        }
        return best > 0 ? (int) Math.max(3, Math.round(best / speed)) : 80;
    }

    /** a flak burst within this share of the shell's blast radius of an aircraft is set off by it */
    public static double AA_CLOSE = 0.6;

    /** a high-angle shell (mortar bomb or howitzer round) from {@code muzzle} at velocity {@code vel} (blocks a tick) */
    public static void indirect(ServerLevel level, VehicleEntity from, Entity shooter, Vec3 muzzle, Vec3 vel, Armour.Gun g) {
        Round r = new Round(muzzle, vel, from, shooter, g, true, false);
        r.indirect = true;
        ROUNDS.computeIfAbsent(level, k -> new ArrayList<>()).add(r);
    }

    public static void bomb(ServerLevel level, VehicleEntity from, Entity shooter, Vec3 at, Vec3 vel) {
        bomb(level, from, shooter, at, vel, Bombs.KG250);
    }

    public static void bomb(ServerLevel level, VehicleEntity from, Entity shooter, Vec3 at, Vec3 vel, Bombs kind) {
        Round r = new Round(at, vel, from, shooter, kind.gun, true, true);
        r.crater = kind.crater;
        CompoundTag t = new CompoundTag();
        t.putString("id", "minecraft:item_display");
        CompoundTag item = new CompoundTag();
        item.putString("id", kind.item);
        item.putInt("count", 1);
        t.put("item", item);
        t.putInt("teleport_duration", 2);
        CompoundTag tf = new CompoundTag();
        tf.put("left_rotation", floats(0, 0, 0, 1));
        tf.put("right_rotation", floats(0, 0, 0, 1));
        tf.put("translation", floats(0, 0, 0));
        float sc = (float) (1.6 * Math.cbrt(kind.kg / 250.0));          // the bigger bombs look it
        tf.put("scale", floats(sc, sc, sc));
        t.put("transformation", tf);
        Entity e = EntityType.loadEntityRecursive(t, level, x -> { x.moveTo(at.x, at.y, at.z, 0, 0); return x; });
        if (e != null && level.addFreshEntity(e)) r.shown = e;
        ROUNDS.computeIfAbsent(level, k -> new ArrayList<>()).add(r);
    }

    private static ListTag floats(float... v) {
        ListTag l = new ListTag();
        for (float x : v) l.add(FloatTag.valueOf(x));
        return l;
    }

    @SubscribeEvent
    static void tick(LevelTickEvent.Post e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        List<Round> list = ROUNDS.get(level);
        if (list == null || list.isEmpty()) return;
        for (Iterator<Round> it = list.iterator(); it.hasNext(); ) {
            Round r = it.next();
            if (step(level, r)) {
                if (r.shown != null) r.shown.discard();
                it.remove();
            }
        }
    }

    /** a level closing: rounds in the air are gone, and so are the falling bombs' bodies (not left hanging in the save) */
    @SubscribeEvent
    static void unload(net.neoforged.neoforge.event.level.LevelEvent.Unload e) {
        List<Round> list = ROUNDS.remove(e.getLevel());
        if (list != null) for (Round r : list) if (r.shown != null) r.shown.discard();
    }

    /** one tick of flight: true once the round has burst or gone */
    private static boolean step(ServerLevel level, Round r) {
        r.age++;
        if (r.age > (r.bomb || r.indirect ? 1200 : 100) || !level.isLoaded(net.minecraft.core.BlockPos.containing(r.pos))) return true;
        Vec3 next = r.pos.add(r.vel);
        Entity clipper = r.shooter != null ? r.shooter : r.from;
        // no shooter (a ship's broadside, a test round): an empty collision context, not the entity one, which needs an entity
        BlockHitResult bh = level.clip(clipper != null ? new ClipContext(r.pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, clipper)
                : new ClipContext(r.pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, net.minecraft.world.phys.shapes.CollisionContext.empty()));
        Vec3 end = bh.getType() == HitResult.Type.MISS ? next : bh.getLocation();
        EntityHitResult eh = ProjectileUtil.getEntityHitResult(level, clipper, r.pos, end, new AABB(r.pos, end).inflate(1),
                x -> !own(r.from, x) && x.isAlive() && x.isPickable() && !x.isSpectator() && !(x instanceof net.minecraft.world.entity.Display)
                        // the gun's own crew round it: the round is past them before it could strike
                        && !(x instanceof net.minecraft.world.entity.LivingEntity && r.from != null && x.position().distanceTo(r.start) < 3.5), 0.2f);
        if (!r.bomb && !r.indirect) {                           // tracer
            for (int i = 0; i < 4; i++) {
                Vec3 p = r.pos.add(end.subtract(r.pos).scale(i / 4.0));
                level.sendParticles(ParticleTypes.FLAME, p.x, p.y, p.z, 1, 0, 0, 0, 0);
            }
            // a heavy shell (naval gun, field gun) tears past: those it comes toward hear it shriek
            if (!r.whistled && r.he && r.age > 2 && r.gun.heRadius() >= 4.5f) {
                for (var pl : level.players()) {
                    Vec3 to = pl.position().subtract(r.pos);
                    if (to.lengthSqr() < 70 * 70 && to.dot(r.vel) > 0) {
                        r.whistled = true;
                        level.playSound(null, r.pos.x, r.pos.y, r.pos.z, ModSounds.SHELL_WHISTLE.get(), SoundSource.HOSTILE, 4f,
                                0.9f + RND.nextFloat() * 0.2f);
                        break;
                    }
                }
            }
        } else {
            if (r.shown != null) r.shown.teleportTo(next.x, next.y, next.z);
            if (!r.whistled && (!r.indirect || r.vel.y < 0)) {  // the whistle starts a couple of seconds before it lands
                int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(r.pos.x), (int) Math.floor(r.pos.z));
                double h = r.pos.y - ground, vy = -r.vel.y;
                double t = (-vy + Math.sqrt(vy * vy + 2 * GRAVITY * Math.max(0, h))) / GRAVITY;
                if (t < (r.indirect ? 36 : 50)) {                // a shell: its own shriek, under 2 s before it lands
                    r.whistled = true;
                    double lx = r.pos.x + r.vel.x * t, lz = r.pos.z + r.vel.z * t;   // where it will come down
                    level.playSound(null, lx, ground + 8, lz, r.indirect ? ModSounds.SHELL_WHISTLE.get() : ModSounds.BOMB_WHISTLE.get(),
                            SoundSource.HOSTILE, r.indirect ? 6f : 8f, r.indirect ? 0.9f + RND.nextFloat() * 0.2f : 1f);
                }
            }
        }
        if (eh != null) {
            burst(level, r, eh.getLocation(), eh.getEntity());
            return true;
        }
        if (r.aa && (r.fuze > 0 && r.age >= r.fuze || near(level, r, end))) {   // the shell bursts in the air
            airburst(level, r, r.fuze > 0 && r.age >= r.fuze ? r.pos : end);
            return true;
        }
        if (bh.getType() != HitResult.Type.MISS) {
            burst(level, r, bh.getLocation(), null);
            if (!r.bomb && dev.octocraft.OctoConfig.SHELL_DAMAGE.get()) breakBlocks(level, r, bh.getBlockPos(), bh.getLocation());
            return true;
        }
        r.pos = next;
        r.vel = r.vel.add(0, -GRAVITY, 0).scale(r.bomb ? 0.998 : 0.999);
        return false;
    }

    /**
     * heavy shells blow a crater with the power (TNT is 4) = the shell's blast radius times this: artillery 0.6 (a 105 mm
     * about 3.6, a 5.5-inch 4.2), naval guns 0.65 (a cruiser's 15 cm about 5, a battleship's 40 cm about 10), at most
     * HEAVY_MAX_POWER
     */
    public static float HEAVY_ARTILLERY = 0.6f, HEAVY_NAVAL = 0.65f, HEAVY_MAX_POWER = 10.5f;

    /** the blast breaks blocks only: people and vehicles are hurt by the shell's own splash (burst) */
    private static final net.minecraft.world.level.ExplosionDamageCalculator NO_ENTITY_DAMAGE = new net.minecraft.world.level.ExplosionDamageCalculator() {
        @Override
        public boolean shouldDamageEntity(net.minecraft.world.level.Explosion e, Entity entity) { return false; }

        @Override
        public float getKnockbackMultiplier(Entity entity) { return 0; }
    };

    /** a heavy shell's crater at (x, y, z) with this power: blocks only, no entity damage (naval bombardment uses it) */
    public static void heavyBlast(ServerLevel level, double x, double y, double z, float power) {
        level.explode(null, null, NO_ENTITY_DAMAGE, x, y, z, Math.min(HEAVY_MAX_POWER, power), false, Level.ExplosionInteraction.TNT);
    }

    /** blast resistance a round can break: stone, bricks and concrete give way; obsidian, bedrock and the like don't */
    public static float AP_MAX_RESISTANCE = 9, HE_MAX_RESISTANCE = 6.5f;

    /**
     * a round's mark on the world: armour-piercing shot smashes the block it struck; a high-explosive shell blows out
     * a small hole around the burst (its size from the shell's blast radius, ragged at the edge). No drops: rubble.
     */
    private static void breakBlocks(ServerLevel level, Round r, net.minecraft.core.BlockPos hitPos, Vec3 at) {
        if (!r.he) {
            boolean b = smash(level, hitPos, AP_MAX_RESISTANCE);
            if (DEV) Octocraft.LOGGER.info("DEVTEST AP broke {} block at {}", b ? 1 : 0, hitPos.toShortString());
            return;
        }
        // heavy shells (artillery falling from above, naval guns): a real blast that tears up ground and buildings
        boolean naval = r.from != null && r.from.model().startsWith("ship_");
        if (r.indirect || naval) {
            float power = Math.min(HEAVY_MAX_POWER, r.gun.heRadius() * (naval ? HEAVY_NAVAL : HEAVY_ARTILLERY));
            level.explode(null, null, NO_ENTITY_DAMAGE, at.x, at.y, at.z, power, false, Level.ExplosionInteraction.TNT);
            if (DEV) Octocraft.LOGGER.info("DEVTEST heavy HE blast power {} at {}", String.format("%.1f", power), hitPos.toShortString());
            return;
        }
        int broken = 0;
        double rad = Math.max(1.0, Math.min(2.5, r.gun.heRadius() * 0.45));
        int n = (int) Math.ceil(rad);
        net.minecraft.core.BlockPos c = net.minecraft.core.BlockPos.containing(at);
        for (int dx = -n; dx <= n; dx++)
            for (int dy = -n; dy <= n; dy++)
                for (int dz = -n; dz <= n; dz++) {
                    net.minecraft.core.BlockPos p = c.offset(dx, dy, dz);
                    double d = Math.sqrt(p.distToCenterSqr(at));
                    if (d > rad) continue;
                    if (d > rad * 0.6 && RND.nextFloat() < 0.5f) continue;          // a ragged edge
                    if (smash(level, p, HE_MAX_RESISTANCE)) broken++;
                }
        if (smash(level, hitPos, HE_MAX_RESISTANCE)) broken++;
        if (DEV) Octocraft.LOGGER.info("DEVTEST HE broke {} blocks at {} (radius {})", broken, c.toShortString(), String.format("%.1f", rad));
    }

    private static boolean smash(ServerLevel level, net.minecraft.core.BlockPos p, float maxResistance) {
        var st = level.getBlockState(p);
        if (st.isAir() || !st.getFluidState().isEmpty() || st.getDestroySpeed(level, p) < 0) return false;
        if (st.getBlock().getExplosionResistance() > maxResistance) return false;
        if (st.hasBlockEntity()) return false;                              // chests, furnaces, town blocks: spared
        return level.destroyBlock(p, false);
    }

    private static boolean own(VehicleEntity v, Entity e) {
        return v != null && (e == v || (e instanceof VehiclePart p && p.getParent() == v) || v.hasPassenger(e));
    }

    private static Entity root(Entity e) { return e instanceof VehiclePart p ? p.getParent() : e; }

    private static final boolean DEV = System.getenv("OCTOCRAFT_DEV") != null;

    private static void burst(ServerLevel level, Round r, Vec3 at, Entity hit) {
        Armour.Gun g = r.gun;
        if (DEV) Octocraft.LOGGER.info("DEVTEST {} burst at {} after {} ticks, {} m, hit {}", r.bomb ? "bomb" : r.he ? "HE" : "AP",
                at, r.age, Math.round(at.distanceTo(r.start)), hit == null ? "ground" : hit.getType().toShortString());
        DamageSource src = level.damageSources().explosion(r.from, r.shooter);
        dev.octocraft.war.Tactics.blast(level, at, r.he || r.bomb ? Math.max(2, g.heRadius()) : 1.5);   // everyone near goes flat
        Set<Entity> done = new HashSet<>();
        if (hit != null) {
            Entity t = root(hit);
            done.add(t);
            if (t instanceof VehicleEntity tv) {
                float pen = r.he ? g.he() : Armour.atRange(g.ap(), at.distanceTo(r.start));
                float dmg = r.he ? g.heDamage() : g.apDamage();
                Armour.Result res = Armour.strike(tv, at, r.vel.normalize(), pen, dmg, r.he, RND);
                hitVehicle(level, tv, res, src, r.shooter, at);
                Impacts.armour(level, at, r.vel.normalize(), res.outcome(), r.bomb ? Impacts.Size.BOMB : Impacts.Size.SHELL);
            } else {
                hit.hurt(src, r.he ? g.heDamage() * 0.5f : Math.min(40, g.apDamage() * 0.2f));
                if (hit instanceof net.minecraft.world.entity.LivingEntity) Impacts.flesh(level, at, hit, Impacts.Size.SHELL);
            }
        } else {                                                // the ground, a building, the sea
            Impacts.block(level, at, r.vel, r.bomb ? Impacts.Size.BOMB : Impacts.Size.SHELL);
        }
        float splash = r.he ? g.heDamage() : g.apDamage() * 0.08f;
        double radius = r.he ? g.heRadius() : 1.2;
        if (r.bomb) {
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y, at.z, 2, 1.5, 0.5, 1.5, 0);
            level.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, at.x, at.y, at.z, 30, 2.5, 1, 2.5, 0.05);
            level.playSound(null, at.x, at.y, at.z, ModSounds.EXPLOSION.get(), SoundSource.HOSTILE, 12f, 0.8f);
            if (dev.octocraft.OctoConfig.BOMB_CRATERS.get())
                level.explode(null, at.x, at.y, at.z, r.crater, Level.ExplosionInteraction.TNT);
        } else if (r.he) {
            level.sendParticles(g.heRadius() >= 3.5 ? ParticleTypes.EXPLOSION_EMITTER : ParticleTypes.EXPLOSION, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, 14, 0.6, 0.6, 0.6, 0.04);
            level.playSound(null, at.x, at.y, at.z, ModSounds.EXPLOSION.get(), SoundSource.HOSTILE, g.heRadius() >= 3.5 ? 6f : 2.5f, g.heRadius() >= 3.5 ? 1f : 1.4f);
        }
        for (Entity e : level.getEntities((Entity) null, new AABB(at, at).inflate(radius), x -> !own(r.from, x) && x.isAlive() && !(x instanceof net.minecraft.world.entity.Display))) {
            Entity t = root(e);
            if (!done.add(t)) continue;
            double d = e.position().distanceTo(at);
            if (d >= radius) continue;
            float dmg = (float) (splash * (1 - d / radius));
            if (t instanceof VehicleEntity tv) {
                // a near miss: the blast against the plate facing it (bombs come down on the thin roof)
                Vec3 dir = tv.position().add(0, 1, 0).subtract(at).normalize();
                if (r.bomb) dir = new Vec3(dir.x * 0.3, -1, dir.z * 0.3).normalize();
                Armour.Result res = Armour.strike(tv, tv.position().add(0, 1, 0).subtract(dir.scale(1.5)), dir, g.he() * (float) (1 - d / radius), dmg, true, RND);
                hitVehicle(level, tv, res, src, r.shooter, at);
            } else {
                t.hurt(src, dmg);
            }
        }
    }

    private static boolean near(ServerLevel level, Round r, Vec3 end) {
        if (r.age < 6) return false;                                 // armed a little way out of the muzzle
        double reach = r.gun.heRadius() * AA_CLOSE;
        return !level.getEntitiesOfClass(VehicleEntity.class, new AABB(r.pos, end).inflate(reach),
                v -> VehicleSizes.aircraft(v.model()) && !v.wrecked() && !own(r.from, v) && v.position().add(0, 1, 0).distanceTo(end) < reach + 2).isEmpty();
    }

    /** a flak shell bursting in the air: the black puff, and splinters through everything within the blast */
    private static final net.minecraft.core.particles.DustParticleOptions FLAK_LIGHT = new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(0.22f, 0.21f, 0.2f), 3.5f);
    private static final net.minecraft.core.particles.DustParticleOptions FLAK_HEAVY = new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(0.09f, 0.085f, 0.08f), 4.0f);

    private static void airburst(ServerLevel level, Round r, Vec3 at) {
        Armour.Gun g = r.gun;
        if (DEV) Octocraft.LOGGER.info("DEVTEST flak burst at {} after {} ticks", at, r.age);
        Impacts.far(level, ParticleTypes.FLASH, at.x, at.y, at.z, 1, 0, 0, 0, 0);          // the flash, seen from the gun
        Impacts.far(level, ParticleTypes.EXPLOSION, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        // the puff: a dark blot of smoke that hangs where the shell burst for a few seconds (big and black for the 88)
        boolean big = g.heRadius() >= 3.5;
        Impacts.far(level, big ? FLAK_HEAVY : FLAK_LIGHT, at.x, at.y, at.z, big ? 70 : 28, big ? 1.6 : 0.7, big ? 1.4 : 0.6, big ? 1.6 : 0.7, 0.005);
        Impacts.far(level, ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, big ? 20 : 6, 0.6, 0.6, 0.6, 0.01);
        level.playSound(null, at.x, at.y, at.z, ModSounds.EXPLOSION.get(), SoundSource.HOSTILE, g.heRadius() >= 3.5 ? 7f : 3f, 1.3f);
        DamageSource src = level.damageSources().explosion(r.from, r.shooter);
        double radius = g.heRadius() * 1.4;                          // splinters fly further than the blast
        for (VehicleEntity v : level.getEntitiesOfClass(VehicleEntity.class, new AABB(at, at).inflate(radius), x -> !own(r.from, x) && !x.wrecked())) {
            double d = v.position().add(0, 1, 0).distanceTo(at);
            if (d >= radius) continue;
            float dmg = (float) (g.heDamage() * (1 - d / radius));
            Vec3 dir = v.position().add(0, 1, 0).subtract(at).normalize();
            Armour.Result res = Armour.strike(v, v.position().add(0, 1, 0).subtract(dir.scale(1.5)), dir, g.he() * (float) (1 - d / radius), dmg, true, RND);
            hitVehicle(level, v, res, src, r.shooter, at);
        }
    }

    /** applies a strike to a vehicle and tells both crews what happened */
    static void hitVehicle(ServerLevel level, VehicleEntity t, Armour.Result res, DamageSource src, Entity shooter, Vec3 at) {
        if (res.damage() > 0) t.hurt(src, res.damage());
        if (res.module() != null) t.knockOut(res.module());
        String what = switch (res.outcome()) {
            case RICOCHET -> "Ricochet";
            case NO_PENETRATION -> "Non-penetration";
            case PENETRATION -> "Penetration";
            case HIT -> "Hit";
        } + " (" + res.plate() + ")" + (res.module() != null ? ": " + res.module().label + (res.module() == Armour.Module.AMMO ? " detonated" : " knocked out") : "");
        if (res.outcome() == Armour.Outcome.RICOCHET)
            level.playSound(null, at.x, at.y, at.z, ModSounds.RICOCHET.get(), SoundSource.HOSTILE, 3f, 0.7f);
        if (shooter instanceof ServerPlayer sp) sp.displayClientMessage(Component.literal("§e" + what), true);
        if (DEV) Octocraft.LOGGER.info("DEVTEST strike on {}: {} damage {}", t.model(), what, res.damage());
        if (t.getControllingPassenger() instanceof Player p && p != shooter) p.displayClientMessage(Component.literal("§c" + what), true);
    }

    /** the block a round struck (just past the surface along its path) */
    private static final class BlockPosOf {
        static net.minecraft.core.BlockPos at(Vec3 p, Vec3 v) { return net.minecraft.core.BlockPos.containing(p.add(v.normalize().scale(0.05))); }
    }

    private Ballistics() {}
}
