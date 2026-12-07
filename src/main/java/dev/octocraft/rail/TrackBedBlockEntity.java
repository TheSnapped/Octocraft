package dev.octocraft.rail;

import dev.octocraft.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The piece of track on one centre-line block: the line from (ax, az) to (bx, bz) in block coordinates and
 * the stretch of it, {@code t0}..{@code t1} blocks from (ax, az), that this block carries (half-way to the
 * previous and next track blocks, so neighbouring pieces meet without gaps).
 */
public class TrackBedBlockEntity extends BlockEntity {
    public double ax, az, bx, bz, t0, t1;

    public TrackBedBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TRACK_BED.get(), pos, state);
    }

    public void set(double[] span) {
        ax = span[0];
        az = span[1];
        bx = span[2];
        bz = span[3];
        t0 = span[4];
        t1 = span[5];
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    public boolean hasLine() { return t1 > t0 && (ax != bx || az != bz); }

    @Override
    protected void saveAdditional(CompoundTag t, HolderLookup.Provider registries) {
        super.saveAdditional(t, registries);
        t.putDouble("ax", ax);
        t.putDouble("az", az);
        t.putDouble("bx", bx);
        t.putDouble("bz", bz);
        t.putDouble("t0", t0);
        t.putDouble("t1", t1);
    }

    @Override
    protected void loadAdditional(CompoundTag t, HolderLookup.Provider registries) {
        super.loadAdditional(t, registries);
        ax = t.getDouble("ax");
        az = t.getDouble("az");
        bx = t.getDouble("bx");
        bz = t.getDouble("bz");
        t0 = t.getDouble("t0");
        t1 = t.getDouble("t1");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveWithoutMetadata(registries); }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
