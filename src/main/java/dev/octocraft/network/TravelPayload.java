package dev.octocraft.network;

import dev.octocraft.Octocraft;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> client, fast travel ({@link dev.octocraft.logistics.FastTravel}): {@link #OFFER} the journeys on offer
 * (opens the travel screen), {@link #STATUS} a trip under way (an empty tag: it's over), {@link #NEAR} the station or
 * port the player stands at ("" none). Also holds the ops of {@link TravelRequestPayload}.
 */
public record TravelPayload(int kind, CompoundTag data) implements CustomPacketPayload {
    public static final int OFFER = 0, STATUS = 1, NEAR = 2;
    /** client requests: the list (arg: a town to show first), set out (arg: "town|MODE"), get off at the next stop */
    public static final int LIST = 0, GO = 1, CANCEL = 2;

    public static final Type<TravelPayload> TYPE = new Type<>(Octocraft.id("travel"));
    public static final StreamCodec<ByteBuf, TravelPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, TravelPayload::kind,
            ByteBufCodecs.COMPOUND_TAG, TravelPayload::data,
            TravelPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
