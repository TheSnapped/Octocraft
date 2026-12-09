package dev.octocraft.vehicle;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * An AI crew driving a vehicle the way a player does: it works the same throttle, brake and steering
 * ({@link VehicleEntity#inUp} ...), so the same terrain rules hold (slopes it can't climb, mud, ice, fords, one-block
 * steps). The way is found over a grid of 2-block cells round the vehicle and its goal: a cell is passable if the
 * vehicle could stand there (nothing taller than a step beside it, water no deeper than it can ford) and the step
 * to the next is one block at most; cost is distance over the going (roads fast, mud slow) plus a penalty for climbing.
 * A vehicle that gets stuck backs off, turns and finds another way.
 */
public final class AiDriver {
    /** blocks per path cell */
    public static int CELL = 2;
    /** most cells the search looks at */
    public static int BUDGET = 9000;
    /** blocks beyond the start and goal the search may swing out */
    public static int MARGIN = 40;

    private final VehicleEntity v;
    private double gx, gz, pace;
    private boolean active, hold;
    private final List<double[]> path = new ArrayList<>();
    private int at;
    private double pathGx = Double.NaN, pathGz;
    private long repathAt, checkAt, reverseUntil;
    private Vec3 checkPos;
    /** the last search found no way (it drives straight at the goal) */
    public boolean noWay;

    AiDriver(VehicleEntity v) { this.v = v; }

    /** drive to (x, z) at up to {@code pace} blocks a tick */
    public void goal(double x, double z, double pace) {
        this.gx = x;
        this.gz = z;
        this.pace = pace;
        this.active = true;
        this.hold = false;
    }

    /** stop where it is (brakes on) */
    public void halt() {
        hold = true;
    }

    public boolean active() { return active; }

    public void release() {
        active = false;
        clearInputs();
    }

    private void clearInputs() { v.inUp = v.inDown = v.inLeft = v.inRight = false; }

    /** server, each tick before the vehicle drives: set the controls */
    void tick(ServerLevel level) {
        clearInputs();
        if (!active) return;
        long now = level.getGameTime();
        double speed = v.speed();
        double dx = gx - v.getX(), dz = gz - v.getZ(), dist = Math.hypot(dx, dz);
        if (hold || dist < 2.2) {                                 // there (or told to wait): brakes on
            if (speed > 0.01) v.inDown = true;
            path.clear();
            return;
        }
        if (v.ship()) {                                           // a boat's coxswain: straight for the goal over open water
            if (v.beached()) return;                              // aground with the ramp down: she waits
            float want = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90;
            float off = Mth.wrapDegrees(want - v.getYRot());
            if (Math.abs(off) > 100) {                            // the goal is astern (off the beach): back out straight
                if (speed > -pace * 0.6) v.inDown = true;
                return;
            }
            if (off > 3) v.inRight = true;
            else if (off < -3) v.inLeft = true;
            if (Math.abs(off) < 60 && speed < pace) v.inUp = true;
            else if (speed > pace + 0.02) v.inDown = true;
            return;
        }
        // reversing out of a jam: back up with the wheel over the other way
        if (now < reverseUntil) {
            v.inDown = true;
            v.inLeft = (now / 20) % 2 == 0;
            v.inRight = !v.inLeft;
            return;
        }
        // stuck: barely moved in two seconds while it meant to
        if (now >= checkAt) {
            if (checkPos != null && v.position().distanceTo(checkPos) < 0.6 && dist > 4) {
                reverseUntil = now + 30;
                repathAt = now + 30;
                path.clear();
                checkPos = null;
                checkAt = now + 70;
                return;
            }
            checkPos = v.position();
            checkAt = now + 40;
        }
        // a way there: found again when the goal has moved off the end of it, or now and then
        if (path.isEmpty() && now >= repathAt || !path.isEmpty() && Math.hypot(gx - pathGx, gz - pathGz) > 6 || now >= repathAt + 200) {
            plan(level);
            repathAt = now + 40;
        }
        // the point to steer for: the first one on the way at least a few blocks ahead
        double tx = gx, tz = gz;
        while (at < path.size()) {
            double[] p = path.get(at);
            if (Math.hypot(p[0] - v.getX(), p[1] - v.getZ()) < Math.max(2.5, v.size().length() * 0.4) && at < path.size() - 1) at++;
            else { tx = p[0]; tz = p[1]; break; }
        }
        float want = (float) Math.toDegrees(Math.atan2(tz - v.getZ(), tx - v.getX())) - 90;
        float off = Mth.wrapDegrees(want - v.getYRot());
        boolean tracks = Terrain.tracks(v.model());
        if (off > 4) v.inRight = true;
        else if (off < -4) v.inLeft = true;
        // way on: slow into a sharp turn (tracks pivot on the spot), ease off near the goal
        double target = pace;
        if (Math.abs(off) > (tracks ? 50 : 75)) target = tracks ? 0 : Math.min(pace, 0.12);
        else if (Math.abs(off) > 25) target = Math.min(pace, 0.25);
        if (dist < 10) target = Math.min(target, Math.max(0.06, dist * 0.025));
        if (speed < target - 0.01) v.inUp = true;
        else if (speed > target + 0.06) v.inDown = true;
    }

    // ---------------------------------------------------------------- the way

    private record Node(int x, int z, double g, double f) {}

    private void plan(ServerLevel level) {
        path.clear();
        at = 0;
        pathGx = gx;
        pathGz = gz;
        String model = v.model();
        boolean heavy = VehicleSizes.armoured(model) || Terrain.tracks(model);
        int ford = Terrain.ford(model);
        int sx = cell(v.getX()), sz = cell(v.getZ()), ex = cell(gx), ez = cell(gz);
        // room to swing out round what's in the way: more the further it has to go
        int m = (int) Math.max(MARGIN, Math.min(96, Math.hypot(gx - v.getX(), gz - v.getZ()) * 0.75 + 32)) / CELL;
        int minX = Math.min(sx, ex) - m, maxX = Math.max(sx, ex) + m;
        int minZ = Math.min(sz, ez) - m, maxZ = Math.max(sz, ez) + m;
        Map<Long, double[]> info = new HashMap<>();              // cell -> {height, surface cost, passable}
        Map<Long, Double> best = new HashMap<>();
        Map<Long, Long> from = new HashMap<>();
        PriorityQueue<Node> open = new PriorityQueue<>((a, b) -> Double.compare(a.f, b.f));
        long start = key(sx, sz), end = key(ex, ez);
        open.add(new Node(sx, sz, 0, h(sx, sz, ex, ez)));
        best.put(start, 0.0);
        long reached = -1, closest = start;
        double closestH = h(sx, sz, ex, ez);
        int n = 0;
        while (!open.isEmpty() && n++ < BUDGET) {
            Node c = open.poll();
            long ck = key(c.x, c.z);
            if (c.g > best.getOrDefault(ck, Double.MAX_VALUE)) continue;
            if (ck == end) { reached = ck; break; }
            double hh = h(c.x, c.z, ex, ez);
            if (hh < closestH) { closestH = hh; closest = ck; }
            double[] ci = info.computeIfAbsent(ck, k -> look(level, c.x, c.z, heavy, ford));
            for (int ox = -1; ox <= 1; ox++)
                for (int oz = -1; oz <= 1; oz++) {
                    if (ox == 0 && oz == 0) continue;
                    int nx = c.x + ox, nz = c.z + oz;
                    if (nx < minX || nx > maxX || nz < minZ || nz > maxZ) continue;
                    long nk = key(nx, nz);
                    double[] ni = info.computeIfAbsent(nk, k -> look(level, nx, nz, heavy, ford));
                    if (ni[2] == 0 && nk != end) continue;
                    double rise = ni[0] - ci[0];
                    if (Math.abs(rise) > 1.05) continue;                         // more than a step
                    double len = (ox != 0 && oz != 0 ? 1.414 : 1) * CELL;
                    double cost = len * (ni[1] + ci[1]) / 2 + Math.max(0, rise) * 4 + Math.abs(rise) * 1.5;
                    double g = c.g + cost;
                    if (g >= best.getOrDefault(nk, Double.MAX_VALUE)) continue;
                    best.put(nk, g);
                    from.put(nk, ck);
                    open.add(new Node(nx, nz, g, g + h(nx, nz, ex, ez)));
                }
        }
        noWay = reached < 0;
        long k = reached >= 0 ? reached : closest;              // no way all the way: as near as it can get
        List<double[]> back = new ArrayList<>();
        while (k != start && from.containsKey(k)) {
            back.add(new double[] {cx(k) * CELL + CELL / 2.0, cz(k) * CELL + CELL / 2.0});
            k = from.get(k);
        }
        for (int i = back.size() - 1; i >= 0; i--) path.add(back.get(i));
        if (reached >= 0 && !path.isEmpty()) path.set(path.size() - 1, new double[] {gx, gz});
    }

    /**
     * a cell as the vehicle finds it: {ground height, cost per block, passable}. Impassable where something stands
     * more than a step above the ground beside it (a wall, a trunk, a house), or water deeper than it fords.
     * Heavy vehicles count what they crush (fences, hedges, glass) as ground.
     */
    private static double[] look(ServerLevel level, int cx, int cz, boolean heavy, int ford) {
        int bx = cx * CELL, bz = cz * CELL;
        double ground = Double.MAX_VALUE, high = -Double.MAX_VALUE;
        Terrain.Surface surf = Terrain.Surface.FIELD;
        int water = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int ox = -2; ox <= CELL + 1; ox++)                    // two blocks' clearance round it: a hull is 3 wide and swings as it turns
            for (int oz = -2; oz <= CELL + 1; oz++) {
                int x = bx + ox, z = bz + oz;
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                // what it would crush or roll over isn't in the way
                int y = top;
                for (int i = 0; i < 3; i++) {
                    p.set(x, y - 1, z);
                    var st = level.getBlockState(p);
                    if (Terrain.crushable(st, heavy) || st.getCollisionShape(level, p).isEmpty() && !st.getFluidState().is(FluidTags.WATER)) y--;
                    else break;
                }
                boolean inner = ox >= 0 && ox < CELL && oz >= 0 && oz < CELL;
                if (inner) {
                    p.set(x, y - 1, z);
                    var st = level.getBlockState(p);
                    if (st.getFluidState().is(FluidTags.WATER)) {
                        int d = 0;
                        while (d < 4 && level.getFluidState(p.set(x, y - 1 - d, z)).is(FluidTags.WATER)) d++;
                        water = Math.max(water, d);
                    } else if (ground == Double.MAX_VALUE) surf = Terrain.surface(st);
                    ground = Math.min(ground, y);
                }
                high = Math.max(high, y);
            }
        boolean ok = high - ground <= 1.05 && water <= ford;
        double speed = heavy ? surf.tracks : surf.wheels;
        return new double[] {ground, 1 / Math.max(0.15, speed), ok ? 1 : 0};
    }

    private static int cell(double c) { return (int) Math.floor(c / CELL); }

    private static long key(int x, int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }

    private static int cx(long k) { return (int) (k >> 32); }

    private static int cz(long k) { return (int) k; }

    private static double h(int x, int z, int ex, int ez) { return Math.hypot(x - ex, z - ez) * CELL; }

    /** the way it means to go (devtest, map overlays) */
    public List<double[]> path() { return path; }
}
