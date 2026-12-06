package dev.octocraft.network;

import dev.octocraft.Octocraft;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** Client -> server: place a construction site. */
public record PlaceBuildingPayload(UUID town, ResourceLocation building, int variant, BlockPos origin, int rotation) implements CustomPacketPayload {
    public static final Type<PlaceBuildingPayload> TYPE = new Type<>(Octocraft.id("place_building"));
    public static final StreamCodec<ByteBuf, PlaceBuildingPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, PlaceBuildingPayload::town,
            ResourceLocation.STREAM_CODEC, PlaceBuildingPayload::building,
            ByteBufCodecs.VAR_INT, PlaceBuildingPayload::variant,
            BlockPos.STREAM_CODEC, PlaceBuildingPayload::origin,
            ByteBufCodecs.VAR_INT, PlaceBuildingPayload::rotation,
            PlaceBuildingPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
