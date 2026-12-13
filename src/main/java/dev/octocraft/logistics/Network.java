package dev.octocraft.logistics;

import dev.octocraft.town.Defs;
import dev.octocraft.town.PlacedRoad;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownState;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Route;
import dev.octocraft.world.TownRecord;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.UUID;

/**
 * One nation's road or rail network as a graph: every finished stretch of its world-map lines and every
 * finished road in its towns is an edge. Ends closer than {@link #SNAP} blocks are one vertex, and a vertex
 * lying on another edge splits it there (a junction drawn partway along a line), as does a point where two lines
 * cross (an X junction). Edges carry the road type's
 * speed factor, so a carrier's travel time on an edge is length / (carrier speed x factor).
 */
public final class Network {
    public static final double SNAP = 4;

    private final List<double[]> verts = new ArrayList<>();
    private final Map<Long, List<Integer>> cells = new HashMap<>();
    /** edges as parallel arrays: endpoints, length, speed factor */
    private final List<int[]> edges = new ArrayList<>();
    private final List<double[]> edgeData = new ArrayList<>();
    private final List<List<Integer>> adj = new ArrayList<>();

    public record Path(long[] points, double seconds, double length) {}

    private record Seg(int ax, int az, int bx, int bz, double factor) {}

    public boolean isEmpty() { return edges.isEmpty(); }

    /** the network of {@code nation} for road ({@code rail} false) or rail */
    public static Network build(MinecraftServer server, UUID nation, boolean rail) {
        List<Seg> segs = new ArrayList<>();
        var w = OctoWorldData.get(server).state;
        for (Route r : w.routes) {
            if (!w.trades(nation, r.nation())) continue;                  // ours, our allies' and our trade partners' roads
            Defs.Road road = Defs.ROADS.server().get(r.type());
            if (road == null || road.track().isPresent() != rail) continue;
            for (Route.Stretch s : r.stretches()) if (s.done) segs.add(new Seg(s.ax, s.az, s.bx, s.bz, road.speed()));
        }
        TownData towns = TownData.get(server);
        for (TownRecord t : OctoWorld.get(server).towns()) {
            if (!w.trades(nation, t.nation())) continue;
            for (PlacedRoad pr : towns.state(t.id()).roads) {
                if (!pr.complete || pr.route != 0 || pr.pathway) continue;   // 1-wide footpaths are no wagon road
                Defs.Road road = Defs.ROADS.server().get(pr.type);
                if (road == null || road.track().isPresent() != rail) continue;
                segs.add(new Seg(pr.ax, pr.az, pr.bx, pr.bz, road.speed()));
            }
        }
        Network n = new Network();
        List<int[]> raw = new ArrayList<>();
        List<Double> factors = new ArrayList<>();
        for (Seg s : segs) {
            int a = n.vertex(s.ax, s.az), b = n.vertex(s.bx, s.bz);
            if (a == b) continue;
            raw.add(new int[] {a, b});
            factors.add(Math.max(0.05, s.factor));
        }
        // lines crossing in an X meet: a vertex where they cross (the split below then joins both there)
        int nRaw = raw.size();
        for (int i = 0; i < nRaw; i++) {
            double[] A = n.verts.get(raw.get(i)[0]), B = n.verts.get(raw.get(i)[1]);
            for (int j = i + 1; j < nRaw; j++) {
                double[] C = n.verts.get(raw.get(j)[0]), D = n.verts.get(raw.get(j)[1]);
                if (Math.max(A[0], B[0]) < Math.min(C[0], D[0]) || Math.max(C[0], D[0]) < Math.min(A[0], B[0])
                        || Math.max(A[1], B[1]) < Math.min(C[1], D[1]) || Math.max(C[1], D[1]) < Math.min(A[1], B[1])) continue;
                double rx = B[0] - A[0], rz = B[1] - A[1], sx = D[0] - C[0], sz = D[1] - C[1];
                double den = rx * sz - rz * sx;
                if (Math.abs(den) < 1e-9) continue;                 // parallel
                double t = ((C[0] - A[0]) * sz - (C[1] - A[1]) * sx) / den;
                double u = ((C[0] - A[0]) * rz - (C[1] - A[1]) * rx) / den;
                if (t <= 0.001 || t >= 0.999 || u <= 0.001 || u >= 0.999) continue;
                n.vertex(A[0] + t * rx, A[1] + t * rz);
            }
        }
        // split edges where another vertex lies on them (junctions partway along a line)
        for (int e = 0; e < raw.size(); e++) {
            int a = raw.get(e)[0], b = raw.get(e)[1];
            double[] A = n.verts.get(a), B = n.verts.get(b);
            double minX = Math.min(A[0], B[0]) - SNAP, maxX = Math.max(A[0], B[0]) + SNAP;
            double minZ = Math.min(A[1], B[1]) - SNAP, maxZ = Math.max(A[1], B[1]) + SNAP;
            double dx = B[0] - A[0], dz = B[1] - A[1], l2 = dx * dx + dz * dz;
            List<double[]> on = new ArrayList<>();                 // {t, vertex}
            for (int v = 0; v < n.verts.size(); v++) {
                if (v == a || v == b) continue;
                double[] P = n.verts.get(v);
                if (P[0] < minX || P[0] > maxX || P[1] < minZ || P[1] > maxZ) continue;
                double t = ((P[0] - A[0]) * dx + (P[1] - A[1]) * dz) / l2;
                if (t <= 0.001 || t >= 0.999) continue;
                if (Math.hypot(A[0] + t * dx - P[0], A[1] + t * dz - P[1]) <= SNAP) on.add(new double[] {t, v});
            }
            on.sort((p, q) -> Double.compare(p[0], q[0]));
            int prev = a;
            for (double[] p : on) {
                n.edge(prev, (int) p[1], factors.get(e));
                prev = (int) p[1];
            }
            n.edge(prev, b, factors.get(e));
        }
        return n;
    }

