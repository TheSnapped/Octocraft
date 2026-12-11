package dev.octocraft.world;

import dev.octocraft.network.TownsSyncPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Shared world-state API (roadmap contract, package {@code dev.octocraft.world}): towns and their claims,
 * saved per world, synced to every client. The map side reads it; the city builder creates and grows towns.
 * Nations are not here yet: that is the nations system's part to add.
 */
public final class OctoWorld extends SavedData {
    private static final String ID = "octocraft_world";
    private final Map<UUID, TownRecord> towns = new LinkedHashMap<>();
    /** called when a town's land or owner changes (the nations system adds the land to the nation's territory) */
    public static java.util.function.BiConsumer<MinecraftServer, TownRecord> landChanged = (s, t) -> {};

    public static OctoWorld get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(OctoWorld::new, OctoWorld::load), ID);
    }

    public Collection<TownRecord> towns() { return towns.values(); }

    public Optional<TownRecord> town(UUID id) { return Optional.ofNullable(towns.get(id)); }

    /** The town whose claims contain this position, if any. */
    public Optional<TownRecord> townAt(ResourceKey<Level> dim, BlockPos pos) {
        ChunkPos c = new ChunkPos(pos);
        for (TownRecord t : towns.values()) if (t.dimension().equals(dim) && t.claims(c)) return Optional.of(t);
        return Optional.empty();
    }

    /** Distance in chunks from {@code pos} to the nearest town centre in the dimension (MAX_VALUE if none). */
    public int chunksToNearestTown(ResourceKey<Level> dim, BlockPos pos) {
        ChunkPos c = new ChunkPos(pos);
        int best = Integer.MAX_VALUE;
        for (TownRecord t : towns.values()) {
            if (!t.dimension().equals(dim)) continue;
            ChunkPos o = new ChunkPos(t.centre());
            best = Math.min(best, Math.max(Math.abs(o.x - c.x), Math.abs(o.z - c.z)));
        }
        return best;
    }

    public TownRecord createTown(MinecraftServer server, String name, UUID nation, BlockPos centre, ResourceKey<Level> dim) {
        TownRecord t = new TownRecord(UUID.randomUUID(), name, nation, centre, dim, SettlementTier.SETTLEMENT);
        t.claimForTier();
        towns.put(t.id(), t);
        changed(server);
        landChanged.accept(server, t);
        return t;
    }

    public void setTier(MinecraftServer server, TownRecord t, SettlementTier tier) {
        if (t.tier() == tier) return;
        t.setTier(tier);
        t.claimForTier();
        changed(server);
        landChanged.accept(server, t);
    }

    public void rename(MinecraftServer server, TownRecord t, String name) {
        t.setName(name);
        changed(server);
    }

    public void setNation(MinecraftServer server, TownRecord t, UUID nation) {
        t.setNation(nation);
        changed(server);
        landChanged.accept(server, t);
    }

    /** a disbanded town (see Disband): its record goes; the buildings stay as blocks */
    public void removeTown(MinecraftServer server, UUID id) {
        if (towns.remove(id) != null) changed(server);
    }

    private void changed(MinecraftServer server) {
        setDirty();
        PacketDistributor.sendToAllPlayers(new TownsSyncPayload(towns.values().stream().map(TownRecord::copy).toList()));
    }

    public void syncTo(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new TownsSyncPayload(towns.values().stream().map(TownRecord::copy).toList()));
    }

    // ---- save ----

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (TownRecord t : towns.values()) list.add(t.save());
        tag.put("towns", list);
        return tag;
    }

    private static OctoWorld load(CompoundTag tag, HolderLookup.Provider registries) {
        OctoWorld w = new OctoWorld();
        for (Tag t : tag.getList("towns", Tag.TAG_COMPOUND)) {
            TownRecord r = TownRecord.load((CompoundTag) t);
            w.towns.put(r.id(), r);
        }
        return w;
    }
}
