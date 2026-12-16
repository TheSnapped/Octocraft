package dev.octocraft.town;

import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A straight road segment from (ax, az) to (bx, bz), {@code width} blocks wide (2-5, like the world-map
 * roads). Built column by column from the start; each column gets the road block at ground level.
 */
public final class PlacedRoad {
    public static final int MIN_WIDTH = 2, MAX_WIDTH = 5, MAX_LENGTH = 64;

    public final int id;
    public final String type;
    public final int ax, az, bx, bz, width;
    public int step;
    public boolean complete;
    public final Map<String, Integer> paid = new LinkedHashMap<>();
    /** Supplies the builders have fetched to the site and not used yet (supply id -> units). */
    public final Map<String, Integer> onSite = new LinkedHashMap<>();
    public String status = "";
    /** the world-map route this stretch belongs to (0: a town road placed in build mode) */
    public int route;
    /** construction priority (C19, Labour.HIGH/NORMAL/LOW) and whether the town laid it itself as a pathway to a
     *  building's door (C35, TownPaths). Saved. */
    public int priority;
    public boolean pathway;
    /** water columns on the stretch (each adds the road's bridge cost), counted once before work starts */
    public int bridgeCols;
    public boolean surveyed;
    /**
     * the smoothed height of the road surface block along the centre line, one per block from a to b, worked out
     * when the road is surveyed; null until then (and for roads begun before there were profiles: surveyed again)
     */
    public int[] profile;
    /** what carries each sample of {@link #profile}: the ground, a viaduct or a tunnel (RoadSurvey); null: the ground */
    public int[] kinds;
    /** tunnel columns on the stretch (each adds {@link Defs#TUNNEL_COST}) */
    public int tunnelCols;
    /** the surveyed heights of the line's two ends, kept for the stretches that join it */
    public int[] ends;
    private List<Column> columns;
    private java.util.Set<Long> track;

    /** One road column. {@code edge}: in the outer lane (kerb / pavement on wide roads). */
    public record Column(int x, int z, boolean edge) {}

    /** what lay on the site when its builders last ran out of supplies (-1: they have what they need): not saved */
    public int waitedWith = -1;

    public PlacedRoad(int id, String type, int ax, int az, int bx, int bz, int width) {
        this.id = id;
        this.type = type;
        this.ax = ax;
        this.az = az;
        this.bx = bx;
        this.bz = bz;
        this.width = width;
    }

    public List<Column> columns() {
        if (columns == null) columns = columns(ax, az, bx, bz, width);
        return columns;
    }

    /** true for the columns of the centre track (a 4-connected line, so rails join up) */
    public boolean onTrack(int x, int z) {
        if (track == null) track = track(ax, az, bx, bz);
        return track.contains(((long) x << 32) | (z & 0xFFFFFFFFL));
    }

    /** a 4-connected line of block columns from a to b: every step moves along x or z, never both */
    public static java.util.Set<Long> track(int ax, int az, int bx, int bz) {
        return new java.util.HashSet<>(trackOrder(ax, az, bx, bz));
    }

    private List<Long> order;

    /**
     * The piece of the true centre line the track block at (x, z) carries: {line ax, az, bx, bz, t0, t1}, the line in
     * block coordinates (through block centres, like the columns) and the distances along it from half-way to
     * the previous track block to half-way to the next. Null if (x, z) isn't on the track.
     */
    public double[] trackSpan(int x, int z) {
        if (order == null) order = trackOrder(ax, az, bx, bz);
        int i = order.indexOf(((long) x << 32) | (z & 0xFFFFFFFFL));
        if (i < 0) return null;
        double off = width % 2 == 1 ? 0.5 : 1.0;
        double x1 = ax + off, z1 = az + off, x2 = bx + off, z2 = bz + off;
        double len = Math.max(1e-6, Math.hypot(x2 - x1, z2 - z1)), ux = (x2 - x1) / len, uz = (z2 - z1) / len;
        java.util.function.IntToDoubleFunction tc = k -> {
            long c = order.get(k);
            return ((int) (c >> 32) + 0.5 - x1) * ux + ((int) c + 0.5 - z1) * uz;
        };
        double here = tc.applyAsDouble(i);
        double t0 = i == 0 ? here - 0.5 : (tc.applyAsDouble(i - 1) + here) / 2;
        double t1 = i == order.size() - 1 ? here + 0.5 : (here + tc.applyAsDouble(i + 1)) / 2;
        return new double[] {x1, z1, x2, z2, t0, t1};
    }

    /** {@link #track} in order from a to b */
    public static List<Long> trackOrder(int ax, int az, int bx, int bz) {
        List<Long> out = new ArrayList<>();
        int x = ax, z = az, dx = Math.abs(bx - ax), dz = Math.abs(bz - az), sx = Integer.signum(bx - ax), sz = Integer.signum(bz - az);
        int ix = 0, iz = 0;
        out.add(((long) x << 32) | (z & 0xFFFFFFFFL));
        while (ix < dx || iz < dz) {
            // step along whichever axis keeps the path closest to the true line
            if ((0.5 + ix) / Math.max(1, dx) < (0.5 + iz) / Math.max(1, dz) && ix < dx || iz >= dz) { x += sx; ix++; }
            else { z += sz; iz++; }
            out.add(((long) x << 32) | (z & 0xFFFFFFFFL));
        }
        return out;
    }

    public double length() { return Math.sqrt((double) (bx - ax) * (bx - ax) + (double) (bz - az) * (bz - az)); }

    /** profile samples: one per block of length, ends included */
    public int samples() { return (int) Math.ceil(length()) + 1; }

