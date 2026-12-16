package dev.octocraft.vehicle;

import dev.octocraft.war.Division;
import dev.octocraft.war.UnitType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * Indirect fire: mortars and field guns lobbing shells at targets they can't see, by propellant charge and
 * elevation. Ranges are kept modest for the map (mortars 250 blocks, field guns 450-700): a charge sets the
 * muzzle velocity, the elevation sets where in that charge's band the round lands. The flight is the same one
 * {@link Ballistics} steps (gravity and a little drag), so the range tables here are exact.
 *
 * <p>Players lay a gun themselves (charge on keys 3-7, range and lay data to a target marked on the map shown in
 * the sight); divisions with guns fire missions ordered from the map (see Field), whose shells really land when
 * a player is near the target.
 */
public final class Artillery {
    /** charges: shares of the top charge's muzzle velocity */
    public static final double[] CHARGES = {0.45, 0.6, 0.75, 0.88, 1.0};
    private static final Map<String, Double> VMAX = new HashMap<>();

    private Artillery() {}

    public static boolean mortar(String model) { return VehicleSizes.type(model).equals("mortar"); }

    /** fires indirect at all: mortars always, field guns when a charge is chosen */
    public static boolean indirect(String model) { return mortar(model) || VehicleSizes.piece(model); }

    /** furthest it reaches on its top charge, blocks */
    public static double maxRange(String model) {
        if (mortar(model)) return 250;
        if (model.startsWith("qfgun_")) return 850;
        if (model.startsWith("hhow_")) return 950;
        if (model.startsWith("siege_")) return 1100;
        if (model.startsWith("lrgun_")) return 2000;
        return switch (model) {
            case "fgun_german" -> 450;                      // leIG 18 infantry gun
            case "fgun_italian" -> 500;
            case "fgun_dutch", "fgun_ottoman" -> 700;   // 5.5-inch medium gun
            default -> 600;
        };
    }

    /** horizontal distance a shell flies at v blocks/tick and pitch (radians) before falling dy below the muzzle */
    public static double range(double v, double pitch, double dy) {
        double vx = v * Math.cos(pitch), vy = v * Math.sin(pitch), x = 0, y = 0;
        for (int t = 0; t < 1200; t++) {
            double nx = x + vx, ny = y + vy;
            if (vy < 0 && ny <= dy) {
                double f = (y - dy) / Math.max(1e-9, y - ny);
                return x + (nx - x) * f;
            }
            x = nx; y = ny;
            vy -= Ballistics.GRAVITY;
            vx *= 0.999; vy *= 0.999;
        }
        return x;
    }

    /** the top charge's muzzle velocity, blocks a tick, found so the best elevation just reaches maxRange */
    public static double vmax(String model) {
        return VMAX.computeIfAbsent(model, m -> {
            double want = maxRange(m), lo = 1, hi = 40;
            for (int i = 0; i < 40; i++) {
                double mid = (lo + hi) / 2;
                if (range(mid, Math.toRadians(45), 0) < want) lo = mid; else hi = mid;
            }
            return (lo + hi) / 2;
        });
    }

    public static double velocity(String model, int charge) {
        return vmax(model) * CHARGES[Math.max(0, Math.min(CHARGES.length - 1, charge))];
    }

    /** the elevation (degrees) that puts the shell at distance r and height dy; high: the steep solution; NaN if out of reach */
    public static double elevation(String model, int charge, double r, double dy, boolean high) {
        double v = velocity(model, charge);
        double lo = Math.toRadians(high ? 45 : 0), hi = Math.toRadians(high ? 85 : 45);
        double rlo = range(v, lo, dy), rhi = range(v, hi, dy);
        if (r > Math.max(rlo, rhi) || r < Math.min(rlo, rhi)) return Double.NaN;
        for (int i = 0; i < 40; i++) {
            double mid = (lo + hi) / 2, rm = range(v, mid, dy);
            // the high band: range falls as elevation rises; the low band: it grows
            if ((rm < r) == high) hi = mid; else lo = mid;
        }
        return Math.toDegrees((lo + hi) / 2);
    }

    /** min and max range on a charge (mortars over 45-85 degrees, guns over 0-45) */
    public static double[] band(String model, int charge) {
        double v = velocity(model, charge);
        boolean high = mortar(model);
        return high ? new double[] {range(v, Math.toRadians(85), 0), range(v, Math.toRadians(45), 0)}
                : new double[] {range(v, Math.toRadians(2), 0), range(v, Math.toRadians(45), 0)};
    }

    /** a shell fired by a player at the gun, on the vehicle's charge */
    public static void fire(ServerLevel level, VehicleEntity v, net.minecraft.world.entity.Entity shooter, Vec3 from, Vec3 dir) {
        Armour.Gun g = Armour.gun(v.model());
        Ballistics.indirect(level, v, shooter, from, dir.normalize().scale(velocity(v.model(), v.charge)), g);
    }

    // ---------------------------------------------------------------- divisions' fire missions

    private static final Armour.Gun MORTAR_BOMB = new Armour.Gun("81 mm bomb", 0, 0, 8, 90, 5, 0);
    private static final Armour.Gun HOWITZER = new Armour.Gun("105 mm shell", 0, 0, 14, 130, 6, 0);

    /**
     * one second of a division's fire mission: wherever the target's chunks are loaded, its guns' shells really come
     * down there (the damage to divisions far from any player is done by Field's maths, not here)
     */
    public static void missionSalvo(ServerLevel level, Division g, double[] tgt, double spread) {
        BlockPos at = BlockPos.containing(tgt[0], 64, tgt[1]);
        if (!level.isLoaded(at) || !level.isPositionEntityTicking(at)) return;
        int guns = 0, mortars = 0;
        for (String id : g.slots) {
            if (id.equals("mortar_team")) mortars++;
            else if (id.equals("artillery_company")) guns++;
            else { var u = dev.octocraft.war.UnitType.get(id); if (u != null && u.has(dev.octocraft.war.UnitType.Tag.ARTILLERY)) guns++; }
        }
        double dx = tgt[0] - g.x, dz = tgt[1] - g.z, l = Math.max(1, Math.hypot(dx, dz));
        for (int i = 0; i < guns + mortars; i++) {
            if (level.random.nextFloat() > 0.3f) continue;                    // each piece every three seconds or so
            boolean mortar = i >= guns;
            double r = Math.sqrt(level.random.nextDouble()) * Math.max(8, spread), a = level.random.nextDouble() * Math.PI * 2;
            double x = tgt[0] + Math.cos(a) * r, z = tgt[1] + Math.sin(a) * r;
            int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z));
            // come in from the guns' side, steeply: start 70 blocks up and back along the line of fire
            double back = mortar ? 12 : 35;
            Vec3 start = new Vec3(x - dx / l * back, ground + 70, z - dz / l * back);
            double t = 26;                                                       // ticks to fall to the ground
            double vy = (-(70) + 0.5 * Ballistics.GRAVITY * t * t) / t;
            Vec3 vel = new Vec3(dx / l * back / t, vy, dz / l * back / t);
            Ballistics.indirect(level, null, null, start, vel, mortar ? MORTAR_BOMB : HOWITZER);
        }
    }

    /** how many pieces of indirect fire a division has */
    public static int pieces(Division d) {
        int n = 0;
        for (String id : d.slots) {
            UnitType u = UnitType.get(id);
            if (u != null && u.has(UnitType.Tag.ARTILLERY)) n++;
        }
        return n;
    }
}
