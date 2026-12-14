package dev.octocraft.network;

import dev.octocraft.Octocraft;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> server, fast travel: {@code op} one of {@link TravelPayload#LIST}, {@link TravelPayload#GO}, {@link TravelPayload#CANCEL}. */
public record TravelRequestPayload(int op, String arg) implements CustomPacketPayload {
    public static final Type<TravelRequestPayload> TYPE = new Type<>(Octocraft.id("travel_request"));
    public static final StreamCodec<ByteBuf, TravelRequestPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, TravelRequestPayload::op,
            ByteBufCodecs.stringUtf8(160), TravelRequestPayload::arg,
            TravelRequestPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
