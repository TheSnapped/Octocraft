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
    /** Supplies haulers have brought to the site and builders haven't used yet (supply id -> units). */
    public final Map<String, Integer> onSite = new LinkedHashMap<>();
    public String status = "";
    private List<Column> columns;
    private java.util.Set<Long> track;

    /** One road column. {@code edge}: in the outer lane (kerb / pavement on wide roads). */
    public record Column(int x, int z, boolean edge) {}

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
        java.util.Set<Long> out = new java.util.HashSet<>();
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
