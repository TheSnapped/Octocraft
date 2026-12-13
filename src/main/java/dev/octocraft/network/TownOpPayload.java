package dev.octocraft.network;

import dev.octocraft.Octocraft;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client -> server: a small town order.
 * <ul>
 *   <li>{@link #DISCARD}: throw {@code value} of item {@code item} out of the stockpile (0 = all of it)</li>
 *   <li>{@link #PAUSE}: building {@code building} paused ({@code value} 1) or running (0)</li>
 *   <li>{@link #CAP}: line {@code line} of building {@code building} stops at {@code value} in stock (0 = no cap)</li>
 * </ul>
 */
public record TownOpPayload(UUID town, int op, int building, int line, int value, String item) implements CustomPacketPayload {
    public static final int DISCARD = 0, PAUSE = 1, CAP = 2;
    public static final Type<TownOpPayload> TYPE = new Type<>(Octocraft.id("town_order"));
    public static final StreamCodec<ByteBuf, TownOpPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, TownOpPayload::town,
            ByteBufCodecs.VAR_INT, TownOpPayload::op,
            ByteBufCodecs.VAR_INT, TownOpPayload::building,
            ByteBufCodecs.VAR_INT, TownOpPayload::line,
            ByteBufCodecs.VAR_INT, TownOpPayload::value,
            ByteBufCodecs.STRING_UTF8, TownOpPayload::item,
            TownOpPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
