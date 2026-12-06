package dev.octocraft.network;

import dev.octocraft.Octocraft;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/** Client -> server: develop the town to its next level. */
public record DevelopPayload(UUID town) implements CustomPacketPayload {
    public static final Type<DevelopPayload> TYPE = new Type<>(Octocraft.id("develop"));
    public static final StreamCodec<ByteBuf, DevelopPayload> STREAM_CODEC = UUIDUtil.STREAM_CODEC.map(DevelopPayload::new, DevelopPayload::town);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
