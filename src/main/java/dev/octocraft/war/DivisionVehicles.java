package dev.octocraft.war;

import dev.octocraft.vehicle.Convoys;
import dev.octocraft.vehicle.Gunnery;
import dev.octocraft.vehicle.Supply;
import dev.octocraft.vehicle.VehicleEntity;
import dev.octocraft.vehicle.VehicleSizes;
import dev.octocraft.world.Freight;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Relation;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * A division's armour and guns, shown near a player along with its soldiers ({@link Soldiers}): real vehicles with
 * AI crews. They keep station behind the soldiers' line, lay their guns on the nearest enemy they can see (armour-
 * piercing at vehicles, high explosive and the coaxial machine gun at men) and fire from their own load. A vehicle
 * wrecked costs the division its share of equipment. They go when the soldiers pack up; a player of the nation may
 * climb in and take one over (its crew stops while he does).
 */
public final class DivisionVehicles {
    /** most vehicles a division shows */
    public static int MAX_VEHICLES = 6;
    /** blocks: how far the crews look for targets */
    public static double RANGE = 110;
    /** blocks a second a vehicle keeps station at */
    public static double STATION_SPEED = 5;

    /** equipment items a division can show as a vehicle (motorcycles, mortars and aircraft stay notional); fighting ones first */
    private static final List<String> SHOWN = List.of("tank", "heavy_tank", "light_tank", "tank_destroyer", "spaa", "armoured_car",
            "anti_tank_gun", "field_gun", "aa_gun", "truck");

    private record Live(VehicleEntity v, UUID freight, int slot, double share) {}

    private static final Map<UUID, List<Live>> LIVE = new HashMap<>();
    private static final Map<Integer, Entity> TARGET = new HashMap<>();

    private DivisionVehicles() {}

    static void unpack(ServerLevel level, WorldSnapshot w, Division d) {
        if (LIVE.containsKey(d.id)) return;
        Nation n = w.nations.get(d.nation);
        String culture = n == null ? "central_european" : n.culture;
        List<String> kinds = new ArrayList<>();
        int total = 0;
        for (String slot : d.slots) {
            UnitType u = UnitType.get(slot.startsWith("+") ? slot.substring(1) : slot);
            if (u == null) continue;
            for (var e : u.equipment().entrySet()) {
                total += e.getValue();
                String item = e.getKey().replaceFirst("^octocraft:", "");
                if (!SHOWN.contains(item)) continue;
                for (int i = 0; i < e.getValue(); i++) kinds.add(item);
            }
        }
        kinds.sort(Comparator.comparingInt(SHOWN::indexOf));           // tanks and guns before lorries
        List<Live> out = new ArrayList<>();
        LIVE.put(d.id, out);
        int show = Math.min(MAX_VEHICLES, (int) Math.round(kinds.size() * Math.max(0, d.equipment)));
        if (show <= 0) return;
        // each shown vehicle stands for this share of the division's whole equipment (rifles, lorries and all)
        double share = (double) kinds.size() / show / Math.max(1, total);
        for (int i = 0; i < show; i++) {
            String item = kinds.get(i);
            String model = Supply.modelFor(Supply.VEHICLE_ITEMS.get(item), culture);
            if (model == null || !VehicleSizes.has(model)) continue;
            double[] at = station(d, i, show);
            Supply.Tank tank = Supply.tank(model);
            VehicleEntity v = Convoys.spawnUnit(level, d.nation, d.home, model, at[0], at[1], d.facing,
                    new LinkedHashMap<>(Gunnery.issue(model)), tank == null ? -1 : tank.cans());
            if (v == null) continue;
            Freight f = Convoys.freight(level.getServer(), v.freightId());
            if (f != null) f.shown = true;
            out.add(new Live(v, v.freightId(), i, share));
        }
    }

    static void pack(MinecraftServer server, UUID division) {
        List<Live> l = LIVE.remove(division);
        if (l == null) return;
        WorldSnapshot w = OctoWorldData.get(server).state;
        for (Live x : l) {
            TARGET.remove(x.v.getId());
            if (x.v.wrecked()) continue;                            // the wreck stays where it burned
            x.v.ejectPassengers();
            x.v.discard();
            w.freight.removeIf(f -> f.id.equals(x.freight));
        }
    }

