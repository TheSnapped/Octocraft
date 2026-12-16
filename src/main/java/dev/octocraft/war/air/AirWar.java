package dev.octocraft.war.air;

import dev.octocraft.Octocraft;
import dev.octocraft.logistics.LogisticsService;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownState;
import dev.octocraft.war.ArmyService;
import dev.octocraft.war.Division;
import dev.octocraft.war.Field;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * The air service (technology "Aeroplane", 1909, then "Fighter" and "Bomber"): machines built at a foundry are formed into
 * squadrons at a town with an airfield, or at an airfield out in the country, and given a mission over an area on the map.
 * A squadron flies real sorties: petrol and bombs come out of its airfield's stock, it flies to the area at its own speed,
 * works there a while, flies home and is got ready again. Over the area, each second: scouts show the nation the enemy
 * regiments and ships below, fighters fight the enemy's machines that are up near it, and all can shoot up regiments in
 * battle; bombers raid the nearest enemy town's works and stores. Machines lost are gone.
 */
public final class AirWar {
    private AirWar() {}

    /** seconds a wing works over its area per sortie, and spends rearming at its airfield */
    public static int LOITER = 75, REARM = 40;
    /** blocks: hostile airborne wings nearer than this fight */
    public static double DOGFIGHT = 180;
    /** the largest squadron */
    public static int MAX_PLANES = 12;

    private static final Random RND = new Random();

    public enum Op { CREATE, MISSION, RENAME, DISBAND, MERGE, SPLIT }

    public static final String PETROL = "octocraft:petrol", BOMBS = "octocraft:aerial_bombs", AIRFIELD = "airfield";
    /** what a nation must be allowed before it has an air service (world.tech) */
    public static final String TECH = "order:air_service";

    /** this second's recon: nation -> the divisions and fleets its planes see */
    private static final Map<UUID, Set<UUID>> SEEN = new HashMap<>();

