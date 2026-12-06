package dev.octocraft.network;

import dev.octocraft.Octocraft;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.HashMap;
import java.util.Map;

/** Server -> client: the small JSON definitions (supplies, levels, roads, styles), by folder name. */
public record DefsPayload(Map<String, Map<String, String>> defs) implements CustomPacketPayload {
    public static final Type<DefsPayload> TYPE = new Type<>(Octocraft.id("defs"));
    public static final StreamCodec<ByteBuf, DefsPayload> STREAM_CODEC = ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8,
            ByteBufCodecs.<ByteBuf, String, String, Map<String, String>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.STRING_UTF8))
            .map(DefsPayload::new, p -> new HashMap<>(p.defs()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
