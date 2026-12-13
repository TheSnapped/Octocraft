package dev.octocraft.world;

import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;

/**
 * Settlers on their way from one of a nation's towns to found a new settlement. PLACEHOLDER movement: overland the
 * convoy travels in a straight line at {@link SettlementService#CONVOY_BLOCKS_PER_SECOND}; across the sea it goes
 * by ship from the source town's port along a sea lane ({@link #path}: points {@link #seaFrom} to {@link #seaTo} are
 * the voyage, at {@link SettlementService#SHIP_BLOCKS_PER_SECOND}) and lands on the coast nearest the site. It is
 * drawn on the strategic map; when the logistics system exists it becomes real vehicles that can be attacked.
 *
 * @param supplies building supplies taken from the source town (supply id -> units), refunded if the convoy fails
 * @param path     packed points (Route.pack) from the source to the site, or empty for the straight line
 */
public record SettlerConvoy(UUID id, UUID nation, UUID sourceTown, BlockPos from, BlockPos site, int facing,
                            String style, String name, int settlers, Map<String, Integer> supplies,
                            long departed, long arrives, long[] path, int seaFrom, int seaTo) {

    public SettlerConvoy(UUID id, UUID nation, UUID sourceTown, BlockPos from, BlockPos site, int facing, String style, String name,
                         int settlers, Map<String, Integer> supplies, long departed, long arrives) {
        this(id, nation, sourceTown, from, site, facing, style, name, settlers, supplies, departed, arrives, new long[0], -1, -1);
    }

    /** goes part of the way by sea */
    public boolean bySea() { return path.length >= 2 && seaFrom >= 0 && seaTo > seaFrom; }

    private boolean seaLeg(int i) { return i > seaFrom && i <= seaTo; }

    /** travel time of the whole way in seconds, overland and at sea at their own speeds */
    public static double seconds(long[] path, int seaFrom, int seaTo) {
        double s = 0;
        for (int i = 1; i < path.length; i++) {
            double l = Math.hypot(Route.x(path[i]) - Route.x(path[i - 1]), Route.z(path[i]) - Route.z(path[i - 1]));
            s += l / (i > seaFrom && i <= seaTo ? SettlementService.SHIP_BLOCKS_PER_SECOND : SettlementService.CONVOY_BLOCKS_PER_SECOND);
        }
        return s;
    }

    private double frac(long now) {
        return arrives <= departed ? 1 : Math.min(1, Math.max(0, (now - departed) / (double) (arrives - departed)));
    }

    /** where the convoy is at game time `now` (for the map) */
    public double[] position(long now) {
        double f = frac(now);
        if (path.length < 2)
            return new double[] {from.getX() + (site.getX() - from.getX()) * f, from.getZ() + (site.getZ() - from.getZ()) * f};
        double total = seconds(path, seaFrom, seaTo), want = f * total, done = 0;
        for (int i = 1; i < path.length; i++) {
            double ax = Route.x(path[i - 1]), az = Route.z(path[i - 1]), bx = Route.x(path[i]), bz = Route.z(path[i]);
            double l = Math.hypot(bx - ax, bz - az);
            double t = l / (seaLeg(i) ? SettlementService.SHIP_BLOCKS_PER_SECOND : SettlementService.CONVOY_BLOCKS_PER_SECOND);
            if (done + t >= want || i == path.length - 1) {
                double u = t <= 0 ? 1 : Math.min(1, (want - done) / t);
                return new double[] {ax + (bx - ax) * u, az + (bz - az) * u};
            }
            done += t;
        }
        return new double[] {site.getX(), site.getZ()};
    }

    /** aboard ship at game time `now` (drawn as a ship) */
    public boolean atSea(long now) {
        if (!bySea()) return false;
        double total = seconds(path, seaFrom, seaTo), want = frac(now) * total, done = 0;
        for (int i = 1; i < path.length; i++) {
            double l = Math.hypot(Route.x(path[i]) - Route.x(path[i - 1]), Route.z(path[i]) - Route.z(path[i - 1]));
            done += l / (seaLeg(i) ? SettlementService.SHIP_BLOCKS_PER_SECOND : SettlementService.CONVOY_BLOCKS_PER_SECOND);
            if (done >= want) return seaLeg(i);
        }
        return false;
    }

    CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putUUID("nation", nation);
        t.putUUID("source", sourceTown);
        t.putLong("from", from.asLong());
        t.putLong("site", site.asLong());
        t.putInt("facing", facing);
        t.putString("style", style);
        t.putString("name", name);
        t.putInt("settlers", settlers);
        CompoundTag sp = new CompoundTag();
        supplies.forEach(sp::putInt);
        t.put("supplies", sp);
        t.putLong("departed", departed);
        t.putLong("arrives", arrives);
        if (path.length > 0) {
            t.put("path", new LongArrayTag(path));
            t.putInt("seaFrom", seaFrom);
            t.putInt("seaTo", seaTo);
        }
        return t;
    }

    static SettlerConvoy fromTag(CompoundTag t) {
        Map<String, Integer> sp = new TreeMap<>();
        CompoundTag s = t.getCompound("supplies");
        for (String k : s.getAllKeys()) sp.put(k, s.getInt(k));
        long[] path = t.getLongArray("path");
        return new SettlerConvoy(t.getUUID("id"), t.getUUID("nation"), t.getUUID("source"), BlockPos.of(t.getLong("from")),
                BlockPos.of(t.getLong("site")), t.getInt("facing"), t.getString("style"), t.getString("name"),
                t.getInt("settlers"), sp, t.getLong("departed"), t.getLong("arrives"), path,
                path.length > 0 ? t.getInt("seaFrom") : -1, path.length > 0 ? t.getInt("seaTo") : -1);
    }
}
