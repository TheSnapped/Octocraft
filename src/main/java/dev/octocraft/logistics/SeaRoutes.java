package dev.octocraft.logistics;

import dev.octocraft.world.NavMask;
import dev.octocraft.world.SeaChart;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Shipping lanes over the {@link SeaChart}, from the sea next to one port to the sea next to the other. Off the map
 * ships sail straight. Lanes are cached (ports don't move).
 */
public final class SeaRoutes {
    private static final int NEAR = 16;
    private static final Map<String, long[]> cache = new HashMap<>();

    /** the lane from (fx, fz) to (tx, tz) as packed points, or null if no sea connects them */
    public static synchronized long[] lane(int fx, int fz, int tx, int tz) {
        String key = (fx >> 4) + "," + (fz >> 4) + ">" + (tx >> 4) + "," + (tz >> 4);
        if (cache.containsKey(key)) return cache.get(key);
        long[] out = compute(fx, fz, tx, tz);
        cache.put(key, out);
        return out;
    }

    private static long[] compute(int fx, int fz, int tx, int tz) {
        SeaChart c = NavMask.at(fx, fz);
        if (c == null || NavMask.at(tx, tz) == null)                 // off the map: straight across
            return new long[] {Network.pack(fx, fz), Network.pack(tx, tz)};
        int[] s = c.nearest(fx >> 4, fz >> 4, NEAR, 0);
        int[] g = s == null ? null : c.nearest(tx >> 4, tz >> 4, NEAR, c.basin(s[0], s[1]));
        List<int[]> way = g == null ? null : c.way(s, g);
        if (way == null) return null;
        long[] out = new long[way.size() + 2];
        out[0] = Network.pack(fx, fz);
        for (int k = 0; k < way.size(); k++) out[k + 1] = Network.pack(way.get(k)[0] * 16 + 8, way.get(k)[1] * 16 + 8);
        out[out.length - 1] = Network.pack(tx, tz);
        return out;
    }

    public static double length(long[] pts) {
        double n = 0;
        for (int i = 1; i < pts.length; i++) n += Math.hypot(dev.octocraft.world.Route.x(pts[i]) - dev.octocraft.world.Route.x(pts[i - 1]),
                dev.octocraft.world.Route.z(pts[i]) - dev.octocraft.world.Route.z(pts[i - 1]));
        return n;
    }

    private SeaRoutes() {}
}
