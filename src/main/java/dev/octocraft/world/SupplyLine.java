package dev.octocraft.world;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A standing order to move goods from town {@code from} to town {@code to}: for each of its {@link #items} (item id ->
 * amount) either keep that amount in stock at the destination ({@code keep}) or send up to that amount per day. One
 * dispatch fills the vehicles up to their capacity across all the items. {@code carrier}: a carrier id or "auto" (the
 * fastest one that can make the trip). {@code terminal}: the id of the source town's depot, station or port the
 * vehicles leave from, or {@link #ANY} (the first one of the carrier's kind). {@code status} says what it's doing or
 * waiting for.
 */
public final class SupplyLine {
    public static final int ANY = -1;
    public final int id;
    public final UUID nation, from, to;
    /** item id -> amount, in the order they're loaded */
    public final Map<String, Integer> items;
    /** item id -> the least of it a load must hold: the vehicles wait in the yard until they can take that much */
    public final Map<String, Integer> wait = new LinkedHashMap<>();
    public final String carrier;
    public final boolean keep;
    public final int terminal;
    public String status = "";
    public long day = -1;
    /** per-day lines: what has gone today, per item */
    public final Map<String, Integer> sentToday = new LinkedHashMap<>();
    /**
     * a subject's tribute (C30): the SUBJECT agreement it carries for (diplo.TributeService), null for an ordinary
     * line. Locked: the subject (whose line it is) can't remove or change it; it goes when the agreement does.
     */
    public UUID tribute;

    public boolean locked() { return tribute != null; }

    public SupplyLine(int id, UUID nation, UUID from, UUID to, String item, boolean keep, int amount, String carrier) {
        this(id, nation, from, to, new LinkedHashMap<>(Map.of(item, amount)), keep, carrier, ANY);
    }

    public SupplyLine(int id, UUID nation, UUID from, UUID to, Map<String, Integer> items, boolean keep, String carrier, int terminal) {
        this.id = id;
        this.nation = nation;
        this.from = from;
        this.to = to;
        this.items = new LinkedHashMap<>(items);
        this.keep = keep;
        this.carrier = carrier;
        this.terminal = terminal;
    }

    /** the first item (for one-line summaries) */
    public String item() { return items.isEmpty() ? "minecraft:air" : items.keySet().iterator().next(); }

    public int total() { return items.values().stream().mapToInt(Integer::intValue).sum(); }

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putInt("id", id);
        t.putUUID("nation", nation);
        t.putUUID("from", from);
        t.putUUID("to", to);
        ListTag list = new ListTag();
        items.forEach((k, v) -> {
            CompoundTag e = new CompoundTag();
            e.putString("item", k);
            e.putInt("amount", v);
            e.putInt("sent", sentToday.getOrDefault(k, 0));
            if (wait.getOrDefault(k, 0) > 0) e.putInt("wait", wait.get(k));
            list.add(e);
        });
        t.put("items", list);
        // the first item as well, the way lines were saved before they carried several (an older build still loads it)
        t.putString("item", item());
        t.putInt("amount", items.getOrDefault(item(), 0));
        t.putBoolean("keep", keep);
        t.putString("carrier", carrier);
        t.putInt("terminal", terminal);
        t.putString("status", status);
        t.putLong("day", day);
        if (tribute != null) t.putUUID("tribute", tribute);
        return t;
    }

    public static SupplyLine fromTag(CompoundTag t) {
        Map<String, Integer> items = new LinkedHashMap<>(), sent = new LinkedHashMap<>(), wait = new LinkedHashMap<>();
        if (t.contains("items", Tag.TAG_LIST)) {
            for (Tag x : t.getList("items", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) x;
                if (dev.octocraft.town.TownState.gone(e.getString("item"))) continue;
                items.merge(e.getString("item"), e.getInt("amount"), Integer::sum);
                if (e.getInt("wait") > 0) wait.put(e.getString("item"), e.getInt("wait"));
                if (e.getInt("sent") > 0) sent.put(e.getString("item"), e.getInt("sent"));
            }
        } else {                                                       // a single-item line from before
            items.put(t.getString("item"), t.getInt("amount"));
            if (t.getInt("sent") > 0) sent.put(t.getString("item"), t.getInt("sent"));
        }
        SupplyLine l = new SupplyLine(t.getInt("id"), t.getUUID("nation"), t.getUUID("from"), t.getUUID("to"), items,
                t.getBoolean("keep"), t.getString("carrier"), t.contains("terminal") ? t.getInt("terminal") : ANY);
        l.status = t.getString("status");
        l.day = t.getLong("day");
        l.sentToday.putAll(sent);
        l.wait.putAll(wait);
        if (t.hasUUID("tribute")) l.tribute = t.getUUID("tribute");     // lines saved before 0.3 have none
        return l;
    }
}
