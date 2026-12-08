package dev.octocraft.vehicle;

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
 * A searchlight's lamp: whether it is burning and where its crew points it (world yaw and pitch, degrees). The
 * server sets it (vehicle.Garrisons), clients draw the beam swinging smoothly after it.
 */
public class SearchlightBlockEntity extends BlockEntity {
    public boolean on;
    public float yaw, pitch = 60;
    /** client: the beam as drawn, easing after the crew's aim */
    public float shownYaw = Float.NaN, shownPitch, shownOn;
    private long sentAt;
    private float sentYaw, sentPitch;
    private boolean sentOn;

    public SearchlightBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SEARCHLIGHT.get(), pos, state);
    }

    /** server: the crew's aim; sent to clients when it has moved enough or every second */
    public void point(boolean on, float yaw, float pitch) {
        this.on = on;
        this.yaw = yaw;
        this.pitch = pitch;
        if (level == null) return;
        long now = level.getGameTime();
        boolean moved = on != sentOn || Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - sentYaw)) > 1.5 || Math.abs(pitch - sentPitch) > 1.5;
        if (moved && now - sentAt >= 4 || now - sentAt >= 40) {
            sentAt = now;
            sentYaw = yaw;
            sentPitch = pitch;
            sentOn = on;
            setChanged();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag t, HolderLookup.Provider p) {
        super.saveAdditional(t, p);
        t.putBoolean("on", on);
        t.putFloat("yaw", yaw);
        t.putFloat("pitch", pitch);
    }

    @Override
    protected void loadAdditional(CompoundTag t, HolderLookup.Provider p) {
        super.loadAdditional(t, p);
        on = t.getBoolean("on");
        yaw = t.getFloat("yaw");
        pitch = t.contains("pitch") ? t.getFloat("pitch") : 60;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider p) {
        CompoundTag t = new CompoundTag();
        saveAdditional(t, p);
        return t;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
