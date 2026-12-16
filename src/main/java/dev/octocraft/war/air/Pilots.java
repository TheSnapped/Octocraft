package dev.octocraft.war.air;

import dev.octocraft.vehicle.Convoys;
import dev.octocraft.vehicle.VehicleEntity;
import dev.octocraft.vehicle.VehicleSizes;
import dev.octocraft.war.SoldierEntity;
import dev.octocraft.world.Freight;
import dev.octocraft.world.Nation;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The pilots of a wing's aircraft shown near a player: fighters go after enemy aircraft in the sky (the AI's or a
 * player's), get on their tail and fire when the guns bear; a two-seater's observer fires back.
 * They fly the aircraft's own guns (the hits are real), by a simple flight model: a speed, a turn rate by
 * class, a climb and dive limit, and the ground as a floor.
 */
public final class Pilots {
    /** blocks: how far a pilot sees another aircraft */
    public static double SEE_AIR = 320;
    /** blocks: guns' effective range */
    public static double GUNS = 110;
    /** blocks from the wing's area a pilot won't chase beyond (the fight stays near the players watching it) */
    public static double LEASH = 230;
    /** blocks above the ground a pilot won't go below (except pulling out) */
    public static int FLOOR = 14;

    private enum Phase { FORMATION, PURSUE, EXTEND }

    /** one pilot's state */
    static final class Pilot {
        Phase phase = Phase.FORMATION;
        Entity target;
        long lookAt, until;
        float pitch;
        double speed = 1.2;
    }

    private static final Map<Integer, Pilot> PILOTS = new HashMap<>();
    /** wings whose shown aircraft have fought real aircraft lately (the air war's sums leave those duels alone) */
    private static final Map<UUID, Long> ENGAGED = new HashMap<>();

    private Pilots() {}

    /** the air war: a wing whose aircraft have been in a real fight in the last 10 seconds */
    public static boolean engaged(UUID wing, long now) {
        Long t = ENGAGED.get(wing);
        return t != null && now - t < 200;
    }

    public static void forget(VehicleEntity v) { PILOTS.remove(v.getId()); }

    public static void clear() {
        PILOTS.clear();
        ENGAGED.clear();
    }

    /** fly one aircraft for the tick; false if it has nothing to fight (it keeps formation) */
    static boolean fly(ServerLevel level, WorldSnapshot w, Wing g, VehicleEntity v, long now) {
        Pilot p = PILOTS.computeIfAbsent(v.getId(), k -> new Pilot());
        if (now >= p.lookAt) {
            p.lookAt = now + 20;
            if (p.target == null || !alive(p.target) || p.target.distanceTo(v) > SEE_AIR * 1.3 || far(g, p.target, LEASH + 60)) {
                p.target = null;
                Entity air = hunts(g) ? airTarget(level, w, g, v) : null;
                if (air != null) {
                    p.target = air;
                    p.phase = Phase.PURSUE;
                }
            }
            if (p.target == null) p.phase = Phase.FORMATION;
        }
        // the observer's gun: at whatever enemy comes close
        defend(level, w, g, v, now);
        if (p.target == null) return false;
        switch (p.phase) {
            case PURSUE -> pursue(level, g, v, p, now);
            case EXTEND -> {
                steer(level, v, p, far(g, v, LEASH) ? home(g, v) : v.getYRot(), 6, cls(g).speed + 0.15);
                if (now >= p.until) p.phase = p.target != null ? Phase.PURSUE : Phase.FORMATION;
            }
            default -> { return false; }
        }
        if (p.target != null) ENGAGED.put(g.id, now);
        return true;
    }

    /** the middle of the wing's work: its mission area on station, else where it is */
    private static double[] centre(Wing g) {
        return g.status == Wing.Status.ON_STATION ? new double[] {g.ax, g.az} : new double[] {g.x, g.z};
    }

    private static boolean far(Wing g, Entity e, double r) {
        double[] c = centre(g);
        return Math.hypot(e.getX() - c[0], e.getZ() - c[1]) > r;
    }

    /** the yaw back toward the middle */
    private static float home(Wing g, Entity e) {
        double[] c = centre(g);
        return (float) Math.toDegrees(Math.atan2(c[1] - e.getZ(), c[0] - e.getX())) - 90;
    }

    // ---------------------------------------------------------------- who they fight