    private int vertex(double x, double z) {
        long cx = (long) Math.floor(x / 8), cz = (long) Math.floor(z / 8);
        for (long i = cx - 1; i <= cx + 1; i++)
            for (long j = cz - 1; j <= cz + 1; j++)
                for (int v : cells.getOrDefault(i * 31_000_003L + j, List.of())) {
                    double[] p = verts.get(v);
                    if (Math.hypot(p[0] - x, p[1] - z) <= SNAP) return v;
                }
        verts.add(new double[] {x, z});
        adj.add(new ArrayList<>());
        cells.computeIfAbsent(cx * 31_000_003L + cz, k -> new ArrayList<>()).add(verts.size() - 1);
        return verts.size() - 1;
    }

    private void edge(int a, int b, double factor) {
        if (a == b) return;
        double[] A = verts.get(a), B = verts.get(b);
        edges.add(new int[] {a, b});
        edgeData.add(new double[] {Math.hypot(B[0] - A[0], B[1] - A[1]), factor});
        adj.get(a).add(edges.size() - 1);
        adj.get(b).add(edges.size() - 1);
    }

    /** every edge within {@code reach} of (x, z), with the nearest point on it: {edge, t, distance} */
    private List<double[]> attach(double x, double z, double reach) {
        List<double[]> out = new ArrayList<>();
        for (int e = 0; e < edges.size(); e++) {
            double[] A = verts.get(edges.get(e)[0]), B = verts.get(edges.get(e)[1]);
            double dx = B[0] - A[0], dz = B[1] - A[1], l2 = dx * dx + dz * dz;
            double t = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((x - A[0]) * dx + (z - A[1]) * dz) / l2));
            double d = Math.hypot(A[0] + t * dx - x, A[1] + t * dz - z);
            if (d <= reach) out.add(new double[] {e, t, d});
        }
        return out;
    }

    /**
     * The fastest way from (fx, fz) to (tx, tz) for a carrier with network speed {@code speed}: onto the network
     * (any line at most {@code reach} blocks away, at {@code access} blocks per second, so a nearer stub that leads
     * nowhere doesn't block the way), along it, and off again. Never straight across country: road and rail
     * carriers keep to the network. Null if there's no way. The first and last legs are straight here;
     * {@link LogisticsService} paths them over the ground.
     */
    public Path route(double fx, double fz, double tx, double tz, double speed, double reach, double access) {
        List<double[]> ss = attach(fx, fz, reach), gs = attach(tx, tz, reach);
        if (ss.isEmpty() || gs.isEmpty()) return null;
        Path best = null;
        for (double[] s : ss)                                     // both on one edge
            for (double[] g : gs) {
                int e = (int) s[0];
                if (e != (int) g[0]) continue;
                double len = Math.abs(s[1] - g[1]) * edgeData.get(e)[0];
                double secs = s[2] / access + len / (speed * edgeData.get(e)[1]) + g[2] / access;
                if (best != null && secs >= best.seconds) continue;
                double[] sp = point(e, s[1]), gp = point(e, g[1]);
                best = new Path(new long[] {pack(fx, fz), pack(sp[0], sp[1]), pack(gp[0], gp[1]), pack(tx, tz)}, secs, s[2] + len + g[2]);
            }
        // Dijkstra from the ends of every edge the start can get onto
        int nv = verts.size();
        double[] dist = new double[nv], lenTo = new double[nv];
        int[] prev = new int[nv], seed = new int[nv];
        Arrays.fill(dist, Double.MAX_VALUE);
        Arrays.fill(prev, -1);
        PriorityQueue<double[]> q = new PriorityQueue<>((p, r) -> Double.compare(p[0], r[0]));
        for (int i = 0; i < ss.size(); i++) {
            double[] s = ss.get(i);
            int se = (int) s[0];
            double sl = edgeData.get(se)[0], sf = edgeData.get(se)[1];
            double[] startT = {s[1], 1 - s[1]};
            for (int k = 0; k < 2; k++) {
                int v = edges.get(se)[k];
                double d = s[2] / access + startT[k] * sl / (speed * sf);
                if (d < dist[v]) {
                    dist[v] = d;
                    lenTo[v] = s[2] + startT[k] * sl;
                    prev[v] = -2;                                 // came from the start point
                    seed[v] = i;
                    q.add(new double[] {d, v});
                }
            }
        }
        while (!q.isEmpty()) {
            double[] top = q.poll();
            int u = (int) top[1];
            if (top[0] > dist[u]) continue;
            for (int e : adj.get(u)) {
                int w = edges.get(e)[0] == u ? edges.get(e)[1] : edges.get(e)[0];
                double d = dist[u] + edgeData.get(e)[0] / (speed * edgeData.get(e)[1]);
                if (d < dist[w]) {
                    dist[w] = d;
                    lenTo[w] = lenTo[u] + edgeData.get(e)[0];
                    prev[w] = u;
                    seed[w] = seed[u];
                    q.add(new double[] {d, w});
                }
            }
        }
        for (double[] g : gs) {
            int ge = (int) g[0];
            double gl = edgeData.get(ge)[0], gf = edgeData.get(ge)[1];
            double[] goalT = {g[1], 1 - g[1]};
            for (int k = 0; k < 2; k++) {
                int v = edges.get(ge)[k];
                if (dist[v] == Double.MAX_VALUE) continue;
                double secs = dist[v] + goalT[k] * gl / (speed * gf) + g[2] / access;
                if (best != null && secs >= best.seconds) continue;
                double[] s = ss.get(seed[v]), sp = point((int) s[0], s[1]), gp = point(ge, g[1]);
                List<Long> pts = new ArrayList<>();
                pts.add(pack(tx, tz));
                pts.add(pack(gp[0], gp[1]));
                for (int x = v; x >= 0; x = prev[x]) pts.add(pack(verts.get(x)[0], verts.get(x)[1]));
                pts.add(pack(sp[0], sp[1]));
                pts.add(pack(fx, fz));
                java.util.Collections.reverse(pts);
                best = new Path(pts.stream().mapToLong(Long::longValue).toArray(), secs, lenTo[v] + goalT[k] * gl + g[2]);
            }
        }
        return best;
    }

    private double[] point(int e, double t) {
        double[] A = verts.get(edges.get(e)[0]), B = verts.get(edges.get(e)[1]);
        return new double[] {A[0] + (B[0] - A[0]) * t, A[1] + (B[1] - A[1]) * t};
    }

    static long pack(double x, double z) { return Route.pack((int) Math.round(x), (int) Math.round(z)); }
}
