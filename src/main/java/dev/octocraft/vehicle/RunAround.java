package dev.octocraft.vehicle;

import dev.octocraft.logistics.PathWalk;
import dev.octocraft.rail.TrackBedBlock;
import dev.octocraft.world.Freight;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;
import java.util.Map;

/**
 * A train at a station with a run-around loop (a second track laid alongside the platform line): the engine
 * uncouples, pulls forward past the points, backs through the crossover onto the loop, runs back past its
 * train, crosses back onto the line behind it and couples on at the other end, to haul the train home
 * tender-first. Worked in path coordinates: distance d along the arrival path, q metres to the side.
 */
public final class RunAround {
    /** ticks per metre while shunting (2.5 m/s), the crossovers' length along the line, standing before and after */
    private static final double TPM = 8, CROSS = 10;
    private static final int STAND = 100, PAUSE = 30, AFTER = 60;

    /** the sideways offset of a loop alongside the standing train, or 0 */
    public static double findLoop(ServerLevel level, Freight f) {
        if (f.path == null || f.path.length < 2 || f.driven()) return 0;
        var c = dev.octocraft.town.Defs.CARRIERS.server().get(f.carrier);
        if (c == null || !c.mode().equals("rail")) return 0;
        PathWalk pw = new PathWalk(f.path);
        double L = pw.length, T = Lengths.of(models(level.getServer(), f)).total;
        for (double q : new double[] {4, -4, 5, -5, 3, -3, 6, -6}) {
            int hits = 0, n = 0;
            for (double d = L - T - 4; d <= L + 2; d += 2) {
                n++;
                double[] p = pw.at(d, q);
                if (track(level, (int) Math.floor(p[0]), (int) Math.floor(p[1]))) hits++;
            }
            if (n > 0 && hits >= n * 0.85) return q;
        }
        return 0;
    }

    private static boolean track(ServerLevel level, int x, int z) {
        if (!level.hasChunkAt(new BlockPos(x, 64, z))) return false;
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        for (int y = top + 1; y >= top - 4; y--)
            if (level.getBlockState(new BlockPos(x, y, z)).getBlock() instanceof TrackBedBlock) return true;
        return false;
    }

    /** the lengths of a train: total, engine (with tender), the engine alone */
    record Lengths(double total, double group, double loco, boolean tender) {
        static Lengths of(List<String> m) {
            double t = 0;
            for (String s : m) t += VehicleSizes.get(s).length();
            double loco = m.isEmpty() ? 0 : VehicleSizes.get(m.get(0)).length();
            boolean tender = m.size() > 1 && m.get(1).endsWith("_tender");
            return new Lengths(t, loco + (tender ? VehicleSizes.get(m.get(1)).length() : 0), loco, tender);
        }
    }

    /** the shunting route, as (d, q) corners, walked backwards from ahead of the train */
    private static double[][] route(double L, Lengths n, double q) {
        double A = L - n.group() + CROSS, B = L - n.group(), C = L - n.total(), D = C - CROSS;
        return new double[][] {{L + 40, 0}, {A, 0}, {B, q}, {C, q}, {D, 0}, {D - 80, 0}};
    }

    private static double[] onRoute(double[][] r, double u) {
        for (int i = 1; i < r.length; i++) {
            double l = Math.hypot(r[i][0] - r[i - 1][0], r[i][1] - r[i - 1][1]);
            if (u <= l || i == r.length - 1) {
                double t = l == 0 ? 0 : u / l;
                return new double[] {r[i - 1][0] + (r[i][0] - r[i - 1][0]) * t, r[i - 1][1] + (r[i][1] - r[i - 1][1]) * t};
            }
            u -= l;
        }
        return r[r.length - 1];
    }

    private static double routeTo(double[][] r, int corner) {
        double u = 0;
        for (int i = 1; i <= corner; i++) u += Math.hypot(r[i][0] - r[i - 1][0], r[i][1] - r[i - 1][1]);
        return u;
    }

    /** the moves: {start tick, end tick, from, to}; route u for the first two, the line's d for the last */
    private static double[][] moves(double L, Lengths n, double q) {
        double[][] r = route(L, n, q);
        double u0 = L + 40 - L, u1 = u0 - CROSS, u2 = routeTo(r, 4) + 2;
        double D = L - n.total() - CROSS;
        double t = STAND;
        double[] m1 = {t, t += Math.max(60, (u0 - u1) * TPM), u0, u1};
        t += PAUSE;
        double[] m2 = {t, t += Math.max(60, (u2 - u1) * TPM), u1, u2};
        t += PAUSE;
        double[] m3 = {t, t += Math.max(80, 12 * TPM), D - 2, L - n.total()};
        return new double[][] {m1, m2, m3, {t + AFTER}};
    }

    /** how long the stop takes with the run round */
    public static int ticks(net.minecraft.server.MinecraftServer server, Freight f) {
        PathWalk pw = new PathWalk(f.path);
        double[][] m = moves(pw.length, Lengths.of(models(server, f)), f.loop);
        return (int) Math.ceil(m[3][0]);
    }

    private static double ease(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    /**
     * overrides the engine's (and tender's) pose during the stop: {d front, q front, d back, q back} with
     * front = the engine's chimney end
     */
    static void pose(Freight f, List<String> models, double L, long now, Map<Integer, double[]> pose) {
        Lengths n = Lengths.of(models);
        double[][] r = route(L, n, f.loop), m = moves(L, n, f.loop);
        double t = now - (f.dwellUntil - m[3][0]);
        double[][] parts = n.tender() ? new double[][] {{0, n.loco()}, {n.loco(), n.group() - n.loco()}} : new double[][] {{0, n.loco()}};
        if (t < m[2][0] - PAUSE) {                               // pull forward, back round the loop
            double u = t < m[1][0] ? m[0][2] + (m[0][3] - m[0][2]) * ease((t - m[0][0]) / (m[0][1] - m[0][0]))
                    : m[1][2] + (m[1][3] - m[1][2]) * ease((t - m[1][0]) / (m[1][1] - m[1][0]));
            for (int i = 0; i < parts.length; i++) {
                double[] a = onRoute(r, u + parts[i][0]), b = onRoute(r, u + parts[i][0] + parts[i][1]);
                pose.put(i, new double[] {a[0], a[1], b[0], b[1]});
            }
        } else {                                                 // on the line behind the train: couple on
            double d = m[2][2] + (m[2][3] - m[2][2]) * ease((t - m[2][0]) / (m[2][1] - m[2][0]));
            for (int i = 0; i < parts.length; i++)
                pose.put(i, new double[] {d - parts[i][0], 0, d - parts[i][0] - parts[i][1], 0});
        }
    }

    /** the train's cars as the owner's nation builds them */
    private static List<String> models(net.minecraft.server.MinecraftServer server, Freight f) {
        var n = dev.octocraft.world.OctoWorldData.get(server).state.nations.get(f.nation);
        return Convoys.units(f, n);
    }

    private RunAround() {}
}
