package dev.octocraft.network;

import dev.octocraft.Octocraft;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> server: found a town with the charter in hand (after the style picker). */
public record FoundTownPayload(BlockPos ground, int facing, String style, String name) implements CustomPacketPayload {
    public static final Type<FoundTownPayload> TYPE = new Type<>(Octocraft.id("found_town"));
    public static final StreamCodec<ByteBuf, FoundTownPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, FoundTownPayload::ground,
            ByteBufCodecs.VAR_INT, FoundTownPayload::facing,
            ByteBufCodecs.STRING_UTF8, FoundTownPayload::style,
            ByteBufCodecs.STRING_UTF8, FoundTownPayload::name,
            FoundTownPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
