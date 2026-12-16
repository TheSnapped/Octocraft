package dev.octocraft.war.navy;

import dev.octocraft.Octocraft;
import dev.octocraft.logistics.LogisticsService;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownState;
import dev.octocraft.war.Division;
import dev.octocraft.war.Field;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Relation;
import dev.octocraft.world.NavMask;
import dev.octocraft.world.SeaChart;
import dev.octocraft.world.SeaMask;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Fleets: warships built at a naval dockyard are formed into fleets at a port and given HOI-style missions on the
 * commander's map (patrol, strike, raid, escort, shore bombardment, invasion, return). A fleet always has a real
 * position and sails at its slowest ship's speed over real water (the sea mask, else ocean and river biomes). Hostile
 * fleets that come within reach fight a tactical sea battle, ship by ship in real time ({@link NavalBattle},
 * {@link NavalBattles}): the player commands his ships on the navy map, or his admiral or captains fight them. A beaten
 * fleet runs for home.
 * In port a fleet repairs from the town's steel.
 */
public final class Fleets {
    private Fleets() {}

    /** blocks: hostile fleets nearer than this fight */
    public static final double ENGAGE = 80;
    /** blocks: an enemy fleet this near a port blockades it (unless ours nearby are at least as strong) */
    public static double BLOCKADE = 250;
    /** blocks: a fleet on a bombardment mission shells enemy divisions in battle this near */
    public static final double BOMBARD_RANGE = 220;
    /** blocks: a fleet this near its home town's port is in port */
    public static final double PORT_RANGE = 96;
    /** ships' speeds are multiplied by this (blocks a tick: an ironclad's 0.7 is 25 blocks a second) */
    public static double PACE = 1.8;

    private static final Random RND = new Random();

    /**
     * the map's fleet orders; RENAME_SHIP: ids the fleet, arg "ship id|name"; BATTLE: ids the ships, an order to them
     * in battle (NavalBattles.order); ADVISE: arg "admiral id|on/off"; ENGAGE: ids an own fleet and an enemy fleet
     * near it: give battle now
     */
    public enum Op { CREATE, MISSION, RENAME, DISBAND, EMBARK, MERGE, LAND, RENAME_SHIP, BATTLE, ADVISE, ENGAGE, REFIT, FORMATION }

