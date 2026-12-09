package dev.octocraft.war.air;

import net.minecraft.nbt.CompoundTag;

import java.util.UUID;

/** an air wing: planes of one type based at an airfield town, flying sorties over its mission area */
public final class Wing {
    public enum Mission {
        /** on the ground at its airfield */
        STANDBY,
        /** fight enemy aircraft over the area */
        AIR_SUPERIORITY,
        /** go after enemy bombers and attack aircraft over the area first */
        INTERCEPT,
        /** attack enemy divisions in battle in the area */
        CLOSE_AIR_SUPPORT,
        /** bomb the enemy town nearest the area's centre: its factories and stockpile */
        STRATEGIC_BOMBING,
        /** attack enemy fleets in the area */
        NAVAL_STRIKE,
        /** find enemy divisions and fleets in the area */
        RECON,
        /** move to another of the nation's airfields (the one nearest the point) */
        TRANSFER,
        /** transports: carry the airborne divisions aboard to the area and drop them there */
        AIRDROP
    }

    public enum Status { GROUNDED, TAKING_OFF, EN_ROUTE, ON_STATION, RETURNING, REARMING, NO_FUEL }

    public final UUID id, nation;
    public String name;
    public final AirClass cls;
    public int planes;
    /** fractional losses carried over (a plane is lost each time this passes 1) */
    public double damage;
    public UUID base;
    public Mission mission = Mission.STANDBY;
    public double ax, az, radius = 250;                     // the mission area
    public double x, z;
    public float heading;
    public Status status = Status.GROUNDED;
    public long until;                                        // end of the loiter / rearm
    public UUID transferTo;
    /** transports: the divisions aboard, and how many planes took off with them (losses on the way cost men) */
    public final java.util.List<UUID> cargo = new java.util.ArrayList<>();
    public int loaded;
    /** a bombing sortie's bomb effect against the 250 kg load it stands for (heavier bombs knock down more), 1 = all 250 kg */
    public double bombPower = 1;
    /** the air zone it works over (null: the point and radius it was sent to) and its call on fuel and bombs (1 high - 3 low) */
    public UUID region;
    public int priority = 2;

    public Wing(UUID id, UUID nation, String name, AirClass cls, int planes) {
        this.id = id;
        this.nation = nation;
        this.name = name;
        this.cls = cls;
        this.planes = planes;
    }

    public boolean airborne() { return status == Status.EN_ROUTE || status == Status.ON_STATION || status == Status.RETURNING; }

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putUUID("nation", nation);
        t.putString("name", name);
        t.putString("cls", cls.name());
        t.putInt("planes", planes);
        t.putDouble("damage", damage);
        t.putDouble("bomb_power", bombPower);
        if (base != null) t.putUUID("base", base);
        t.putString("mission", mission.name());
        t.putDouble("ax", ax);
        t.putDouble("az", az);
        t.putDouble("radius", radius);
        t.putDouble("x", x);
        t.putDouble("z", z);
        t.putFloat("heading", heading);
        t.putString("status", status.name());
        t.putLong("until", until);
        if (transferTo != null) t.putUUID("transferTo", transferTo);
        net.minecraft.nbt.ListTag cl = new net.minecraft.nbt.ListTag();
        for (UUID u : cargo) cl.add(net.minecraft.nbt.StringTag.valueOf(u.toString()));
        t.put("cargo", cl);
        t.putInt("loaded", loaded);
        if (region != null) t.putUUID("region", region);
        t.putInt("priority", priority);
        return t;
    }

    public static Wing fromTag(CompoundTag t) {
        AirClass c;
        try { c = AirClass.valueOf(t.getString("cls")); } catch (IllegalArgumentException e) { c = AirClass.FIGHTER; }
        Wing w = new Wing(t.getUUID("id"), t.getUUID("nation"), t.getString("name"), c, t.getInt("planes"));
        w.damage = t.getDouble("damage");
        w.bombPower = t.contains("bomb_power") ? t.getDouble("bomb_power") : 1;
        if (t.hasUUID("base")) w.base = t.getUUID("base");
        try { w.mission = Mission.valueOf(t.getString("mission")); } catch (IllegalArgumentException ignored) {}
        w.ax = t.getDouble("ax");
        w.az = t.getDouble("az");
        w.radius = t.contains("radius") ? t.getDouble("radius") : 250;
        w.x = t.getDouble("x");
        w.z = t.getDouble("z");
        w.heading = t.getFloat("heading");
        try { w.status = Status.valueOf(t.getString("status")); } catch (IllegalArgumentException ignored) {}
        w.until = t.getLong("until");
        if (t.hasUUID("transferTo")) w.transferTo = t.getUUID("transferTo");
        for (net.minecraft.nbt.Tag x : t.getList("cargo", net.minecraft.nbt.Tag.TAG_STRING)) w.cargo.add(UUID.fromString(x.getAsString()));
        w.loaded = t.getInt("loaded");
        if (t.hasUUID("region")) w.region = t.getUUID("region");
        w.priority = t.contains("priority") ? t.getInt("priority") : 2;
        return w;
    }
}
