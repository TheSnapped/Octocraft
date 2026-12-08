package dev.octocraft.war;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A line or an area a nation's commanders have drawn on the map:
 * <ul>
 * <li>FRONT: a line to hold. Divisions given to it share it out by frontage and dig in along it.</li>
 * <li>OBJECTIVE: a line to take. Its divisions attack toward their stretch of it, then dig in there.</li>
 * <li>AIR: an air zone. Wings given to it fly their mission over it and pick their own targets inside it.</li>
 * <li>SEA: a sea area. Fleets given to it patrol, hunt, escort or bombard inside it.</li>
 * </ul>
 * Lines are polylines, zones are polygons (x, z points).
 */
public final class Region {
    public enum Kind {
        FRONT("Front line"), OBJECTIVE("Objective line"), AIR("Air zone"), SEA("Sea area");

        public final String label;

        Kind(String label) { this.label = label; }

        public boolean line() { return this == FRONT || this == OBJECTIVE; }
    }

    public final UUID id, nation;
    public final Kind kind;
    public String name;
    public final List<double[]> points = new ArrayList<>();

    public Region(UUID id, UUID nation, Kind kind, String name) {
        this.id = id; this.nation = nation; this.kind = kind; this.name = name;
    }

    // ---------------------------------------------------------------- geometry

    /** inside the zone (even-odd rule) */
    public boolean contains(double x, double z) {
        boolean in = false;
        for (int i = 0, j = points.size() - 1; i < points.size(); j = i++) {
            double[] a = points.get(i), b = points.get(j);
            if ((a[1] > z) != (b[1] > z) && x < (b[0] - a[0]) * (z - a[1]) / (b[1] - a[1]) + a[0]) in = !in;
        }
        return in;
    }

    public double[] centre() {
        double x = 0, z = 0;
        for (double[] p : points) { x += p[0]; z += p[1]; }
        return new double[] {x / Math.max(1, points.size()), z / Math.max(1, points.size())};
    }

    /** the radius of a circle round the centre that takes in the whole zone */
    public double reach() {
        double[] c = centre();
        double r = 0;
        for (double[] p : points) r = Math.max(r, Math.hypot(p[0] - c[0], p[1] - c[1]));
        return r;
    }

    public double length() {
        double t = 0;
        for (int i = 1; i < points.size(); i++) t += Math.hypot(points.get(i)[0] - points.get(i - 1)[0], points.get(i)[1] - points.get(i - 1)[1]);
        return t;
    }

    /** the point this far along the line */
    public double[] along(double d) {
        for (int i = 1; i < points.size(); i++) {
            double[] a = points.get(i - 1), b = points.get(i);
            double l = Math.hypot(b[0] - a[0], b[1] - a[1]);
            if (d <= l || i == points.size() - 1) {
                double t = l < 1e-6 ? 0 : Math.max(0, Math.min(1, d / l));
                return new double[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t};
            }
            d -= l;
        }
        return points.isEmpty() ? new double[] {0, 0} : points.getFirst();
    }

    /** how far along the line the point nearest (x, z) lies */
    public double project(double x, double z) {
        double best = Double.MAX_VALUE, at = 0, run = 0;
        for (int i = 1; i < points.size(); i++) {
            double[] a = points.get(i - 1), b = points.get(i);
            double dx = b[0] - a[0], dz = b[1] - a[1], l2 = dx * dx + dz * dz, l = Math.sqrt(l2);
            double t = l2 < 1e-9 ? 0 : Math.max(0, Math.min(1, ((x - a[0]) * dx + (z - a[1]) * dz) / l2));
            double px = a[0] + dx * t, pz = a[1] + dz * t, d = Math.hypot(x - px, z - pz);
            if (d < best) { best = d; at = run + t * l; }
            run += l;
        }
        return at;
    }

    // ---------------------------------------------------------------- saving

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putUUID("nation", nation);
        t.putString("kind", kind.name());
        t.putString("name", name);
        ListTag pl = new ListTag();
        for (double[] p : points) {
            CompoundTag q = new CompoundTag();
            q.putDouble("x", p[0]);
            q.putDouble("z", p[1]);
            pl.add(q);
        }
        t.put("points", pl);
        return t;
    }

    public static Region fromTag(CompoundTag t) {
        Kind k;
        try { k = Kind.valueOf(t.getString("kind")); } catch (IllegalArgumentException e) { k = Kind.FRONT; }
        Region r = new Region(t.getUUID("id"), t.getUUID("nation"), k, t.getString("name"));
        for (Tag x : t.getList("points", Tag.TAG_COMPOUND)) {
            CompoundTag q = (CompoundTag) x;
            r.points.add(new double[] {q.getDouble("x"), q.getDouble("z")});
        }
        return r;
    }
}
