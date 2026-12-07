package dev.octocraft.network;

import dev.octocraft.Octocraft;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> owner: a town's city-builder state (TownState.toClient), once a second. */
public record TownStatePayload(CompoundTag data) implements CustomPacketPayload {
    public static final Type<TownStatePayload> TYPE = new Type<>(Octocraft.id("town_state"));
    public static final StreamCodec<ByteBuf, TownStatePayload> STREAM_CODEC =
            ByteBufCodecs.COMPOUND_TAG.map(TownStatePayload::new, TownStatePayload::data);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
