package dev.octocraft.world;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The natives' own state, saved with the world (data/octocraft_tribes.dat; server only, never synced): grievances, the
 * wars they started and when, villages that couldn't be built, villages taken, the warriors each village has left and
 * who holds a village. Before 2026-12-13 the first three lived in static maps and were lost on every restart.
 * Village keys are "people/village name"; grievance and war keys "tribe nation>other nation".
 */
public final class TribesData extends SavedData {
    private static final SavedData.Factory<TribesData> FACTORY = new SavedData.Factory<>(TribesData::new, TribesData::load);

    /** grievance points per (people, foreign nation) */
    public final Map<String, Integer> grievance = new HashMap<>();
    /** the game time each war the people started began */
    public final Map<String, Long> warSince = new HashMap<>();
    /** villages that could not be built (open sea, too near a town), and when: tried again after a while */
    public final Map<String, Long> failed = new HashMap<>();
    /** villages taken, and by which nation */
    public final Map<String, UUID> taken = new HashMap<>();
    /** warriors a village has left (absent = full strength) */
    public final Map<String, Integer> warriors = new HashMap<>();
    /** since when an enemy has held a village with no warriors left */
    public final Map<String, Long> holding = new HashMap<>();

    public static TribesData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "octocraft_tribes");
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag g = new CompoundTag();
        grievance.forEach(g::putInt);
        tag.put("grievance", g);
        CompoundTag w = new CompoundTag();
        warSince.forEach(w::putLong);
        tag.put("warSince", w);
        CompoundTag f = new CompoundTag();
        failed.forEach(f::putLong);
        tag.put("failed", f);
        CompoundTag t = new CompoundTag();
        taken.forEach(t::putUUID);
        tag.put("taken", t);
        CompoundTag m = new CompoundTag();
        warriors.forEach(m::putInt);
        tag.put("warriors", m);
        CompoundTag h = new CompoundTag();
        holding.forEach(h::putLong);
        tag.put("holding", h);
        return tag;
    }

    private static TribesData load(CompoundTag tag, HolderLookup.Provider registries) {
        TribesData d = new TribesData();
        CompoundTag g = tag.getCompound("grievance");
        for (String k : g.getAllKeys()) d.grievance.put(k, g.getInt(k));
        CompoundTag w = tag.getCompound("warSince");
        for (String k : w.getAllKeys()) d.warSince.put(k, w.getLong(k));
        CompoundTag f = tag.getCompound("failed");
        for (String k : f.getAllKeys()) d.failed.put(k, f.getLong(k));
        CompoundTag t = tag.getCompound("taken");
        for (String k : t.getAllKeys()) if (t.hasUUID(k)) d.taken.put(k, t.getUUID(k));
        CompoundTag m = tag.getCompound("warriors");
        for (String k : m.getAllKeys()) d.warriors.put(k, m.getInt(k));
        CompoundTag h = tag.getCompound("holding");
        for (String k : h.getAllKeys()) d.holding.put(k, h.getLong(k));
        return d;
    }
}
