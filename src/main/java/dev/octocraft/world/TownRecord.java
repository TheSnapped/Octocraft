package dev.octocraft.world;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * The shared town record (roadmap contract): what both the strategic map and the city builder know
 * about a town. Keep it small; city-builder details (stockpile, buildings, population) live in
 * {@code dev.octocraft.town.TownState}, keyed by {@link #id()}.
 *
 * <p>{@code nation}: until nations exist, a player founding a town uses their own player UUID as the
 * nation id ("one nation per player", roadmap Phase 1). The nations system can replace this freely.
 */
public final class TownRecord {
    private final UUID id;
    private String name;
    private UUID nation;
    private final BlockPos centre;
    private final ResourceKey<Level> dimension;
    private final Set<ChunkPos> claims = new HashSet<>();
    private SettlementTier tier;

    public TownRecord(UUID id, String name, UUID nation, BlockPos centre, ResourceKey<Level> dimension, SettlementTier tier) {
        this.id = id;
        this.name = name;
        this.nation = nation;
        this.centre = centre;
        this.dimension = dimension;
        this.tier = tier;
    }

    /** a copy for a sync packet: packets are encoded on the network thread while the server may change the town */
    public TownRecord copy() {
        TownRecord r = new TownRecord(id, name, nation, centre, dimension, tier);
        r.claims.addAll(claims);
        return r;
    }

    public UUID id() { return id; }
    public String name() { return name; }
    public UUID nation() { return nation; }
    public BlockPos centre() { return centre; }
    public ResourceKey<Level> dimension() { return dimension; }
    public Set<ChunkPos> claims() { return claims; }
    public SettlementTier tier() { return tier; }

    void setName(String name) { this.name = name; }
    void setNation(UUID nation) { this.nation = nation; }
    void setTier(SettlementTier tier) { this.tier = tier; }

    public boolean claims(ChunkPos chunk) { return claims.contains(chunk); }

    public boolean claims(BlockPos pos) { return claims.contains(new ChunkPos(pos)); }

    /** Claims a square of chunks of the tier's radius around the centre (never shrinks). */
    void claimForTier() {
        ChunkPos c = new ChunkPos(centre);
        int r = tier.claimRadius;
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++)
                claims.add(new ChunkPos(c.x + dx, c.z + dz));
    }

    // ---- save / sync ----

    CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putString("name", name);
        if (nation != null) t.putUUID("nation", nation);
        t.putLong("centre", centre.asLong());
        t.putString("dim", dimension.location().toString());
        t.putString("tier", tier.getSerializedName());
        t.put("claims", new LongArrayTag(claims.stream().mapToLong(ChunkPos::toLong).toArray()));
        return t;
    }

    static TownRecord load(CompoundTag t) {
        SettlementTier tier = SettlementTier.byName(t.getString("tier"));
        TownRecord r = new TownRecord(t.getUUID("id"), t.getString("name"), t.hasUUID("nation") ? t.getUUID("nation") : null,
                BlockPos.of(t.getLong("centre")),
                ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(t.getString("dim"))), tier);
        for (long l : t.getLongArray("claims")) r.claims.add(new ChunkPos(l));
        return r;
    }

    public static final StreamCodec<ByteBuf, TownRecord> STREAM_CODEC = StreamCodec.of(
            (buf, r) -> {
                UUIDUtil.STREAM_CODEC.encode(buf, r.id);
                ByteBufCodecs.STRING_UTF8.encode(buf, r.name);
                buf.writeBoolean(r.nation != null);
                if (r.nation != null) UUIDUtil.STREAM_CODEC.encode(buf, r.nation);
                buf.writeLong(r.centre.asLong());
                ByteBufCodecs.STRING_UTF8.encode(buf, r.dimension.location().toString());
                buf.writeByte(r.tier.ordinal());
                buf.writeInt(r.claims.size());
                for (ChunkPos c : r.claims) buf.writeLong(c.toLong());
            },
            buf -> {
                UUID id = UUIDUtil.STREAM_CODEC.decode(buf);
                String name = ByteBufCodecs.STRING_UTF8.decode(buf);
                UUID nation = buf.readBoolean() ? UUIDUtil.STREAM_CODEC.decode(buf) : null;
                BlockPos centre = BlockPos.of(buf.readLong());
                ResourceKey<Level> dim = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(ByteBufCodecs.STRING_UTF8.decode(buf)));
                TownRecord r = new TownRecord(id, name, nation, centre, dim, SettlementTier.values()[buf.readByte()]);
                int n = buf.readInt();
                for (int i = 0; i < n; i++) r.claims.add(new ChunkPos(buf.readLong()));
                return r;
            });
}
