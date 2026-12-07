package dev.octocraft.world;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A shipment between two towns: {@code vehicles} carriers of one type driving (sailing, running) along
 * {@code path} with real cargo taken from the source town's stockpile. After unloading they travel the path
 * back home empty (or with what the destination had no room for). Shown on the world map.
 *
 * @param line the supply line that sent it, 0 for an automatic request
 */
public final class Freight {
    public final UUID id, nation, from, to;
    public final String carrier;
    public final int vehicles, line;
    public final Map<String, Integer> cargo;
    public long[] path;
    public long departed, arrives;
    public boolean returning;
    /** trains: the wagons behind the engine ({@link dev.octocraft.rail.Consist#of}); empty for other carriers */
    public String consist = "";
    /** a culture's locomotive instead of the nation's (test trains) */
    public String culture = "";
    /** {@link #line} of a test train from /octocraft train spawn: carries nothing real, vanishes at the end */
    public static final int TEST = -1;

    public Freight(UUID id, UUID nation, UUID from, UUID to, String carrier, int vehicles, int line,
                   Map<String, Integer> cargo, long[] path, long departed, long arrives, boolean returning) {
        this.id = id;
        this.nation = nation;
        this.from = from;
        this.to = to;
        this.carrier = carrier;
        this.vehicles = vehicles;
        this.line = line;
        this.cargo = cargo;
        this.path = path;
        this.departed = departed;
        this.arrives = arrives;
        this.returning = returning;
    }

    public int items() {
        int n = 0;
        for (int v : cargo.values()) n += v;
        return n;
    }

    /** total length of the path in blocks */
    public double length() {
        double n = 0;
        for (int i = 1; i < path.length; i++)
            n += Math.hypot(Route.x(path[i]) - Route.x(path[i - 1]), Route.z(path[i]) - Route.z(path[i - 1]));
        return n;
    }

    /** where it is at game time `now`: x, z, and the heading (dx, dz) of the current leg */
    public double[] position(long now) {
        double f = arrives <= departed ? 1 : Math.min(1, Math.max(0, (now - departed) / (double) (arrives - departed)));
        double want = f * length(), done = 0;
        for (int i = 1; i < path.length; i++) {
            double ax = Route.x(path[i - 1]), az = Route.z(path[i - 1]), bx = Route.x(path[i]), bz = Route.z(path[i]);
            double l = Math.hypot(bx - ax, bz - az);
            if (done + l >= want || i == path.length - 1) {
                double t = l == 0 ? 1 : Math.min(1, (want - done) / l);
                return new double[] {ax + (bx - ax) * t, az + (bz - az) * t, bx - ax, bz - az};
            }
            done += l;
        }
        return path.length == 0 ? new double[] {0, 0, 1, 0} : new double[] {Route.x(path[0]), Route.z(path[0]), 1, 0};
    }

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putUUID("nation", nation);
        t.putUUID("from", from);
        t.putUUID("to", to);
        t.putString("carrier", carrier);
        t.putInt("vehicles", vehicles);
        t.putInt("line", line);
        CompoundTag c = new CompoundTag();
        cargo.forEach(c::putInt);
        t.put("cargo", c);
        t.put("path", new LongArrayTag(path));
        t.putLong("departed", departed);
        t.putLong("arrives", arrives);
        t.putBoolean("returning", returning);
        t.putString("consist", consist);
        t.putString("culture", culture);
        return t;
    }

    public static Freight fromTag(CompoundTag t) {
        Map<String, Integer> cargo = new LinkedHashMap<>();
        CompoundTag c = t.getCompound("cargo");
        for (String k : c.getAllKeys()) cargo.put(k, c.getInt(k));
        Freight f = new Freight(t.getUUID("id"), t.getUUID("nation"), t.getUUID("from"), t.getUUID("to"), t.getString("carrier"),
                t.getInt("vehicles"), t.getInt("line"), cargo, t.getLongArray("path"), t.getLong("departed"),
                t.getLong("arrives"), t.getBoolean("returning"));
        f.consist = t.getString("consist");
        f.culture = t.getString("culture");
        return f;
    }
}
