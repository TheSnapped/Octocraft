package dev.octocraft.network;

import dev.octocraft.Octocraft;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/** Client -> server: cancel a construction site or demolish a building. */
public record RemoveBuildingPayload(UUID town, int building) implements CustomPacketPayload {
    public static final Type<RemoveBuildingPayload> TYPE = new Type<>(Octocraft.id("remove_building"));
    public static final StreamCodec<ByteBuf, RemoveBuildingPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, RemoveBuildingPayload::town,
            ByteBufCodecs.VAR_INT, RemoveBuildingPayload::building,
            RemoveBuildingPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
