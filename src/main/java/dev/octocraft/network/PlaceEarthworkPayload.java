package dev.octocraft.network;

import dev.octocraft.Octocraft;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/** Client -> server: order land work over a rectangle. {@code area}: ax, az, bx, bz, target (level or depth). */
public record PlaceEarthworkPayload(UUID town, int kind, int[] area) implements CustomPacketPayload {
    public static final Type<PlaceEarthworkPayload> TYPE = new Type<>(Octocraft.id("place_earthwork"));
    public static final StreamCodec<ByteBuf, PlaceEarthworkPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, PlaceEarthworkPayload::town,
            ByteBufCodecs.VAR_INT, PlaceEarthworkPayload::kind,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(5)).map(l -> l.stream().mapToInt(Integer::intValue).toArray(),
                    a -> java.util.Arrays.stream(a).boxed().toList()), PlaceEarthworkPayload::area,
            PlaceEarthworkPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
