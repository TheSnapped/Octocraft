package dev.octocraft.world;

import net.minecraft.nbt.CompoundTag;

import java.util.UUID;

/**
 * A standing order to move one item from town {@code from} to town {@code to}: either keep {@code amount} in
 * stock at the destination ({@code keep}) or send up to {@code amount} per day. {@code carrier}: a carrier id
 * or "auto" (the fastest one that can make the trip). {@code status} says what it's doing or waiting for.
 */
public final class SupplyLine {
    public final int id;
    public final UUID nation, from, to;
    public final String item, carrier;
    public final boolean keep;
    public final int amount;
    public String status = "";
    public long day = -1;
    public int sentToday;

    public SupplyLine(int id, UUID nation, UUID from, UUID to, String item, boolean keep, int amount, String carrier) {
        this.id = id;
        this.nation = nation;
        this.from = from;
        this.to = to;
        this.item = item;
        this.keep = keep;
        this.amount = amount;
        this.carrier = carrier;
    }

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putInt("id", id);
        t.putUUID("nation", nation);
        t.putUUID("from", from);
        t.putUUID("to", to);
        t.putString("item", item);
        t.putBoolean("keep", keep);
        t.putInt("amount", amount);
        t.putString("carrier", carrier);
        t.putString("status", status);
        t.putLong("day", day);
        t.putInt("sent", sentToday);
        return t;
    }

    public static SupplyLine fromTag(CompoundTag t) {
        SupplyLine l = new SupplyLine(t.getInt("id"), t.getUUID("nation"), t.getUUID("from"), t.getUUID("to"), t.getString("item"),
                t.getBoolean("keep"), t.getInt("amount"), t.getString("carrier"));
        l.status = t.getString("status");
        l.day = t.getLong("day");
        l.sentToday = t.getInt("sent");
        return l;
    }
}
