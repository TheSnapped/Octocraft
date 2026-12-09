package dev.octocraft.war.air;

import dev.octocraft.Octocraft;
import dev.octocraft.logistics.LogisticsService;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownState;
import dev.octocraft.war.ArmyService;
import dev.octocraft.war.Division;
import dev.octocraft.war.Field;
import dev.octocraft.war.Order;
import dev.octocraft.war.UnitType;
import dev.octocraft.war.navy.Fleet;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Relation;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Air wings (HOI-style, physical): planes built at an aircraft factory are formed into wings at an airfield town and
 * given a mission over an area on the commander's map. A wing flies real sorties: it takes off (fuel and bombs come
 * out of its airfield town's stock, one load a plane), flies to the area at its cruise speed, works there for a
 * while, flies home and rearms. Over the area it does its mission each second: dogfights with hostile wings that are
 * airborne near it (air attack against air defence and agility), close air support against enemy divisions in
 * battle (shot at by their anti-aircraft), strategic bombing of the nearest enemy town's factories and stock,
 * strikes on enemy fleets (shot at by the ships' AA), and recon, which lets the nation see the enemy divisions and
 * fleets (and submarines) in the area. Planes lost are gone; the wing goes on with the rest.
 */
public final class AirWar {
    private AirWar() {}

    /** seconds a wing works over its area per sortie, and spends rearming at its airfield */
    public static int LOITER = 60, REARM = 30;
    /** blocks: hostile airborne wings nearer than this fight */
    public static double DOGFIGHT = 200;
    /** the largest wing */
    public static int MAX_PLANES = 24;

    private static final Random RND = new Random();

    public enum Op { CREATE, MISSION, RENAME, DISBAND, MERGE, SPLIT, AIRDROP }

    /** men one transport plane carries (a C-47 took 28 paratroopers, a Ju 52 about 18) */
    public static int MEN_PER_PLANE = 20;
    /** blocks: an airborne division must stand this near its transports' airfield to board */
    public static double BOARD_RANGE = 300;
    /** blocks: how widely a drop scatters (more when enemy fighters or flak are about) */
    public static double DROP_SCATTER = 60;
    /** share of its organisation a division has just after landing by parachute */
    public static double DROP_ORG = 0.5;

    /** this second's recon: nation -> the divisions and fleets its planes see */
    private static final Map<UUID, Set<UUID>> SEEN = new HashMap<>();

    public static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        long now = level.getGameTime();
        if (now % 20 != 0) return;
        WorldSnapshot w = OctoWorldData.get(server).state;
        SEEN.clear();
        wasAfloat = afloat;                                     // last second's carriers: one gone since went down
        afloat = new HashSet<>();
        for (Fleet f : w.fleets) if (f.count(dev.octocraft.war.navy.ShipClass.CARRIER) > 0) afloat.add(f.id);
        if (w.wings.isEmpty()) return;
        List<Wing> order = new ArrayList<>(w.wings);
        order.sort(java.util.Comparator.comparingInt(x -> x.priority));    // high priority fuels and takes off first
        for (Wing wg : order) {
            if (wg.planes <= 0) {
                tell(server, w, wg.nation, wg.name + " has lost all its aircraft.");
                lostAboard(server, w, wg);
                w.wings.remove(wg);
                continue;
            }
            fly(server, w, wg, now);
        }
        dogfights(server, w);
        for (Wing wg : w.wings) if (wg.status == Wing.Status.ON_STATION && wg.planes > 0) work(server, level, w, wg, now);
        for (Wing wg : new ArrayList<>(w.wings)) losses(server, w, wg);
        OctoWorldData.get(server).setDirty();
    }

    // ---------------------------------------------------------------------------------------------- sorties

    /** the fleets with a carrier this second and the last (a wing's base that was one and is gone was sunk) */
    private static Set<UUID> afloat = new HashSet<>(), wasAfloat = new HashSet<>();

    /** the carrier fleet with this id (a wing's base may be one), or null */
    public static dev.octocraft.war.navy.Fleet carrier(MinecraftServer server, UUID id) {
        if (id == null) return null;
        for (var f : OctoWorldData.get(server).state.fleets)
            if (f.id.equals(id)) return f.count(dev.octocraft.war.navy.ShipClass.CARRIER) > 0 ? f : null;
        return null;
    }

    /** a base's position: a town's airfield, a remote airfield out in the country, or a carrier wherever she is */
    static double[] airfield(MinecraftServer server, UUID town) {
        if (town == null) return null;
        var cv = carrier(server, town);
        if (cv != null) return new double[] {cv.x, cv.z};
        var t = OctoWorld.get(server).town(town);
        if (t.isEmpty()) {
            var r = dev.octocraft.logistics.Sites.find(server, town);
            return r == null || !r.airfield() ? null : new double[] {r.door().getX() + 0.5, r.door().getZ() + 0.5};
        }
        BlockPos p = LogisticsService.terminal(TownData.get(server).state(town), Octocraft.id("airfield"));
        if (p == null) return null;
        return new double[] {p.getX() + 0.5, p.getZ() + 0.5};
    }

    private static void fly(MinecraftServer server, WorldSnapshot w, Wing wg, long now) {
        double[] home = airfield(server, wg.base);
        if (home == null) {                                     // the airfield is gone: to the nearest other one
            if (!wg.airborne() && wasAfloat.contains(wg.base) && !afloat.contains(wg.base)) {   // parked aboard a carrier that sank
                tell(server, w, wg.nation, wg.name + " went down with its carrier.");
                wg.planes = 0;
                return;
            }
            UUID other = nearestAirfield(server, wg.nation, wg.x, wg.z, null);
            double[] to = other == null ? null : airfield(server, other);
            // in the air: only an airfield within its fuel's reach will do
            if (to == null || wg.airborne() && Math.hypot(to[0] - wg.x, to[1] - wg.z) > wg.cls.range) {
                if (wg.airborne()) {
                    tell(server, w, wg.nation, wg.name + " had no airfield within reach to land at and was lost.");
                    wg.planes = 0;
                }
                return;
            }
            if (wg.airborne()) {                                // breaks off and lands there
                wg.mission = Wing.Mission.STANDBY;
                wg.status = Wing.Status.RETURNING;
                tell(server, w, wg.nation, wg.name + " has lost its base and is making for "
                    + (carrier(server, other) != null ? "the carrier fleet " + carrier(server, other).name
                    : OctoWorld.get(server).town(other).map(TownRecord::name).orElse("the nearest airfield")) + ".");
            }
            wg.base = other;
            home = to;
            if (wg.status == Wing.Status.GROUNDED || wg.status == Wing.Status.REARMING) { wg.x = home[0]; wg.z = home[1]; }
        }
        switch (wg.status) {
            case GROUNDED, NO_FUEL, REARMING -> {
                wg.x = home[0];
                wg.z = home[1];
                if (wg.status == Wing.Status.REARMING && now < wg.until) return;
                if (wg.mission == Wing.Mission.STANDBY) {
                    if (!wg.cargo.isEmpty()) unload(server, w, wg, home[0], home[1], false);   // the drop called off: they climb out
                    wg.status = Wing.Status.GROUNDED;
                    return;
                }
                if (wg.mission == Wing.Mission.TRANSFER) { transfer(server, w, wg); return; }
                if (wg.mission == Wing.Mission.AIRDROP && wg.cargo.isEmpty()) { wg.mission = Wing.Mission.STANDBY; return; }
                if (!load(server, wg)) { wg.status = Wing.Status.NO_FUEL; return; }
                wg.status = Wing.Status.EN_ROUTE;
                if (wg.mission == Wing.Mission.AIRDROP) wg.loaded = wg.planes;
            }
            case EN_ROUTE -> {
                if (wg.mission == Wing.Mission.STANDBY) { wg.status = Wing.Status.RETURNING; return; }
                if (step(wg, wg.ax, wg.az, 30)) {
                    if (wg.mission == Wing.Mission.AIRDROP) {             // over the drop zone: out they go
                        drop(server, w, wg);
                        wg.mission = Wing.Mission.STANDBY;
                        wg.status = Wing.Status.RETURNING;
                        return;
                    }
                    wg.status = Wing.Status.ON_STATION;
                    wg.until = now + LOITER * 20L;
                }
            }
            case ON_STATION -> {
                // circle the area
                double a = (now / 20 % 36) * Math.PI / 18, r = Math.min(wg.radius * 0.5, 120);
                wg.x = wg.ax + Math.cos(a) * r;
                wg.z = wg.az + Math.sin(a) * r;
                wg.heading = (float) Math.toDegrees(a);                 // Minecraft yaw of the tangent
                if (now >= wg.until || wg.mission == Wing.Mission.STANDBY) wg.status = Wing.Status.RETURNING;
            }
            case RETURNING -> {
                if (step(wg, home[0], home[1], 20)) {
                    if (!wg.cargo.isEmpty()) unload(server, w, wg, home[0], home[1], true);     // turned back with them aboard
                    wg.status = Wing.Status.REARMING;
                    wg.until = now + REARM * 20L;
                }
            }
            case TAKING_OFF -> wg.status = Wing.Status.EN_ROUTE;
        }
    }

    /** a second's flight toward (tx, tz); true on arrival */
    private static boolean step(Wing wg, double tx, double tz, double stop) {
        double dx = tx - wg.x, dz = tz - wg.z, d = Math.hypot(dx, dz);
        if (d <= stop) return true;
        double s = Math.min(d, wg.cls.speed);
        wg.x += dx / d * s;
        wg.z += dz / d * s;
        wg.heading = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90;   // Minecraft yaw
        return false;
    }

    /** fuel (and bombs) for a sortie of every plane, from the airfield town's stock */
    private static boolean load(MinecraftServer server, Wing wg) {
        wg.bombPower = 1;
        var cv = carrier(server, wg.base);
        if (cv != null) {                                         // from the carrier's own stores
            String bombs = "octocraft:aerial_bombs";
            int needFuel = wg.cls.fuel * wg.planes, needBombs = bombsFor(wg) * wg.planes;
            if (cv.stores.getOrDefault(dev.octocraft.vehicle.Supply.FUEL, 0) < needFuel
                    || needBombs > 0 && cv.stores.getOrDefault(bombs, 0) < needBombs) return false;
            cv.stores.merge(dev.octocraft.vehicle.Supply.FUEL, -needFuel, Integer::sum);
            if (needBombs > 0) cv.stores.merge(bombs, -needBombs, Integer::sum);
            return true;
        }
        if (wg.mission == Wing.Mission.STRATEGIC_BOMBING) {         // bombers load the heaviest bombs the field has
            var far0 = dev.octocraft.logistics.Sites.find(server, wg.base);
            TownState st0 = far0 == null ? TownData.get(server).state(wg.base) : null;
            java.util.function.ToIntFunction<net.minecraft.world.item.Item> count = it -> far0 != null ? dev.octocraft.logistics.Sites.count(far0.b(), it) : st0.count(it);
            var fuel0 = TownState.item(dev.octocraft.vehicle.Supply.FUEL);
            int needFuel0 = wg.cls.fuel * wg.planes;
            Map<dev.octocraft.vehicle.Bombs, Integer> plan = heavyLoad(wg, b -> count.applyAsInt(TownState.item(b.item)));
            if (plan == null || count.applyAsInt(fuel0) < needFuel0) return false;
            if (far0 != null) {
                dev.octocraft.logistics.Sites.take(far0.b(), fuel0, needFuel0);
                plan.forEach((b, n) -> dev.octocraft.logistics.Sites.take(far0.b(), TownState.item(b.item), n));
                dev.octocraft.vehicle.Supply.syncTown(server, far0.town().id(), TownData.get(server).state(far0.town().id()));
            } else {
                st0.take(fuel0, needFuel0);
                plan.forEach((b, n) -> st0.take(TownState.item(b.item), n));
                dev.octocraft.vehicle.Supply.syncTown(server, wg.base, st0);
            }
            double power = 0;
            for (var e : plan.entrySet()) power += e.getValue() * bombEffect(e.getKey());
            wg.bombPower = power / (bombsFor(wg) * wg.planes * bombEffect(dev.octocraft.vehicle.Bombs.KG250));
            return true;
        }
        var fuel = TownState.item(dev.octocraft.vehicle.Supply.FUEL);
        var bombs = dev.octocraft.registry.ModItems.AERIAL_BOMBS.get();
        int needFuel = wg.cls.fuel * wg.planes;
        int needBombs = bombsFor(wg) * wg.planes;
        var far = dev.octocraft.logistics.Sites.find(server, wg.base);
        if (far != null) {                                        // a remote airfield: from what the lorries have brought out
            if (dev.octocraft.logistics.Sites.count(far.b(), fuel) < needFuel
                    || needBombs > 0 && dev.octocraft.logistics.Sites.count(far.b(), bombs) < needBombs) return false;
            dev.octocraft.logistics.Sites.take(far.b(), fuel, needFuel);
            if (needBombs > 0) dev.octocraft.logistics.Sites.take(far.b(), bombs, needBombs);
            dev.octocraft.vehicle.Supply.syncTown(server, far.town().id(), TownData.get(server).state(far.town().id()));
            return true;
        }
        TownState st = TownData.get(server).state(wg.base);
        if (st.count(fuel) < needFuel || needBombs > 0 && st.count(bombs) < needBombs) return false;
        st.take(fuel, needFuel);
        if (needBombs > 0) st.take(bombs, needBombs);
        dev.octocraft.vehicle.Supply.syncTown(server, wg.base, st);
        return true;
    }

    /** a bomb's effect on buildings: rises a little faster than its weight (a big bomb brings down what small ones only damage) */
    static double bombEffect(dev.octocraft.vehicle.Bombs b) { return Math.pow(b.kg, 1.15); }

    /**
     * every plane's bomb load for a raid, heaviest bombs first, filling the weight its 250 kg load stands for; null when
     * the stock can't fill every plane
     */
    static Map<dev.octocraft.vehicle.Bombs, Integer> heavyLoad(Wing wg, java.util.function.ToIntFunction<dev.octocraft.vehicle.Bombs> have) {
        int weight = bombsFor(wg) * 250;
        Map<dev.octocraft.vehicle.Bombs, Integer> plan = new java.util.LinkedHashMap<>();
        dev.octocraft.vehicle.Bombs[] order = dev.octocraft.vehicle.Bombs.values().clone();
        java.util.Arrays.sort(order, (a, b) -> b.kg - a.kg);
        int left = weight;
        for (dev.octocraft.vehicle.Bombs b : order) {
            int per = left / b.kg;
            if (b == dev.octocraft.vehicle.Bombs.KG250) per = (left + b.kg - 1) / b.kg;      // the last gap is filled with 250s
            per = Math.min(per, have.applyAsInt(b) / Math.max(1, wg.planes));
            if (per <= 0) continue;
            plan.put(b, per * wg.planes);
            left -= per * b.kg;
        }
        return left > 0 && weight > 0 ? null : plan;
    }

    /** bombs a plane carries on this mission (fighters and recon none; dogfights need none) */
    static int bombsFor(Wing wg) {
        return switch (wg.mission) {
            case CLOSE_AIR_SUPPORT, STRATEGIC_BOMBING, NAVAL_STRIKE -> wg.cls.bombs;
            default -> 0;
        };
    }

    private static void transfer(MinecraftServer server, WorldSnapshot w, Wing wg) {
        UUID to = wg.transferTo != null ? wg.transferTo : nearestAirfield(server, wg.nation, wg.ax, wg.az, wg.base);
        double[] dest = airfield(server, to);
        if (dest == null) {
            wg.mission = Wing.Mission.STANDBY;
            tell(server, w, wg.nation, wg.name + ": no airfield of ours there to move to.");
            return;
        }
        if (Math.hypot(dest[0] - wg.x, dest[1] - wg.z) > wg.cls.range * 2) {
            wg.mission = Wing.Mission.STANDBY;
            tell(server, w, wg.nation, wg.name + ": that airfield is beyond its ferry range.");
            return;
        }
        var cv = carrier(server, to);
        if (cv != null) {
            int aboard = 0;
            for (Wing o : w.wings) if (o != wg && to.equals(o.base)) aboard += o.planes;
            int room = dev.octocraft.war.navy.Fleets.CARRIER_PLANES * cv.count(dev.octocraft.war.navy.ShipClass.CARRIER) - aboard;
            if (wg.planes > room) {
                wg.mission = Wing.Mission.STANDBY;
                tell(server, w, wg.nation, wg.name + ": " + cv.name + " has room for only " + Math.max(0, room) + " more planes.");
                return;
            }
            if (wg.cls == AirClass.BOMBER) {
                wg.mission = Wing.Mission.STANDBY;
                tell(server, w, wg.nation, wg.name + ": heavy bombers can't fly from a carrier.");
                return;
            }
        }
        wg.base = to;
        wg.transferTo = null;
        wg.mission = Wing.Mission.STANDBY;
        wg.status = Wing.Status.RETURNING;                    // flies to the new base and lands there
        var far = dev.octocraft.logistics.Sites.find(server, to);
        tell(server, w, wg.nation, wg.name + " is moving to " + (cv != null ? "the carrier fleet " + cv.name : far != null ? "the " + far.title()
                : OctoWorld.get(server).town(to).map(TownRecord::name).orElse("its new airfield")) + ".");
    }

    static UUID nearestAirfield(MinecraftServer server, UUID nation, double x, double z, UUID except) {
        UUID best = null;
        double bd = Double.MAX_VALUE;
        for (TownRecord t : new ArrayList<>(OctoWorld.get(server).towns())) {
            if (!nation.equals(t.nation()) || t.id().equals(except)) continue;
            double[] a = airfield(server, t.id());
            if (a == null) continue;
            double d = Math.hypot(a[0] - x, a[1] - z);
            if (d < bd) { bd = d; best = t.id(); }
        }
        for (var r : dev.octocraft.logistics.Sites.remotes(server, nation)) {   // our airfields out in the country
            if (!r.airfield() || r.key().equals(except)) continue;
            double d = Math.hypot(r.door().getX() - x, r.door().getZ() - z);
            if (d < bd) { bd = d; best = r.key(); }
        }
        for (var f : OctoWorldData.get(server).state.fleets) {      // and our carriers at sea
            if (!nation.equals(f.nation) || f.id.equals(except) || f.count(dev.octocraft.war.navy.ShipClass.CARRIER) == 0) continue;
            double d = Math.hypot(f.x - x, f.z - z);
            if (d < bd) { bd = d; best = f.id; }
        }
        return best;
    }

    // ---------------------------------------------------------------------------------------------- combat

    private static void dogfights(MinecraftServer server, WorldSnapshot w) {
        List<Wing> all = w.wings;
        Map<Wing, Double> dmg = new HashMap<>();
        for (Wing a : all) {
            if (!a.airborne() || a.cls.airAttack <= 0) continue;
            Wing target = null;
            double best = Double.MAX_VALUE;
            for (Wing b : all) {
                if (!b.airborne() || w.relation(a.nation, b.nation) != Relation.WAR) continue;
                double d = Math.hypot(a.x - b.x, a.z - b.z);
                if (d > DOGFIGHT) continue;
                // interceptors go for bombers and attack aircraft first; fighters on superiority take what's there
                if (a.mission == Wing.Mission.INTERCEPT && (b.cls == AirClass.BOMBER || b.cls == AirClass.CAS || b.cls == AirClass.TRANSPORT)) d -= 1000;
                if (b.cls == AirClass.TRANSPORT && !b.cargo.isEmpty()) d -= 300;          // a stream of loaded transports draws every fighter
                if (b.cls == AirClass.FIGHTER && a.mission == Wing.Mission.AIR_SUPERIORITY) d -= 500;
                if (d < best) { best = d; target = b; }
            }
            if (target == null) continue;
            // both sides' aircraft are up near a player and fighting for real: the shots there decide it
            if (Pilots.engaged(a.id, server.overworld().getGameTime()) && Pilots.engaged(target.id, server.overworld().getGameTime())) continue;
            // fighters only fight when their mission is to, or they're jumped; others just defend themselves
            boolean hunts = a.mission == Wing.Mission.AIR_SUPERIORITY || a.mission == Wing.Mission.INTERCEPT;
            if (!hunts && a.cls != AirClass.FIGHTER) continue;
            double shots = a.planes * a.cls.airAttack * (0.6 + 0.8 * RND.nextDouble());
            double def = target.cls.airDefence + target.cls.agility * 0.8;
            double agilityEdge = Math.max(0.5, Math.min(1.6, 1 + (a.cls.agility - target.cls.agility) * 0.05));
            dmg.merge(target, shots * agilityEdge / (def * 25), Double::sum);
            // return fire from the target's defensive guns
            double back = target.planes * target.cls.airDefence * 0.15 * (0.6 + 0.8 * RND.nextDouble());
            dmg.merge(a, back / ((a.cls.airDefence + a.cls.agility) * 25), Double::sum);
        }
        dmg.forEach((wg, d) -> wg.damage += d);
    }

    /** the mission's work over its area (one second) */
    private static void work(MinecraftServer server, ServerLevel level, WorldSnapshot w, Wing wg, long now) {
        // the air superiority each side has over the area spoils the other's bombing
        double enemyFighters = 0;
        for (Wing o : w.wings)
            if (o.airborne() && w.relation(o.nation, wg.nation) == Relation.WAR && Math.hypot(o.x - wg.ax, o.z - wg.az) < wg.radius + DOGFIGHT)
                enemyFighters += o.planes * o.cls.airAttack;
        double ownCover = 0;
        for (Wing o : w.wings)
            if (o.airborne() && o.nation.equals(wg.nation) && Math.hypot(o.x - wg.ax, o.z - wg.az) < wg.radius + DOGFIGHT)
                ownCover += o.planes * o.cls.airAttack;
        double superiority = enemyFighters <= 0 ? 1 : Math.max(0.2, Math.min(1, 0.5 + (ownCover - enemyFighters) / (2 * (ownCover + enemyFighters))));
        switch (wg.mission) {
            case CLOSE_AIR_SUPPORT -> {
                if (Pilots.engaged(wg.id, now)) return;                  // its planes are attacking for real near a player
                double attack = wg.planes * wg.cls.ground * superiority;
                for (Field.Contact c : Field.CONTACTS)
                    for (Division d : new Division[] {c.attacker(), c.defender()}) {
                        if (w.relation(d.nation, wg.nation) != Relation.WAR) continue;
                        if (Math.hypot(d.x - wg.ax, d.z - wg.az) > wg.radius) continue;
                        Field.airAttack(d, attack);
                        wg.damage += d.stats().aa * 0.004 * (0.5 + RND.nextDouble());          // their AA
                    }
            }
            case STRATEGIC_BOMBING -> {
                if (now % 600 != 0) return;                              // a raid every 30 s on station
                TownRecord t = nearestEnemyTown(server, w, wg);
                if (t == null) return;
                bomb(server, level, w, wg, t, wg.planes * wg.cls.strategic * superiority * wg.bombPower);
            }
            case NAVAL_STRIKE -> {
                for (Fleet f : w.fleets) {
                    if (w.relation(f.nation, wg.nation) != Relation.WAR || Math.hypot(f.x - wg.ax, f.z - wg.az) > wg.radius) continue;
                    if (f.ships.isEmpty()) continue;
                    double aa = 0;
                    for (Fleet.Ship s : f.ships) aa += s.cls.aa * s.share();
                    Fleet.Ship s = f.ships.get(RND.nextInt(f.ships.size()));
                    if (s.cls == dev.octocraft.war.navy.ShipClass.SUBMARINE && RND.nextDouble() < 0.7) continue;     // dived
                    s.hp -= wg.planes * wg.cls.naval * superiority * (0.5 + RND.nextDouble()) * 0.5;
                    wg.damage += aa * 0.003 * (0.5 + RND.nextDouble());
                    if (s.hp <= 0) {
                        f.ships.remove(s);
                        tell(server, w, f.nation, s.name + " of " + f.name + " was sunk by enemy aircraft.");
                        tell(server, w, wg.nation, wg.name + " sank the enemy " + s.cls.item.replace('_', ' ') + " " + s.name + ".");
                    }
                    break;
                }
            }
            default -> {}
        }
        // every wing over an area sees what's there; recon sees far more
        double r = wg.mission == Wing.Mission.RECON ? wg.radius + wg.cls.detection * 30 : 120;
        Set<UUID> seen = SEEN.computeIfAbsent(wg.nation, k -> new HashSet<>());
        for (Division d : w.divisions) if (Math.hypot(d.x - wg.x, d.z - wg.z) < r || wg.mission == Wing.Mission.RECON && Math.hypot(d.x - wg.ax, d.z - wg.az) < r) seen.add(d.id);
        for (Fleet f : w.fleets) if (Math.hypot(f.x - wg.ax, f.z - wg.az) < r) seen.add(f.id);
    }

    static TownRecord nearestEnemyTown(MinecraftServer server, WorldSnapshot w, Wing wg) {
        TownRecord best = null;
        double bd = wg.radius + 200;
        for (TownRecord t : new ArrayList<>(OctoWorld.get(server).towns())) {
            if (t.nation() == null || w.relation(t.nation(), wg.nation) != Relation.WAR) continue;
            double d = Math.hypot(t.centre().getX() - wg.ax, t.centre().getZ() - wg.az);
            if (d < bd) { bd = d; best = t; }
        }
        return best;
    }

    /** a stick of bombs across a building: real craters and wrecked walls (decided 2026-12-09), unless the server
     *  turns bomb craters off */
    public static void stick(ServerLevel level, BlockPos origin) {
        boolean craters = dev.octocraft.OctoConfig.BOMB_CRATERS.get();
        for (int k = 0; k < 3; k++) {
            BlockPos p = origin.offset(RND.nextInt(12) - 2, 2, RND.nextInt(12) - 2);
            level.explode(null, p.getX(), level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ()),
                    p.getZ(), craters ? 4.5f : 3f, craters ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.NONE);
        }
    }

    /**
     * a raid on a town: its production lines are knocked back (they ramp up again like a retooled line), a share of
     * its stock burns, and if anyone is near to see it the bombs really fall (explosions that don't break blocks)
     */
    static void bomb(MinecraftServer server, ServerLevel level, WorldSnapshot w, Wing wg, TownRecord t, double power) {
        TownState st = TownData.get(server).state(t.id());
        // the town's AA guns: its anti-aircraft emplacements, if it has any
        // flak batteries, and the town's manned flak positions (at night only as good as its searchlights)
        double flak = dev.octocraft.vehicle.Garrisons.flakStrength(level, st);
        wg.damage += flak * 0.25 * (0.5 + RND.nextDouble());
        List<PlacedBuilding> works = new ArrayList<>();
        for (PlacedBuilding b : st.buildings) if (b.complete && !b.lines.isEmpty()) works.add(b);
        int hits = Math.max(1, (int) Math.round(power / 12));
        StringBuilder what = new StringBuilder();
        for (int i = 0; i < hits && !works.isEmpty(); i++) {
            PlacedBuilding b = works.get(RND.nextInt(works.size()));
            for (PlacedBuilding.Line l : b.lines) l.efficiency = Math.max(0.1, l.efficiency - 0.25);
            if (what.indexOf(b.type.getPath()) < 0) what.append(what.isEmpty() ? "" : ", ").append(b.type.getPath().replace('_', ' '));
            if (level.isLoaded(b.origin)) stick(level, b.origin);
        }
        // stock burns: a share of every pile, by the power of the raid
        double burn = Math.min(0.08, power * 0.001);
        int lost = 0;
        for (var e : new ArrayList<>(st.stockpile.entrySet())) {
            int n = (int) Math.floor(e.getValue() * burn);
            if (n <= 0) continue;
            st.stockpile.put(e.getKey(), e.getValue() - n);
            lost += n;
        }
        dev.octocraft.vehicle.Supply.syncTown(server, t.id(), st);
        tell(server, w, wg.nation, wg.name + " bombed " + t.name() + (what.isEmpty() ? "" : ": hit the " + what) + "; " + lost + " goods burnt.");
        tell(server, w, t.nation(), t.name() + " was bombed by enemy aircraft" + (what.isEmpty() ? "" : ": the " + what + " hit") + "; " + lost + " goods burnt.");
    }

    private static void losses(MinecraftServer server, WorldSnapshot w, Wing wg) {
        if (wg.damage < 1) return;
        int lost = (int) Math.floor(wg.damage);
        lost = Math.min(lost, wg.planes);
        wg.damage -= lost;
        wg.planes -= lost;
        if (lost > 0) tell(server, w, wg.nation, wg.name + " lost " + lost + (lost == 1 ? " aircraft" : " aircraft") + " (" + wg.planes + " left).");
    }

    // ---------------------------------------------------------------------------------------------- sight

    /** does the nation's air reconnaissance see division d right now */
    public static boolean spotted(UUID nation, Division d) {
        Set<UUID> s = nation == null ? null : SEEN.get(nation);
        return s != null && s.contains(d.id);
    }

    public static boolean spotted(UUID nation, Fleet f) {
        Set<UUID> s = nation == null ? null : SEEN.get(nation);
        return s != null && s.contains(f.id);
    }

    // ---------------------------------------------------------------------------------------------- orders

    public static void command(ServerPlayer p, int op, List<String> ids, List<Double> pts, String arg, boolean queue) {
        MinecraftServer server = p.server;
        WorldSnapshot w = OctoWorldData.get(server).state;
        Nation n = w.nationOf(p.getUUID());
        if (n == null || op < 0 || op >= Op.values().length) return;
        Op o = Op.values()[op];
        List<Wing> mine = new ArrayList<>();
        for (Wing wg : w.wings) if (wg.nation.equals(n.id) && ids.contains(wg.id.toString())) mine.add(wg);
        String msg = switch (o) {
            case CREATE -> create(server, w, n, arg);
            case AIRDROP -> airdrop(server, w, n, ids, pts);
            case MISSION -> mission(server, mine, pts, arg);
            case RENAME -> {
                String name = arg.strip();
                if (name.isEmpty() || name.length() > 40) yield "Names are 1-40 letters.";
                for (Wing wg : mine) wg.name = name;
                yield null;
            }
            case DISBAND -> disband(server, w, mine);
            case MERGE -> {
                if (mine.size() < 2) yield "Select two wings or more of one type at one airfield.";
                Wing a = mine.getFirst();
                for (Wing b : mine.subList(1, mine.size())) {
                    if (b.cls != a.cls || !b.base.equals(a.base) || b.airborne() || a.airborne() || a.planes + b.planes > MAX_PLANES
                            || !a.cargo.isEmpty() || !b.cargo.isEmpty()) continue;
                    a.planes += b.planes;
                    b.planes = 0;
                }
                w.wings.removeIf(x -> x.planes <= 0);
                yield null;
            }
            case SPLIT -> {
                for (Wing a : mine) {
                    if (a.planes < 2 || a.airborne() || !a.cargo.isEmpty()) continue;
                    Wing b = new Wing(UUID.randomUUID(), a.nation, a.name + " (B)", a.cls, a.planes / 2);
                    a.planes -= b.planes;
                    b.base = a.base;
                    b.x = a.x;
                    b.z = a.z;
                    w.wings.add(b);
                }
                yield null;
            }
        };
        if (msg != null) p.displayClientMessage(Component.literal(msg), true);
        OctoWorldData.get(server).setDirty();
    }

    public static String mission(MinecraftServer server, List<Wing> wings, List<Double> pts, String arg) {
        Wing.Mission m;
        try { m = Wing.Mission.valueOf(arg); } catch (IllegalArgumentException e) { return "Unknown mission."; }
        if (wings.isEmpty()) return "No wing selected.";
        StringBuilder out = new StringBuilder();
        if (m == Wing.Mission.AIRDROP) return "Give an airdrop from the army map: select airborne divisions, then Airdrop.";
        for (Wing wg : wings) {
            if (wg.cls == AirClass.TRANSPORT && m != Wing.Mission.STANDBY && m != Wing.Mission.TRANSFER) {
                out.append(wg.name).append(" (transports) can only transfer, stand by or carry an airdrop. ");
                continue;
            }
            if (!wg.cargo.isEmpty() && m != Wing.Mission.STANDBY) {
                out.append(wg.name).append(" has troops aboard: stand it down to unload them first. ");
                continue;
            }
            if (m != Wing.Mission.STANDBY) {
                if (pts.size() < 2) return "Click the area on the map.";
                double[] home = airfield(server, wg.base);
                double ax = pts.get(0), az = pts.get(1);
                if (m != Wing.Mission.TRANSFER && home != null && Math.hypot(ax - home[0], az - home[1]) > wg.cls.range) {
                    out.append(wg.name).append(" can't reach that far (").append((int) wg.cls.range).append(" blocks). ");
                    continue;
                }
                if (m == Wing.Mission.STRATEGIC_BOMBING && wg.cls == AirClass.RECON || m == Wing.Mission.CLOSE_AIR_SUPPORT && wg.cls.ground <= 0
                        || m == Wing.Mission.NAVAL_STRIKE && wg.cls.naval <= 0 || m == Wing.Mission.STRATEGIC_BOMBING && wg.cls.strategic <= 0) {
                    out.append(wg.name).append(" (").append(wg.cls.title()).append("s) can't fly that mission. ");
                    continue;
                }
                wg.ax = ax;
                wg.az = az;
                if (pts.size() >= 3) wg.radius = Math.max(80, Math.min(600, pts.get(2)));
            }
            wg.mission = m;
            wg.region = null;                                    // a mission by hand: off its zone (Fronts sets it again)
            wg.transferTo = null;
            if (wg.status == Wing.Status.NO_FUEL) wg.status = Wing.Status.GROUNDED;
        }
        return out.isEmpty() ? null : out.toString().strip();
    }

    // ---------------------------------------------------------------------------------------------- airborne

    /** a division made for dropping: every unit in it is airborne (paratroopers) or a light support company */
    public static boolean airborne(Division d) {
        boolean any = false;
        for (int i = 0; i < d.slots.size(); i++) {
            String s = d.slots.get(i);
            if (s == null || s.isEmpty()) continue;
            UnitType u = UnitType.get(s);
            if (u == null) return false;
            if (u.has(UnitType.Tag.AIRBORNE)) { any = true; continue; }
            if (!u.support() || u.vehicle()) return false;            // no tanks, guns or lorries out of a C-47
        }
        return any;
    }

    /**
     * the airdrop order: the selected airborne divisions board transport wings standing by at an airfield near them
     * (enough planes for their men, {@link #MEN_PER_PLANE} a plane) and are flown to the point and dropped
     */
    public static String airdrop(MinecraftServer server, WorldSnapshot w, Nation n, List<String> ids, List<Double> pts) {
        if (pts.size() < 2) return "Click the drop zone on the map.";
        double tx = pts.get(0), tz = pts.get(1);
        StringBuilder out = new StringBuilder();
        int sent = 0;
        for (Division d : new ArrayList<>(w.divisions)) {
            if (!d.nation.equals(n.id) || !ids.contains(d.id.toString())) continue;
            if (!airborne(d)) { out.append(d.name).append(" isn't an airborne division (paratroopers only). "); continue; }
            if (!d.placed || d.training() || !d.embarked.isEmpty()) { out.append(d.name).append(" isn't ready to board. "); continue; }
            int need = (int) Math.ceil(d.men / (double) MEN_PER_PLANE);
            Wing best = null;
            for (Wing wg : w.wings) {
                if (!wg.nation.equals(n.id) || wg.cls != AirClass.TRANSPORT || wg.airborne() || !wg.cargo.isEmpty()) continue;
                if (wg.mission != Wing.Mission.STANDBY || wg.planes < need) continue;
                double[] home = airfield(server, wg.base);
                if (home == null || carrier(server, wg.base) != null || Math.hypot(home[0] - d.x, home[1] - d.z) > BOARD_RANGE) continue;
                if (Math.hypot(home[0] - tx, home[1] - tz) > wg.cls.range) continue;
                if (best == null || wg.planes < best.planes) best = wg;
            }
            if (best == null) {
                out.append(d.name).append(" needs ").append(need).append(" transports standing by at an airfield within ")
                        .append((int) BOARD_RANGE).append(" blocks, with the drop zone in range. ");
                continue;
            }
            best.cargo.add(d.id);
            best.mission = Wing.Mission.AIRDROP;
            best.ax = tx;
            best.az = tz;
            best.radius = 80;
            if (best.status == Wing.Status.NO_FUEL) best.status = Wing.Status.GROUNDED;
            d.embarked = "air:" + best.id;
            d.order = Order.hold();
            sent++;
            tell(server, w, n.id, d.name + " is boarding " + best.name + " for the drop.");
        }
        if (sent == 0 && out.isEmpty()) return "Select airborne divisions first.";
        return out.isEmpty() ? null : out.toString().strip();
    }

    /** over the drop zone: the divisions aboard come down, scattered, short of the men lost with shot-down planes */
    private static void drop(MinecraftServer server, WorldSnapshot w, Wing wg) {
        double survive = wg.loaded <= 0 ? 1 : Math.min(1, wg.planes / (double) wg.loaded);
        // enemy fighters over the zone scatter the stick further
        double enemy = 0;
        for (Wing o : w.wings)
            if (o.airborne() && w.relation(o.nation, wg.nation) == Relation.WAR && Math.hypot(o.x - wg.ax, o.z - wg.az) < DOGFIGHT * 2)
                enemy += o.planes * o.cls.airAttack;
        double scatter = DROP_SCATTER * (1 + Math.min(2, enemy / 60));
        for (UUID id : wg.cargo) {
            Division d = division(w, id);
            if (d == null) continue;
            d.men = (int) Math.round(d.men * survive);
            double a = RND.nextDouble() * Math.PI * 2, r = Math.sqrt(RND.nextDouble()) * scatter;
            d.x = wg.ax + Math.cos(a) * r;
            d.z = wg.az + Math.sin(a) * r;
            d.org = (d.org < 0 ? d.orgMax() : d.org) * DROP_ORG;
            d.embarked = "";
            d.droppedAt = server.overworld().getGameTime();       // near a player, the men are seen coming down
            d.order = Order.hold();
            d.status = Division.Status.IDLE;
            if (d.men <= 0) {
                w.divisions.remove(d);
                tell(server, w, wg.nation, d.name + " was lost with its transports before the drop.");
            } else {
                tell(server, w, wg.nation, d.name + " has dropped" + (survive < 1 ? " (" + Math.round((1 - survive) * 100) + " % lost with the planes)" : "")
                        + ", scattered over " + Math.round(scatter) + " blocks.");
            }
        }
        wg.cargo.clear();
        wg.loaded = 0;
    }

    /** back on the ground with the troops still aboard: they climb out at the airfield */
    private static void unload(MinecraftServer server, WorldSnapshot w, Wing wg, double x, double z, boolean flew) {
        double survive = flew && wg.loaded > 0 ? Math.min(1, wg.planes / (double) wg.loaded) : 1;
        for (UUID id : wg.cargo) {
            Division d = division(w, id);
            if (d == null) continue;
            d.men = Math.max(1, (int) Math.round(d.men * survive));
            d.x = x + (RND.nextDouble() - 0.5) * 30;
            d.z = z + (RND.nextDouble() - 0.5) * 30;
            d.embarked = "";
            d.order = Order.hold();
        }
        if (!wg.cargo.isEmpty()) tell(server, w, wg.nation, "The troops aboard " + wg.name + " are back on the ground at its airfield.");
        wg.cargo.clear();
        wg.loaded = 0;
    }

    /** a transport wing shot out of the sky takes those aboard with it */
    private static void lostAboard(MinecraftServer server, WorldSnapshot w, Wing wg) {
        for (UUID id : wg.cargo) {
            Division d = division(w, id);
            if (d == null) continue;
            w.divisions.remove(d);
            tell(server, w, wg.nation, d.name + " was lost when " + wg.name + " was shot down.");
        }
        wg.cargo.clear();
    }

    private static Division division(WorldSnapshot w, UUID id) {
        for (Division d : w.divisions) if (d.id.equals(id)) return d;
        return null;
    }

    /** wings from the aircraft in an airfield town's stock: arg "" = every airfield town; else a town id */
    public static String create(MinecraftServer server, WorldSnapshot w, Nation n, String arg) {
        List<TownRecord> towns = new ArrayList<>();
        for (TownRecord t : new ArrayList<>(OctoWorld.get(server).towns())) {
            if (!n.id.equals(t.nation())) continue;
            if (!arg.isBlank() && !t.id().toString().equals(arg)) continue;
            towns.add(t);
        }
        List<String> out = new ArrayList<>();
        for (TownRecord t : towns) {
            double[] a = airfield(server, t.id());
            if (a == null) continue;
            TownState st = TownData.get(server).state(t.id());
            for (AirClass c : AirClass.values()) {
                var item = TownState.item("octocraft:" + c.item);
                int have = st.count(item);
                while (have > 0) {
                    int k = Math.min(have, MAX_PLANES);
                    k = st.take(item, k);
                    if (k <= 0) break;
                    have -= k;
                    Wing wg = new Wing(UUID.randomUUID(), n.id, nextName(w, n, c), c, k);
                    wg.base = t.id();
                    wg.x = a[0];
                    wg.z = a[1];
                    w.wings.add(wg);
                    out.add(wg.name + " (" + k + ") at " + t.name());
                }
            }
            dev.octocraft.vehicle.Supply.syncTown(server, t.id(), st);
        }
        return out.isEmpty() ? "No aircraft in stock at any airfield of yours: build them at an aircraft factory." : "Formed " + String.join(", ", out) + ".";
    }

    public static String disband(MinecraftServer server, WorldSnapshot w, List<Wing> wings) {
        int n = 0;
        for (Wing wg : wings) {
            if (wg.airborne() || wg.base == null || !wg.cargo.isEmpty()) continue;
            UUID town = wg.base;
            var cv = carrier(server, wg.base);
            if (cv != null) {                                      // aboard a carrier: only ashore in her home port
                if (cv.status != dev.octocraft.war.navy.Fleet.Status.IN_PORT || cv.home == null) continue;
                town = cv.home;
            }
            var far = dev.octocraft.logistics.Sites.find(server, town);
            if (far != null) {                                     // into the remote airfield's hangar (its store)
                if (dev.octocraft.logistics.Sites.add(far.b(), "octocraft:" + wg.cls.item, wg.planes) < wg.planes) continue;
                town = far.town().id();
                dev.octocraft.vehicle.Supply.syncTown(server, town, TownData.get(server).state(town));
                w.wings.remove(wg);
                n++;
                continue;
            }
            TownState st = TownData.get(server).state(town);
            st.stockpile.merge("octocraft:" + wg.cls.item, wg.planes, Integer::sum);     // parked at the airfield: always fits
            dev.octocraft.vehicle.Supply.syncTown(server, town, st);
            w.wings.remove(wg);
            n++;
        }
        return n == 0 ? "Only a wing on the ground can be stood down (a carrier's, only in her home port)." : null;
    }

    private static String nextName(WorldSnapshot w, Nation n, AirClass c) {
        int k = 1;
        for (Wing x : w.wings) if (x.nation.equals(n.id) && x.cls == c) k++;
        String kind = switch (c) { case FIGHTER -> "Fighter"; case CAS -> "Attack"; case BOMBER -> "Bomber"; case RECON -> "Recon"; case TRANSPORT -> "Transport"; };
        return ArmyService.ordinal(k) + " " + kind + " Wing";
    }

    // ---------------------------------------------------------------------------------------------- the map

    public static ListTag live(MinecraftServer server, WorldSnapshot w, UUID nation) {
        ListTag out = new ListTag();
        for (Wing wg : w.wings) {
            boolean own = nation != null && wg.nation.equals(nation), ally = nation != null && w.relation(wg.nation, nation) == Relation.ALLIANCE;
            if (!own && !ally && !visible(w, nation, wg)) continue;
            CompoundTag t = new CompoundTag();
            t.putString("id", wg.id.toString());
            t.putUUID("nation", wg.nation);
            t.putBoolean("own", own);
            t.putString("name", wg.name);
            t.putString("symbol", wg.cls.symbol);
            t.putString("cls", wg.cls.title());
            t.putInt("planes", wg.planes);
            t.putDouble("x", wg.x);
            t.putDouble("z", wg.z);
            t.putFloat("h", wg.heading);
            t.putString("mission", wg.mission.name());
            t.putString("status", wg.status.name());
            if (own) {
                t.putInt("priority", wg.priority);
                if (wg.region != null) t.putString("region", wg.region.toString());
                t.putDouble("ax", wg.ax);
                t.putDouble("az", wg.az);
                t.putDouble("radius", wg.radius);
                t.putDouble("range", wg.cls.range);
                double[] a = airfield(server, wg.base);
                if (a != null) { t.putDouble("bx", a[0]); t.putDouble("bz", a[1]); }
            }
            out.add(t);
        }
        return out;
    }

    /** enemy planes are seen in the air over the nation's land, or near its divisions and wings */
    static boolean visible(WorldSnapshot w, UUID nation, Wing wg) {
        if (nation == null || !wg.airborne()) return false;
        Nation owner = w.owner(ChunkPos.asLong((int) Math.floor(wg.x) >> 4, (int) Math.floor(wg.z) >> 4));
        if (owner != null && (owner.id.equals(nation) || w.relation(owner.id, nation) == Relation.ALLIANCE)) return true;
        for (Division d : w.divisions) if (d.nation.equals(nation) && d.embarked.isEmpty() && Math.hypot(d.x - wg.x, d.z - wg.z) < 250) return true;
        for (Wing o : w.wings) if (o.nation.equals(nation) && o.airborne() && Math.hypot(o.x - wg.x, o.z - wg.z) < 400) return true;
        for (Fleet f : w.fleets) if (f.nation.equals(nation) && Math.hypot(f.x - wg.x, f.z - wg.z) < 250) return true;
        return false;
    }

    private static void tell(MinecraftServer server, WorldSnapshot w, UUID nation, String msg) {
        if (nation == null) return;
        Nation n = w.nations.get(nation);
        if (n == null) return;
        Component c = Component.literal(msg);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (n.members.contains(p.getUUID())) p.sendSystemMessage(c);
    }
}
