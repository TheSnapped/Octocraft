package dev.octocraft.world;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;

/** An alliance bloc of nations with a leader nation and shared faction laws. */
public final class Faction {
    public final UUID id;
    public String name;
    public UUID leader;                                     // leading nation
    public final Set<UUID> members = new LinkedHashSet<>(); // nations, leader included
    public final Set<UUID> invites = new LinkedHashSet<>(); // nations invited to join
    /** invited nation -> membership length in days (0 = open-ended) */
    public final Map<UUID, Integer> inviteTerms = new LinkedHashMap<>();
    /** member nation -> game time its membership ends (absent = open-ended) */
    public final Map<UUID, Long> memberUntil = new LinkedHashMap<>();
    public final Map<String, String> laws = new LinkedHashMap<>();
    public final Map<String, Nation.Pending> pending = new LinkedHashMap<>();

    public Faction(UUID id, String name, UUID leader) {
        this.id = id;
        this.name = name;
        this.leader = leader;
        members.add(leader);
    }

    CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putString("name", name);
        t.putUUID("leader", leader);
        ListTag m = new ListTag();
        members.forEach(u -> m.add(NbtUtils.createUUID(u)));
        t.put("members", m);
        ListTag i = new ListTag();
        invites.forEach(u -> i.add(NbtUtils.createUUID(u)));
        t.put("invites", i);
        CompoundTag it = new CompoundTag();
        inviteTerms.forEach((k, v) -> it.putInt(k.toString(), v));
        t.put("inviteTerms", it);
        CompoundTag mu = new CompoundTag();
        memberUntil.forEach((k, v) -> mu.putLong(k.toString(), v));
        t.put("memberUntil", mu);
        t.put("laws", Nation.lawsTag(laws, pending));
        return t;
    }

    static Faction fromTag(CompoundTag t) {
        Faction f = new Faction(t.getUUID("id"), t.getString("name"), t.getUUID("leader"));
        f.members.clear();
        for (Tag u : t.getList("members", Tag.TAG_INT_ARRAY)) f.members.add(NbtUtils.loadUUID(u));
        for (Tag u : t.getList("invites", Tag.TAG_INT_ARRAY)) f.invites.add(NbtUtils.loadUUID(u));
        Nation.readLaws(t.getCompound("laws"), f.laws, f.pending);
        CompoundTag it = t.getCompound("inviteTerms");
        for (String k : it.getAllKeys()) f.inviteTerms.put(UUID.fromString(k), it.getInt(k));
        CompoundTag mu = t.getCompound("memberUntil");
        for (String k : mu.getAllKeys()) f.memberUntil.put(UUID.fromString(k), mu.getLong(k));
        return f;
    }
}
