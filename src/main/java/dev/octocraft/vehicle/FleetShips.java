package dev.octocraft.vehicle;

import dev.octocraft.registry.ModEntities;
import dev.octocraft.registry.ModItems;
import dev.octocraft.war.Division;
import dev.octocraft.war.GunItem;
import dev.octocraft.war.SoldierEntity;
import dev.octocraft.war.navy.Fleet;
import dev.octocraft.war.navy.NavalBattle;
import dev.octocraft.war.navy.NavalBattles;
import dev.octocraft.war.navy.NavalOps;
import dev.octocraft.world.Freight;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The ships of the nations' fleets in the world: while a player is near, every ship of a fleet ({@link Fleet}) is
 * there, in the fleet's formation round the leading one ({@link dev.octocraft.war.navy.Formation}; in a naval battle each where the battle has her), with marines and men of
 * the divisions aboard on her deck. Each is sailed by her own crew: she gathers way and loses it slowly, answers her rudder
 * by degrees, slides a little in a turn and follows the wake of the leading ship round a corner, so a fleet bends and
 * closes up instead of moving as one block. Anyone of her nation may take the helm: then the fleet goes where she is sailed,
 * the others following. Harm done to her in the world is harm to the fleet's ship, and a ship sunk is lost for good.
 */
public final class FleetShips {
    private FleetShips() {}

    /** seen from this far off, and gone again beyond the second */
    public static double NEAR = 240, FAR = 290;
    private static final int SINKING_TICKS = 600, MARINES = 6, TROOPS = 12;

    private static final class Hand {
        SoldierEntity man;
        UUID division;                 // a man of a division aboard (null: one of the ship's marines)
        double along, side;
        boolean lost;
    }

    private static final class Ship {
        UUID fleet, freight;
        VehicleEntity v;
        double tx, tz;                 // where she should lie
        float tyaw;
        boolean berthed;
        boolean station;               // she keeps her place in the fleet: {astern, starb} blocks from the leading ship, along her wake
        double astern, starb;
        double way, rate, vx, vz;      // her speed (blocks a tick) and turn (degrees a tick), and how she really moves
        int aground;                   // ticks her bow has had no water before it
        boolean warped;                // ... so she is warped off, straight to her place
        long sunkAt = -1, warned = -10000, nextBerth;
        double fx = Double.NaN, fz;    // the place her berth was looked for
        final List<Hand> hands = new ArrayList<>();
        Set<UUID> aboard = new HashSet<>();
    }

    private static final Map<UUID, Ship> SHIPS = new HashMap<>();
    private static final Map<UUID, UUID> BY_FREIGHT = new HashMap<>();
    /** the ship at the head of each fleet's line: the one last steered by a player */
    private static final Map<UUID, UUID> LEAD = new HashMap<>();
    private static final Map<UUID, Flow> FLOWS = new HashMap<>();

    /**
     * A fleet's way through the water, tick by tick. Its place on the map moves once a second; here it is followed evenly,
     * and the wake it leaves is kept, each point with the way the formation faced there: the ships astern come round the
     * corner where the leading one did. The formation wheels no faster than its wing ships can follow.
     */
    private static final class Flow {
        double x, z, fx, fz, sx, sz, facing, turn, speed, reach = 1, need = 60;
        int leg = 1, legs = 1;
        long changed = -1000;
        final ArrayList<double[]> wake = new ArrayList<>();          // oldest first

        Flow(Fleet f) { put(f); }

        void put(Fleet f) {
            x = fx = f.x;
            z = fz = f.z;
            facing = f.heading;
            turn = speed = 0;
            leg = legs;
            wake.clear();
            wake.add(new double[] {x, z, facing});
        }

        void tick(Fleet f, boolean helmed, long now) {
            if (Math.hypot(f.x - x, f.z - z) > 150) { put(f); return; }          // moved by command
            if (f.x != fx || f.z != fz) {
                sx = x; sz = z;
                fx = f.x; fz = f.z;
                legs = helmed ? 1 : (int) Mth.clamp(now - changed, 1, 20);
                leg = 0;
                changed = now;
            }
            double ox = x, oz = z;
            if (leg < legs) {
                leg++;
                x = sx + (fx - sx) * leg / legs;
                z = sz + (fz - sz) * leg / legs;
            }
            speed += (Math.hypot(x - ox, z - oz) - speed) * 0.1;
            double most = Mth.clamp(Math.toDegrees(Math.max(speed * 0.6, 0.12) / reach), 0.1, 3);
            turn += Mth.clamp(Mth.clamp(Mth.wrapDegrees(f.heading - facing) * 0.06, -most, most) - turn, -most * 0.1, most * 0.1);
            facing = Mth.wrapDegrees(facing + turn);
            double[] last = wake.getLast();
            if (Math.hypot(x - last[0], z - last[1]) > 2) {
                wake.add(new double[] {x, z, facing});
                while (wake.size() > need / 2 + 90) wake.removeFirst();
            }
        }

        boolean moving(long now) { return now - changed < 30; }

