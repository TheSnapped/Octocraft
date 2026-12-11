package dev.octocraft.network;

import dev.octocraft.Octocraft;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> server: the eagle view's camera is out over chunk (cx, cz) ({@code on}), or back near the player. */
public record EagleViewPayload(boolean on, int cx, int cz) implements CustomPacketPayload {
    public static final Type<EagleViewPayload> TYPE = new Type<>(Octocraft.id("eagle_view"));
    public static final StreamCodec<ByteBuf, EagleViewPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, EagleViewPayload::on,
            ByteBufCodecs.VAR_INT, EagleViewPayload::cx,
            ByteBufCodecs.VAR_INT, EagleViewPayload::cz,
            EagleViewPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
