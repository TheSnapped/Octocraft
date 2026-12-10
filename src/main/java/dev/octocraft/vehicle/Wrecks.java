package dev.octocraft.vehicle;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * A vehicle's death and what's left of it. When one is destroyed it goes up: a fireball and blast sized to what
 * it was, then, in anything carrying ammunition under armour, the rounds cooking off for a few seconds, and in one
 * tank of three the turret blown clear. The wreck burns for two minutes, smoulders for ten and stays on the field for
 * good, charred and rusting (client.rail.VehicleRenderer draws the burnt-out version of its own model).
 */
public final class Wrecks {
    private Wrecks() {}

    /** ticks it burns, and smoulders after that */
    public static int BURN = 2400, SMOULDER = 12000;

    private record Pop(ServerLevel level, Vec3 at, long when, float size) {}

    private static final List<Pop> POPS = new ArrayList<>();

    /** what sort of death: soft (wagons, rolling stock), gun (small), ship */
    enum Kind { SOFT, GUN, SHIP }

    static Kind kind(String model) {
        if (model.startsWith("ship_")) return Kind.SHIP;
        if (VehicleSizes.emplaced(model)) return Kind.GUN;
        return Kind.SOFT;
    }

    /** a number 0..1 that's always the same for this wreck and this use */
    public static double seed(UUID id, int use) {
        long h = id.getMostSignificantBits() * 0x9E3779B97F4A7C15L + id.getLeastSignificantBits() + use * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h >>> 11) / (double) (1L << 53);
    }

    /** destroyed just now (server): the explosion, and the cook-off to come */
    public static void destroyed(ServerLevel level, VehicleEntity v) {
        Kind k = kind(v.model());
        VehicleSizes.Size sz = VehicleSizes.get(v.model());
        Vec3 c = v.position().add(0, Math.min(2.5, sz.height() * 0.5), 0);
        float big = Math.max(1, Math.min(4, sz.length() / 3));
        RandomSource r = level.random;
        switch (k) {
            case SHIP -> {
                level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y + 2, c.z, 2, sz.length() * 0.2, 1, 2, 0);
                level.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 8f, 0.5f);
            }
            case GUN -> {
                level.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y, c.z, 3, 0.6, 0.4, 0.6, 0);
                level.sendParticles(ParticleTypes.LARGE_SMOKE, c.x, c.y, c.z, 20, 0.8, 0.5, 0.8, 0.05);
                level.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 3f, 1.1f);
            }
            default -> {
                level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z, 1, 0, 0, 0, 0);
                level.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y, c.z, (int) (6 * big), big * 0.8, 0.6, big * 0.8, 0);
                level.sendParticles(ParticleTypes.FLAME, c.x, c.y, c.z, (int) (60 * big), big * 0.6, 0.6, big * 0.6, 0.12);
                level.sendParticles(ParticleTypes.LAVA, c.x, c.y, c.z, (int) (14 * big), big * 0.5, 0.3, big * 0.5, 0);
                level.sendParticles(ParticleTypes.LARGE_SMOKE, c.x, c.y + 1, c.z, (int) (40 * big), big, 1, big, 0.08);
                level.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 6f, 0.7f);
            }
        }
        long now = level.getGameTime();
        if (k == Kind.SOFT && r.nextBoolean()) {                  // the powder or the lamp oil goes a moment later
            POPS.add(new Pop(level, c, now + 15 + r.nextInt(20), 1.2f));
        }
    }

    /** server, every tick: the cook-offs due */
    public static void tick(MinecraftServer server) {
        if (POPS.isEmpty()) return;
        for (Iterator<Pop> it = POPS.iterator(); it.hasNext(); ) {
            Pop p = it.next();
            if (p.level.getGameTime() < p.when) continue;
            it.remove();
            Vec3 a = p.at;
            p.level.sendParticles(ParticleTypes.EXPLOSION, a.x, a.y, a.z, 1, 0.2, 0.2, 0.2, 0);
            p.level.sendParticles(ParticleTypes.FLAME, a.x, a.y, a.z, (int) (15 * p.size), 0.3, 0.4, 0.3, 0.15);
            p.level.sendParticles(ParticleTypes.LAVA, a.x, a.y, a.z, 3, 0.2, 0.2, 0.2, 0);
            p.level.playSound(null, a.x, a.y, a.z, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.NEUTRAL, 3f * p.size, 0.5f + p.level.random.nextFloat() * 0.3f);
        }
    }

    public static void clear() { POPS.clear(); }

    /** client, every tick of a wreck: it burns, then smoulders, then now and then a wisp */
    public static void burn(VehicleEntity v) {
        Level level = v.level();
        long at = v.wreckedAt();
        long age = at <= 1 ? Long.MAX_VALUE : level.getGameTime() - at;
        RandomSource r = level.random;
        String m = v.model();
        if (m.startsWith("ship_")) return;                        // ships sink: their own smoke
        VehicleSizes.Size sz = VehicleSizes.get(m);
        double hw = Math.min(sz.length(), 6) * 0.3, top = Math.min(3, sz.height() * 0.7);
        double x = v.getX() + (r.nextDouble() - 0.5) * hw, y = v.getY() + top, z = v.getZ() + (r.nextDouble() - 0.5) * hw;
        if (age < BURN) {
            if (r.nextInt(2) == 0) level.addParticle(ParticleTypes.FLAME, x, y - 0.4, z, 0, 0.05, 0);
            if (r.nextInt(3) == 0) level.addParticle(ParticleTypes.LARGE_SMOKE, x, y, z, 0, 0.08, 0);
            if (r.nextInt(6) == 0) level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, x, y, z, 0, 0.07, 0);
            if (r.nextInt(40) == 0) level.addParticle(ParticleTypes.LAVA, x, y, z, 0, 0, 0);
        } else if (age < SMOULDER) {
            if (r.nextInt(5) == 0) level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, x, y, z, 0, 0.04, 0);
            if (r.nextInt(30) == 0) level.addParticle(ParticleTypes.SMALL_FLAME, x, y - 0.5, z, 0, 0.02, 0);
        } else if (r.nextInt(120) == 0) {
            level.addParticle(ParticleTypes.SMOKE, x, y, z, 0, 0.03, 0);
        }
    }
}
