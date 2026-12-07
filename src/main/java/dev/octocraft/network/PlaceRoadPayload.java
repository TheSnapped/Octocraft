package dev.octocraft.network;

import dev.octocraft.Octocraft;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/** Client -> server: lay a road segment. ends = {ax, az, bx, bz, width}. */
public record PlaceRoadPayload(UUID town, String road, int[] ends) implements CustomPacketPayload {
    public static final Type<PlaceRoadPayload> TYPE = new Type<>(Octocraft.id("place_road"));
    public static final StreamCodec<ByteBuf, PlaceRoadPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, PlaceRoadPayload::town,
            ByteBufCodecs.STRING_UTF8, PlaceRoadPayload::road,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()).map(l -> l.stream().mapToInt(Integer::intValue).toArray(),
                    a -> java.util.Arrays.stream(a).boxed().toList()), PlaceRoadPayload::ends,
            PlaceRoadPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
