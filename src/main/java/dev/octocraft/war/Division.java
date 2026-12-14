package dev.octocraft.war;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A division in being: the men (taken out of a town's population and housed in its barracks) and the equipment
 * issued to it, organised as its template was when it was raised. {@code home}: the town whose barracks hold it.
 */
public final class Division {
    public final UUID id, nation, home;
    public final String template;          // the template's id when raised (it may be changed or deleted since)
    public String name;
    /** the composition it was raised with, 16 line + 4 support slots */
    public final List<String> slots;
    public int men;
    /** people carried off from enemy towns, marching with the division (world.Bondage) */
    public int captives;
    /** game time training finishes (0 = ready) */
    public long readyAt;

    // ---- in the field (see Field) -----------------------------------------------------------------------
    /** where it stands, block x/z; placed at its home town when training ends */
    public double x, z;
    public boolean placed;
    /** degrees, the way it faces (0 = south, like Minecraft yaw) */
    public float facing;
    /** organisation left (0..stats().org) and the share of its equipment still in service (0..1) */
    public double org = -1, equipment = 1;
    /** dug-in (0..1), ammunition and shells carried (0..1) */
    public double entrench, supply = 1;
    /**
     * rations carried (0..1; any food the towns count as food) and fodder for its horses (0..1; hay, wheat, oats,
     * barley). Kept apart from the ammunition (war.Logistics): an empty bread wagon no longer stops the cartridges
     * coming up. Out of food the men waste away and lose heart; out of fodder the horses can't carry the charge.
     */
    public double food = 1, fodder = 1;
    /** its general (war.General), refreshed every second by Field from the nation's generals. Not saved here. */
    public General general;
    /** hand grenades the men carry between them (thrown ones are gone; resupply tops them up to {@link #grenadesFull}) */
    public int grenades;
    public Order order = Order.hold();
    public Doctrine.Formation formation = Doctrine.Formation.LINE;
    public Doctrine.Stance stance = Doctrine.Stance.BALANCED;
    public Doctrine.Tactic attackTactic = Doctrine.Tactic.STANDARD_ATTACK, defenceTactic = Doctrine.Tactic.STANDARD_DEFENCE;
    public Doctrine.Roe roe = Doctrine.Roe.FIRE_AT_WILL;

    /**
     * a player's own orders to single squads (squad number -> order), kept across packing and unpacking: a point to
     * go to (NaN: none) as a hold-and-take-cover or an assault, the squad's own rules of engagement (null: the
     * division's), and where the division stood when it was given (it lapses once the division has moved on)
     */
    public record SquadOrder(double x, double z, boolean assault, Doctrine.Roe roe, double ox, double oz) {
        public boolean placed() { return !Double.isNaN(x); }
    }
    public final java.util.Map<Integer, SquadOrder> squads = new java.util.TreeMap<>();

    /** the rules of engagement squad {@code s} works to */
    public Doctrine.Roe roe(int s) {
        SquadOrder o = squads.get(s);
        return o != null && o.roe() != null ? o.roe() : roe;
    }
    /** the army group it belongs to ("" none) */
    public String group = "";
    /** the fleet carrying it ("" = ashore): an embarked division is off the map until it lands */
    public String embarked = "";
    /** what it's doing now, for the counter and the order panel */
    public Status status = Status.IDLE;
    /** unpacked into real soldiers and vehicles near a player */
    public boolean deployed;
    /** a grenade for every two men (rifle and SMG men throw them) */
    public int grenadesFull() { return Math.max(0, men / 2); }

    /** riding its lorries and half-tracks on the march (set by the field model each tick; not saved) */
    public boolean mounted;
    /** going ashore in landing craft (see war/navy/Landings): {beach x, beach z, game time the craft set off}; null
     *  otherwise. Saved. */
    public double[] landing;

    public boolean afloat() { return landing != null; }

    /**
     * experience, 0..1: drill raises it to {@link #DRILL_CAP}, only fighting takes it past; it sharpens the men's
     * shooting, use of ground and nerve under fire (war.Tactics) and their weight in the battle maths (Field)
     */
    public double xp;
    public static double DRILL_CAP = 0.45, TRAINED_XP = 0.2;

    /** Green, Trained, Regular, Veteran or Elite */
    public String grade() { return grade(xp); }

    public static String grade(double xp) {
        return xp < 0.15 ? "Green" : xp < 0.35 ? "Trained" : xp < 0.6 ? "Regular" : xp < 0.85 ? "Veteran" : "Elite";
    }


    /** the men it was raised with (losses are counted against it) */
    public int menRaised;

    /** the quality it was raised at (ArmyQuality.encode: "" = standard; set by the army designer's raise) */
    public String quality = "";

    public enum Status { IDLE, MOVING, ATTACKING, DEFENDING, RETREATING, ROUTED, DUG_IN, FIRING, TRAINING }

    public double orgMax() { return stats().org * Math.max(0.3, 1 + lawOrg); }

    /** the nation's law modifiers (organisation, unit quality, supply use, equipment upkeep), refreshed every second
     *  by ArmyService. Not saved. */
    public double lawOrg, lawQuality, lawSupply, lawUpkeep;

    public double orgShare() { return org < 0 ? 1 : orgMax() <= 0 ? 0 : Math.max(0, Math.min(1, org / orgMax())); }

    public Division(UUID id, UUID nation, UUID home, String template, String name, List<String> slots, int men, long readyAt) {
        this.id = id;
        this.nation = nation;
        this.home = home;
        this.template = template;
        this.name = name;
        this.slots = new ArrayList<>(slots);
        this.men = men;
        this.readyAt = readyAt;
        this.menRaised = men;
    }

    public boolean training() { return readyAt > 0; }

    private DivisionStats stats;

    /** its stats as raised (cached: the slots never change) */
    public DivisionStats stats() {
        if (stats == null) {
            int n = Math.min(DivisionTemplate.LINE, slots.size());
            stats = DivisionStats.of(slots.subList(0, n), slots.subList(n, slots.size()), ArmyQuality.parse(quality));
        }
        return stats;
    }

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putUUID("nation", nation);
        t.putUUID("home", home);
        t.putString("template", template);
        t.putString("name", name);
        ListTag s = new ListTag();
        for (String x : slots) s.add(StringTag.valueOf(x));
        t.put("slots", s);
        t.putInt("men", men);
        t.putInt("captives", captives);
        t.putLong("readyAt", readyAt);
        t.putDouble("xp", xp);
        t.putBoolean("placed", placed);
        t.putDouble("x", x);
        t.putDouble("z", z);
        t.putFloat("facing", facing);
        t.putDouble("org", org);
        t.putDouble("equipment", equipment);
        t.putDouble("entrench", entrench);
        t.putInt("grenades", grenades);
        t.putDouble("supply", supply);
        t.putDouble("food", food);
        t.putDouble("fodder", fodder);
        t.put("order", order.toTag());
        t.putString("formation", formation.name());
        t.putString("stance", stance.name());
        t.putString("attackTactic", attackTactic.name());
        t.putString("defenceTactic", defenceTactic.name());
        t.putString("roe", roe.name());
        if (!squads.isEmpty()) {
            var l = new net.minecraft.nbt.ListTag();
            squads.forEach((k, o) -> {
                CompoundTag q = new CompoundTag();
                q.putInt("s", k);
                q.putDouble("x", o.x()); q.putDouble("z", o.z());
                q.putBoolean("assault", o.assault());
                if (o.roe() != null) q.putString("roe", o.roe().name());
                q.putDouble("ox", o.ox()); q.putDouble("oz", o.oz());
                l.add(q);
            });
            t.put("squads", l);
        }
        t.putString("group", group);
        t.putString("embarked", embarked);
        if (landing != null) {
            t.putDouble("landX", landing[0]);
            t.putDouble("landZ", landing[1]);
            t.putDouble("landAt", landing[2]);
        }
        t.putString("status", status.name());
        t.putBoolean("deployed", deployed);
        t.putInt("menRaised", menRaised);
        if (!quality.isEmpty()) t.putString("quality", quality);
        return t;
    }

    public static Division fromTag(CompoundTag t) {
        List<String> s = new ArrayList<>();
        for (Tag x : t.getList("slots", Tag.TAG_STRING)) s.add(x.getAsString());
        Division d = new Division(t.getUUID("id"), t.getUUID("nation"), t.getUUID("home"), t.getString("template"), t.getString("name"),
                s, t.getInt("men"), t.getLong("readyAt"));
        d.placed = t.getBoolean("placed");
        d.x = t.getDouble("x");
        d.z = t.getDouble("z");
        d.facing = t.getFloat("facing");
        d.xp = t.getDouble("xp");
        d.org = t.contains("org") ? t.getDouble("org") : -1;
        d.equipment = t.contains("equipment") ? t.getDouble("equipment") : 1;
        d.entrench = t.getDouble("entrench");
        d.captives = t.getInt("captives");
        d.grenades = t.getInt("grenades");
        d.supply = t.contains("supply") ? t.getDouble("supply") : 1;
        d.food = t.contains("food") ? t.getDouble("food") : 1;            // older saves: rations and fodder start full
        d.fodder = t.contains("fodder") ? t.getDouble("fodder") : 1;
        if (t.contains("order")) d.order = Order.fromTag(t.getCompound("order"));
        d.formation = Doctrine.parse(Doctrine.Formation.class, t.getString("formation"), Doctrine.Formation.LINE);
        d.embarked = t.getString("embarked");
        if (t.contains("landX")) d.landing = new double[] {t.getDouble("landX"), t.getDouble("landZ"), t.getDouble("landAt")};
        d.stance = Doctrine.parse(Doctrine.Stance.class, t.getString("stance"), Doctrine.Stance.BALANCED);
        d.attackTactic = Doctrine.parse(Doctrine.Tactic.class, t.getString("attackTactic"), Doctrine.Tactic.STANDARD_ATTACK);
        d.defenceTactic = Doctrine.parse(Doctrine.Tactic.class, t.getString("defenceTactic"), Doctrine.Tactic.STANDARD_DEFENCE);
        d.roe = Doctrine.parse(Doctrine.Roe.class, t.getString("roe"), Doctrine.Roe.FIRE_AT_WILL);
        for (var e : t.getList("squads", 10)) {
            CompoundTag q = (CompoundTag) e;
            d.squads.put(q.getInt("s"), new SquadOrder(q.getDouble("x"), q.getDouble("z"), q.getBoolean("assault"),
                    q.contains("roe") ? Doctrine.parse(Doctrine.Roe.class, q.getString("roe"), null) : null, q.getDouble("ox"), q.getDouble("oz")));
        }
        d.group = t.getString("group");
        d.status = Doctrine.parse(Status.class, t.getString("status"), Status.IDLE);
        d.deployed = t.getBoolean("deployed");
        d.menRaised = t.contains("menRaised") ? t.getInt("menRaised") : d.men;
        d.quality = t.getString("quality");
        return d;
    }
}
