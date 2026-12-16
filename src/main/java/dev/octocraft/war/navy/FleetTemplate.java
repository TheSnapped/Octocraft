package dev.octocraft.war.navy;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A nation's fleet design: up to {@link #SHIPS} ships, in order. Fleets are formed from it out of a port's stock ({@link FleetDesigns}). */
public final class FleetTemplate {
    public static final int SHIPS = 20;

    public final UUID id, nation;
    public String name;
    public final List<ShipClass> ships = new ArrayList<>();

    public FleetTemplate(UUID id, UUID nation, String name) {
        this.id = id;
        this.nation = nation;
        this.name = name;
    }

    /** how many of each class, in the design's order */
    public static Map<ShipClass, Integer> count(List<ShipClass> ships) {
        Map<ShipClass, Integer> out = new LinkedHashMap<>();
        for (ShipClass c : ships) out.merge(c, 1, Integer::sum);
        return out;
    }

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putUUID("nation", nation);
        t.putString("name", name);
        ListTag s = new ListTag();
        for (ShipClass c : ships) s.add(StringTag.valueOf(c.item));
        t.put("ships", s);
        return t;
    }

    public static FleetTemplate fromTag(CompoundTag t) {
        FleetTemplate d = new FleetTemplate(t.getUUID("id"), t.getUUID("nation"), t.getString("name"));
        for (Tag x : t.getList("ships", Tag.TAG_STRING)) {
            ShipClass c = ShipClass.byItem(x.getAsString());
            if (c != null && d.ships.size() < SHIPS) d.ships.add(c);
        }
        return d;
    }
}
