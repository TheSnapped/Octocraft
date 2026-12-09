package dev.octocraft.network;

import dev.octocraft.Octocraft;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> server: the standing level of {@code item} at a remote airfield or supply depot. */
public record SetSiteLevelPayload(UUID town, int building, String item, int level) implements CustomPacketPayload {
    public static final Type<SetSiteLevelPayload> TYPE = new Type<>(Octocraft.id("set_site_level"));
    public static final StreamCodec<ByteBuf, SetSiteLevelPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, SetSiteLevelPayload::town,
            ByteBufCodecs.VAR_INT, SetSiteLevelPayload::building,
            ByteBufCodecs.STRING_UTF8, SetSiteLevelPayload::item,
            ByteBufCodecs.VAR_INT, SetSiteLevelPayload::level,
            SetSiteLevelPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
