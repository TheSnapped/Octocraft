package dev.octocraft.war.air;

import dev.octocraft.vehicle.Convoys;
import dev.octocraft.vehicle.Supply;
import dev.octocraft.vehicle.VehicleEntity;
import dev.octocraft.vehicle.VehicleSizes;
import dev.octocraft.world.Freight;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.*;

/**
 * A wing in the air near a player shows as real aircraft overhead: up to {@link #MAX_SHOWN} of its planes, flown in
 * formation along the wing's track or circling its mission area. They can be shot at: one brought down costs the
 * wing a plane and falls out of the sky. The air war's maths stays authoritative; these are its face.
 */
public final class WingVisuals {
    public static int MAX_SHOWN = 4;
    /** blocks from a player at which a wing shows / goes */
    public static double SHOW = 400, HIDE = 520;
    /** blocks above the ground they fly */
    public static int ALTITUDE = 70;

    private record Shown(VehicleEntity v, UUID freight, int slot) {}

    private static final Map<UUID, List<Shown>> LIVE = new HashMap<>();

    private WingVisuals() {}

    /** wrecks on their way down: out beyond the ticking chunks nothing else would bring them down */
    private static final java.util.Set<VehicleEntity> FALLING = new java.util.HashSet<>();

    public static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        FALLING.removeIf(v -> {
            v.fallFromOutside(level);
            return !v.falling();
        });
        WorldSnapshot w = OctoWorldData.get(server).state;
        long now = level.getGameTime();
        List<ServerPlayer> players = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (p.level() == level && !p.isSpectator()) players.add(p);
        Map<UUID, Wing> byId = new HashMap<>();
        for (Wing g : w.wings) byId.put(g.id, g);
        for (Iterator<Map.Entry<UUID, List<Shown>>> it = LIVE.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Wing g = byId.get(e.getKey());
            if (g == null || !g.airborne() || g.planes <= 0 || nearest(players, g) > HIDE) {
                hide(w, e.getValue());
                it.remove();
                continue;
            }
            for (Iterator<Shown> si = e.getValue().iterator(); si.hasNext(); ) {
                Shown s = si.next();
                if (s.v.isRemoved() && (s.v.getRemovalReason() == null || !s.v.getRemovalReason().shouldDestroy())) {   // unloaded, not shot down
                    w.freight.removeIf(f -> f.id.equals(s.freight));
                    si.remove();
                    continue;
                }
                if (s.v.isRemoved() || s.v.wrecked()) {                  // shot down: the wing loses a plane, she falls
                    if (!s.v.isRemoved()) {
                        s.v.puppet = false;
                        FALLING.add(s.v);
                    }
                    g.planes = Math.max(0, g.planes - 1);
                    g.damage = Math.max(0, g.damage - 1);
                    si.remove();
                    continue;
                }
                if (!Pilots.fly(level, w, g, s.v, now)) fly(level, g, s, now, e.getValue().size());   // a fight, or formation
            }
        }
        if (now % 20 != 11) return;
        for (Wing g : w.wings) {
            if (!g.airborne() || g.planes <= 0 || nearest(players, g) > SHOW) continue;
            if (!level.isLoaded(net.minecraft.core.BlockPos.containing(g.x, 64, g.z))) continue;
            show(level, w, g);                                         // new, or topping up after losses (the wing has more)
        }
    }

    private static double nearest(List<ServerPlayer> players, Wing g) {
        double best = Double.MAX_VALUE;
        for (ServerPlayer p : players) best = Math.min(best, Math.hypot(p.getX() - g.x, p.getZ() - g.z));
        return best;
    }

    private static void show(ServerLevel level, WorldSnapshot w, Wing g) {
        Nation n = w.nations.get(g.nation);
        String model = Supply.modelFor(Supply.VEHICLE_ITEMS.get(g.cls.item), n == null ? "central_european" : n.culture);
        List<Shown> out = LIVE.computeIfAbsent(g.id, k -> new ArrayList<>());
        if (model == null || !VehicleSizes.has(model)) return;
        int k = Math.min(Math.min(MAX_SHOWN, g.planes), Math.max(1, (int) Math.ceil(g.planes / 4.0)));
        java.util.Set<Integer> taken = new java.util.HashSet<>();
        for (Shown s : out) taken.add(s.slot);
        for (int i = 0; i < k; i++) {
            if (taken.contains(i)) continue;
            // her guns and bombs loaded (the wing armed at its airfield before take-off)
            VehicleEntity v = Convoys.spawnUnit(level, g.nation, g.base == null ? g.nation : g.base, model, g.x, g.z, g.heading,
                    new LinkedHashMap<>(dev.octocraft.vehicle.Gunnery.issue(model)), -1);
            if (v == null) continue;
            Freight f = Convoys.freight(level.getServer(), v.freightId());
            if (f != null) f.shown = true;                             // a stand-in: cleared with the shown division vehicles
            v.puppet = true;
            v.setNoGravity(true);
            out.add(new Shown(v, v.freightId(), i));
            if (out.size() > 1 || g.status != Wing.Status.ON_STATION) fly(level, g, out.getLast(), level.getGameTime(), k);
        }
    }

    private static void hide(WorldSnapshot w, List<Shown> l) {
        for (Shown s : l) {
            Pilots.forget(s.v);
            if (s.v.wrecked()) {
                if (s.v.falling()) FALLING.add(s.v);
                continue;
            }
            s.v.ejectPassengers();
            s.v.discard();
            w.freight.removeIf(f -> f.id.equals(s.freight));
        }
    }

    /** formation: a loose echelon behind the leader; on station they wheel round the area */
    private static void fly(ServerLevel level, Wing g, Shown s, long now, int n) {
        double cx, cz;
        float yaw;
        if (g.status == Wing.Status.ON_STATION) {
            double r = Math.max(60, Math.min(g.radius, 160)) + s.slot * 12;
            double a = now * 0.012 + s.slot * 0.5;
            cx = g.ax + Math.cos(a) * r;
            cz = g.az + Math.sin(a) * r;
            yaw = (float) Math.toDegrees(Math.atan2(Math.cos(a), -Math.sin(a))) - 90;
        } else {
            double h = Math.toRadians(g.heading);
            double fx = -Math.sin(h), fz = Math.cos(h), rx = -fz, rz = fx;
            double back = s.slot * 10, side = (s.slot % 2 == 0 ? 1 : -1) * ((s.slot + 1) / 2) * 12;
            cx = g.x - fx * back + rx * side;
            cz = g.z - fz * back + rz * side;
            yaw = g.heading;
        }
        // ease toward the slot: no faster than a fighter flies, so they never jump (back from a fight too)
        double dx = cx - s.v.getX(), dz = cz - s.v.getZ(), d = Math.hypot(dx, dz), step = 3.0;
        boolean ease = d > step && d < 900;
        double nx = ease ? s.v.getX() + dx / d * step : cx, nz = ease ? s.v.getZ() + dz / d * step : cz;
        if (ease) yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90;
        int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(nx), (int) Math.floor(nz));
        double y = Math.max(ground + ALTITUDE, level.getSeaLevel() + ALTITUDE) + s.slot * 3;
        float cur = s.v.getYRot();
        double ny = s.v.getY() + Mth.clamp(y - s.v.getY(), -1.5, 1.5);      // back up to height gently after a dive
        s.v.moveTo(nx, ny, nz, cur + Mth.clamp(Mth.wrapDegrees(yaw - cur), -6f, 6f), (float) -Mth.clamp((ny - s.v.getY()) * 8, -12, 12));
        s.v.setDeltaMovement(0, 0, 0);
    }

    public static int shown() { return LIVE.values().stream().mapToInt(List::size).sum(); }

    public static void clear() {
        LIVE.clear();
        FALLING.clear();
        Pilots.clear();
    }
}
