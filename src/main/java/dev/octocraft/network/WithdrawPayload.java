package dev.octocraft.network;

import dev.octocraft.Octocraft;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** Client -> server: take items out of the town stockpile. */
public record WithdrawPayload(UUID town, ResourceLocation item, int count) implements CustomPacketPayload {
    public static final Type<WithdrawPayload> TYPE = new Type<>(Octocraft.id("withdraw"));
    public static final StreamCodec<ByteBuf, WithdrawPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, WithdrawPayload::town,
            ResourceLocation.STREAM_CODEC, WithdrawPayload::item,
            ByteBufCodecs.VAR_INT, WithdrawPayload::count,
            WithdrawPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