    public static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        long now = level.getGameTime();
        NavalBattles.tick(server, now);                                  // the tactical battles, several times a second
        if (now % 20 != 0) return;
        WorldSnapshot w = OctoWorldData.get(server).state;
        if (w.fleets.isEmpty()) return;
        for (Fleet f : new ArrayList<>(w.fleets)) {
            if (f.ships.isEmpty()) {
                w.fleets.remove(f);
                continue;
            }
            f.fighting = null;
            if (f.status == Fleet.Status.IN_BATTLE) f.status = Fleet.Status.SAILING;
        }
        OPEN.clear();
        for (Fleet f : w.fleets) if (f.ships.stream().anyMatch(x -> x.cls.coastal())) OPEN.put(f.id, !nearLand(level, f.x, f.z));
        battles(server, w);
        landShells(server.overworld(), server.overworld().getGameTime());
        List<Fleet> order = new ArrayList<>(w.fleets);
        order.sort(java.util.Comparator.comparingInt(x -> x.priority));   // high priority is stored and repaired first
        for (Fleet f : order) {
            if (f.ships.isEmpty()) {
                tell(server, w, f.nation, f.name + " has been lost with all hands.");
                for (UUID d : f.embarked) w.divisions.removeIf(x -> x.id.equals(d));
                w.fleets.remove(f);
                continue;
            }
            double ox = f.x, oz = f.z;
            if (f.fighting == null && !COALING.contains(f.id)) move(server, level, w, f);
            double moved = Math.hypot(f.x - ox, f.z - oz);
            Admiral adm = NavalOps.commander(w, f.id);
            if (adm != null && adm.atSchool()) adm = null;
            steam(f, moved, (adm == null ? 1 : adm.burnMul()));
            if (adm != null && f.id.equals(adm.fleet)) NavalOps.sailed(server, w, adm, moved, now);
            mission(server, w, f, now);
            if (f.status == Fleet.Status.IN_PORT) repair(server, w, f);
            else bunkers(server, w, f);
        }
        OctoWorldData.get(server).setDirty();
    }

    // ---------------------------------------------------------------------------------------------- movement

    /** devtest: everything west of this x is sea (NaN = off) */
    public static double TEST_COAST = Double.NaN;

    public static boolean water(ServerLevel level, double x, double z) {
        if (!Double.isNaN(TEST_COAST)) return x < TEST_COAST;
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        SeaChart chart = NavMask.at(x, z);
        if (chart != null) {
            int lv = chart.level(bx >> 4, bz >> 4);
            if (lv == 3) return true;
            if (level.hasChunk(bx >> 4, bz >> 4)) return dev.octocraft.logistics.Harbour.water(level, bx, bz) != Integer.MIN_VALUE;
            return lv > 0;
        }
        Boolean sea = SeaMask.isSea(bx >> 4, bz >> 4);
        if (sea != null && sea) return true;
        var b = level.getBiome(BlockPos.containing(x, 62, z));
        return b.is(BiomeTags.IS_OCEAN) || b.is(BiomeTags.IS_DEEP_OCEAN) || b.is(BiomeTags.IS_RIVER) || b.is(BiomeTags.IS_BEACH) && sea != null && sea;
    }

    /** where the fleet is heading now, or null */
    static double[] target(MinecraftServer server, Fleet f) {
        switch (f.mission) {
            case RETURN -> { return port(server, f); }
            case HOLD -> { return null; }
            case PATROL, RAID, ESCORT, STRIKE -> {
                if (f.points.isEmpty()) return null;
                if (f.mission == Fleet.Mission.PATROL || f.points.size() > 1) return f.points.get(f.leg % f.points.size());
                return f.points.getFirst();
            }
            default -> { return f.points.isEmpty() ? null : f.points.getFirst(); }
        }
    }

    static double[] port(MinecraftServer server, Fleet f) {
        if (f.home == null) return null;
        var t = OctoWorld.get(server).town(f.home);
        if (t.isEmpty()) return null;
        BlockPos p = LogisticsService.terminal(TownData.get(server).state(f.home), Octocraft.id("port"));
        if (p == null) p = t.get().centre();
        return new double[] {p.getX() + 0.5, p.getZ() + 0.5};
    }

    private static void move(MinecraftServer server, ServerLevel level, Fleet f) {
        move(server, level, null, f);
    }

    private static void move(MinecraftServer server, ServerLevel level, WorldSnapshot w, Fleet f) {
        double[] tgt = target(server, f);
        if (strikeTarget != null && f.mission == Fleet.Mission.STRIKE) {
            Fleet e = strikeTarget.get(f.id);
            if (e != null) tgt = new double[] {e.x, e.z};
        }
        double[] home = port(server, f);
        boolean atHome = home != null && Math.hypot(home[0] - f.x, home[1] - f.z) < PORT_RANGE;
        if (tgt == null) {
            f.status = atHome ? Fleet.Status.IN_PORT : Fleet.Status.ON_STATION;
            return;
        }
        double dx = tgt[0] - f.x, dz = tgt[1] - f.z, dist = Math.hypot(dx, dz);
        double step = speed(w, f) * PACE * 20;
        double stop = f.mission == Fleet.Mission.RETURN ? 24 : f.mission == Fleet.Mission.INVASION || f.mission == Fleet.Mission.BOMBARD ? 40 : 12;
        if (dist <= stop) {
            arrived(f);
            f.status = f.mission == Fleet.Mission.RETURN || atHome && f.mission == Fleet.Mission.HOLD ? Fleet.Status.IN_PORT : Fleet.Status.ON_STATION;
            return;
        }
        f.status = f.status == Fleet.Status.RETREATING ? Fleet.Status.RETREATING : Fleet.Status.SAILING;
        if (Double.isNaN(TEST_COAST) && NavMask.at(f.x, f.z) != null && NavMask.at(tgt[0], tgt[1]) != null) {
            follow(server, level, w, f, tgt, step, atHome);
            return;
        }
        double a = Math.atan2(dz, dx);
        step = Math.min(step, dist - stop * 0.5);
        // steer round land: the straight course, else turn by more and more either way
        for (double off : new double[] {0, 0.35, -0.35, 0.7, -0.7, 1.05, -1.05, 1.4, -1.4, 1.9, -1.9, 2.5, -2.5}) {
            double b = a + off;
            double nx = f.x + Math.cos(b) * step, nz = f.z + Math.sin(b) * step;
            double hx = f.x + Math.cos(b) * step * 0.5, hz = f.z + Math.sin(b) * step * 0.5;
            boolean nearGoal = Math.hypot(tgt[0] - nx, tgt[1] - nz) < stop + 16;      // the last stretch may be over the shore
            if (nearGoal || water(level, nx, nz) && water(level, hx, hz)) {
                f.x = nx;
                f.z = nz;
                f.heading = (float) Math.toDegrees(b);
                return;
            }
        }
        f.status = Fleet.Status.ON_STATION;                         // embayed: waits for new orders
    }

    /** a fleet's way to where it was sent, over the sea chart */
    private static final class Course {
        double gx, gz;                                              // where it was sent
        double px, pz;                                              // where the fleet was left: moved since (a battle, a player at the helm) = plot again
        final List<double[]> way = new ArrayList<>();
        int at;                                                     // the corner it is making for; the last one passed = arrived
        boolean none;                                               // no way there by sea
    }

    private static final Map<UUID, Course> COURSES = new HashMap<>();
    private static final Map<UUID, Long> TOLD = new HashMap<>();

    /** the fleet lies at the end of its course: as near as a ship can come to where it was sent */
    static boolean atEnd(Fleet f, double[] p) {
        Course c = COURSES.get(f.id);
        return c != null && !c.none && c.at >= c.way.size() && Math.hypot(c.gx - p[0], c.gz - p[1]) < 1;
    }

    /** on along the course, plotted anew when the fleet has other orders, its quarry has moved or it was taken off it */
    private static void follow(MinecraftServer server, ServerLevel level, WorldSnapshot w, Fleet f, double[] tgt, double step, boolean atHome) {
        Course c = COURSES.get(f.id);
        double moved = c == null ? 0 : Math.hypot(c.gx - tgt[0], c.gz - tgt[1]);
        boolean chase = f.mission == Fleet.Mission.STRIKE;
        if (c == null || moved > (chase ? Math.max(24, Math.hypot(tgt[0] - f.x, tgt[1] - f.z) / 8) : 0.5) || Math.hypot(c.px - f.x, c.pz - f.z) > 24) {
            c = plot(server, level, f, tgt, atHome);
            COURSES.put(f.id, c);
        }
        if (c.none) {
            f.status = Fleet.Status.ON_STATION;
            long now = level.getGameTime();
            if (w != null && now - TOLD.getOrDefault(f.id, -6000L) >= 6000) {
                TOLD.put(f.id, now);
                tell(server, w, f.nation, f.name + " can't reach " + (int) tgt[0] + ", " + (int) tgt[1] + ": there is no way there by sea.");
            }
            arrived(f);                                             // on to the next point of its patrol
            return;
        }
        while (step > 1e-6 && c.at < c.way.size()) {
            double[] p = c.way.get(c.at);
            double dx = p[0] - f.x, dz = p[1] - f.z, d = Math.hypot(dx, dz);
            if (d > 1e-6) f.heading = (float) Math.toDegrees(Math.atan2(dz, dx));
            if (d > step) {
                f.x += dx / d * step;
                f.z += dz / d * step;
                break;
            }
            f.x = p[0];
            f.z = p[1];
            step -= d;
            c.at++;
        }
        c.px = f.x;
        c.pz = f.z;
        if (c.at >= c.way.size()) {
            arrived(f);
            f.status = f.mission == Fleet.Mission.RETURN ? Fleet.Status.IN_PORT : Fleet.Status.ON_STATION;
        }
    }

    /** out by the home port's channel, over the chart, and (going home) in by the channel; a point ashore: to the sea nearest it */
    private static Course plot(MinecraftServer server, ServerLevel level, Fleet f, double[] tgt, boolean atHome) {
        Course c = new Course();
        c.gx = tgt[0];
        c.gz = tgt[1];
        c.px = f.x;
        c.pz = f.z;
        SeaChart chart = NavMask.chart();
        long[] channel = null;
        boolean home = f.mission == Fleet.Mission.RETURN;
        int fcx = (int) Math.floor(f.x) >> 4, fcz = (int) Math.floor(f.z) >> 4;
        boolean open = chart.level(fcx, fcz) == 3 && chart.basin(fcx, fcz) > 0;
        if (home || atHome && !open) {
            double[] p = port(server, f);
            BlockPos quay = p == null ? null : dev.octocraft.logistics.Harbour.quay(level, BlockPos.containing(p[0], 63, p[1]));
            channel = quay == null ? null : dev.octocraft.logistics.Harbour.channel(level, quay);
        }
        double sx = f.x, sz = f.z;
        if (atHome && !open && channel != null) {                   // from the point of the channel nearest the fleet
            int near = 0;
            double best = Double.MAX_VALUE;
            for (int i = 0; i < channel.length; i++) {
                double d = Math.hypot(dev.octocraft.world.Route.x(channel[i]) - f.x, dev.octocraft.world.Route.z(channel[i]) - f.z);
                if (d < best) { best = d; near = i; }
            }
            for (int i = near; i < channel.length; i++) c.way.add(new double[] {dev.octocraft.world.Route.x(channel[i]) + 0.5, dev.octocraft.world.Route.z(channel[i]) + 0.5});
            sx = c.way.getLast()[0];
            sz = c.way.getLast()[1];
        }
        int[] s = chart.nearest((int) Math.floor(sx) >> 4, (int) Math.floor(sz) >> 4, 64, 0);
        double ex = home && channel != null ? dev.octocraft.world.Route.x(channel[channel.length - 1]) : tgt[0], ez = home && channel != null ? dev.octocraft.world.Route.z(channel[channel.length - 1]) : tgt[1];
        int ecx = (int) Math.floor(ex) >> 4, ecz = (int) Math.floor(ez) >> 4;
        int[] g = s == null ? null : chart.nearest(ecx, ecz, 40, chart.basin(s[0], s[1]));
        List<int[]> way = g == null ? null : chart.way(s, g);
        if (way == null) {
            c.none = true;
            c.way.clear();
            return c;
        }
        for (int i = 0; i < way.size(); i++) {
            int[] q = way.get(i);
            if (i == 0 && open && way.size() > 1) continue;         // she is in that chunk already
            boolean there = i == way.size() - 1 && q[0] == ecx && q[1] == ecz && chart.level(ecx, ecz) == 3;
            c.way.add(there ? new double[] {ex, ez} : new double[] {q[0] * 16 + 8, q[1] * 16 + 8});
        }
        if (home && channel != null)
            for (int i = channel.length - 1; i >= 0; i--) c.way.add(new double[] {dev.octocraft.world.Route.x(channel[i]) + 0.5, dev.octocraft.world.Route.z(channel[i]) + 0.5});
        round(level, f, c.way);
        return c;
    }

    /** ships come round in a curve: each corner of the way is cut off and rounded, where the curve keeps to the water */
    private static void round(ServerLevel level, Fleet f, List<double[]> way) {
        List<double[]> out = new ArrayList<>();
        double[] prev = {f.x, f.z};
        for (int i = 0; i < way.size(); i++) {
            double[] p = way.get(i), next = i + 1 < way.size() ? way.get(i + 1) : null;
            double in = Math.hypot(p[0] - prev[0], p[1] - prev[1]), on = next == null ? 0 : Math.hypot(next[0] - p[0], next[1] - p[1]);
            double cut = Math.min(48, Math.min(in, on) * 0.45);
            boolean curve = cut > 4;
            List<double[]> arc = new ArrayList<>();
            if (curve) {
                double ax = p[0] - (p[0] - prev[0]) / in * cut, az = p[1] - (p[1] - prev[1]) / in * cut;
                double bx = p[0] + (next[0] - p[0]) / on * cut, bz = p[1] + (next[1] - p[1]) / on * cut;
                for (int k = 0; k <= 6 && curve; k++) {
                    double u = k / 6.0, v = 1 - u;
                    double[] q = {v * v * ax + 2 * u * v * p[0] + u * u * bx, v * v * az + 2 * u * v * p[1] + u * u * bz};
                    curve = water(level, q[0], q[1]);
                    arc.add(q);
                }
            }
            if (curve) out.addAll(arc);
            else out.add(p);
            prev = p;
        }
        way.clear();
        way.addAll(out);
    }

    /** the fleet's speed: its slowest ship's, a coastal ship's far out at sea, and its admiral's seamanship */
    public static double speed(WorldSnapshot w, Fleet f) {
        double s = f.speed();
        if (openSea(f)) {
            double c = Double.MAX_VALUE;
            for (Fleet.Ship sh : f.ships)
                c = Math.min(c, (sh.cls.coastal() ? ShipClass.OPEN_SEA_SPEED : 1) * (sh.coal <= 0 && !sh.cls.sail() ? sh.cls.sailSpeed() : sh.cls.speed) * (0.6 + 0.4 * sh.share()));
            s = Math.min(s, c);
        }
        Admiral a = w == null ? null : NavalOps.commander(w, f.id);
        return a == null || a.atSchool() ? s : s * a.speedMul();
    }

    /** blocks: a coastal ship this far from any land is in the open sea */
    public static double COAST = 160;
    /** fleets with a coastal ship that are out in the open sea this second */
    private static final Map<UUID, Boolean> OPEN = new HashMap<>();

    /** a fleet with a coastal ship (a monitor) far from land: she is slow, thirsty and shoots badly there */
    public static boolean openSea(Fleet f) { return OPEN.getOrDefault(f.id, false); }

    /** land within COAST blocks of the point (looked for on rings round it) */
    public static boolean nearLand(ServerLevel level, double x, double z) {
        if (!Double.isNaN(TEST_COAST)) return TEST_COAST - x <= COAST;
        for (double r = COAST / 4; r <= COAST + 1; r += COAST / 4)
            for (int i = 0; i < 12; i++) {
                double a = i * Math.PI / 6;
                if (!water(level, x + Math.cos(a) * r, z + Math.sin(a) * r)) return true;
            }
        return false;
    }

    private static void arrived(Fleet f) {
        if ((f.mission == Fleet.Mission.PATROL || f.mission == Fleet.Mission.RAID || f.mission == Fleet.Mission.ESCORT
                || f.mission == Fleet.Mission.STRIKE) && f.points.size() > 1) f.leg = (f.leg + 1) % f.points.size();
    }

    // ---------------------------------------------------------------------------------------------- missions

    private static Map<UUID, Fleet> strikeTarget;

    private static void mission(MinecraftServer server, WorldSnapshot w, Fleet f, long now) {
        switch (f.mission) {
            case BOMBARD -> {
                if (f.status != Fleet.Status.ON_STATION && f.status != Fleet.Status.SAILING) return;
                double guns = bombardGuns(w, f);
                for (Field.Contact c : Field.CONTACTS) {
                    for (Division d : new Division[] {c.attacker(), c.defender()}) {
                        if (!w.fights(d.nation, f.nation)) continue;
                        if (Math.hypot(d.x - f.x, d.z - f.z) > BOMBARD_RANGE) continue;
                        Field.navalBombard(d, guns);
                        shellsAshore(server, f, d, now);
                    }
                }
            }
            case INVASION -> {
                if (f.embarked.isEmpty() || f.points.isEmpty()) return;
                double[] p = f.points.getFirst();
                if (Math.hypot(p[0] - f.x, p[1] - f.z) > 56 && !atEnd(f, p)) return;
                land(server, w, f, p[0], p[1]);
                f.mission = Fleet.Mission.HOLD;
                f.points.clear();
            }
            case RAID -> {
                if (f.status != Fleet.Status.ON_STATION || now - f.lastRaid < 20 * 30) return;
                f.lastRaid = now;
                raid(server, w, f);
            }
            default -> {}
        }
    }

    /** the weight of a fleet's guns on the shore: monitors' count half again, and its admiral's gunnery */
    public static double bombardGuns(WorldSnapshot w, Fleet f) {
        double guns = 0;
        for (Fleet.Ship s : f.ships) guns += s.cls.surface * s.share() * s.cls.bombardWeight();
        Admiral a = NavalOps.commander(w, f.id);
        return a == null || a.atSchool() ? guns : guns * a.fireMul();
    }

    /** the embarked divisions go ashore at the nearest land to the point, disorganised by the landing */
    static void land(MinecraftServer server, WorldSnapshot w, Fleet f, double tx, double tz) {
        ServerLevel level = server.overworld();
        double lx = tx, lz = tz;
        double a = Math.atan2(tz - f.z, tx - f.x);
        for (int i = 0; i < 40; i++) {
            double px = f.x + Math.cos(a) * i * 4, pz = f.z + Math.sin(a) * i * 4;
            if (!water(level, px, pz)) { lx = px; lz = pz; break; }
        }
        int n = 0;
        // the landing craft go in from where the fleet lies (or from 70 blocks out, if she lies further off)
        double off = Math.hypot(lx - f.x, lz - f.z), from = Math.max(40, Math.min(off, 70));
        double ux = off < 1 ? 0 : (f.x - lx) / off, uz = off < 1 ? 0 : (f.z - lz) / off;
        long now = level.getGameTime();
        int count = f.embarked.size();
        for (UUID id : f.embarked) {
            for (Division d : w.divisions) {
                if (!d.id.equals(id)) continue;
                double across = (n - (count - 1) / 2.0) * 40.0;      // each division its own stretch of beach
                // its place: well up from the waterline (the craft run in to the sand below it; its vehicles and
                // transports park behind its line, and that should still be dry land)
                double bx = lx - uz * across - ux * 24, bz = lz + ux * across - uz * 24;
                double wx = lx - uz * across, wz = lz + ux * across;  // its stretch of the waterline
                Landings.start(d, wx + ux * from, wz + uz * from, bx, bz, now);
                n++;
            }
        }
        f.embarked.clear();
        tell(server, w, f.nation, f.name + " is putting " + n + (n == 1 ? " division" : " divisions") + " ashore at " + (int) lx + ", " + (int) lz
                + ": the landing craft are going in.");
    }

    /** the share of the division's line squads that are marines */
    static double marineShare(Division d) {
        int line = 0, marines = 0;
        for (String s : d.slots) {
            var u = dev.octocraft.war.UnitType.ALL.get(s);
            if (u == null || u.support()) continue;
            line++;
            if (u.tags().contains(dev.octocraft.war.UnitType.Tag.MARINE)) marines++;
        }
        return line == 0 ? 0 : (double) marines / line;
    }

    /** a raiding fleet on station sinks enemy merchant shipping on the sea lanes near it (supply lines by ship) */
    private static void raid(MinecraftServer server, WorldSnapshot w, Fleet f) {
        double power = 0;
        for (Fleet.Ship s : f.ships) power += s.cls.surface * s.share() * s.cls.raidWeight();
        Admiral adm = NavalOps.commander(w, f.id);
        double mul = adm == null || adm.atSchool() ? 1 : adm.raidMul();
        for (var fr : new ArrayList<>(w.freight)) {
            if (fr.nation == null || !w.fights(fr.nation, f.nation)) continue;
            var frc = dev.octocraft.town.Defs.CARRIERS.server().get(fr.carrier);
            if (frc == null || !frc.mode().equals("sea")) continue;
            if (!near(server, fr.from, f, 900) && !near(server, fr.to, f, 900)) continue;
            // escorts on the lane spoil the attack
            double escort = 0;
            for (Fleet e : w.fleets)
                if (e.nation.equals(fr.nation) && e.mission == Fleet.Mission.ESCORT && Math.hypot(e.x - f.x, e.z - f.z) < 400)
                    for (Fleet.Ship s : e.ships) escort += s.cls.surface * 0.3 * s.cls.escortWeight();
            double chance = Math.min(0.9, Math.min(0.8, power / 60.0) * mul) * (1 - Math.min(0.85, escort / 40.0));
            if (RND.nextDouble() < chance) {
                w.freight.remove(fr);
                tell(server, w, f.nation, f.name + " sank an enemy " + frc.name().toLowerCase() + " and its cargo.");
                tell(server, w, fr.nation, "A " + frc.name().toLowerCase() + " of ours was sunk by enemy raiders near " + (int) f.x + ", " + (int) f.z + ".");
                dev.octocraft.logistics.LogisticsService.changed();
                return;
            }
        }
    }

    private static boolean near(MinecraftServer server, UUID town, Fleet f, double r) {
        var t = OctoWorld.get(server).town(town);
        return t.isPresent() && Math.hypot(t.get().centre().getX() - f.x, t.get().centre().getZ() - f.z) < r;
    }

    /** in port: each damaged ship mends 5 % every 5 s, paid from the home town: steel for armoured ships, timber for wooden ones */
    /** a rebuilt ship leaves the slip with this share of her hull and crew: she works up in port before she is fit for sea */
    public static double REFIT_HULL = 0.25;

    /** what rebuilding a ship as her next type costs: the new ship's materials less what the old hull saves */
    static Map<dev.octocraft.town.ItemReq, Integer> refitCost(ShipClass old) {
        ShipClass to = old.next();
        Map<dev.octocraft.town.ItemReq, Integer> out = new java.util.LinkedHashMap<>();
        var dock = to == null ? null : dev.octocraft.town.BuildingTypes.get(dev.octocraft.Octocraft.id("naval_dockyard")).flatMap(e -> e.type().production()).orElse(null);
        if (dock != null) for (var r : dock.recipes()) if (r.id().equals(to.item)) r.inputs().forEach((k, v) -> out.put(k, (int) Math.ceil(v * (1 - old.refitSaves()))));
        return out;
    }

    /** every ship of these fleets, in a home port with a naval dockyard, is rebuilt as the next type of her kind as far as the town's stock goes */
    private static String refit(ServerPlayer p, MinecraftServer server, WorldSnapshot w, dev.octocraft.world.Nation n, List<Fleet> mine) {
        if (mine.isEmpty()) return "Select a fleet first.";
        int done = 0;
        String why = null;
        for (Fleet f : mine) {
            if (f.status != Fleet.Status.IN_PORT || f.home == null) { why = f.name + " must be in its home port."; continue; }
            if (!f.embarked.isEmpty()) { why = f.name + " has troops aboard."; continue; }
            TownState st = TownData.get(server).state(f.home);
            if (st.buildings.stream().noneMatch(b -> b.complete && b.type.getPath().equals("naval_dockyard"))) { why = "Her home port has no naval dockyard."; continue; }
            for (int i = 0; i < f.ships.size(); i++) {
                Fleet.Ship s = f.ships.get(i);
                ShipClass to = s.cls.next();
                if (to == null) { if (why == null) why = "There is no later type to rebuild her as."; continue; }
                if (!dev.octocraft.world.tech.TechService.allowed(w, n, "recipe:" + to.item)) { why = dev.octocraft.world.tech.TechService.refusal(w, n, "recipe:" + to.item, to.title()); continue; }
                var cost = refitCost(s.cls);
                if (cost.isEmpty()) continue;
                String lacks = cost.entrySet().stream().filter(e -> st.count(e.getKey()) < e.getValue())
                        .map(e -> (e.getValue() - st.count(e.getKey())) + " " + e.getKey().label()).collect(java.util.stream.Collectors.joining(", "));
                if (!lacks.isEmpty()) { why = s.name + " as a " + to.title().toLowerCase(java.util.Locale.ROOT) + " still needs " + lacks + "."; continue; }
                cost.forEach(st::take);
                Fleet.Ship b = new Fleet.Ship(to, s.name);                     // she keeps her name, and an admiral's flag
                b.id = s.id;
                b.hp = to.hp * REFIT_HULL;
                b.crew = Math.min(s.crew, 0.5);
                b.coal = Math.min(s.coal, to.bunker());
                f.ships.set(i, b);
                done++;
            }
        }
        if (done > 0) {
            TownData.get(server).setDirty();
            p.displayClientMessage(net.minecraft.network.chat.Component.literal(done + (done == 1 ? " ship" : " ships") + " rebuilt: fitting out in port before they can fight"), false);
            return null;
        }
        return why;
    }

    private static void repair(MinecraftServer server, WorldSnapshot w, Fleet f) {
        if (server.overworld().getGameTime() % 100 != 0 || f.home == null) return;
        TownState st = TownData.get(server).state(f.home);
        boolean any = false;
        for (Fleet.Ship s : f.ships) {
            if (s.hp >= s.cls.hp) continue;
            var mat = s.cls.steel() ? dev.octocraft.registry.ModItems.STEEL_INGOT.get() : dev.octocraft.registry.ModItems.NAVAL_TIMBER.get();
            if (st.take(mat, s.cls.repairSteel) < s.cls.repairSteel) continue;
            Admiral adm = NavalOps.commander(w, f.id);
            s.hp = Math.min(s.cls.hp, s.hp + s.cls.hp * 0.05 * (adm == null || adm.atSchool() ? 1 : adm.repairMul()));
            any = true;
        }
        // new hands and new canvas (free): a prize's crew made up, shot-away rigging replaced
        for (Fleet.Ship s : f.ships) {
            s.crew = Math.min(1, s.crew + CREW_REFIT);
            s.sails = Math.min(1, s.sails + SAIL_REFIT);
        }
        // coal: the bunkers, then the landing ships' holds for coaling at sea
        any |= coalShips(st, f, 100);
        any |= coalHolds(st, f, 200);
        if (f.resume != null && f.mission == Fleet.Mission.RETURN && f.coalShare() > 0.97) {
            f.mission = f.resume;
            f.resume = null;
            f.leg = 0;
            f.status = Fleet.Status.SAILING;
            tell(server, w, f.nation, f.name + " has coaled and is putting back to sea.");
        }
        if (any) dev.octocraft.vehicle.Supply.syncTown(server, f.home, st);
    }

    /** in her home port, every 5 s: the share of her crew made up, and of her sails and rigging replaced */
    public static double CREW_REFIT = 0.08, SAIL_REFIT = 0.1;

    // ---------------------------------------------------------------------------------------------- coal

    /** keeping steam up costs coal even lying still: as if steaming this share of her best speed */
    public static double IDLE_BURN = 0.085;
    /** at sea: a ship coals from the fleet's holds (or a friendly fleet alongside) this much a second */
    public static int COAL_RATE = 20;
    /** blocks: friendly fleets this near pass coal across */
    public static final double ALONGSIDE = 40;

    private static dev.octocraft.town.ItemReq coalReq;

    private static dev.octocraft.town.ItemReq coal() {
        if (coalReq == null) coalReq = dev.octocraft.town.ItemReq.parse("#minecraft:coals").getOrThrow();
        return coalReq;
    }

    /** a second's steaming: the distance sailed, or keeping steam up (in battle: full ahead) */
    static void steam(Fleet f, double moved) { steam(f, moved, 1); }

    /** {@code mul}: the admiral's economy; a coastal ship in the open sea burns OPEN_SEA_BURN times as much */
    static void steam(Fleet f, double moved, double mul) {
        if (f.status == Fleet.Status.IN_PORT) return;
        boolean open = openSea(f);
        for (Fleet.Ship s : f.ships) {
            // in a tactical battle the battle burns her coal by the block (NavalBattle): here only steam kept up
            double d = NavalBattles.of(f.id) != null ? s.cls.speed * PACE * 20 * IDLE_BURN
                    : f.fighting != null ? s.cls.speed * 20 : Math.max(moved, s.cls.speed * PACE * 20 * IDLE_BURN);
            double m = mul * (open && s.cls.coastal() ? ShipClass.OPEN_SEA_BURN : 1);
            s.coal = Math.max(0, s.coal - s.cls.burn() * d / 1000 * m);
        }
    }

    /** fleets lying alongside another to coal: they keep station until their bunkers are filled */
    private static final java.util.Set<UUID> COALING = new java.util.HashSet<>();

    /** at sea: coaling from the fleet's own holds or a friendly fleet alongside, and turning for home when short */
    private static void bunkers(MinecraftServer server, WorldSnapshot w, Fleet f) {
        COALING.remove(f.id);
        if (f.fighting == null && f.status != Fleet.Status.SAILING && f.coalShare() < 0.97 && foreignPort(server, w, f)) return;
        if (f.fighting == null) {
            for (Fleet.Ship s : f.ships) {
                if (s.coalShare() > 0.6) continue;
                int want = (int) Math.min(COAL_RATE, s.cls.bunker() - s.coal);
                int got = Math.min(want, f.spareCoal());
                if (got > 0) { f.stores.merge(Fleet.COAL, -got, Integer::sum); s.coal += got; want -= got; }
                if (want <= 0) continue;
                for (Fleet o : w.fleets) {                                     // replenishment from a friendly fleet alongside
                    if (o == f || o.fighting != null || o.spareCoal() <= 0) continue;
                    if (!o.nation.equals(f.nation) && w.relation(o.nation, f.nation) != Relation.ALLIANCE) continue;
                    if (Math.hypot(o.x - f.x, o.z - f.z) > ALONGSIDE) continue;
                    int g = Math.min(want, o.spareCoal());
                    o.stores.merge(Fleet.COAL, -g, Integer::sum);
                    o.stores.remove(Fleet.COAL, 0);
                    s.coal += g;
                    want -= g;
                    COALING.add(f.id);
                    if (want <= 0) break;
                }
            }
            f.stores.remove(Fleet.COAL, 0);
        }
        if (f.mission == Fleet.Mission.RETURN || f.home == null || f.status == Fleet.Status.RETREATING) return;
        double[] home = port(server, f);
        if (home == null) return;
        double way = Math.hypot(home[0] - f.x, home[1] - f.z) * 1.3 + 150;        // round the coast, and a margin
        if (f.range() >= way) return;
        boolean wasDead = f.deadInWater();
        f.resume = f.mission;
        f.mission = Fleet.Mission.RETURN;
        tell(server, w, f.nation, f.name + (wasDead ? " is out of coal and lying stopped at " + (int) f.x + ", " + (int) f.z
                + ": send a fleet with landing ships carrying coal alongside." : " is running short of coal (" + Math.round(f.coalShare() * 100)
                + " %) and turning for home to coal."));
    }

    /**
     * lying off a port of our own or an ally's that isn't the fleet's home: coal there, paid from that town's stock,
     * holding station until the bunkers are full. True if a port was found (coaling or not).
     */
    private static boolean foreignPort(MinecraftServer server, WorldSnapshot w, Fleet f) {
        for (var t : OctoWorld.get(server).towns()) {
            if (t.id().equals(f.home) || t.nation() == null) continue;
            if (!t.nation().equals(f.nation) && w.relation(t.nation(), f.nation) != Relation.ALLIANCE) continue;
            TownState st = TownData.get(server).state(t.id());
            BlockPos p = LogisticsService.terminal(st, Octocraft.id("port"));
            if (p == null || Math.hypot(p.getX() + 0.5 - f.x, p.getZ() + 0.5 - f.z) > PORT_RANGE) continue;
            COALING.add(f.id);
            if (server.overworld().getGameTime() % 100 == 0) {
                boolean any = coalShips(st, f, 100);
                any |= coalHolds(st, f, 200);
                if (any) dev.octocraft.vehicle.Supply.syncTown(server, t.id(), st);
            }
            return true;
        }
        return false;
    }

    /** port: fill the ships' bunkers from the town's coal, at most {@code max} a ship; true if any went aboard */
    private static boolean coalShips(TownState st, Fleet f, int max) {
        boolean any = false;
        for (Fleet.Ship s : f.ships) {
            int want = (int) Math.min(max, Math.floor(s.cls.bunker() - s.coal));
            if (want <= 0) continue;
            int got = st.take(coal(), want);
            if (got <= 0) break;
            s.coal += got;
            any = true;
        }
        return any;
    }

    /** port: the landing ships' holds take on coal for the fleet */
    private static boolean coalHolds(TownState st, Fleet f, int max) {
        int cap = 0;
        for (Fleet.Ship s : f.ships) cap += s.cls.spareCoal();
        int want = Math.min(max, cap - f.spareCoal());
        if (want <= 0) return false;
        int got = st.take(coal(), want);
        if (got <= 0) return false;
        f.stores.merge(Fleet.COAL, got, Integer::sum);
        return true;
    }

    // ---------------------------------------------------------------------------------------------- battle

    /** can fleet a see fleet b */
    static boolean sees(Fleet a, Fleet b, double dist) {
        double range = 120 + a.best(c -> c.detection) * 14 + b.best(c -> c.visibility) * 4;
        if (b.ships.stream().allMatch(s -> s.cls == ShipClass.SUBMARINE)) range *= a.ships.stream().anyMatch(s -> s.cls.hunter()) ? 0.6 : 0.25;   // a periscope
        return dist <= range;
    }

    private static boolean aggressive(Fleet f) {
        return switch (f.mission) { case STRIKE, PATROL, RAID, ESCORT -> f.status != Fleet.Status.RETREATING; default -> false; };
    }

    private static void battles(MinecraftServer server, WorldSnapshot w) {
        strikeTarget = new HashMap<>();
        List<Fleet> all = w.fleets;
        for (int i = 0; i < all.size(); i++) {
            for (int j = 0; j < all.size(); j++) {
                if (i == j) continue;
                Fleet a = all.get(i), b = all.get(j);
                if (!w.fights(a.nation, b.nation)) continue;
                double d = Math.hypot(a.x - b.x, a.z - b.z);
                if (a.mission == Fleet.Mission.STRIKE && sees(a, b, d) && inArea(a, b)) {
                    Fleet cur = strikeTarget.get(a.id);
                    if (cur == null || Math.hypot(cur.x - a.x, cur.z - a.z) > d) strikeTarget.put(a.id, b);
                }
                if (i > j || d > ENGAGE) continue;
                boolean fight = aggressive(a) || aggressive(b) || d < ENGAGE * 0.5;
                if (!fight) continue;
                boolean aSees = sees(a, b, d), bSees = sees(b, a, d);
                if (!aSees && !bSees) continue;
                NavalBattles.engage(server, w, a, b);                  // fought out ship by ship (NavalBattle)
            }
        }
        NavalBattles.reinforce(server, w);
        // fleets in a tactical battle are fighting: their enemy is any hostile fleet in it
        for (NavalBattle n : NavalBattles.ACTIVE)
            for (NavalBattle.Warship s : n.ships) {
                Fleet f = NavalOps.fleet(w, s.fleet);
                if (f == null || f.fighting != null) continue;
                for (NavalBattle.Warship o : n.ships)
                    if (o.side != s.side) { f.fighting = o.fleet; break; }
                if (f.fighting != null) f.status = f.status == Fleet.Status.RETREATING ? Fleet.Status.RETREATING : Fleet.Status.IN_BATTLE;
            }
        for (Fleet f : all) {
            Admiral adm = NavalOps.commander(w, f.id);
            double brk = adm == null || adm.atSchool() ? 0.35 : adm.breakOff();
            if (f.fighting != null && adm != null && !adm.atSchool()) NavalOps.inBattle(server, w, adm, f, server.overworld().getGameTime());
            if (f.fighting != null && f.strengthShare() < brk && f.mission != Fleet.Mission.RETURN) {
                f.mission = Fleet.Mission.RETURN;
                f.status = Fleet.Status.RETREATING;
                tell(server, w, f.nation, f.name + " is badly damaged and breaking off for home.");
            }
        }
    }

    /**
     * the reason shipping to or from the port at {@code quay} is stopped: an enemy fleet at sea within
     * {@link #BLOCKADE} of it that our own fleets there don't match; null if the way is open
     */
    public static String blockade(WorldSnapshot w, UUID nation, net.minecraft.core.BlockPos quay, String port) {
        if (nation == null || quay == null) return null;
        double enemy = 0, ours = 0;
        Fleet worst = null;
        for (Fleet f : w.fleets) {
            if (f.ships.isEmpty()) continue;
            if (Math.hypot(f.x - quay.getX(), f.z - quay.getZ()) > BLOCKADE) continue;
            // ours count lying in the harbour too; the enemy's only at sea
            if (f.nation.equals(nation) || w.relation(nation, f.nation) == Relation.ALLIANCE) ours += blockadeStrength(w, f);
            else if (f.status != Fleet.Status.IN_PORT && w.fights(nation, f.nation)) {
                enemy += blockadeStrength(w, f);
                if (worst == null || f.strength() > worst.strength()) worst = f;
            }
        }
        if (worst == null || ours >= enemy) return null;
        var n = w.nations.get(worst.nation);
        return port + " is blockaded by " + (n == null ? "an enemy" : n.name) + "'s fleet";
    }

    /** a fleet's weight in a blockade: its ships' hit points (frigates count more), times its admiral's blockading */
    public static double blockadeStrength(WorldSnapshot w, Fleet f) {
        double s = 0;
        for (Fleet.Ship sh : f.ships) s += sh.hp * sh.cls.blockadeWeight();
        Admiral a = NavalOps.commander(w, f.id);
        return a == null || a.atSchool() ? s : s * a.blockadeMul();
    }

    /**
     * where a bombarded division stands in loaded country, the shells really land: every 5 s, a salvo of craters
     * round it sized by the heaviest gun in the fleet (a battleship's 40 cm tears up streets)
     */
    private static void shellsAshore(MinecraftServer server, Fleet f, Division d, long now) {
        if (now % 100 != 0) return;
        ServerLevel level = server.overworld();
        if (!level.isLoaded(net.minecraft.core.BlockPos.containing(d.x, 64, d.z))) return;
        float best = 0;
        int barrels = 0;
        for (Fleet.Ship s : f.ships) {
            var g = dev.octocraft.vehicle.Armour.gun(s.cls.model);
            if (g == null || s.cls.surface <= 0) continue;
            best = Math.max(best, g.heRadius());
            barrels++;
        }
        if (best <= 0) return;
        int shells = Math.min(6, 1 + barrels);
        for (int i = 0; i < shells; i++) {
            double x = d.x + (RND.nextDouble() - 0.5) * 60, z = d.z + (RND.nextDouble() - 0.5) * 60;
            int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
            level.playSound(null, x, y + 8, z, dev.octocraft.registry.ModSounds.SHELL_WHISTLE.get(), net.minecraft.sounds.SoundSource.HOSTILE, 8f,
                    0.8f + RND.nextFloat() * 0.2f);
            INCOMING.add(new double[] {x, y, z, best * dev.octocraft.vehicle.Ballistics.HEAVY_NAVAL, now + 32 + RND.nextInt(10)});
        }
    }

    /** naval shells whistling in: x, y, z, power, the tick they land */
    private static final List<double[]> INCOMING = new ArrayList<>();

    private static void landShells(ServerLevel level, long now) {
        for (var it = INCOMING.iterator(); it.hasNext(); ) {
            double[] s = it.next();
            if (now < s[4]) continue;
            it.remove();
            if (!level.isLoaded(net.minecraft.core.BlockPos.containing(s[0], s[1], s[2]))) continue;
            dev.octocraft.vehicle.Ballistics.heavyBlast(level, s[0], s[1], s[2], (float) s[3]);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.EXPLOSION_EMITTER, s[0], s[1], s[2], 1, 0, 0, 0, 0);
            level.playSound(null, s[0], s[1], s[2], dev.octocraft.registry.ModSounds.EXPLOSION.get(), net.minecraft.sounds.SoundSource.HOSTILE, 10f, 0.7f);
        }
    }

    private static boolean inArea(Fleet a, Fleet b) {
        if (a.points.isEmpty()) return true;
        for (double[] p : a.points) if (Math.hypot(p[0] - b.x, p[1] - b.z) < 400) return true;
        return false;
    }

    // ---------------------------------------------------------------------------------------------- orders

    public static void command(ServerPlayer p, int op, List<String> ids, List<Double> pts, String arg, boolean queue) {
        MinecraftServer server = p.server;
        WorldSnapshot w = OctoWorldData.get(server).state;
        Nation n = w.nationOf(p.getUUID());
        if (n == null || op < 0 || op >= Op.values().length) return;
        Op o = Op.values()[op];
        List<Fleet> mine = new ArrayList<>();
        for (Fleet f : w.fleets) if (f.nation.equals(n.id) && ids.contains(f.id.toString())) mine.add(f);
        String msg = switch (o) {
            case CREATE -> create(server, w, n, arg);
            case MISSION -> {
                Fleet.Mission m;
                try { m = Fleet.Mission.valueOf(arg); } catch (IllegalArgumentException e) { yield "Unknown mission."; }
                for (Fleet f : mine) {
                    if (!queue) f.points.clear();
                    for (int i = 0; i + 1 < pts.size(); i += 2) f.points.add(new double[] {pts.get(i), pts.get(i + 1)});
                    f.mission = m;
                    f.resume = null;
                    f.region = null;
                    f.leg = 0;
                    if (f.status == Fleet.Status.RETREATING && m != Fleet.Mission.RETURN) f.status = Fleet.Status.SAILING;
                }
                NavalOps.directOrder(server, w, mine);                  // out of their admiral's hands
                yield mine.isEmpty() ? "No fleet selected." : null;
            }
            case RENAME -> {
                String name = dev.octocraft.war.Officer.clean(arg);
                if (name == null) yield "A fleet's name is 1 to " + dev.octocraft.war.Officer.NAME_MAX + " letters, numbers and simple punctuation.";
                for (Fleet f : mine) f.name = name;
                yield null;
            }
            case RENAME_SHIP -> renameShip(mine, arg);
            case FORMATION -> {
                for (Fleet f : mine) f.formation = Formation.of(arg);
                yield mine.isEmpty() ? "No fleet selected." : null;
            }
            case BATTLE -> NavalBattles.order(w, n, ids, pts, arg);
            case ADVISE -> {
                String[] a = (arg == null ? "" : arg).split("\\|");
                if (a.length < 2) yield "Which admiral?";
                if (!n.may(p.getUUID(), dev.octocraft.world.Council.Power.ARMY)) yield "Only the nation's leader commands the admirals.";
                yield NavalOps.advise(server, w, n, a[0], a[1]);
            }
            case ENGAGE -> giveBattle(server, w, n, ids);
            case DISBAND -> disband(server, w, mine);
            case REFIT -> refit(p, server, w, n, mine);
            case EMBARK -> embark(w, mine, ids);
            case MERGE -> {
                if (mine.size() < 2) yield "Select two fleets or more to merge.";
                Fleet a = mine.getFirst();
                for (Fleet b : mine.subList(1, mine.size())) {
                    if (Math.hypot(a.x - b.x, a.z - b.z) > 120) continue;
                    a.ships.addAll(b.ships);
                    a.embarked.addAll(b.embarked);
                    b.stores.forEach((k, c) -> a.stores.merge(k, c, Integer::sum));
                    b.stores.clear();
                    b.ships.clear();
                    b.embarked.clear();
                }
                w.fleets.removeIf(f -> f.ships.isEmpty());
                yield null;
            }
            case LAND -> {
                for (Fleet f : mine) if (!f.embarked.isEmpty()) land(server, w, f, pts.size() >= 2 ? pts.get(0) : f.x, pts.size() >= 2 ? pts.get(1) : f.z);
                yield null;
            }
        };
        if (msg != null) p.displayClientMessage(Component.literal(msg), true);
        OctoWorldData.get(server).setDirty();
    }

    /** blocks: a fleet can give battle to an enemy fleet this near (it sees) whatever their missions */
    public static double GIVE_BATTLE = 160;

    /** the player gives battle: ids his fleet(s) and the enemy fleet; within GIVE_BATTLE and seen, they fight now */
    static String giveBattle(MinecraftServer server, WorldSnapshot w, Nation n, List<String> ids) {
        Fleet enemy = null;
        List<Fleet> own = new ArrayList<>();
        for (Fleet f : w.fleets) {
            if (!ids.contains(f.id.toString())) continue;
            if (f.nation.equals(n.id)) own.add(f);
            else if (w.fights(n.id, f.nation)) enemy = f;
        }
        if (own.isEmpty() || enemy == null) return "Select your fleet and pick an enemy fleet at war with you.";
        int n0 = 0;
        for (Fleet f : own) {
            double d = Math.hypot(f.x - enemy.x, f.z - enemy.z);
            if (d > GIVE_BATTLE || !sees(f, enemy, d) || f.status == Fleet.Status.IN_PORT) continue;
            NavalBattles.engage(server, w, f, enemy);
            n0++;
        }
        return n0 == 0 ? "Too far off: a fleet gives battle to an enemy within " + Math.round(GIVE_BATTLE) + " blocks that it can see (send it on a strike first)." : null;
    }

    /** renames one ship: arg "ship id|name" (checked like a general's name) */
    public static String renameShip(List<Fleet> fleets, String arg) {
        String[] p = (arg == null ? "" : arg).split("\\|", 2);
        if (p.length < 2) return "Which ship?";
        String name = dev.octocraft.war.Officer.clean(p[1]);
        if (name == null) return "A ship's name is 1 to " + dev.octocraft.war.Officer.NAME_MAX + " letters, numbers and simple punctuation.";
        for (Fleet f : fleets)
            for (Fleet.Ship s : f.ships)
                if (s.id.toString().equals(p[0])) { s.name = name; return null; }
        return "No such ship.";
    }

    /** a fleet from the warships in a port town's stock: arg "town id" or "town id|destroyer=2,cruiser=1" */
    static String create(MinecraftServer server, WorldSnapshot w, Nation n, String arg) {
        if (arg.isBlank()) {                                  // every port town of the nation with warships in stock
            List<String> out = new ArrayList<>();
            for (TownRecord t : new ArrayList<>(OctoWorld.get(server).towns())) {
                if (!n.id.equals(t.nation())) continue;
                TownState st = TownData.get(server).state(t.id());
                if (LogisticsService.terminal(st, Octocraft.id("port")) == null) continue;
                boolean any = false;
                for (ShipClass c : ShipClass.values()) any |= st.count(TownState.item("octocraft:" + c.item)) > 0;
                if (any) out.add(create(server, w, n, t.id().toString()));
            }
            return out.isEmpty() ? "No port of yours has warships in stock: build them at a naval dockyard." : String.join(" ", out);
        }
        String[] parts = arg.split("\\|", 2);
        UUID town;
        try { town = UUID.fromString(parts[0]); } catch (IllegalArgumentException e) { return "No such town."; }
        var t = OctoWorld.get(server).town(town);
        if (t.isEmpty() || !n.id.equals(t.get().nation())) return "That isn't your town.";
        TownState st = TownData.get(server).state(town);
        BlockPos port = LogisticsService.terminal(st, Octocraft.id("port"));
        if (port == null) return t.get().name() + " has no port.";
        Map<ShipClass, Integer> want = new HashMap<>();
        if (parts.length > 1) {
            for (String kv : parts[1].split(",")) {
                String[] e = kv.split("=");
                ShipClass c = ShipClass.byItem(e[0].strip());
                if (c != null) want.put(c, e.length > 1 ? Integer.parseInt(e[1].strip()) : 1);
            }
        } else {
            for (ShipClass c : ShipClass.values()) want.put(c, Integer.MAX_VALUE);
        }
        return launch(server, w, n, t.get(), st, port, want, nextName(w, n));
    }

    /** a fleet called {@code name} from up to these many ships of each class in the port town's stock, coaled at the quay */
    static String launch(MinecraftServer server, WorldSnapshot w, Nation n, TownRecord t, TownState st, BlockPos port, Map<ShipClass, Integer> want, String name) {
        Fleet f = new Fleet(UUID.randomUUID(), n.id, name);
        f.home = t.id();
        f.x = port.getX() + 0.5;
        f.z = port.getZ() + 0.5;
        for (var e : want.entrySet()) {
            var item = TownState.item("octocraft:" + e.getKey().item);
            int have = Math.min(st.count(item), e.getValue());
            int got = st.take(item, have);
            for (int i = 0; i < got; i++) f.ships.add(new Fleet.Ship(e.getKey(), ShipNames.pick(n.culture, e.getKey(), taken(w, n.id, f), RND)));
        }
        if (f.ships.isEmpty()) return "No warships in " + t.name() + "'s stock.";
        for (Fleet.Ship s : f.ships) s.coal = 0;                       // laid-up ships' bunkers are empty: they coal at the quay
        coalShips(st, f, Integer.MAX_VALUE);
        coalHolds(st, f, Integer.MAX_VALUE);
        w.fleets.add(f);
        dev.octocraft.vehicle.Supply.syncTown(server, t.id(), st);
        String coaled = f.coalShare() < 0.99 ? " Short of coal: " + Math.round(f.coalShare() * 100) + " % (it coals in port as coal comes in)." : "";
        return f.name + " formed at " + t.name() + " with " + f.ships.size() + (f.ships.size() == 1 ? " ship." : " ships.") + coaled;
    }

    /** fleets in their home port: the ships go back into the town's stock */
    static String disband(MinecraftServer server, WorldSnapshot w, List<Fleet> fleets) {
        int n = 0;
        for (Fleet f : fleets) {
            if (f.status != Fleet.Status.IN_PORT || f.home == null || !f.embarked.isEmpty()) continue;
            TownState st = TownData.get(server).state(f.home);
            for (Fleet.Ship s : f.ships) st.stockpile.merge("octocraft:" + s.cls.item, 1, Integer::sum);    // laid up at the quay: always fits
            f.stores.forEach((k, c) -> st.stockpile.merge(k, c, Integer::sum));                           // and her stores ashore
            int bunkered = 0;
            for (Fleet.Ship s : f.ships) bunkered += (int) Math.floor(s.coal);
            if (bunkered > 0) st.stockpile.merge(Fleet.COAL, bunkered, Integer::sum);                       // and the coal in her bunkers
            dev.octocraft.vehicle.Supply.syncTown(server, f.home, st);
            w.fleets.remove(f);
            n++;
        }
        return n == 0 ? "Only a fleet in its home port with nobody aboard can be laid up." : null;
    }

    /** ids: the fleet, then the divisions to take aboard (they must be within 120 blocks of it) */
    public static String embark(WorldSnapshot w, List<Fleet> fleets, List<String> ids) {
        if (fleets.size() != 1) return "Select one fleet and the divisions to embark.";
        Fleet f = fleets.getFirst();
        int room = f.capacity() - f.embarked.size(), n = 0;
        if (room <= 0) return f.name + " has no room: a clipper carries two, a steel steamer four, a troopship six.";
        for (Division d : w.divisions) {
            if (n >= room) break;
            if (!d.nation.equals(f.nation) || !ids.contains(d.id.toString()) || !d.embarked.isEmpty() || d.stationed()) continue;
            if (Math.hypot(d.x - f.x, d.z - f.z) > 120) continue;
            d.embarked = f.id.toString();
            d.placed = true;
            d.order = dev.octocraft.war.Order.hold();
            f.embarked.add(d.id);
            n++;
        }
        return n == 0 ? "No division of yours within 120 blocks to embark." : f.name + " took " + n + " aboard.";
    }

    private static String nextName(WorldSnapshot w, Nation n) {
        int k = 1;
        for (Fleet f : w.fleets) if (f.nation.equals(n.id)) k++;
        return dev.octocraft.war.ArmyService.ordinal(k) + " Fleet";
    }

    /** ship names afloat in the nation's fleets and the one being formed */
    private static java.util.Set<String> taken(WorldSnapshot w, UUID nation, Fleet forming) {
        java.util.Set<String> out = ShipNames.afloat(w, nation);
        for (Fleet.Ship s : forming.ships) out.add(s.name);
        return out;
    }

    // ---------------------------------------------------------------------------------------------- the map

    /** what the nation's map shows: its own fleets, and enemy fleets it can see */
    public static ListTag live(MinecraftServer server, WorldSnapshot w, UUID nation) {
        ListTag out = new ListTag();
        for (Fleet f : w.fleets) {
            boolean own = nation != null && (f.nation.equals(nation) || w.relation(f.nation, nation) == Relation.ALLIANCE);
            if (!own && !visible(w, nation, f)) continue;
            CompoundTag t = new CompoundTag();
            t.putString("id", f.id.toString());
            t.putUUID("nation", f.nation);
            t.putBoolean("own", nation != null && f.nation.equals(nation));
            t.putString("name", f.name);
            t.putDouble("x", f.x);
            t.putDouble("z", f.z);
            t.putFloat("h", f.heading);
            t.putString("symbol", f.symbol());
            t.putString("mission", f.mission.name());
            t.putString("status", f.status.name());
            t.putFloat("strength", (float) f.strengthShare());
            t.putInt("embarked", f.embarked.size());
            t.putInt("capacity", f.capacity());
            t.putInt("priority", f.priority);
            t.putString("formation", f.formation.name());
            if (t.getBoolean("own")) {
                t.putFloat("coal", (float) f.coalShare());
                t.putInt("range", (int) f.range());
                if (f.deadInWater()) t.putBoolean("dead", true);
            }
            if (f.region != null) t.putString("region", f.region.toString());
            if (f.fighting != null) t.putString("fighting", f.fighting.toString());
            StringBuilder sb = new StringBuilder();
            for (ShipClass c : ShipClass.values()) {
                int k = f.count(c);
                if (k > 0) sb.append(sb.isEmpty() ? "" : ", ").append(k).append(' ').append(c == ShipClass.MAN_OF_WAR && k > 1 ? "men-of-war" : c.title() + (k > 1 ? "s" : ""));
            }
            t.putString("ships", sb.toString());
            ListTag names = new ListTag();                              // her ships by name: "id|name|class|hull %"
            for (Fleet.Ship sh : f.ships)
                names.add(net.minecraft.nbt.StringTag.valueOf(sh.id + "|" + sh.name + "|" + sh.cls.title() + "|" + Math.round(sh.share() * 100)));
            t.put("shipNames", names);
            Admiral adm = NavalOps.commander(w, f.id);
            if (adm != null) {
                t.putString("admiral", adm.title());
                t.putString("admiralId", adm.id.toString());
                if (adm.flagship != null && f.ship(adm.flagship) != null) t.putString("flagship", adm.flagship.toString());
            }
            if (openSea(f)) t.putBoolean("openSea", true);
            NavalBattles.live(t, f, own);                                // its ships in a tactical battle
            if (adm != null && adm.adviseOnly) t.putBoolean("advising", true);
            if (t.getBoolean("own")) {
                ListTag pts = new ListTag();
                for (double[] p : f.points) {
                    CompoundTag pt = new CompoundTag();
                    pt.putDouble("x", p[0]);
                    pt.putDouble("z", p[1]);
                    pts.add(pt);
                }
                t.put("points", pts);
            }
            out.add(t);
        }
        return out;
    }

    static boolean visible(WorldSnapshot w, UUID nation, Fleet f) {
        if (nation == null) return false;
        for (Fleet o : w.fleets) {
            if (!o.nation.equals(nation) && w.relation(o.nation, nation) != Relation.ALLIANCE) continue;
            if (sees(o, f, Math.hypot(o.x - f.x, o.z - f.z))) return true;
        }
        Nation owner = w.owner(net.minecraft.world.level.ChunkPos.asLong((int) Math.floor(f.x) >> 4, (int) Math.floor(f.z) >> 4));
        if (owner != null && (owner.id.equals(nation) || w.relation(owner.id, nation) == Relation.ALLIANCE)) return true;
        for (Division d : w.divisions)
            if ((d.nation.equals(nation)) && d.embarked.isEmpty() && Math.hypot(d.x - f.x, d.z - f.z) < 160) return true;
        return false;
    }

    static void tell(MinecraftServer server, WorldSnapshot w, UUID nation, String msg) {
        Nation n = w.nations.get(nation);
        if (n == null) return;
        Component c = Component.literal(msg);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (n.members.contains(p.getUUID())) p.sendSystemMessage(c);
    }
}
