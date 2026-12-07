package dev.octocraft.network;

import dev.octocraft.Octocraft;
import dev.octocraft.town.BuildingTypes;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/** Server -> client: building definitions and their blocks (sent on login and after /reload). */
public record BuildingTypesPayload(List<BuildingTypes.Synced> types) implements CustomPacketPayload {
    public static final Type<BuildingTypesPayload> TYPE = new Type<>(Octocraft.id("building_types"));
    public static final StreamCodec<ByteBuf, BuildingTypesPayload> STREAM_CODEC =
            BuildingTypes.Synced.STREAM_CODEC.apply(ByteBufCodecs.list()).map(BuildingTypesPayload::new, BuildingTypesPayload::types);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
