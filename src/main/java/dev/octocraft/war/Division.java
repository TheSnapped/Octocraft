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
    public final UUID id, nation;
    /** the town whose barracks it belongs to (its beds); stationing it in another barracks moves it there (war.Barracks) */
    public UUID home;

    // ---- barracks (war.Barracks) ----------------------------------------------------------------------------
    /** the town whose barracks it is stationed in (garrison: off the field), null in the field */
    public UUID station;
    /** on a troop train to this town's barracks (with station still the one it left), arriving at game time railAt */
    public UUID railTo;
    public long railAt;
    /** march back to the nearest barracks with room once its orders are done and it has stood idle a while */
    public boolean returnIdle = true;
    /** it had orders or a fight since it last stood idle, and since when it has been idle (not saved) */
    public boolean wasBusy;
    public long idleSince;

    public boolean stationed() { return station != null; }
    public final String template;          // the template's id when raised (it may be changed or deleted since)
    public String name;
    /** the composition it was raised with, 16 line + 4 support slots */
    public final List<String> slots;
    public int men;
    /** people carried off from enemy towns, marching with the division (world.Bondage) */
    public int captives;
    /** goods taken from enemy towns, carried by the men until they reach a town of their own (world.Occupation) */
    public final java.util.Map<String, Integer> loot = new java.util.LinkedHashMap<>();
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
    /** when one of its men or guns standing in the world was last lost (game time): under fire, though no battle is joined. Not saved. */
    public long shotAt = -1000;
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

    // ---- tactical command (war.Drill, docs/TACTICS.md) ------------------------------------------------------
    /** the drill formation of each arm: foot, horse, guns */
    public Drill.Form foot = Drill.Form.LINE, horse = Drill.Form.HORSE_COLUMN, guns = Drill.Form.LIMBERED;
    /** game time each arm's change of formation is done (by Drill.Arm ordinal; 0: formed) */
    public final long[] forming = new long[3];
    /** the player set its facing: it keeps it rather than wheeling to face the enemy */
    public boolean faceHeld;
    /** the player limbered its guns: they stay limbered in battle until the next order */
    public boolean gunsHeld;
    public Drill.Fire fire = Drill.Fire.BY_RANK;
    public Drill.Ammo ammo = Drill.Ammo.AUTO;
    /** guard mode (hold position: never advances or pursues by itself, stands longer) and loose order */
    public boolean guard, loose;
    /** 0..1: how tired the men are (running, marching, melee) */
    public double fatigue;
    /** 0..1: powder smoke over it (not saved) */
    public double smoke;
    /** routing (running from the field), how often it has routed, and shattered (leaving the field for home) */
    public boolean routing, shattered;
    public int routs;
    /** detachments: the division this was detached from (null: a division in its own right) */
    public UUID parent;
    /** the charge: game time it struck home, blocks run toward the enemy; when its melee began (not saved) */
    public long chargeAt, meleeSince;
    public double chargeRun;
    /** blocks a second it moved in the last second, and when (not saved): its men keep pace with it between the steps */
    public double vx, vz;
    public long steppedAt;
    /** the enemy it faces in the present battle (not saved) */
    public UUID primary;
    /** game time a timed hold ends (Order.secs), 0: none (not saved: the order keeps its seconds) */
    public long holdUntil;
    /** its march route to the current goal (war.March; not saved: planned again after a load) */
    public March.Route route;
    public March.Far far;

    public boolean detachment() { return parent != null; }

    /** its slots changed (a detachment split off or rejoined): stats worked out again */
    public void restat() { stats = null; mix = null; traits = null; }

    /** its arms' shares (Drill.mix, cached like the stats) */
    Drill.Mix mix;
    /** its units' figures for the drill (Drill.traits, cached like the stats) */
    Drill.Traits traits;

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
    /** the front or objective line it holds a stretch of (war.Fronts), or null */
    public java.util.UUID front;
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

    /** the trench line it has been told to dig (war.Trenches; 0: none) */
    public int digging;
    /** the finished trench it stands in (0: none), how far along it, its kind, and the share of its front it covers; worked out every second, not saved */
    public int trench;
    public double trenchAt, works;
    /** when it last asked for what its trench is built of (not saved) */
    public long trenchAsked;
    public Trench.Kind trenchKind;

    /** the share of its rifles that are magazine rifles (war.Rearm) */
    public double magazine;
    /** it was meant to be raised at this quality, but its nation couldn't make the rifles yet; null: it has what it was meant to. And how far its re-arming with them has come (0..1) */
    public String meant;
    public double rifled;

    public enum Status { IDLE, MOVING, ATTACKING, DEFENDING, RETREATING, ROUTED, DUG_IN, FIRING, TRAINING, STATIONED }

    /** the field manual it fights by ({@link Manual}; -1: not settled yet, as in a world older than the tech tree), and the days it has drilled for the next */
    public int manual = -1;
    public double manualDrill;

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
            stats = DivisionStats.of(slots.subList(0, n), slots.subList(n, slots.size()), ArmyQuality.parse(quality), magazine);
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
        if (!loot.isEmpty()) { CompoundTag l = new CompoundTag(); loot.forEach(l::putInt); t.put("loot", l); }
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
        if (front != null) t.putUUID("front", front);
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
        if (magazine > 0) t.putDouble("magazine", magazine);
        if (digging != 0) t.putInt("digging", digging);
        if (meant != null) { t.putString("meant", meant); t.putDouble("rifled", rifled); }
        // tactical command (optional: older saves load the defaults)
        t.putString("foot", foot.name());
        t.putString("horse", horse.name());
        t.putString("guns", guns.name());
        t.putLongArray("forming", forming);
        t.putBoolean("faceHeld", faceHeld);
        t.putBoolean("gunsHeld", gunsHeld);
        t.putString("fire", fire.name());
        t.putString("ammo", ammo.name());
        t.putBoolean("guard", guard);
        t.putBoolean("loose", loose);
        t.putDouble("fatigue", fatigue);
        t.putBoolean("routing", routing);
        t.putBoolean("shattered", shattered);
        t.putInt("routs", routs);
        if (parent != null) t.putUUID("parent", parent);
        // barracks (optional: older saves have their divisions in the field and don't march them back)
        if (station != null) t.putUUID("station", station);
        if (railTo != null) { t.putUUID("railTo", railTo); t.putLong("railAt", railAt); }
        t.putBoolean("returnIdle", returnIdle);
        if (manual >= 0) { t.putInt("manual", manual); t.putDouble("manualDrill", manualDrill); }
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
        CompoundTag lt = t.getCompound("loot");
        for (String k : lt.getAllKeys()) d.loot.put(k, lt.getInt(k));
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
        if (t.hasUUID("front")) d.front = t.getUUID("front");
        d.status = Doctrine.parse(Status.class, t.getString("status"), Status.IDLE);
        d.deployed = t.getBoolean("deployed");
        d.menRaised = t.contains("menRaised") ? t.getInt("menRaised") : d.men;
        d.quality = t.getString("quality");
        d.magazine = t.getDouble("magazine");
        d.digging = t.getInt("digging");
        if (t.contains("meant")) { d.meant = t.getString("meant"); d.rifled = t.getDouble("rifled"); }
        if (t.contains("foot")) {
            d.foot = Drill.Form.parse(t.getString("foot"), Drill.Form.LINE);
            d.horse = Drill.Form.parse(t.getString("horse"), Drill.Form.HORSE_COLUMN);
            d.guns = Drill.Form.parse(t.getString("guns"), Drill.Form.LIMBERED);
            long[] f = t.getLongArray("forming");
            for (int i = 0; i < Math.min(3, f.length); i++) d.forming[i] = f[i];
            d.faceHeld = t.getBoolean("faceHeld");
            d.gunsHeld = t.getBoolean("gunsHeld");
            d.fire = Doctrine.parse(Drill.Fire.class, t.getString("fire"), Drill.Fire.BY_RANK);
            d.ammo = Doctrine.parse(Drill.Ammo.class, t.getString("ammo"), Drill.Ammo.AUTO);
            d.guard = t.getBoolean("guard");
            d.loose = t.getBoolean("loose");
            d.fatigue = t.getDouble("fatigue");
            d.routing = t.getBoolean("routing");
            d.shattered = t.getBoolean("shattered");
            d.routs = t.getInt("routs");
        } else {
            // an older save: the drill's defaults, facing the way its order goes (or north)
            double[] to = d.order.next();
            d.facing = to != null && Math.hypot(to[0] - d.x, to[1] - d.z) > 1 ? Field.yaw(to[0] - d.x, to[1] - d.z) : 180;
        }
        if (t.hasUUID("parent")) d.parent = t.getUUID("parent");
        if (t.hasUUID("station")) d.station = t.getUUID("station");
        if (t.hasUUID("railTo")) { d.railTo = t.getUUID("railTo"); d.railAt = t.getLong("railAt"); }
        d.manual = t.contains("manual") ? t.getInt("manual") : -1;
        d.manualDrill = t.getDouble("manualDrill");
        d.returnIdle = t.contains("returnIdle") && t.getBoolean("returnIdle");
        return d;
    }
}
