package dev.octocraft.network;

import dev.octocraft.Octocraft;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> server: fix the number of villagers on a town job ({@code count} &lt; 0 = automatic). */
public record SetJobPayload(UUID town, String job, int count) implements CustomPacketPayload {
    public static final Type<SetJobPayload> TYPE = new Type<>(Octocraft.id("set_job"));
    public static final StreamCodec<ByteBuf, SetJobPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, SetJobPayload::town,
            ByteBufCodecs.STRING_UTF8, SetJobPayload::job,
            ByteBufCodecs.VAR_INT, SetJobPayload::count,
            SetJobPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
