package dev.octocraft.world;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** Saves the {@link WorldSnapshot} with the world (data/octocraft.dat in the overworld folder). */
public final class OctoWorldData extends SavedData {
    private static final SavedData.Factory<OctoWorldData> FACTORY = new SavedData.Factory<>(OctoWorldData::new, OctoWorldData::load);

    public WorldSnapshot state = new WorldSnapshot();

    public static OctoWorldData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "octocraft");
    }

    private static OctoWorldData load(CompoundTag tag, HolderLookup.Provider registries) {
        OctoWorldData d = new OctoWorldData();
        d.state = WorldSnapshot.fromTag(tag.getCompound("state"));
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("state", state.toTag());
        return tag;
    }
}