        /** {x, z, facing} this far back along the wake; beyond its end straight on astern */
        double[] at(double astern) {
            double px = x, pz = z, face = facing;
            for (int i = wake.size() - 1; i >= 0; i--) {
                double[] q = wake.get(i);
                double d = Math.hypot(q[0] - px, q[1] - pz);
                if (d >= astern && d > 1e-6) {
                    double k = astern / d;
                    return new double[] {px + (q[0] - px) * k, pz + (q[1] - pz) * k, face + Mth.wrapDegrees(q[2] - face) * k};
                }
                astern -= d;
                px = q[0]; pz = q[1]; face = q[2];
            }
            double h = Math.toRadians(face);
            return new double[] {px - Math.cos(h) * astern, pz - Math.sin(h) * astern, face};
        }

        /** the point to steer for, {@code ahead} blocks on from that place: along the wake, then on the way the fleet goes */
        double[] aim(double astern, double starb, double ahead, double heading) {
            if (astern >= ahead) return place(astern - ahead, starb);
            double h = Math.toRadians(facing), g = Math.toRadians(heading), on = ahead - astern;
            return new double[] {x - Math.sin(h) * starb + Math.cos(g) * on, z + Math.cos(h) * starb + Math.sin(g) * on, facing};
        }

        /** {x, z, facing} of a place this far astern and to starboard */
        double[] place(double astern, double starb) {
            // which way is across: the run of the wake from as far behind to as far ahead as she lies out to the side, so
            // that a ship inside a corner comes round it early and her place never runs backwards
            double span = Math.max(8, Math.abs(starb) * 1.1);
            double[] p = at(astern), b = at(astern + span), a = at(Math.max(0, astern - span));
            if (span > astern) {
                double g = Math.toRadians(facing);
                a[0] += Math.cos(g) * (span - astern);
                a[1] += Math.sin(g) * (span - astern);
            }
            if (Math.hypot(a[0] - b[0], a[1] - b[1]) > 1) p[2] = Math.toDegrees(Math.atan2(a[1] - b[1], a[0] - b[0]));
            double h = Math.toRadians(p[2]);
            p[0] -= Math.sin(h) * starb;
            p[1] += Math.cos(h) * starb;
            return p;
        }
    }
    /** ships seen with no hull left: they go down when their fleet drops them */
    private static final Set<UUID> LOST = new HashSet<>();