    /** behind the soldiers' line, spread across the division's front */
    private static double[] station(Division d, int i, int n) {
        double yaw = Math.toRadians(d.facing);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw), rx = -Math.cos(yaw), rz = -Math.sin(yaw);
        double across = (i - (n - 1) / 2.0) * 9, back = 14;
        return new double[] {d.x + rx * across - fx * back, d.z + rz * across - fz * back};
    }

    public static void tick(MinecraftServer server) {
        if (LIVE.isEmpty()) return;
        ServerLevel level = server.overworld();
        long now = level.getGameTime();
        WorldSnapshot w = OctoWorldData.get(server).state;
        Map<UUID, Division> byId = new HashMap<>();
        for (Division d : w.divisions) byId.put(d.id, d);
        for (var e : LIVE.entrySet()) {
            Division d = byId.get(e.getKey());
            if (d == null) continue;
            for (Iterator<Live> it = e.getValue().iterator(); it.hasNext(); ) {
                Live x = it.next();
                VehicleEntity v = x.v;
                if (v.isRemoved() && (v.getRemovalReason() == null || !v.getRemovalReason().shouldDestroy())) {   // unloaded with its chunk
                    w.freight.removeIf(f -> f.id.equals(x.freight));       // it discards itself if it is ever loaded again
                    TARGET.remove(v.getId());
                    it.remove();
                    continue;
                }
                if (v.isRemoved() || v.wrecked()) {                    // knocked out: the division loses what it stood for
                    d.equipment = Math.max(0, d.equipment - x.share);
                    d.org = Math.max(0, d.org - 2);
                    TARGET.remove(v.getId());
                    it.remove();
                    continue;
                }
                if (v.getControllingPassenger() instanceof ServerPlayer) continue;      // a player has her
                keepStation(level, d, x, e.getValue().size());
                if (Gunnery.weapon(v.model()) == null) continue;                        // a lorry: no gun
                if (now % 10 == 3) TARGET.put(v.getId(), target(level, w, d, v));
                Entity t = TARGET.get(v.getId());
                if (t == null || !t.isAlive() || d.roe == Doctrine.Roe.HOLD_FIRE) continue;
                engage(level, v, t);
            }
        }
    }

    private static void keepStation(ServerLevel level, Division d, Live x, int n) {
        VehicleEntity v = x.v;
        double[] at = station(d, x.slot, Math.max(n, x.slot + 1));
        double dx = at[0] - v.getX(), dz = at[1] - v.getZ(), dist = Math.hypot(dx, dz);
        if (dist < (v.getPersistentData().getBoolean("oc_moving") ? 1 : 3)) {      // a little slack, so it doesn't creep
            v.getPersistentData().putBoolean("oc_moving", false);
            return;
        }
        v.getPersistentData().putBoolean("oc_moving", true);
        double step = Math.min(dist, STATION_SPEED / 20);
        if (dist > 60) step = dist;                                   // fallen far behind: it catches up
        double nx = v.getX() + dx / dist * step, nz = v.getZ() + dz / dist * step;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(nx), (int) Math.floor(nz));
        float want = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90, cur = v.getYRot();
        float turn = Mth.clamp(Mth.wrapDegrees(want - cur), -4f, 4f);
        if (Math.abs(Mth.wrapDegrees(want - cur)) > 45 && dist < 60) { v.setYRot(cur + turn); return; }   // turn on the spot first
        v.moveTo(nx, y, nz, cur + turn, 0);
    }

    /** the nearest enemy (soldier, player or vehicle of a nation at war) the crew can see */
    private static Entity target(ServerLevel level, WorldSnapshot w, Division d, VehicleEntity v) {
        if (d.roe == Doctrine.Roe.RETURN_FIRE && d.status != Division.Status.ATTACKING && d.status != Division.Status.DEFENDING) return null;
        Entity best = null;
        double bd = RANGE * RANGE;
        Vec3 eye = v.position().add(0, Math.max(1.5, v.size().height() * 0.8), 0);
        for (Entity e : level.getEntities(v, v.getBoundingBox().inflate(RANGE), x -> x.isAlive())) {
            UUID other;
            if (e instanceof SoldierEntity s) other = s.nation();
            else if (e instanceof ServerPlayer p && !p.isCreative() && !p.isSpectator()) {
                Nation n = w.nationOf(p.getUUID());
                other = n == null ? null : n.id;
            } else if (e instanceof VehicleEntity o && !o.wrecked() && o.driven()) {
                Freight f = Convoys.freight(level.getServer(), o.freightId());
                other = f == null ? null : f.nation;
            } else continue;
            if (other == null || w.relation(d.nation, other) != Relation.WAR) continue;
            double dd = e.distanceToSqr(v);
            if (dd >= bd) continue;
            Vec3 to = e.getBoundingBox().getCenter();
            if (level.clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, v)).getType() != HitResult.Type.MISS) continue;
            bd = dd;
            best = e;
        }
        return best;
    }

    private static void engage(ServerLevel level, VehicleEntity v, Entity t) {
        Vec3 from = v.position().add(0, Math.max(1.5, v.size().height() * 0.7), 0);
        Vec3 to = t.getBoundingBox().getCenter();
        double dx = to.x - from.x, dz = to.z - from.z, flat = Math.hypot(dx, dz);
        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90;
        float pitch = (float) Math.toDegrees(Math.atan2(to.y - from.y, flat));
        boolean armour = t instanceof VehicleEntity;
        if (v.shell() != (armour ? 0 : 1)) v.setShell(armour ? 0 : 1);
        boolean on;
        if (VehicleSizes.turreted(v.model())) on = v.crewLay(yaw, pitch);
        else {                                                        // a gun without a turret: the crew swings the trail
            float d = Mth.wrapDegrees(yaw - v.getYRot());
            v.setYRot(v.getYRot() + Mth.clamp(d, -3f, 3f));
            on = Math.abs(d) < 4;
        }
        if (!on) return;
        Gunnery.fire(level, v, null, to);
        if (!armour && VehicleSizes.gun(v.model()) != null) Gunnery.fireCoax(level, v, null);
    }

    public static boolean live(UUID division) { return LIVE.containsKey(division); }

    public static int count() { return LIVE.values().stream().mapToInt(List::size).sum(); }

    /** server start/stop: forget the shown vehicles (their records go; the entities discard themselves) */
    public static void clear(MinecraftServer server) {
        LIVE.clear();
        TARGET.clear();
        if (server == null) return;
        WorldSnapshot w = OctoWorldData.get(server).state;
        w.freight.removeIf(f -> f.shown);
        for (Division d : w.divisions) d.deployed = false;            // nothing is unpacked at start
    }
}
