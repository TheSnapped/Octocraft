package dev.octocraft.world;

import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/**
 * Settlers on their way from one of a nation's towns to found a new settlement. PLACEHOLDER movement: the convoy
 * travels in a straight line at {@link SettlementService#CONVOY_BLOCKS_PER_SECOND} and is drawn on the strategic
 * map; when the logistics system exists it becomes real vehicles on the road network that can be attacked.
 *
 * @param supplies building supplies taken from the source town (supply id -> units), refunded if the convoy fails
 */
public record SettlerConvoy(UUID id, UUID nation, UUID sourceTown, BlockPos from, BlockPos site, int facing,
                            String style, String name, int settlers, Map<String, Integer> supplies,
                            long departed, long arrives) {

    /** where the convoy is at game time `now` (straight line, for the map) */
    public double[] position(long now) {
        double f = arrives <= departed ? 1 : Math.min(1, Math.max(0, (now - departed) / (double) (arrives - departed)));
        return new double[] {from.getX() + (site.getX() - from.getX()) * f, from.getZ() + (site.getZ() - from.getZ()) * f};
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
        return t;
    }

    static SettlerConvoy fromTag(CompoundTag t) {
        Map<String, Integer> sp = new TreeMap<>();
        CompoundTag s = t.getCompound("supplies");
        for (String k : s.getAllKeys()) sp.put(k, s.getInt(k));
        return new SettlerConvoy(t.getUUID("id"), t.getUUID("nation"), t.getUUID("source"), BlockPos.of(t.getLong("from")),
                BlockPos.of(t.getLong("site")), t.getInt("facing"), t.getString("style"), t.getString("name"),
                t.getInt("settlers"), sp, t.getLong("departed"), t.getLong("arrives"));
    }
}