    /** the block column of profile sample i, on the centre line */
    public int[] sample(int i) {
        int n = samples() - 1;
        double t = n == 0 ? 0 : i / (double) n;
        return new int[] {(int) Math.round(ax + (bx - ax) * t), (int) Math.round(az + (bz - az) * t)};
    }

    /** the profile sample a road column takes its height from (the nearest along the centre line) */
    public int sampleOf(int x, int z) {
        double dx = bx - ax, dz = bz - az, len2 = dx * dx + dz * dz;
        double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((x - ax) * dx + (z - az) * dz) / len2));
        return (int) Math.round(t * (samples() - 1));
    }

    /** what carries the road at a column (RoadSurvey.NORMAL, VIADUCT or TUNNEL) */
    public int kindAt(int x, int z) { return kinds == null ? RoadSurvey.NORMAL : kinds[Math.min(kinds.length - 1, sampleOf(x, z))]; }

    /** runs over a viaduct or through a tunnel somewhere */
    public boolean structured() {
        if (kinds != null) for (int k : kinds) if (k != RoadSurvey.NORMAL) return true;
        return false;
    }

    private java.util.Set<Long> inside;

    /** a column of this road */
    public boolean has(int x, int z) {
        if (inside == null) {
            inside = new java.util.HashSet<>();
            for (Column c : columns()) inside.add(((long) c.x() << 32) | (c.z() & 0xFFFFFFFFL));
        }
        return inside.contains(((long) x << 32) | (z & 0xFFFFFFFFL));
    }

    /**
     * Every block column within the road: the centre line runs through block centres for odd widths and
     * along block edges for even widths, so a width-w road is exactly w blocks across when straight.
     */
    public static List<Column> columns(int ax, int az, int bx, int bz, int width) {
        double off = width % 2 == 1 ? 0.5 : 1.0;
        double x1 = ax + off, z1 = az + off, x2 = bx + off, z2 = bz + off;
        double dx = x2 - x1, dz = z2 - z1, len2 = dx * dx + dz * dz;
        double r = (width - 1) / 2.0 + 0.01;
        int pad = width + 1;
        record C(Column c, double t, double d) {}
        List<C> found = new ArrayList<>();
        for (int x = Math.min(ax, bx) - pad; x <= Math.max(ax, bx) + pad; x++)
            for (int z = Math.min(az, bz) - pad; z <= Math.max(az, bz) + pad; z++) {
                double px = x + 0.5, pz = z + 0.5;
                double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - x1) * dx + (pz - z1) * dz) / len2));
                double cx = x1 + t * dx - px, cz = z1 + t * dz - pz;
                double d = Math.sqrt(cx * cx + cz * cz);
                if (d <= r) found.add(new C(new Column(x, z, d > r - 1.0), t, d));
            }
        found.sort(Comparator.comparingDouble(C::t).thenComparingDouble(C::d));
        List<Column> out = new ArrayList<>(found.size());
        for (C c : found) out.add(c.c());
        return out;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("id", id);
        t.putString("type", type);
        t.putIntArray("ab", new int[]{ax, az, bx, bz, width});
        t.putInt("step", step);
        t.putBoolean("complete", complete);
        CompoundTag p = new CompoundTag();
        paid.forEach(p::putInt);
        t.put("paid", p);
        t.put("onSite", tagOf(onSite));
        t.putString("status", status);
        if (route != 0) t.putInt("route", route);
        if (priority != 0) t.putInt("prio", priority);
        if (pathway) t.putBoolean("pathway", true);
        t.putIntArray("bridge", new int[]{bridgeCols, surveyed ? 1 : 0, tunnelCols});
        if (profile != null && (!complete || structured())) t.putIntArray("profile", profile);   // convoys need a tunnel's height
        if (structured()) t.putIntArray("kinds", kinds);
        if (ends != null) t.putIntArray("ends", ends);
        return t;
    }

    public static PlacedRoad load(CompoundTag t) {
        int[] a = t.getIntArray("ab");
        PlacedRoad r = new PlacedRoad(t.getInt("id"), t.getString("type"), a[0], a[1], a[2], a[3], a[4]);
        r.step = t.getInt("step");
        r.complete = t.getBoolean("complete");
        CompoundTag p = t.getCompound("paid");
        for (String k : p.getAllKeys()) r.paid.put(k, p.getInt(k));
        readInto(r.onSite, t.getCompound("onSite"));
        r.status = t.getString("status");
        r.route = t.getInt("route");
        r.priority = Math.max(-1, Math.min(1, t.getInt("prio")));
        r.pathway = t.getBoolean("pathway");
        int[] br = t.getIntArray("bridge");
        if (br.length >= 2) {
            r.bridgeCols = br[0];
            r.surveyed = br[1] != 0;
            if (br.length >= 3) r.tunnelCols = br[2];
        }
        int[] pr = t.getIntArray("profile");                      // absent in old saves: surveyed again when work resumes
        if (pr.length == r.samples()) r.profile = pr;
        int[] ks = t.getIntArray("kinds");                        // absent: on the ground all the way (and in old saves)
        if (r.profile != null && ks.length == pr.length) r.kinds = ks;
        int[] en = t.getIntArray("ends");
        if (en.length == 2) r.ends = en;
        return r;
    }

    private static CompoundTag tagOf(Map<String, Integer> m) {
        CompoundTag c = new CompoundTag();
        m.forEach(c::putInt);
        return c;
    }

    private static void readInto(Map<String, Integer> m, CompoundTag c) {
        for (String k : c.getAllKeys()) m.put(k, c.getInt(k));
    }
}
