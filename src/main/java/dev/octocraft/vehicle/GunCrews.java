package dev.octocraft.vehicle;

import dev.octocraft.world.Freight;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * AI gun crews: a nation's unmanned mortars and field guns standing in the world can be given a fire mission from
 * the commander's map (a point and a number of rounds). The crew swings the piece onto the bearing, makes up the
 * smallest charge that reaches, lays the elevation from the range table ({@link Artillery}), and fires its real
 * high-explosive rounds from the gun's load at the gun's own rate, with the gun's spread. A player who climbs on
 * takes over and the mission ends.
 */
public final class GunCrews {
    private GunCrews() {}

    /** blocks round the commander's mark within which guns are looked for (as far as the longest gun reaches) */
    public static double SEARCH = 720;

    private record Mission(double x, double z, int rounds, String by) {}

    private static final Map<Integer, Mission> MISSIONS = new HashMap<>();
    private static final Map<Integer, Integer> FIRED = new HashMap<>();

    /** order every unmanned indirect piece of the player's nation in reach of (x, z) to fire `rounds` at it */
    public static String order(ServerPlayer p, double x, double z, int rounds) {
        ServerLevel level = p.serverLevel();
        WorldSnapshot w = OctoWorldData.get(p.server).state;
        Nation n = w.nationOf(p.getUUID());
        if (n == null) return "Found or join a nation first.";
        rounds = Math.max(1, Math.min(60, rounds));
        int guns = 0;
        AABB box = new AABB(x - SEARCH, level.getMinBuildHeight(), z - SEARCH, x + SEARCH, level.getMaxBuildHeight(), z + SEARCH);
        for (VehicleEntity v : level.getEntitiesOfClass(VehicleEntity.class, box, e -> Artillery.indirect(e.model()) && !e.wrecked())) {
            Freight f = Convoys.freight(p.server, v.freight);
            if (f == null || !n.id.equals(f.nation) || v.getControllingPassenger() instanceof ServerPlayer) continue;
            double r = Math.hypot(x - v.getX(), z - v.getZ());
            if (r > Artillery.maxRange(v.model()) || r < 15) continue;
            MISSIONS.put(v.getId(), new Mission(x, z, rounds, p.getName().getString()));
            FIRED.put(v.getId(), 0);
            guns++;
        }
        return guns == 0 ? "No unmanned mortar or field gun of ours is in range of that point (mortars 250 blocks, guns 450-700)."
                : guns + (guns == 1 ? " gun crew" : " gun crews") + " firing " + rounds + " rounds each at " + (int) x + ", " + (int) z + ".";
    }

    public static void cancel(ServerPlayer p) {
        MISSIONS.clear();
        FIRED.clear();
    }

    public static void tick(MinecraftServer server) {
        if (MISSIONS.isEmpty()) return;
        ServerLevel level = server.overworld();
        for (Iterator<Map.Entry<Integer, Mission>> it = MISSIONS.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Entity ent = level.getEntity(e.getKey());
            Mission m = e.getValue();
            if (!(ent instanceof VehicleEntity v) || v.wrecked() || v.getControllingPassenger() instanceof ServerPlayer) {
                end(e.getKey(), "the gun is gone, wrecked or manned");
                it.remove();
                FIRED.remove(e.getKey());
                continue;
            }
            if (level.getGameTime() < v.readyAt) continue;
            double dx = m.x() - v.getX(), dz = m.z() - v.getZ(), r = Math.hypot(dx, dz);
            int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(m.x()), (int) Math.floor(m.z()));
            boolean mortar = Artillery.mortar(v.model());
            // the smallest charge that reaches, and its elevation
            int charge = -1;
            double elev = Double.NaN;
            for (int c = 0; c < Artillery.CHARGES.length; c++) {
                double dy = ground - (v.getY() + 1.2);
                double el = Artillery.elevation(v.model(), c, r, dy, mortar);
                if (!Double.isNaN(el)) { charge = c; elev = el; break; }
            }
            if (charge < 0) { end(e.getKey(), "out of reach (" + Math.round(r) + " blocks)"); it.remove(); FIRED.remove(e.getKey()); continue; }
            v.charge = charge;
            // swing the trail round onto the bearing
            float bearing = (float) Math.toDegrees(Math.atan2(-dx, dz));
            v.setYRot(bearing);
            v.yRotO = bearing;
            double yaw = Math.atan2(dz, dx), pitch = Math.toRadians(elev);
            Vec3 dir = new Vec3(Math.cos(yaw) * Math.cos(pitch), Math.sin(pitch), Math.sin(yaw) * Math.cos(pitch));
            Vec3 from = new Vec3(v.getX() + dx / r * 1.2, v.getY() + (mortar ? 1.0 : 1.2), v.getZ() + dz / r * 1.2);
            if (Gunnery.crewFire(level, v, from, dir)) {
                int n = FIRED.merge(e.getKey(), 1, Integer::sum);
                if (n >= m.rounds()) { end(e.getKey(), "mission complete"); it.remove(); FIRED.remove(e.getKey()); }
            } else if (level.getGameTime() >= v.readyAt) {               // out of rounds or the breech is gone
                end(e.getKey(), "no rounds left or the breech is knocked out");
                it.remove();
                FIRED.remove(e.getKey());
            }
        }
    }

    /**
     * a crewed gun laid on its bearing already lobs a shell at (x, z), on the smallest charge that reaches (at its
     * furthest when none does); true if it fired
     */
    public static boolean lob(ServerLevel level, VehicleEntity v, double x, double z) {
        double dx = x - v.getX(), dz = z - v.getZ(), r = Math.max(1, Math.hypot(dx, dz));
        int px = (int) Math.floor(x), pz = (int) Math.floor(z);
        double dy = level.hasChunk(px >> 4, pz >> 4) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING, px, pz) - (v.getY() + 1.2) : 0;
        int charge = Artillery.CHARGES.length - 1;
        double elev = 45;
        for (int c = 0; c < Artillery.CHARGES.length; c++) {
            double el = Artillery.elevation(v.model(), c, r, dy, false);
            if (!Double.isNaN(el) && (el >= 6 || c == 0)) { charge = c; elev = Math.max(2, el); break; }
        }
        v.charge = charge;
        double yaw = Math.atan2(dz, dx), pitch = Math.toRadians(elev);
        Vec3 dir = new Vec3(Math.cos(yaw) * Math.cos(pitch), Math.sin(pitch), Math.sin(yaw) * Math.cos(pitch));
        return Gunnery.crewFire(level, v, new Vec3(v.getX() + dx / r * 2.2, v.getY() + 1.2, v.getZ() + dz / r * 2.2), dir);
    }

    private static void end(int gun, String why) {
        dev.octocraft.Octocraft.LOGGER.info("Gun crew {}: {} after {} rounds", gun, why, FIRED.getOrDefault(gun, 0));
    }

    /** guns on a mission now (devtest, the map) */
    public static int active() { return MISSIONS.size(); }

    public static Component reply(String s) { return Component.literal(s); }
}
