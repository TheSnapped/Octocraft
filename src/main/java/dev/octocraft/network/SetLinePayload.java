package dev.octocraft.network;

import dev.octocraft.Octocraft;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> server: set what production line {@code line} of a factory makes ({@code recipe} "" = idle). */
public record SetLinePayload(UUID town, int building, int line, String recipe) implements CustomPacketPayload {
    public static final Type<SetLinePayload> TYPE = new Type<>(Octocraft.id("set_line"));
    public static final StreamCodec<ByteBuf, SetLinePayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, SetLinePayload::town,
            ByteBufCodecs.VAR_INT, SetLinePayload::building,
            ByteBufCodecs.VAR_INT, SetLinePayload::line,
            ByteBufCodecs.STRING_UTF8, SetLinePayload::recipe,
            SetLinePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