    private static boolean hunts(Wing g) {
        return g.cls == AirClass.FIGHTER || g.mission == Wing.Mission.PATROL || g.mission == Wing.Mission.INTERCEPT;
    }

    private static boolean alive(Entity e) {
        return e.isAlive() && !(e instanceof VehicleEntity o && (o.wrecked() || o.isRemoved()));
    }

    /** the nation an entity fights for (null: none) */
    static UUID side(ServerLevel level, WorldSnapshot w, Entity e) {
        if (e instanceof SoldierEntity s) return s.nation();
        if (e instanceof ServerPlayer p) {
            if (p.isCreative() || p.isSpectator()) return null;
            Nation n = w.nationOf(p.getUUID());
            return n == null ? null : n.id;
        }
        if (e instanceof VehicleEntity o && !o.wrecked() && o.driven()) {
            Freight f = Convoys.freight(level.getServer(), o.freightId());
            if (f != null) return f.nation;
            if (o.getControllingPassenger() != null) return side(level, w, o.getControllingPassenger());
        }
        return null;
    }

    private static boolean enemy(ServerLevel level, WorldSnapshot w, Wing g, Entity e) {
        UUID s = side(level, w, e);
        return s != null && w.fights(g.nation, s);
    }

    private static boolean flying(ServerLevel level, VehicleEntity o) {
        int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, o.getBlockX(), o.getBlockZ());
        return o.getY() > ground + 6;
    }

    /** the nearest enemy aircraft in the air: scouts first for interceptors */
    private static Entity airTarget(ServerLevel level, WorldSnapshot w, Wing g, VehicleEntity v) {
        Entity best = null;
        double bd = Double.MAX_VALUE;
        for (Entity e : level.getEntities(v, v.getBoundingBox().inflate(SEE_AIR), x -> x instanceof VehicleEntity o && VehicleSizes.plane(o.model()))) {
            VehicleEntity o = (VehicleEntity) e;
            if (!alive(o) || !flying(level, o) || !enemy(level, w, g, o) || far(g, o, LEASH)) continue;
            double d = o.distanceTo(v);
            if (g.mission == Wing.Mission.INTERCEPT && (!o.model().startsWith("fighter_"))) d -= 300;
            if (d < bd) { bd = d; best = o; }
        }
        return best;
    }

    // ---------------------------------------------------------------- flying

    private record Handling(double speed, float turn, float climb) {}

    private static Handling cls(Wing g) {
        return switch (g.cls) {
            case FIGHTER -> new Handling(1.5, 5f, 32);
            case RECON -> new Handling(1.1, 3f, 18);
        };
    }

    /** on the target's tail: lead it a little, fire when the guns bear, break off before a collision */
    private static void pursue(ServerLevel level, Wing g, VehicleEntity v, Pilot p, long now) {
        Handling h = cls(g);
        Entity t = p.target;
        Vec3 at = t.getBoundingBox().getCenter();
        double dist = at.distanceTo(v.position());
        Vec3 aim = at.add(motion(t).scale(dist / 40.0));                     // the rounds take a moment to get there
        double dx = aim.x - v.getX(), dz = aim.z - v.getZ();
        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90;
        float pitch = (float) Math.toDegrees(Math.atan2(aim.y - v.getY(), Math.hypot(dx, dz)));
        // close behind: match its speed; far: full throttle
        double speed = dist < 40 ? Math.max(0.9, motion(t).length()) : h.speed;
        steer(level, v, p, yaw, Mth.clamp(pitch, -h.climb, h.climb), speed, h.turn);
        if (dist < 22) {                                                      // too close: break away
            p.phase = Phase.EXTEND;
            p.until = now + 40 + level.random.nextInt(30);
            return;
        }
        if (dist < GUNS && bears(v, p, aim, 6)) guns(level, g, v, p.pitch, now);
    }

    private static void steer(ServerLevel level, VehicleEntity v, Pilot p, float yaw, float pitch, double speed) {
        steer(level, v, p, yaw, pitch, speed, 3f);
    }

    /** turn toward (yaw, pitch) at the turn rate, at a speed eased toward {@code speed}; never into the ground */
    private static void steer(ServerLevel level, VehicleEntity v, Pilot p, float yaw, float pitch, double speed, float turn) {
        float cur = v.getYRot();
        float ny = cur + Mth.clamp(Mth.wrapDegrees(yaw - cur), -turn, turn);
        // the ground or the water's surface (MOTION_BLOCKING counts water), whichever she'd hit
        int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, v.getBlockX(), v.getBlockZ());
        double[] f = v.forward();
        int ahead = level.getHeight(Heightmap.Types.MOTION_BLOCKING,
                (int) Math.floor(v.getX() + f[0] * 30), (int) Math.floor(v.getZ() + f[1] * 30));
        double floor = Math.max(ground, ahead) + FLOOR;
        if (v.getY() < floor) pitch = Math.max(pitch, 25);                    // the ground: climb
        p.pitch += Mth.clamp(pitch - p.pitch, -turn * 1.2f, turn * 1.2f);
        // diving gathers speed, climbing loses it
        p.speed += (speed - p.speed) * 0.05 - Math.sin(Math.toRadians(p.pitch)) * 0.02;
        p.speed = Mth.clamp(p.speed, 0.8, 2.0);
        double r = Math.toRadians(ny), pr = Math.toRadians(p.pitch);
        double nx = v.getX() - Math.sin(r) * Math.cos(pr) * p.speed, nz = v.getZ() + Math.cos(r) * Math.cos(pr) * p.speed;
        double y = v.getY() + Math.sin(pr) * p.speed;
        y = Math.max(y, Math.max(ground, ahead) + 5);
        v.moveTo(nx, y, nz, ny, -p.pitch);
        v.setDeltaMovement(0, 0, 0);
    }

    /** the guns, along the nose, bear on a point within {@code deg} degrees */
    private static boolean bears(VehicleEntity v, Pilot p, Vec3 at, double deg) {
        double r = Math.toRadians(v.getYRot()), pr = Math.toRadians(p.pitch);
        Vec3 nose = new Vec3(-Math.sin(r) * Math.cos(pr), Math.sin(pr), Math.cos(r) * Math.cos(pr));
        Vec3 to = at.subtract(v.position()).normalize();
        return Math.toDegrees(Math.acos(Mth.clamp(nose.dot(to), -1, 1))) < deg;
    }

    private static Vec3 motion(Entity e) {
        return e instanceof VehicleEntity o && o.motion != null ? o.motion : e.getDeltaMovement();
    }

    /** the observer's gun in a two-seater: at the nearest enemy machine that comes close */
    private static void defend(ServerLevel level, WorldSnapshot w, Wing g, VehicleEntity v, long now) {
        if (g.cls == AirClass.FIGHTER || now % 4 != 0 || (now + v.getId() * 7L) % 50 >= 24) return;
        Entity best = null;
        double bd = 90;
        for (Entity e : level.getEntities(v, v.getBoundingBox().inflate(90), x -> x instanceof VehicleEntity o && VehicleSizes.plane(o.model()))) {
            if (!alive(e) || !enemy(level, w, g, e)) continue;
            double d = e.distanceTo(v);
            if (d < bd) { bd = d; best = e; }
        }
        if (best == null) return;
        Vec3 from = v.position().add(0, 2.2, 0);
        AirGuns.shot(level, v, g.nation, from, AirGuns.spread(best.getBoundingBox().getCenter().add(motion(best).scale(bd / 40)).subtract(from), 2.5), 3, now % 8 == 0);
        if (now % 8 == 0) dev.octocraft.vehicle.Gunnery.mgSound(level, from);
        ENGAGED.put(g.id, now);
    }

    /** the guns through the propeller: short bursts along the nose */
    private static void guns(ServerLevel level, Wing g, VehicleEntity v, float pitch, long now) {
        if (now % 2 != 0 || (now + v.getId() * 7L) % 40 >= 26) return;
        double r = Math.toRadians(v.getYRot()), pr = Math.toRadians(pitch);
        Vec3 nose = new Vec3(-Math.sin(r) * Math.cos(pr), Math.sin(pr), Math.cos(r) * Math.cos(pr));
        Vec3 from = v.position().add(0, 1.6, 0).add(nose.scale(4.5));
        AirGuns.shot(level, v, g.nation, from, AirGuns.spread(nose, 1.2), 4, now % 4 == 0);
        if (now % 8 == 0) dev.octocraft.vehicle.Gunnery.mgSound(level, from);
    }
}
