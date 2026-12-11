package dev.octocraft.town;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Saves every town's city-builder state (data/octocraft_towns.dat in the world folder). */
public final class TownData extends SavedData {
    private static final String ID = "octocraft_towns";
    private final Map<UUID, TownState> states = new LinkedHashMap<>();

    public static TownData get(MinecraftServer server) {
        TownState.registries = server.registryAccess();
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(TownData::new, TownData::load), ID);
    }

    public TownState state(UUID town) {
        return states.computeIfAbsent(town, TownState::new);
    }

    public Collection<TownState> all() { return states.values(); }

    /** forgets a disbanded town */
    public void remove(UUID town) { states.remove(town); }

    @Override
    public boolean isDirty() {
        return true;   // towns tick constantly; always save
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (TownState s : states.values()) list.add(s.save());
        tag.put("towns", list);
        return tag;
    }

    private static TownData load(CompoundTag tag, HolderLookup.Provider registries) {
        TownState.registries = registries;
        TownData d = new TownData();
        for (Tag t : tag.getList("towns", Tag.TAG_COMPOUND)) {
            TownState s = TownState.load((CompoundTag) t);
            d.states.put(s.town, s);
        }
        return d;
    }
}
