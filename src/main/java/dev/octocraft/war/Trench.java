package dev.octocraft.war;

import dev.octocraft.world.Route;
import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A trench line drawn on the world map like a road: waypoints joined by straight legs, the enemy to the left of the
 * line as drawn. It is dug stretch by stretch by the soldiers standing on it (war.Trenches); the ground is cut by
 * war.TrenchGround where its chunks are loaded. A stretch is at most {@link #STRETCH} blocks of one leg.
 */
public final class Trench {
    public static final int STRETCH = 16;

    public enum Kind {
        /** one ditch, waist deep, the earth thrown forward (1864) */
        RIFLE("Rifle trench", "order:trench_rifle", 3000, 0.45, 0.6),
        /** ... with a belt of wire in front of it (1874) */
        WIRED("Rifle trench, wired", "order:trench_wire", 4200, 0.55, 0.6),
        /** fire, support and reserve trench with ways between them, boards, lined walls, dugouts and a deep belt of wire (1914) */
        SYSTEM("Trench system, three lines", "order:trench_system", 15000, 0.7, 0.75),
        /** ... and concrete pillboxes behind the first line (1916) */
        DEEP("Trench system with pillboxes", "order:trench_deep", 21000, 0.78, 0.85);

        public final String title, tech;
        /** man-seconds to dig a whole stretch */
        public final int work;
        /** the share of rifle fire, and of shelling, it keeps off the men in it */
        public final double cover, shelter;

        Kind(String title, String tech, int work, double cover, double shelter) {
            this.title = title; this.tech = tech; this.work = work; this.cover = cover; this.shelter = shelter;
        }

        public boolean wire() { return this != RIFLE; }

        /** three lines deep */
        public boolean system() { return this == SYSTEM || this == DEEP; }

        /** blocks from the line drawn to the furthest the works reach */
        public int reach() { return system() ? 52 : wire() ? 11 : 5; }

        /** what a length of it takes from the town's store, besides spades and time */
        public java.util.Map<String, Integer> materials(double length) {
            java.util.Map<String, Integer> m = new java.util.LinkedHashMap<>();
            if (wire()) m.put("octocraft:barbed_wire", wireFor(length));
            if (system()) m.put("minecraft:oak_planks", (int) Math.ceil(length));
            if (this == DEEP) { m.put("minecraft:stone", (int) Math.ceil(length * 1.5)); m.put("octocraft:steel_ingot", (int) Math.ceil(length / 8)); }
            return m;
        }

        /** barbed wire for this many blocks of it */
        public int wireFor(double length) { return wire() ? (int) Math.ceil(length * (system() ? 1.5 : 0.75)) : 0; }

        /** the name it goes by in the road tool's packet */
        public String id() { return "trench:" + name().toLowerCase(java.util.Locale.ROOT); }

        public static Kind byId(String id) {
            for (Kind k : values()) if (k.id().equals(id)) return k;
            return null;
        }
    }

    /** one stretch: from (ax, az) to (bx, bz), beginning {@code u} blocks along the line */
    public record Stretch(double ax, double az, double bx, double bz, double u) {
        public double length() { return Math.hypot(bx - ax, bz - az); }

        /** how far (x, z) lies from it */
        public double distance(double x, double z) {
            double f = along(x, z);
            return Math.hypot(ax + (bx - ax) * f - x, az + (bz - az) * f - z);
        }

        /** where on it the nearest point to (x, z) is, 0..1 */
        public double along(double x, double z) {
            double dx = bx - ax, dz = bz - az, l2 = dx * dx + dz * dz;
            return l2 == 0 ? 0 : Math.max(0, Math.min(1, ((x - ax) * dx + (z - az) * dz) / l2));
        }

        /** how far right of the line (the men's rear) (x, z) lies; negative: the enemy's side */
        public double rear(double x, double z) {
            return ((z - az) * (bx - ax) - (x - ax) * (bz - az)) / Math.max(1e-6, length());
        }

        /** degrees: the way to the enemy */
        public float facing() { return (float) Math.toDegrees(Math.atan2(-(bz - az), -(bx - ax))); }
    }

    public final int id;
    public final UUID nation;
    public final Kind kind;
    /** waypoints, {@link Route#pack packed} x/z */
    public final long[] points;
    public final List<Stretch> stretches;
    /** the share of each stretch dug (0..1) */
    public final float[] dug;

    public Trench(int id, UUID nation, Kind kind, long[] points) {
        this.id = id;
        this.nation = nation;
        this.kind = kind;
        this.points = points;
        this.stretches = cut(points);
        this.dug = new float[stretches.size()];
    }

    private static List<Stretch> cut(long[] points) {
        List<Stretch> out = new ArrayList<>();
        double u = 0;
        for (int i = 1; i < points.length; i++) {
            double ax = Route.x(points[i - 1]) + 0.5, az = Route.z(points[i - 1]) + 0.5, bx = Route.x(points[i]) + 0.5, bz = Route.z(points[i]) + 0.5;
            double len = Math.hypot(bx - ax, bz - az);
            if (len < 1) continue;
            int k = (int) Math.ceil(len / STRETCH);
            for (int j = 0; j < k; j++)
                out.add(new Stretch(ax + (bx - ax) * j / k, az + (bz - az) * j / k, ax + (bx - ax) * (j + 1) / k, az + (bz - az) * (j + 1) / k, u + len * j / k));
            u += len;
        }
        return out;
    }

    public double length() {
        if (stretches.isEmpty()) return 0;
        Stretch s = stretches.getLast();
        return s.u() + s.length();
    }

    public boolean done() {
        for (float f : dug) if (f < 1) return false;
        return true;
    }

    /** the share of the whole line that is dug */
    public double progress() {
        double n = 0;
        for (float f : dug) n += f;
        return dug.length == 0 ? 0 : n / dug.length;
    }

    /** the stretch {@code u} blocks along the line is in */
    public int stretchAt(double u) {
        int lo = 0, hi = stretches.size() - 1;
        while (lo < hi) {
            int m = (lo + hi + 1) / 2;
            if (stretches.get(m).u() <= u) lo = m; else hi = m - 1;
        }
        return lo;
    }

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putInt("id", id);
        t.putUUID("nation", nation);
        t.putString("kind", kind.name());
        t.putLongArray("points", points);
        byte[] b = new byte[dug.length];
        for (int i = 0; i < b.length; i++) b[i] = (byte) (dug[i] >= 1 ? 100 : Math.min(99, (int) Math.ceil(dug[i] * 100)));
        t.putByteArray("dug", b);
        return t;
    }

    public static Trench fromTag(CompoundTag t) {
        Trench r = new Trench(t.getInt("id"), t.getUUID("nation"), Doctrine.parse(Kind.class, t.getString("kind"), Kind.RIFLE), t.getLongArray("points"));
        byte[] b = t.getByteArray("dug");
        for (int i = 0; i < Math.min(b.length, r.dug.length); i++) r.dug[i] = b[i] / 100f;
        return r;
    }
}
