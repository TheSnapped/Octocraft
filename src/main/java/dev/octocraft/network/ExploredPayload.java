package dev.octocraft.network;

import dev.octocraft.Octocraft;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> client, explorers (world.Explorers): the areas a nation's explorers have surveyed, from number
 * {@code start} on ({@code total} in all), and where its explorers are now.
 */
public record ExploredPayload(UUID owner, int start, int total, List<Area> areas, List<Party> parties) implements CustomPacketPayload {
    /** a surveyed area: its cell, and its map colours (deflated, see Explorers.CELL) */
    public record Area(long cell, byte[] colours) {}

    /** an explorer: walking from (fx, fz) to (tx, tz) between two game times */
    public record Party(UUID id, UUID town, int fx, int fz, int tx, int tz, long departed, long arrives, byte doing, int surveyed,
                        String region) {
        public double[] position(long now) {
            double f = arrives <= departed ? 1 : Math.max(0, Math.min(1, (now - departed) / (double) (arrives - departed)));
            return new double[] {fx + (tx - fx) * f, fz + (tz - fz) * f};
        }
    }

    public static final Type<ExploredPayload> TYPE = new Type<>(Octocraft.id("explored"));
    public static final StreamCodec<FriendlyByteBuf, ExploredPayload> STREAM_CODEC =
            StreamCodec.of(ExploredPayload::write, ExploredPayload::read);

    private static void write(FriendlyByteBuf b, ExploredPayload p) {
        b.writeUUID(p.owner);
        b.writeVarInt(p.start);
        b.writeVarInt(p.total);
        b.writeVarInt(p.areas.size());
        for (Area a : p.areas) {
            b.writeLong(a.cell);
            b.writeByteArray(a.colours);
        }
        b.writeVarInt(p.parties.size());
        for (Party q : p.parties) {
            b.writeUUID(q.id);
            b.writeUUID(q.town);
            b.writeInt(q.fx);
            b.writeInt(q.fz);
            b.writeInt(q.tx);
            b.writeInt(q.tz);
            b.writeLong(q.departed);
            b.writeLong(q.arrives);
            b.writeByte(q.doing);
            b.writeVarInt(q.surveyed);
            b.writeUtf(q.region);
        }
    }

    private static ExploredPayload read(FriendlyByteBuf b) {
        UUID owner = b.readUUID();
        int start = b.readVarInt(), total = b.readVarInt(), n = b.readVarInt();
        List<Area> areas = new ArrayList<>();
        for (int i = 0; i < n; i++) areas.add(new Area(b.readLong(), b.readByteArray(40000)));
        List<Party> ps = new ArrayList<>();
        for (int i = b.readVarInt(); i > 0; i--)
            ps.add(new Party(b.readUUID(), b.readUUID(), b.readInt(), b.readInt(), b.readInt(), b.readInt(),
                    b.readLong(), b.readLong(), b.readByte(), b.readVarInt(), b.readUtf()));
        return new ExploredPayload(owner, start, total, areas, ps);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
