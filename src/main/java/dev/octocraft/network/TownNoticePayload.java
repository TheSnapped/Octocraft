package dev.octocraft.network;

import dev.octocraft.Octocraft;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> client: a short message for the eagle view (e.g. why a placement was refused). */
public record TownNoticePayload(String text) implements CustomPacketPayload {
    public static final Type<TownNoticePayload> TYPE = new Type<>(Octocraft.id("town_notice"));
    public static final StreamCodec<ByteBuf, TownNoticePayload> STREAM_CODEC =
            ByteBufCodecs.STRING_UTF8.map(TownNoticePayload::new, TownNoticePayload::text);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