    public static void init() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> { SHIPS.clear(); BY_FREIGHT.clear(); LEAD.clear(); LOST.clear(); FLOWS.clear(); });
    }

    /** is this the record of a fleet's ship shown in the world? */
    public static boolean owns(UUID freight) { return freight != null && BY_FREIGHT.containsKey(freight); }

    /** the fleet ship in the world, or null (devtest) */
    public static VehicleEntity of(UUID ship) {
        Ship s = SHIPS.get(ship);
        return s == null ? null : s.v;
    }

    /** the men on her deck (devtest) */
    public static List<SoldierEntity> hands(UUID ship) {
        List<SoldierEntity> out = new ArrayList<>();
        Ship s = SHIPS.get(ship);
        if (s != null) for (Hand h : s.hands) if (h.man != null && h.man.isAlive()) out.add(h.man);
        return out;
    }

    private record Found(Fleet f, Fleet.Ship s) {}

    private static Found find(WorldSnapshot w, UUID ship) {
        for (Fleet f : w.fleets) { Fleet.Ship s = f.ship(ship); if (s != null) return new Found(f, s); }
        return null;
    }

    private static NavalBattle.Warship fighting(UUID ship) {
        for (NavalBattle b : NavalBattles.ACTIVE) for (var x : b.ships) if (x.id().equals(ship) && !x.sunk) return x;
        return null;
    }

    private static boolean helmed(VehicleEntity v) { return v != null && v.getControllingPassenger() instanceof Player; }

    // ---------------------------------------------------------------------------------------------- every tick

    private static void tick(MinecraftServer server) {
        WorldSnapshot w = OctoWorldData.get(server).state;
        if (w.fleets.isEmpty() && SHIPS.isEmpty()) return;
        ServerLevel level = server.overworld();
        long now = level.getGameTime();

        if (now % 10 == 3) {                                                   // who should be here
            List<double[]> eyes = new ArrayList<>();
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (p.level() != level) continue;
                eyes.add(new double[] {p.getX(), p.getZ()});
                var eye = dev.octocraft.world.EagleView.centre(p);
                if (eye != null) eyes.add(new double[] {eye.getMiddleBlockX(), eye.getMiddleBlockZ()});
            }
            Set<UUID> afloat = new HashSet<>();
            for (Fleet f : w.fleets) {
                for (Fleet.Ship x : f.ships) afloat.add(x.id);
                fleet(level, w, f, eyes, now);
            }
            for (Iterator<Map.Entry<UUID, Ship>> it = SHIPS.entrySet().iterator(); it.hasNext(); ) {
                var e = it.next();
                Ship s = e.getValue();
                if (s.sunkAt >= 0) {
                    double d = Double.MAX_VALUE;
                    for (double[] p : eyes) if (s.v != null) d = Math.min(d, Math.hypot(p[0] - s.v.getX(), p[1] - s.v.getZ()));
                    if (now - s.sunkAt > SINKING_TICKS || d > FAR) { gone(w, s); it.remove(); }
                } else if (!afloat.contains(e.getKey())) {                     // lost in battle, or laid up in port
                    if (LOST.remove(e.getKey()) && s.v != null && !s.v.isRemoved()) down(level, s, now);
                    else { gone(w, s); it.remove(); }
                }
            }
            LOST.removeIf(id -> !SHIPS.containsKey(id));
            FLOWS.keySet().removeIf(id -> w.fleets.stream().noneMatch(f -> f.id.equals(id)));
        }

        for (Fleet f : w.fleets) {
            Flow q = FLOWS.get(f.id);
            if (q == null) continue;
            Ship first = LEAD.containsKey(f.id) ? SHIPS.get(LEAD.get(f.id)) : null;
            q.tick(f, first != null && helmed(first.v), now);
        }
        for (var e : SHIPS.entrySet()) {
            Ship s = e.getValue();
            if (s.v == null || s.v.isRemoved() || s.sunkAt >= 0) continue;
            Found x = find(w, e.getKey());
            if (x == null) continue;
            if (x.s.hp <= 0) { LOST.add(x.s.id); continue; }
            if (helmed(s.v)) steered(server, w, x, s);
            else if (fighting(x.s.id) != null) follow(level, s, 10);
            else sail(level, s, FLOWS.get(x.f.id), x.f.heading);
            men(s);
            fuel(x, s);
            if (now % 20 == 7) {                                                // her hull, for the helmsman's display
                Freight fr = Convoys.freight(server, s.freight);
                float harm = (float) ((1 - x.s.share()) * VehicleSizes.health(x.s.cls.model));
                if (fr != null && Math.abs(fr.damage.getOrDefault(0, 0f) - harm) > 1) {
                    fr.damage.put(0, harm);
                    if (helmed(s.v)) dev.octocraft.logistics.LogisticsService.changed();
                }
            }
        }
    }

    /** the line of a fleet: which of its ships are near enough to be there, and where each should lie */
    private static void fleet(ServerLevel level, WorldSnapshot w, Fleet f, List<double[]> eyes, long now) {
        double near = Double.MAX_VALUE;
        for (double[] p : eyes) near = Math.min(near, Math.hypot(p[0] - f.x, p[1] - f.z));
        boolean any = false;
        for (Fleet.Ship x : f.ships) any |= SHIPS.containsKey(x.id);
        if (!any && near > NEAR + 40.0 * f.ships.size()) { FLOWS.remove(f.id); return; }
        List<Fleet.Ship> line = new ArrayList<>(f.ships);
        UUID lead = LEAD.get(f.id);
        line.sort(java.util.Comparator.comparingInt(x -> x.id.equals(lead) ? 0 : 1));
        double longest = 0;
        for (Fleet.Ship x : line) longest = Math.max(longest, VehicleSizes.get(x.cls.model).length());
        double cell = longest + 10, reach = 1;
        // at a quay the ships lie as they always did, in line along the shore
        var form = f.status == Fleet.Status.IN_PORT ? dev.octocraft.war.navy.Formation.COLUMN : f.formation;
        double wing = 1;
        for (int i = 0; i < line.size(); i++) {
            double[] at = form.place(i);
            reach = Math.max(reach, Math.hypot(at[0], at[1]) * cell);
            wing = Math.max(wing, Math.abs(at[1]) * cell);
        }
        Flow flow = FLOWS.computeIfAbsent(f.id, k -> new Flow(f));
        if (!any) flow.put(f);
        flow.reach = wing;
        flow.need = Math.max(reach, cell * line.size());
        boolean port = f.status == Fleet.Status.IN_PORT, moving = !port && flow.moving(now);
        double h = Math.toRadians(f.heading), back = 0;
        int rank = 0;
        List<double[]> taken = new ArrayList<>();
        for (Ship o : SHIPS.values()) if (o.v != null && !f.id.equals(o.fleet)) taken.add(new double[] {o.tx, o.tz, o.v.size().length()});
        Fleet.Ship first = line.isEmpty() ? null : line.getFirst();
        for (Fleet.Ship x : line) {
            double len = VehicleSizes.get(x.cls.model).length();
            if (x != first) back += len / 2;
            // her place: at a quay straight along the shore, else along the wake of the leading ship
            double astern = back, starb = 0;
            double[] at = port ? new double[] {f.x - Math.cos(h) * back, f.z - Math.sin(h) * back, f.heading} : flow.place(back, 0);
            back += len / 2 + 10;
            if (form != dev.octocraft.war.navy.Formation.COLUMN && rank > 0) {
                double[] slot = form.place(rank), q = flow.place(slot[0] * cell, slot[1] * cell);
                // a narrow water: she falls in astern until there is room again
                if (!level.hasChunkAt(BlockPos.containing(q[0], 64, q[1])) || floats(level, q[0], q[1], (float) q[2] - 90, VehicleSizes.get(x.cls.model))) {
                    at = q;
                    astern = slot[0] * cell;
                    starb = slot[1] * cell;
                }
            }
            rank++;
            double wx = at[0], wz = at[1];
            float yaw = (float) at[2] - 90;
            NavalBattle.Warship b = fighting(x.id);
            if (b != null) { wx = b.x; wz = b.z; yaw = (float) b.heading - 90; }
            Ship s = SHIPS.get(x.id);
            if (s != null && s.sunkAt >= 0) continue;
            if (s != null && s.v != null && s.v.isRemoved()) { gone(w, s); SHIPS.remove(x.id); s = null; }
            double d = Double.MAX_VALUE;
            double px = s == null || s.v == null ? wx : s.v.getX(), pz = s == null || s.v == null ? wz : s.v.getZ();
            for (double[] p : eyes) d = Math.min(d, Math.hypot(p[0] - px, p[1] - pz));
            // the fleet has sailed on out of everyone's sight, and she has no loaded water to follow it over: she went with it
            if (s != null && Math.hypot(px - wx, pz - wz) > 60) {
                double there = Double.MAX_VALUE;
                for (double[] p : eyes) there = Math.min(there, Math.hypot(p[0] - wx, p[1] - wz));
                if (there > FAR && !helmed(s.v)) d = Double.MAX_VALUE;
            }
            if (d > (s == null ? NEAR : FAR)) {
                if (s != null) { gone(w, s); SHIPS.remove(x.id); }
                continue;
            }
            if (s == null) s = new Ship();
            s.fleet = f.id;
            if (helmed(s.v)) { taken.add(new double[] {s.v.getX(), s.v.getZ(), len}); continue; }
            // under way she keeps her place in the fleet; lying to as well, if she has room there
            boolean keeps = s.v != null && b == null && !port
                    && (moving || free(taken, wx, wz, len) && floats(level, wx, wz, yaw, VehicleSizes.get(x.cls.model)));
            s.station = keeps;
            s.astern = astern;
            s.starb = starb;
            if (keeps) { s.berthed = true; s.fx = Double.NaN; }
            boolean moved = !keeps && (Double.isNaN(s.fx) || Math.hypot(wx - s.fx, wz - s.fz) > 0.5 || !s.berthed);
            if (moved && now >= s.nextBerth) {
                double[] lie = lies(level, s, x, wx, wz, yaw, taken, b != null);
                s.berthed = lie != null;
                if (lie == null) s.nextBerth = now + 60;
                else {
                    s.fx = wx; s.fz = wz;
                    s.tx = lie[0]; s.tz = lie[1]; s.tyaw = (float) lie[2];
                }
            }
            if (s.v == null) {
                if (!s.berthed || !spawn(level, f, x, s)) continue;
                if (moving) s.way = flow.speed;
                SHIPS.put(x.id, s);
            }
            taken.add(new double[] {s.tx, s.tz, len});
            crew(level, w, f, x, s);
        }
    }

    // ---------------------------------------------------------------------------------------------- where she lies

    /** her whole hull over deep water, turned this way */
    private static boolean floats(ServerLevel level, double x, double z, float yaw, VehicleSizes.Size sz) {
        double r = Math.toRadians(yaw), fx = -Math.sin(r), fz = Math.cos(r), hl = sz.length() / 2, hw = Math.min(sz.width() / 2, 6);
        for (double a : new double[] {0, 1, -1, 0.5, -0.5})
            for (double b : new double[] {0, 1, -1}) {
                int bx = Mth.floor(x + fx * hl * a - fz * hw * b), bz = Mth.floor(z + fz * hl * a + fx * hw * b);
                if (!level.hasChunkAt(new BlockPos(bx, 64, bz))) return false;
                if (dev.octocraft.logistics.Harbour.water(level, bx, bz) == Integer.MIN_VALUE) return false;
            }
        return true;
    }

    /** {x, z, yaw} at (x, z) or the nearest stretch of water she fits in, or null */
    private static double[] lies(ServerLevel level, Ship s, Fleet.Ship x, double wx, double wz, float yaw, List<double[]> taken, boolean battle) {
        VehicleSizes.Size sz = VehicleSizes.get(x.cls.model);
        if (s.v != null && Math.hypot(s.v.getX() - wx, s.v.getZ() - wz) < 3) return new double[] {s.v.getX(), s.v.getZ(), s.v.getYRot()};
        if ((battle || free(taken, wx, wz, sz.length())) && floats(level, wx, wz, yaw, sz)) return new double[] {wx, wz, yaw};
        for (int r = 6; r <= 180; r += 6) {
            int n = Math.max(8, (int) (Math.PI * 2 * r / 8));
            for (int k = 0; k < n; k++) {
                double a = Math.PI * 2 * k / n, cx = wx + Math.cos(a) * r, cz = wz + Math.sin(a) * r;
                BlockPos c = BlockPos.containing(cx, 64, cz);
                if (!level.hasChunkAt(c) || dev.octocraft.logistics.Harbour.water(level, c.getX(), c.getZ()) == Integer.MIN_VALUE) continue;
                if (!free(taken, cx, cz, sz.length())) continue;
                for (int t = 0; t < 4; t++) if (floats(level, cx, cz, yaw + t * 45, sz)) return new double[] {cx, cz, yaw + t * 45};
            }
        }
        return null;
    }

    private static boolean free(List<double[]> taken, double x, double z, double len) {
        for (double[] t : taken) if (Math.hypot(t[0] - x, t[1] - z) < (t[2] + len) / 2 + 2) return false;
        return true;
    }

    /** gathers and loses way, in blocks a tick a tick */
    private static final double GATHER = 0.018, LOSE = 0.025;

    /**
     * Under her own crew. She steers for a point ahead of her place in the fleet and trims her speed to come up with it
     * or drop back; her rudder, her way and her slide through the water all change by degrees. Lying to, the last few
     * blocks are made by boats and warps.
     */
    private static void sail(ServerLevel level, Ship s, Flow flow, double heading) {
        VehicleEntity v = s.v;
        double slot = 0;
        if (s.station && flow != null) {
            double[] p = flow.place(s.astern, s.starb);
            s.tx = p[0]; s.tz = p[1];
            s.tyaw = (float) p[2] - 90;
            slot = flow.speed < 0.02 ? 0 : flow.speed;
        }
        double len = v.size().length(), dx = s.tx - v.getX(), dz = s.tz - v.getZ(), d = Math.hypot(dx, dz);
        if (d > 160) {                                                          // the fleet was moved by command
            v.moveTo(s.tx, v.getY(), s.tz, s.tyaw, 0);
            s.way = slot; s.rate = s.vx = s.vz = 0;
            s.warped = false;
            return;
        }
        if (s.warped) {
            follow(level, s, 30);
            if (d < 4) { s.warped = false; s.aground = 0; s.way = Math.hypot(s.vx, s.vz); }
            return;
        }
        double[] f = v.forward();
        double along = dx * f[0] + dz * f[1];
        if (slot == 0 && (d < Math.max(10, len * 0.6) || d < len * 3 && along < d * 0.35)) {   // near it, or it lies astern: no circling round for it
            s.way = Math.max(0, s.way - LOSE);
            follow(level, s, 60);
            return;
        }
        double tr = Math.toRadians(s.tyaw), hx = -Math.sin(tr), hz = Math.cos(tr);          // the way the fleet goes there
        double ahead = slot == 0 ? 0 : Math.max(16, len * 0.8), slow = 1;
        double[] aim = slot == 0 ? new double[] {s.tx, s.tz} : flow.aim(s.astern, s.starb, ahead, heading);
        double ax = aim[0], az = aim[1], px = 0, pz = 0;
        // clear of the others: bear away from one too near, and don't run up on one ahead
        for (Ship o : SHIPS.values()) {
            if (o == s || o.v == null || o.v.isRemoved() || o.sunkAt >= 0) continue;
            double ox = v.getX() - o.v.getX(), oz = v.getZ() - o.v.getZ(), od = Math.hypot(ox, oz), both = len + o.v.size().length(), room = Math.min(both * 0.68, both / 2 + 9);       // (in formation they lie half of both and 10 apart)
            if (od > room || od < 1e-3) continue;
            // the one further back in the fleet gives way: early, and losing way; the other holds on
            boolean yields = !s.fleet.equals(o.fleet) || s.astern > o.astern + 1 || s.astern > o.astern - 1 && s.starb > o.starb;
            double near = (room - od) / room, k = (room - od) * (yields ? 2.6 : 0.7) / od;
            px += ox * k; pz += oz * k;
            if (yields && -(ox * f[0] + oz * f[1]) > -od * 0.2) slow = Math.min(slow, Math.max(0.1, 0.9 - near * 1.8));
        }
        double want;
        if (slot > 0) {                                                                      // under way: the fleet's course there, edging over to her place; never back for it
            double across = -hz * (dx + px) + hx * (dz + pz);                                // + = it lies to starboard
            want = aim[2] - 90 + Mth.clamp(across * 1.8, -40, 40);
        } else want = Math.toDegrees(Math.atan2(-(ax + px - v.getX()), az + pz - v.getZ()));
        double off = Mth.wrapDegrees(want - v.getYRot());
        double most = Mth.clamp(38 / len, 0.4, 1.4) * Mth.clamp(s.way / 0.15, 0.5, 1);
        s.rate += Mth.clamp(Mth.clamp(off * 0.05, -most, most) - s.rate, -most * 0.06, most * 0.06);
        double speed = slot > 0 ? Mth.clamp(slot + along * 0.02, slot * 0.1, Math.max(slot * 1.6, 0.35)) : Math.min(0.8, Math.sqrt(2 * LOSE * 0.6 * d));
        speed *= slow * Math.max(0.4, Math.cos(Math.toRadians(Math.min(90, Math.abs(off)))));
        s.way += Mth.clamp(speed - s.way, -LOSE, GATHER);
        float yaw = v.getYRot() + (float) s.rate;
        double r = Math.toRadians(yaw), nx = -Math.sin(r), nz = Math.cos(r);
        s.vx += (nx * s.way - s.vx) * 0.12;                                                  // she slides a little before she goes the new way
        s.vz += (nz * s.way - s.vz) * 0.12;
        double x = v.getX() + s.vx, z = v.getZ() + s.vz;
        BlockPos bow = BlockPos.containing(x + nx * (len / 2 + 3), 64, z + nz * (len / 2 + 3));
        if (!level.hasChunkAt(BlockPos.containing(x, 64, z))) return;
        if (level.hasChunkAt(bow) && dev.octocraft.logistics.Harbour.water(level, bow.getX(), bow.getZ()) == Integer.MIN_VALUE) {
            s.way *= 0.9;                                                                    // shoal ahead
            s.vx *= 0.9; s.vz *= 0.9;
            if (++s.aground > 30) s.warped = true;
        } else if (s.aground > 0) s.aground--;
        v.setYRot(yaw);
        v.setXRot(0);
        v.setPos(x, Convoys.afloat(level, x, z), z);
    }

    /** eased straight to where she should lie, in about this many ticks: a battle's ships (the battle sails them), and warping in */
    private static void follow(ServerLevel level, Ship s, int ticks) {
        VehicleEntity v = s.v;
        double dx = s.tx - v.getX(), dz = s.tz - v.getZ(), d = Math.hypot(dx, dz), turn = Mth.wrapDegrees(s.tyaw - v.getYRot());
        if (d < 0.02 && Math.abs(turn) < 0.1 && Math.hypot(s.vx, s.vz) < 0.01) { s.vx = s.vz = s.rate = 0; return; }
        if (d > 160) { v.moveTo(s.tx, v.getY(), s.tz, s.tyaw, 0); s.vx = s.vz = s.rate = 0; return; }
        double top = ticks <= 10 ? 2.5 : 0.6, k = Math.min(1.0 / ticks, d < 1e-6 ? 1 : top / d), ease = Math.min(0.25, 4.0 / ticks);
        s.vx += (dx * k - s.vx) * ease;
        s.vz += (dz * k - s.vz) * ease;
        double most = ticks <= 10 ? 2 : 0.6;
        s.rate += (Mth.clamp(turn * Math.min(0.2, 2.0 / ticks), -most, most) - s.rate) * ease;
        double x = v.getX() + s.vx, z = v.getZ() + s.vz;
        if (!level.hasChunkAt(BlockPos.containing(x, 64, z))) return;
        v.setYRot(v.getYRot() + (float) s.rate);
        v.setXRot(0);
        v.setPos(x, Convoys.afloat(level, x, z), z);
    }

    /** a player at the helm: the fleet is where she is, and the rest keep formation on her */
    private static void steered(MinecraftServer server, WorldSnapshot w, Found x, Ship s) {
        Fleet f = x.f;
        VehicleEntity v = s.v;
        LEAD.put(f.id, x.s.id);
        float heading = Mth.wrapDegrees(v.getYRot() + 90);
        NavalBattle.Warship b = fighting(x.s.id);
        if (b != null) { b.x = v.getX(); b.z = v.getZ(); b.heading = heading; }
        else { f.x = v.getX(); f.z = v.getZ(); f.heading = heading; }
        f.mission = Fleet.Mission.HOLD;
        f.points.clear();
        f.leg = 0;
        f.resume = null;
        s.tx = v.getX(); s.tz = v.getZ(); s.tyaw = v.getYRot();
        s.fx = f.x; s.fz = f.z;
        s.berthed = true;
        Vec3 m = v.motion == null ? Vec3.ZERO : v.motion;                       // what way she has when the helm is let go
        s.vx = m.x; s.vz = m.z; s.way = Math.min(1, Math.hypot(m.x, m.z)); s.rate = 0;
        if (server.overworld().getGameTime() % 100 == 0) OctoWorldData.get(server).setDirty();
    }

    /** her bunkers and the fleet's books: the same coal */
    private static void fuel(Found x, Ship s) {
        Supply.Tank t = Supply.tank(x.s.cls.model);
        Freight fr = t == null ? null : Convoys.freight(s.v.getServer(), s.freight);
        if (fr == null || x.s.cls.bunker() <= 0) return;
        if (helmed(s.v)) x.s.coal = fr.fuel / t.cans() * x.s.cls.bunker();
        else fr.fuel = Math.min(1, x.s.coal / x.s.cls.bunker()) * t.cans();
    }

    // ---------------------------------------------------------------------------------------------- there and gone

    private static boolean spawn(ServerLevel level, Fleet f, Fleet.Ship x, Ship s) {
        if (!VehicleSizes.has(x.cls.model)) return false;
        Supply.Tank t = Supply.tank(x.cls.model);
        UUID home = f.home == null ? f.id : f.home;
        VehicleEntity v = Convoys.spawnUnit(level, f.nation, home, x.cls.model, s.tx, s.tz, s.tyaw,
                new java.util.LinkedHashMap<>(Gunnery.issue(x.cls.model)), t == null ? -1 : t.cans() * x.coalShare());
        if (v == null) return false;
        v.setPos(s.tx, Convoys.afloat(level, s.tx, s.tz), s.tz);
        v.setCustomName(Component.literal(x.name));
        v.setCustomNameVisible(true);
        s.v = v;
        s.freight = v.freightId();
        BY_FREIGHT.put(s.freight, x.id);
        Freight fr = Convoys.freight(level.getServer(), s.freight);
        if (fr != null) fr.shown = true;
        return true;
    }

    /** out of sight: she and her people are only on the map again */
    private static void gone(WorldSnapshot w, Ship s) {
        for (Hand h : s.hands) if (h.man != null) h.man.discard();
        s.hands.clear();
        if (s.v != null && !s.v.isRemoved()) Convoys.remove(s.v);
        BY_FREIGHT.remove(s.freight);
        w.freight.removeIf(fr -> fr.id.equals(s.freight));
        s.v = null;
        dev.octocraft.logistics.LogisticsService.changed();
    }

    /** marines, and men of the divisions embarked, spread along her rails */
    private static void crew(ServerLevel level, WorldSnapshot w, Fleet f, Fleet.Ship x, Ship s) {
        Set<UUID> want = new HashSet<>(f.embarked);
        if (!s.hands.isEmpty() && want.equals(s.aboard)) return;
        for (Hand h : s.hands) if (h.man != null) h.man.discard();
        s.hands.clear();
        s.aboard = want;
        Nation n = w.nations.get(f.nation);
        String culture = n == null ? "german" : n.culture;
        List<UUID> men = new ArrayList<>();
        for (int i = 0; i < Math.max(2, (int) Math.round(MARINES * x.crew)); i++) men.add(null);
        int carriers = 0;
        for (Fleet.Ship o : f.ships) if (o.cls.carries > 0) carriers++;
        if (x.cls.carries > 0 && carriers > 0)
            for (UUID d : f.embarked) for (int i = 0; i < Math.max(2, TROOPS / carriers); i++) men.add(d);
        for (int i = 0; i < men.size(); i++) {
            Hand h = new Hand();
            h.division = men.get(i);
            h.along = s.v.size().length() * (-0.32 + 0.64 * i / Math.max(1, men.size() - 1));
            h.side = Math.max(0.3, half(s.v, h.along) - 0.7) * (i % 2 == 0 ? 1 : -1);
            SoldierEntity m = ModEntities.SOLDIER.get().create(level);
            if (m == null) continue;
            Vec3 at = place(s.v, h);
            m.garrison(f.nation, x.id + ":deck:" + i, at, s.v.getYRot() + (h.side > 0 ? 90 : -90), culture, GunItem.Spec.RIFLE,
                    new ItemStack(ModItems.RIFLE.get()));
            m.garrisonXp = 0.35;
            m.setDress(i == 0 ? "officer" : "");
            m.moveTo(at.x, at.y, at.z, s.v.getYRot(), 0);
            level.addFreshEntity(m);
            h.man = m;
            s.hands.add(h);
        }
    }

    private static int station(VehicleEntity v, double along, int n) { return Mth.clamp((int) ((along / v.size().length() + 0.5) * n), 0, n - 1); }

    private static double half(VehicleEntity v, double along) {
        float[][] deck = VehicleSizes.deck(v.model());
        return deck == null ? v.size().width() / 2 : deck[station(v, along, deck.length)][1];
    }

    private static Vec3 place(VehicleEntity v, Hand h) {
        double[] f = v.forward();
        float[][] deck = VehicleSizes.deck(v.model());
        double y = deck == null ? v.deckY(h.along) : v.getY() + deck[station(v, h.along, deck.length)][0];
        return new Vec3(v.getX() + f[0] * h.along - f[1] * h.side, y + 0.02, v.getZ() + f[1] * h.along + f[0] * h.side);
    }

    private static void men(Ship s) {
        for (Hand h : s.hands)
            if (h.man != null && h.man.isAlive()) h.man.post(place(s.v, h), s.v.getYRot() + (h.side > 0 ? 90 : -90));
    }

    /** a man on a deck killed: one of the ship's company, or of the division she carries */
    public static void fallen(ServerLevel level, String key) {
        UUID ship;
        try { ship = UUID.fromString(key.substring(0, 36)); } catch (RuntimeException e) { return; }
        WorldSnapshot w = OctoWorldData.get(level.getServer()).state;
        Ship s = SHIPS.get(ship);
        Found x = find(w, ship);
        if (s == null || x == null || s.sunkAt >= 0) return;
        for (Hand h : s.hands) {
            if (h.lost || h.man == null || !key.equals(h.man.garrisonKey())) continue;
            h.lost = true;
            if (h.division == null) x.s.crew = Math.max(0.1, x.s.crew - 0.04);
            else for (Division d : w.divisions) if (d.id.equals(h.division)) d.men = Math.max(1, d.men - 2);
        }
        OctoWorldData.get(level.getServer()).setDirty();
    }

    // ---------------------------------------------------------------------------------------------- harm

    /** a hit on her hull: the fleet's ship takes it */
    static boolean hurt(ServerLevel level, VehicleEntity v, DamageSource source, float amount) {
        MinecraftServer server = level.getServer();
        WorldSnapshot w = OctoWorldData.get(server).state;
        UUID id = BY_FREIGHT.get(v.freight);
        Ship s = SHIPS.get(id);
        Found x = find(w, id);
        if (s == null || x == null || s.sunkAt >= 0 || x.s.hp <= 0) return false;
        x.s.hp -= amount / VehicleSizes.health(v.model()) * x.s.cls.hp;
        long now = level.getGameTime();
        if (Convoys.attack(source) && now - s.warned > 600) {
            s.warned = now;
            Entity by = source.getEntity();
            tell(server, w, x.f.nation, "§c" + x.s.name + " (" + x.f.name + ") is under attack" + (by == null ? "" : " by " + by.getName().getString())
                    + " near " + (int) v.getX() + ", " + (int) v.getZ() + "!");
        }
        OctoWorldData.get(server).setDirty();
        if (x.s.hp > 0) return true;
        x.s.hp = 0;
        if (fighting(id) != null) { LOST.add(id); return true; }                // the battle reports her loss
        x.f.ships.remove(x.s);
        tell(server, w, x.f.nation, "§c" + x.s.name + " (" + x.s.cls.title() + ") of " + x.f.name + " was sunk near " + (int) v.getX() + ", " + (int) v.getZ() + ".");
        NavalOps.flagshipLost(server, w, x.f, x.s, now);
        if (x.f.ships.isEmpty()) {                                              // the divisions aboard go down with the last of them
            for (UUID d : x.f.embarked) w.divisions.removeIf(q -> q.id.equals(d));
            if (!x.f.embarked.isEmpty()) tell(server, w, x.f.nation, "§4The troops aboard " + x.f.name + " were lost with her.");
            x.f.embarked.clear();
        }
        down(level, s, now);
        return true;
    }

    private static void down(ServerLevel level, Ship s, long now) {
        s.sunkAt = now;
        for (Hand h : s.hands) if (h.man != null) h.man.discard();
        s.hands.clear();
        for (Entity p : new ArrayList<>(s.v.getPassengers())) p.stopRiding();
        s.v.markDestroyed(now);
        s.v.setWrecked(true);
        Wrecks.destroyed(level, s.v);
    }

    private static void tell(MinecraftServer server, WorldSnapshot w, UUID nation, String msg) {
        Nation n = w.nations.get(nation);
        if (n == null) return;
        for (UUID m : n.members) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p != null) p.sendSystemMessage(Component.literal(msg));
        }
    }

    // ---------------------------------------------------------------------------------------------- a player aboard

    /** right click: take the helm (her nation's people), or come aboard as a passenger if it is taken; sneaking: a passenger; allies: passengers */
    static InteractionResult interact(ServerLevel level, VehicleEntity v, Player player) {
        WorldSnapshot w = OctoWorldData.get(level.getServer()).state;
        UUID id = BY_FREIGHT.get(v.freight);
        Ship s = SHIPS.get(id);
        Found x = find(w, id);
        if (s == null || x == null || s.sunkAt >= 0) { say(player, "She's going down."); return InteractionResult.CONSUME; }
        Nation mine = w.nationOf(player.getUUID()), owner = w.nations.get(x.f.nation);
        boolean ours = mine != null && mine.id.equals(x.f.nation);
        Freight fr = Convoys.freight(level.getServer(), s.freight);
        boolean guest = ours || fr != null && Convoys.mayRide(w, fr, mine, player);
        boolean free = v.getControllingPassenger() == null;
        if (!guest || player.getVehicle() == v) {
            say(player, about(x, owner, false) + (guest ? "" : ". Only her own nation and its allies come aboard."));
            return InteractionResult.CONSUME;
        }
        if (player.isShiftKeyDown() || !ours || !free) {                        // a passenger: she goes where her fleet goes, or her helmsman
            if (!v.ride(player)) { say(player, "No room aboard."); return InteractionResult.CONSUME; }
            player.sendSystemMessage(Component.literal("Aboard " + about(x, ours ? null : owner, ours) + ", as a passenger. Sneak to get off."));
            return InteractionResult.CONSUME;
        }
        if (v.board(player)) {
            LEAD.put(x.f.id, id);
            player.sendSystemMessage(Component.literal("At the helm of " + x.s.name + ": W/S sail, A/D steer, sneak to leave. (Sneak + right-click a ship to ride as a passenger.)"));
        }
        return InteractionResult.CONSUME;
    }

    private static String about(Found x, Nation owner, boolean ours) {
        return x.s.name + ", " + x.s.cls.title() + " of " + x.f.name + (owner == null ? "" : " (" + owner.name + ")") + ": hull " + Math.round(x.s.share() * 100) + "%"
                + (ours && x.s.cls.bunker() > 0 ? ", coal " + Math.round(x.s.coalShare() * 100) + "%" : "");
    }

    private static void say(Player p, String msg) { p.displayClientMessage(Component.literal(msg), true); }
}
