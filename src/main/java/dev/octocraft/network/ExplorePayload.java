package dev.octocraft.network;

import dev.octocraft.Octocraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client -> server, explorers (world.Explorers): "I have this many surveyed areas, send me the rest"; with
 * {@code op} also an order: an explorer to x, z, or explorers to a region (world.Regions).
 */
public record ExplorePayload(int have, int op, int x, int z, String region) implements CustomPacketPayload {
    public static final Type<ExplorePayload> TYPE = new Type<>(Octocraft.id("explore"));
    public static final StreamCodec<FriendlyByteBuf, ExplorePayload> STREAM_CODEC = StreamCodec.of(
            (b, p) -> { b.writeVarInt(p.have); b.writeByte(p.op); b.writeInt(p.x); b.writeInt(p.z); b.writeUtf(p.region, 40); },
            b -> new ExplorePayload(b.readVarInt(), b.readByte(), b.readInt(), b.readInt(), b.readUtf(40)));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
