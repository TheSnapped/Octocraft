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
 *   <li>{@link #RENAME}: building {@code building} is called {@code item} ("" = its type's name again)</li>
 *   <li>{@link #PRIORITY}: construction priority {@code value} (1 high, 0 normal, -1 low) of the site, road or
 *       earthwork with id {@code building}</li>
 *   <li>{@link #NEVER_SPEND}: item {@code item} is never spent for a generic supply ({@code value} 1) or may be (0)</li>
 *   <li>{@link #AUTO_PATHS}: the town lays pathways to finished buildings ({@code value} 1) or not (0)</li>
 *   <li>{@link #LEVEL}: building {@code building} raised to its next level ({@code value} 1), or that called off (0)</li>
 *   <li>{@link #KEEP}: the people may not use the food or luxury {@code item} ({@code value} 1) or may again (0)</li>
 *   <li>{@link #RESERVE}, {@link #LIMIT}: the stock ledger: {@code value} of {@code item} always left in stock, or the stock at
 *       which no more of it is made (0 = none)</li>
 *   <li>{@link #AUTOMATE}: the town's automation on ({@code value} 1) or off (0); with a {@code building}, whether it takes part</li>
 * </ul>
 */
public record TownOpPayload(UUID town, int op, int building, int line, int value, String item) implements CustomPacketPayload {
    public static final int DISCARD = 0, PAUSE = 1, CAP = 2, RENAME = 3, PRIORITY = 4, NEVER_SPEND = 5, AUTO_PATHS = 6, LEVEL = 7, KEEP = 8, RESERVE = 9, LIMIT = 10, AUTOMATE = 11;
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