    public static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        long now = level.getGameTime();
        if (now % 20 != 0) return;
        WorldSnapshot w = OctoWorldData.get(server).state;
        SEEN.clear();
        balloons(server, w, now);
        if (w.wings.isEmpty()) return;
        List<Wing> order = new ArrayList<>(w.wings);
        order.sort(java.util.Comparator.comparingInt(x -> x.priority));    // high priority fuels and takes off first
        for (Wing wg : order) {
            if (wg.planes <= 0) {
                tell(server, w, wg.nation, wg.name + " has lost all its aircraft.");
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

    // ---------------------------------------------------------------------------------------------- balloons

    /** what a balloon company sees, and how near a fighter must be to go for the balloon (blocks); ticks until another is filled */
    public static double BALLOON_SIGHT = 700, BALLOON_PREY = 450;
    public static long BALLOON_FILL = 12000;
    private static final Map<UUID, Long> BURNT = new HashMap<>();

    /** is the division's balloon up? it has a balloon company with its kit, stands still, and the last one hasn't just been burnt */
    public static boolean balloonUp(Division d, long now) {
        return d.slots.contains("balloon_company") && !d.training() && !d.afloat() && !d.mounted && d.men > 0 && d.equipment > 0.25
                && now >= BURNT.getOrDefault(d.id, 0L) && (d.order == null || d.order.type != dev.octocraft.war.Order.Type.MOVE);
    }

    /** the balloon is shot down: the company fills another in ten minutes */
    public static void balloonLost(MinecraftServer server, WorldSnapshot w, Division d, long now) {
        if (now < BURNT.getOrDefault(d.id, 0L)) return;
        BURNT.put(d.id, now + BALLOON_FILL);
        tell(server, w, d.nation, d.name + "'s balloon has been shot down. Another is filled in ten minutes.");
    }

    private static void balloons(MinecraftServer server, WorldSnapshot w, long now) {
        for (Division d : w.divisions) {
            if (!balloonUp(d, now)) continue;
            for (Wing g : w.wings)
                if (g.airborne() && g.cls == AirClass.FIGHTER && w.fights(g.nation, d.nation) && Math.hypot(g.x - d.x, g.z - d.z) < BALLOON_PREY) {
                    double guard = 0;
                    for (Wing o : w.wings) if (o.airborne() && o.cls == AirClass.FIGHTER && o.nation.equals(d.nation) && Math.hypot(o.x - d.x, o.z - d.z) < BALLOON_PREY) guard += o.planes;
                    if (RND.nextDouble() < 0.03 * g.planes / (g.planes + 2 * guard + d.stats().aa * 0.1)) { balloonLost(server, w, d, now); break; }
                }
            if (!balloonUp(d, now)) continue;
            Set<UUID> seen = SEEN.computeIfAbsent(d.nation, k -> new HashSet<>());
            for (Division e : w.divisions) if (w.fights(d.nation, e.nation) && Math.hypot(e.x - d.x, e.z - d.z) < BALLOON_SIGHT) seen.add(e.id);
        }
    }

    // ---------------------------------------------------------------------------------------------- sorties

    /** a base's position: a town's airfield, or one out in the country */
    static double[] airfield(MinecraftServer server, UUID town) {
        if (town == null) return null;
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
                    + OctoWorld.get(server).town(other).map(TownRecord::name).orElse("the nearest airfield") + ".");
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
                    wg.status = Wing.Status.GROUNDED;
                    return;
                }
                if (wg.mission == Wing.Mission.TRANSFER) { transfer(server, w, wg); return; }
                if (!load(server, wg)) { wg.status = Wing.Status.NO_FUEL; return; }
                wg.status = Wing.Status.EN_ROUTE;
            }
            case EN_ROUTE -> {
                if (wg.mission == Wing.Mission.STANDBY) { wg.status = Wing.Status.RETURNING; return; }
                if (step(wg, wg.ax, wg.az, 30)) {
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
        var fuel = TownState.item(PETROL);
        var bombs = TownState.item(BOMBS);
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

    /** bombs a plane carries on this mission (fighters and recon none; dogfights need none) */
    static int bombsFor(Wing wg) {
        return switch (wg.mission) {
            case GROUND_ATTACK, BOMBING -> wg.cls.bombs;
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
        wg.base = to;
        wg.transferTo = null;
        wg.mission = Wing.Mission.STANDBY;
        wg.status = Wing.Status.RETURNING;                    // flies to the new base and lands there
        var far = dev.octocraft.logistics.Sites.find(server, to);
        tell(server, w, wg.nation, wg.name + " is moving to " + (far != null ? "the " + far.title()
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
                if (!b.airborne() || !w.fights(a.nation, b.nation)) continue;
                double d = Math.hypot(a.x - b.x, a.z - b.z);
                if (d > DOGFIGHT) continue;
                // interceptors go for bombers and attack aircraft first; fighters on superiority take what's there
                if (a.mission == Wing.Mission.INTERCEPT && b.cls != AirClass.FIGHTER) d -= 1000;
                if (b.cls == AirClass.FIGHTER && a.mission == Wing.Mission.PATROL) d -= 500;
                if (d < best) { best = d; target = b; }
            }
            if (target == null) continue;
            // both sides' aircraft are up near a player and fighting for real: the shots there decide it
            if (Pilots.engaged(a.id, server.overworld().getGameTime()) && Pilots.engaged(target.id, server.overworld().getGameTime())) continue;
            // fighters only fight when their mission is to, or they're jumped; others just defend themselves
            boolean hunts = a.mission == Wing.Mission.PATROL || a.mission == Wing.Mission.INTERCEPT;
            if (!hunts && a.cls != AirClass.FIGHTER) continue;
            double shots = a.planes * a.cls.airAttack * (0.6 + 0.8 * RND.nextDouble());
            double def = target.cls.airDefence + target.cls.agility * 0.8;
            double agilityEdge = Math.max(0.5, Math.min(1.6, 1 + (a.cls.agility - target.cls.agility) * 0.05));
            dmg.merge(target, shots * agilityEdge / (def * 40), Double::sum);
            // return fire from the target's defensive guns
            double back = target.planes * target.cls.airDefence * 0.15 * (0.6 + 0.8 * RND.nextDouble());
            dmg.merge(a, back / ((a.cls.airDefence + a.cls.agility) * 40), Double::sum);
        }
        dmg.forEach((wg, d) -> wg.damage += d);
    }

    /** the mission's work over its area (one second) */
    private static void work(MinecraftServer server, ServerLevel level, WorldSnapshot w, Wing wg, long now) {
        // the air superiority each side has over the area spoils the other's bombing
        double enemyFighters = 0;
        for (Wing o : w.wings)
            if (o.airborne() && w.fights(o.nation, wg.nation) && Math.hypot(o.x - wg.ax, o.z - wg.az) < wg.radius + DOGFIGHT)
                enemyFighters += o.planes * o.cls.airAttack;
        double ownCover = 0;
        for (Wing o : w.wings)
            if (o.airborne() && o.nation.equals(wg.nation) && Math.hypot(o.x - wg.ax, o.z - wg.az) < wg.radius + DOGFIGHT)
                ownCover += o.planes * o.cls.airAttack;
        double superiority = enemyFighters <= 0 ? 1 : Math.max(0.2, Math.min(1, 0.5 + (ownCover - enemyFighters) / (2 * (ownCover + enemyFighters))));
        switch (wg.mission) {
            case GROUND_ATTACK -> {
                if (Pilots.engaged(wg.id, now)) return;                  // its planes are attacking for real near a player
                double attack = wg.planes * wg.cls.ground * superiority;
                for (Field.Contact c : Field.CONTACTS)
                    for (Division d : new Division[] {c.attacker(), c.defender()}) {
                        if (!w.fights(d.nation, wg.nation)) continue;
                        if (Math.hypot(d.x - wg.ax, d.z - wg.az) > wg.radius) continue;
                        Field.airAttack(d, attack);
                        wg.damage += (d.men * 0.002 + d.stats().aa * 0.02) * (0.5 + RND.nextDouble());          // their AA
                    }
            }
            case BOMBING -> {
                if (now % 600 != 0) return;                              // a raid every 30 s on station
                TownRecord t = nearestEnemyTown(server, w, wg);
                if (t == null) return;
                bomb(server, level, w, wg, t, wg.planes * wg.cls.strategic * superiority);
            }
            default -> {}
        }
        // every wing over an area sees what's there; recon sees far more
        double r = wg.mission == Wing.Mission.RECON ? wg.radius + wg.cls.detection * 15 : 120;
        Set<UUID> seen = SEEN.computeIfAbsent(wg.nation, k -> new HashSet<>());
        for (Division d : w.divisions) if (Math.hypot(d.x - wg.x, d.z - wg.z) < r || wg.mission == Wing.Mission.RECON && Math.hypot(d.x - wg.ax, d.z - wg.az) < r) seen.add(d.id);
        for (Fleet f : w.fleets) if (Math.hypot(f.x - wg.ax, f.z - wg.az) < r) seen.add(f.id);
    }

    static TownRecord nearestEnemyTown(MinecraftServer server, WorldSnapshot w, Wing wg) {
        TownRecord best = null;
        double bd = wg.radius + 200;
        for (TownRecord t : new ArrayList<>(OctoWorld.get(server).towns())) {
            if (t.nation() == null || !w.fights(t.nation(), wg.nation)) continue;
            double d = Math.hypot(t.centre().getX() - wg.ax, t.centre().getZ() - wg.az);
            if (d < bd) { bd = d; best = t; }
        }
        return best;
    }

    /** a stick of small bombs across a building: what each does is a field gun's shell's work, unless the server turns shell damage off */
    public static void stick(ServerLevel level, BlockPos origin) {
        for (int k = 0; k < 3; k++) {
            BlockPos p = origin.offset(RND.nextInt(12) - 2, 2, RND.nextInt(12) - 2);
            int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ());
            dev.octocraft.vehicle.Ballistics.airBomb(level, null, new net.minecraft.world.phys.Vec3(p.getX() + 0.5, y + 70 + k * 9, p.getZ() + 0.5), net.minecraft.world.phys.Vec3.ZERO);
        }
    }

    /**
     * a raid on a town: its production lines are knocked back (they ramp up again like a retooled line), a share of
     * its stock burns, and where the town is loaded the bombs really fall
     */
    static void bomb(MinecraftServer server, ServerLevel level, WorldSnapshot w, Wing wg, TownRecord t, double power) {
        TownState st = TownData.get(server).state(t.id());
        List<PlacedBuilding> works = new ArrayList<>();
        for (PlacedBuilding b : st.buildings) if (b.complete && !b.lines.isEmpty()) works.add(b);
        int hits = Math.max(1, (int) Math.round(power / 20));
        StringBuilder what = new StringBuilder();
        for (int i = 0; i < hits && !works.isEmpty(); i++) {
            PlacedBuilding b = works.get(RND.nextInt(works.size()));
            for (PlacedBuilding.Line l : b.lines) l.efficiency = Math.max(0.1, l.efficiency - 0.25);
            if (what.indexOf(b.type.getPath()) < 0) what.append(what.isEmpty() ? "" : ", ").append(b.type.getPath().replace('_', ' '));
            if (level.isLoaded(b.origin) && !dev.octocraft.world.Truce.guarded(level, b.origin)) stick(level, b.origin);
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
        if (lost > 0) tell(server, w, wg.nation, wg.name + " lost " + lost + (lost == 1 ? " machine" : " machines") + " (" + wg.planes + " left).");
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
        if (op == Op.CREATE.ordinal() && !dev.octocraft.world.tech.TechService.allowed(w, n, TECH)) {
            p.displayClientMessage(Component.literal(dev.octocraft.world.tech.TechService.refusal(w, n, TECH, "An air service")), true);
            return;
        }
        Op o = Op.values()[op];
        List<Wing> mine = new ArrayList<>();
        for (Wing wg : w.wings) if (wg.nation.equals(n.id) && ids.contains(wg.id.toString())) mine.add(wg);
        String msg = switch (o) {
            case CREATE -> create(server, w, n, arg);
            case MISSION -> mission(server, mine, pts, arg);
            case RENAME -> {
                String name = arg.strip();
                if (name.isEmpty() || name.length() > 40) yield "Names are 1-40 letters.";
                for (Wing wg : mine) wg.name = name;
                yield null;
            }
            case DISBAND -> disband(server, w, mine);
            case MERGE -> {
                if (mine.size() < 2) yield "Select two squadrons or more of one kind at one airfield.";
                Wing a = mine.getFirst();
                for (Wing b : mine.subList(1, mine.size())) {
                    if (b.cls != a.cls || !b.base.equals(a.base) || b.airborne() || a.airborne() || a.planes + b.planes > MAX_PLANES) continue;
                    a.planes += b.planes;
                    b.planes = 0;
                }
                w.wings.removeIf(x -> x.planes <= 0);
                yield null;
            }
            case SPLIT -> {
                for (Wing a : mine) {
                    if (a.planes < 2 || a.airborne()) continue;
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
        if (wings.isEmpty()) return "No squadron selected.";
        StringBuilder out = new StringBuilder();
        for (Wing wg : wings) {
            if (m != Wing.Mission.STANDBY) {
                if (pts.size() < 2) return "Click the area on the map.";
                double[] home = airfield(server, wg.base);
                double ax = pts.get(0), az = pts.get(1);
                if (m != Wing.Mission.TRANSFER && home != null && Math.hypot(ax - home[0], az - home[1]) > wg.cls.range) {
                    out.append(wg.name).append(" can't reach that far (").append((int) wg.cls.range).append(" blocks). ");
                    continue;
                }
                if (m == Wing.Mission.BOMBING && wg.cls.strategic <= 0 || (m == Wing.Mission.PATROL || m == Wing.Mission.INTERCEPT) && wg.cls != AirClass.FIGHTER) {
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

    /** squadrons out of the machines in stock at the nation's airfields (arg: one town, or blank) */
    public static String create(MinecraftServer server, WorldSnapshot w, Nation n, String arg) {
        List<TownRecord> towns = new ArrayList<>();
        for (TownRecord t : new ArrayList<>(OctoWorld.get(server).towns())) {
            if (!n.id.equals(t.nation())) continue;
            if (!arg.isBlank() && !t.id().toString().equals(arg)) continue;
            towns.add(t);
        }
        List<String> out = new ArrayList<>();
        for (TownRecord t : towns) {
            UUID base = t.id();
            double[] a = airfield(server, base);
            boolean out0 = a == null;
            if (out0) {                                            // its only airfield is out in the country: they fly there from the town
                for (var r : dev.octocraft.logistics.Sites.remotes(server, n.id)) if (r.airfield() && r.town().id().equals(t.id())) { base = r.key(); break; }
                if (base.equals(t.id())) continue;
                a = new double[] {t.centre().getX(), t.centre().getZ()};
            }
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
                    wg.base = base;
                    if (out0) wg.status = Wing.Status.RETURNING;
                    wg.x = a[0];
                    wg.z = a[1];
                    w.wings.add(wg);
                    out.add(wg.name + " (" + k + ") at " + t.name());
                }
            }
            dev.octocraft.vehicle.Supply.syncTown(server, t.id(), st);
        }
        return out.isEmpty() ? "No aeroplanes in stock at a town of yours with an airfield: a foundry builds them." : "Formed " + String.join(", ", out) + ".";
    }

    public static String disband(MinecraftServer server, WorldSnapshot w, List<Wing> wings) {
        int n = 0;
        for (Wing wg : wings) {
            if (wg.airborne() || wg.base == null) continue;
            UUID town = wg.base;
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
        return n == 0 ? "Only a squadron on the ground can be stood down." : null;
    }

    private static String nextName(WorldSnapshot w, Nation n, AirClass c) {
        int k = 1;
        for (Wing x : w.wings) if (x.nation.equals(n.id) && x.cls == c) k++;
        return ArmyService.ordinal(k) + " " + switch (c) { case FIGHTER -> "Fighter"; case BOMBER -> "Bomber"; case RECON -> "Scout"; } + " Squadron";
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
