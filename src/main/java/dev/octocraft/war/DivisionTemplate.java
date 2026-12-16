package dev.octocraft.war;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** A nation's division design: 16 line slots and 4 support slots ("" = empty). Divisions are trained from it. */
public final class DivisionTemplate {
    public static final int LINE = 16, SUPPORT = 4;

    public final UUID id, nation;
    public String name;
    public final String[] line = new String[LINE], support = new String[SUPPORT];
    /** its quality dials (training, arms, strength; ArmyQuality.STANDARD for the starter formations and old saves) */
    public ArmyQuality quality = ArmyQuality.STANDARD;

    public DivisionTemplate(UUID id, UUID nation, String name) {
        this.id = id;
        this.nation = nation;
        this.name = name;
        Arrays.fill(line, "");
        Arrays.fill(support, "");
    }

    public List<String> lineList() { return Arrays.asList(line); }

    public List<String> supportList() { return Arrays.asList(support); }

    public DivisionStats stats() { return DivisionStats.of(lineList(), supportList(), quality); }

    /** as its nation can really arm it (muskets until it knows the rifle: world.tech) */
    public DivisionStats stats(dev.octocraft.world.WorldSnapshot w, dev.octocraft.world.Nation n) {
        return DivisionStats.of(lineList(), supportList(), dev.octocraft.world.tech.TechService.issue(w, n, quality));
    }

    /** all 20 slots, line first */
    public List<String> slots() {
        List<String> out = new ArrayList<>(Arrays.asList(line));
        out.addAll(Arrays.asList(support));
        return out;
    }

    /** sets the slots from a list of 20 ids, keeping only units that fit (line units in line slots, companies in support) */
    public void setSlots(List<String> slots) {
        for (int i = 0; i < LINE + SUPPORT; i++) {
            String id = i < slots.size() ? slots.get(i) : "";
            UnitType u = UnitType.get(id);
            boolean ok = u != null && u.support() == (i >= LINE);
            if (i < LINE) line[i] = ok ? id : "";
            else support[i - LINE] = ok ? id : "";
        }
    }

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putUUID("nation", nation);
        t.putString("name", name);
        ListTag s = new ListTag();
        for (String x : slots()) s.add(StringTag.valueOf(x));
        t.put("slots", s);
        if (!quality.standard()) t.putString("quality", quality.encode());   // optional: old saves have none
        return t;
    }

    public static DivisionTemplate fromTag(CompoundTag t) {
        DivisionTemplate d = new DivisionTemplate(t.getUUID("id"), t.getUUID("nation"), t.getString("name"));
        List<String> s = new ArrayList<>();
        for (Tag x : t.getList("slots", Tag.TAG_STRING)) s.add(x.getAsString());
        d.setSlots(s);
        d.quality = ArmyQuality.parse(t.getString("quality"));
        return d;
    }
}
