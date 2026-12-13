package dev.octocraft.world;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A road or railway drawn on the world map: the player's waypoints joined by straight legs, split into stretches
 * that the nation's nearest towns build (each stretch is an ordinary {@code PlacedRoad} in that town, laid by its
 * builders with supplies they fetch out themselves). Water on the way is bridged.
 *
 * @param points the waypoints, {@link #pack packed} x/z
 */
public record Route(int id, UUID nation, String type, int width, long[] points, List<Stretch> stretches) {

    /** One stretch: built by {@code town} as its road {@code road}, from (ax, az) to (bx, bz). */
    public static final class Stretch {
        public final UUID town;
        public final int road, ax, az, bx, bz;
        public boolean done;

        public Stretch(UUID town, int road, int ax, int az, int bx, int bz, boolean done) {
            this.town = town;
            this.road = road;
            this.ax = ax;
            this.az = az;
            this.bx = bx;
            this.bz = bz;
            this.done = done;
        }

        public int length() { return (int) Math.round(Math.sqrt((double) (bx - ax) * (bx - ax) + (double) (bz - az) * (bz - az))); }
    }

    public static long pack(int x, int z) { return ((long) x << 32) | (z & 0xFFFFFFFFL); }
    public static int x(long p) { return (int) (p >> 32); }
    public static int z(long p) { return (int) p; }

    public boolean done() {
        for (Stretch s : stretches) if (!s.done) return false;
        return true;
    }

    public int length() {
        int n = 0;
        for (Stretch s : stretches) n += s.length();
        return n;
    }

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putInt("id", id);
        t.putUUID("nation", nation);
        t.putString("type", type);
        t.putInt("width", width);
        t.put("points", new LongArrayTag(points));
        ListTag l = new ListTag();
        for (Stretch s : stretches) {
            CompoundTag st = new CompoundTag();
            st.putUUID("town", s.town);
            st.putIntArray("r", new int[] {s.road, s.ax, s.az, s.bx, s.bz, s.done ? 1 : 0});
            l.add(st);
        }
        t.put("stretches", l);
        return t;
    }

    public static Route fromTag(CompoundTag t) {
        List<Stretch> ss = new ArrayList<>();
        for (Tag x : t.getList("stretches", Tag.TAG_COMPOUND)) {
            CompoundTag st = (CompoundTag) x;
            int[] r = st.getIntArray("r");
            if (r.length == 6) ss.add(new Stretch(st.getUUID("town"), r[0], r[1], r[2], r[3], r[4], r[5] != 0));
        }
        return new Route(t.getInt("id"), t.getUUID("nation"), t.getString("type"), t.getInt("width"), t.getLongArray("points"), ss);
    }
}
