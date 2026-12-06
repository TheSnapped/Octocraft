package dev.octocraft.network;

import dev.octocraft.Octocraft;
import dev.octocraft.world.TownRecord;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/** Server -> client: every town record (shared world state). */
public record TownsSyncPayload(List<TownRecord> towns) implements CustomPacketPayload {
    public static final Type<TownsSyncPayload> TYPE = new Type<>(Octocraft.id("towns_sync"));
    public static final StreamCodec<ByteBuf, TownsSyncPayload> STREAM_CODEC =
            TownRecord.STREAM_CODEC.apply(ByteBufCodecs.list()).map(TownsSyncPayload::new, TownsSyncPayload::towns);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
