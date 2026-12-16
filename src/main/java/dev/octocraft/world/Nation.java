package dev.octocraft.world;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;

/** A player nation: name, map colour, leader and members. Territory lives in {@link WorldSnapshot#claims}. */
public final class Nation {
    public final UUID id;
    public String name;
    public int colour;                                  // 0xRRGGBB
    public UUID leader;
    public final Set<UUID> members = new LinkedHashSet<>();
    public final Set<UUID> allianceOffers = new LinkedHashSet<>();   // nations we have offered an alliance to
    public String culture = Culture.DEFAULT.id();
    /** its flag ({@link Flag#text}), "" for a plain one in its colour */
    public String flag = "";
    /** how its AI governor runs it ({@link StateAi}); null for a nation its players lead (and for native peoples) */
    public Charter charter;
    /** how its troops treat the native villages they take (player towns: one by one, {@link Occupation}) */
    public Occupation.Policy villagePolicy = Occupation.Policy.REQUISITION;
    /** ticks it stays an outcast for a massacre; since when every town of it is occupied (0: it isn't) */
    public long outcastLeft, heldWhole;
    /** ticks its people are cowed by a massacre the enemy ordered among them ({@link Occupation}) */
    public long cowedLeft;
    /** game time one of its players was last online (-1: never seen), and until when its truce lasts now that one is back ({@link Truce}) */
    public long lastSeen = -1, safeUntil;
    /** owed to the people who bought its bonds, what it pays back a day, and customs duties taken in so far ({@link Market}) */
    public double debt, repay, duties;
    /** the duty it may still take in (a day's worth of taxes at most, and it fills up over a day); not saved */
    public double dutyRoom = 30;
    /** several players in one nation: offices, elections, civil war; empty for one player alone */
    public final Council.State council = new Council.State();
    /** law category id -> level id (missing = the category's default) */
    public final Map<String, String> laws = new LinkedHashMap<>();
    /** law changes being enacted */
    public final Map<String, Pending> pending = new LinkedHashMap<>();
    public double politicalPower = 50;
    /** money in the national treasury (see world/law/Treasury) */
    public double treasury = 100;
    /** the last day's taxes and spending, per day (synced for the law screen) */
    public double income, spending;
    /** the treasury ran dry and the bills went unpaid */
    public boolean unpaid;
    /** residents of all the nation's towns (kept by the server, synced: it sets how much land may be claimed) */
    public int population;
    /** the capital town (TownRecord id), null until the first town is founded or after it is lost */
    public UUID capital;
    /** a capital move in progress, null if none */
    public CapitalMove capitalMove;
    /**
     * a native people's homeland (world.Tribes): one circle per village not yet taken, {centre chunk x, centre chunk z,
     * radius in chunks} repeated; empty for player nations. Kept as circles, not chunk claims, so the synced state stays
     * small however many peoples there are ({@link WorldSnapshot#nativeLand} turns them into chunks where needed)
     */
    public int[] homeland = new int[0];
    /**
     * the nation's completed landmarks (world/Landmarks), by building id ("octocraft:white_house"). An entry stays while
     * the building stands; it is {@link Landmark#active} (its bonus counts) while its town is still the nation's.
     */
    public final Map<String, Landmark> landmarks = new LinkedHashMap<>();
    /**
     * people this nation has bought and sold as bonded workers (world/BondedTrade). A nation that has traded in people
     * counts as slaveholding for the war on slavery until it abolishes (Bondage#slaveholding). 0 in older saves.
     */
    public int peopleBought, peopleSold;
    /** technologies it knows (world.tech), those lined up, the points gathered for each, and points with nothing to spend them on */
    public final java.util.Set<String> techs = new java.util.LinkedHashSet<>();
    public final List<String> researching = new java.util.ArrayList<>();
    public final Map<String, Double> research = new LinkedHashMap<>();
    public double researchBank, researchPerDay;
    /** it has been given the technologies behind what it owned when the tree came to its world */
    public boolean techGiven;

    /** a completed landmark: the town it stands in, the building's id there, and whether the nation still holds it */
    public static final class Landmark {
        public final UUID town;
        public final int building;
        public String townName;
        public boolean active = true;
        /** game time it was completed */
        public final long completed;

        public Landmark(UUID town, int building, String townName, long completed) {
            this.town = town;
            this.building = building;
            this.townName = townName;
            this.completed = completed;
        }
    }

    /** the capital moves to `town` at game time `readyAt` */
    public record CapitalMove(UUID town, long readyAt) {}

    /** a law level that takes effect at game time `readyAt` */
    public record Pending(String level, long readyAt) {}

    public Nation(UUID id, String name, int colour, UUID leader) {
        this.id = id;
        this.name = name;
        this.colour = colour & 0xFFFFFF;
        this.leader = leader;
        members.add(leader);
    }

    /** the leader, or a member whose office carries this power */
    public boolean may(UUID player, Council.Power p) { return Council.may(this, player, p); }

    public boolean isLeader(UUID player) {
        return leader.equals(player);
    }

    CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putString("name", name);
        t.putInt("colour", colour);
        t.putUUID("leader", leader);
        ListTag m = new ListTag();
        members.forEach(u -> m.add(NbtUtils.createUUID(u)));
        t.put("members", m);
        ListTag o = new ListTag();
        allianceOffers.forEach(u -> o.add(NbtUtils.createUUID(u)));
        t.put("allianceOffers", o);
        t.putString("culture", culture);
        if (!flag.isEmpty()) t.putString("flag", flag);
        if (charter != null) t.put("charter", charter.toTag());
        if (villagePolicy != Occupation.Policy.REQUISITION) t.putString("villages", villagePolicy.name());
        if (charter == null && homeland.length == 0) t.put("council", council.toTag());
        if (debt > 0) { t.putDouble("debt", debt); t.putDouble("repay", repay); }
        if (duties > 0) t.putDouble("duties", duties);
        if (outcastLeft > 0) t.putLong("outcast", outcastLeft);
        if (heldWhole > 0) t.putLong("heldWhole", heldWhole);
        if (cowedLeft > 0) t.putLong("cowed", cowedLeft);
        if (lastSeen >= 0) t.putLong("seen", lastSeen);
        if (safeUntil > 0) t.putLong("safeUntil", safeUntil);
        t.putDouble("pp", politicalPower);
        t.putDouble("treasury", treasury);
        t.putDouble("income", income);
        t.putDouble("spending", spending);
        t.putBoolean("unpaid", unpaid);
        t.putInt("population", population);
        t.put("laws", lawsTag(laws, pending));
        if (capital != null) t.putUUID("capital", capital);
        if (capitalMove != null) {
            t.putUUID("moveTo", capitalMove.town());
            t.putLong("moveAt", capitalMove.readyAt());
        }
        if (homeland.length > 0) t.putIntArray("homeland", homeland);
        if (peopleBought > 0) t.putInt("peopleBought", peopleBought);
        if (peopleSold > 0) t.putInt("peopleSold", peopleSold);
        if (techGiven) {
            CompoundTag x = new CompoundTag(), pts = new CompoundTag();
            x.putString("known", String.join(",", techs));
            x.putString("queue", String.join(",", researching));
            research.forEach(pts::putDouble);
            x.put("points", pts);
            x.putDouble("bank", researchBank);
            x.putDouble("perDay", researchPerDay);
            t.put("tech", x);
        }
        if (!landmarks.isEmpty()) {
            CompoundTag lm = new CompoundTag();
            landmarks.forEach((id, l) -> {
                CompoundTag x = new CompoundTag();
                x.putUUID("town", l.town);
                x.putInt("building", l.building);
                x.putString("townName", l.townName);
                x.putBoolean("active", l.active);
                x.putLong("completed", l.completed);
                lm.put(id, x);
            });
            t.put("landmarks", lm);
        }
        return t;
    }

    static Nation fromTag(CompoundTag t) {
        Nation n = new Nation(t.getUUID("id"), t.getString("name"), t.getInt("colour"), t.getUUID("leader"));
        n.members.clear();
        for (Tag u : t.getList("members", Tag.TAG_INT_ARRAY)) n.members.add(NbtUtils.loadUUID(u));
        for (Tag u : t.getList("allianceOffers", Tag.TAG_INT_ARRAY)) n.allianceOffers.add(NbtUtils.loadUUID(u));
        if (t.contains("culture")) {
            String c = t.getString("culture");
            n.culture = c.startsWith("native_") ? c : Culture.byId(c).id();             // a native people keeps its own
        }
        n.flag = t.getString("flag");
        n.villagePolicy = Occupation.policy(t.getString("villages"), Occupation.Policy.REQUISITION);
        n.council.read(t.getCompound("council"));
        n.debt = t.getDouble("debt");
        n.repay = t.getDouble("repay");
        n.duties = t.getDouble("duties");
        n.outcastLeft = t.getLong("outcast");
        n.heldWhole = t.getLong("heldWhole");
        n.cowedLeft = t.getLong("cowed");
        n.lastSeen = t.contains("seen") ? t.getLong("seen") : -1;
        n.safeUntil = t.getLong("safeUntil");
        if (t.contains("charter")) n.charter = Charter.fromTag(t.getCompound("charter"));
        if (t.contains("pp")) n.politicalPower = t.getDouble("pp");
        if (t.contains("treasury")) n.treasury = t.getDouble("treasury");
        n.income = t.getDouble("income");
        n.spending = t.getDouble("spending");
        n.unpaid = t.getBoolean("unpaid");
        n.population = t.getInt("population");
        readLaws(t.getCompound("laws"), n.laws, n.pending);
        if (t.hasUUID("capital")) n.capital = t.getUUID("capital");
        if (t.hasUUID("moveTo")) n.capitalMove = new CapitalMove(t.getUUID("moveTo"), t.getLong("moveAt"));
        n.homeland = t.getIntArray("homeland");
        n.peopleBought = t.getInt("peopleBought");
        n.peopleSold = t.getInt("peopleSold");
        if (t.contains("tech")) {                                      // absent in worlds from before the tree
            CompoundTag x = t.getCompound("tech"), pts = x.getCompound("points");
            n.techGiven = true;
            for (String k : x.getString("known").split(",")) if (!k.isEmpty()) n.techs.add(k);
            for (String k : x.getString("queue").split(",")) if (!k.isEmpty()) n.researching.add(k);
            for (String k : pts.getAllKeys()) n.research.put(k, pts.getDouble(k));
            n.researchBank = x.getDouble("bank");
            n.researchPerDay = x.getDouble("perDay");
        }
        CompoundTag lm = t.getCompound("landmarks");                  // culture update: absent in older saves
        for (String id : lm.getAllKeys()) {
            CompoundTag x = lm.getCompound(id);
            if (!x.hasUUID("town")) continue;
            Landmark l = new Landmark(x.getUUID("town"), x.getInt("building"), x.getString("townName"), x.getLong("completed"));
            l.active = !x.contains("active") || x.getBoolean("active");
            n.landmarks.put(id, l);
        }
        return n;
    }

    static CompoundTag lawsTag(Map<String, String> laws, Map<String, Pending> pending) {
        CompoundTag t = new CompoundTag();
        CompoundTag cur = new CompoundTag();
        laws.forEach(cur::putString);
        t.put("current", cur);
        CompoundTag pen = new CompoundTag();
        pending.forEach((k, v) -> {
            CompoundTag p = new CompoundTag();
            p.putString("level", v.level());
            p.putLong("readyAt", v.readyAt());
            pen.put(k, p);
        });
        t.put("pending", pen);
        return t;
    }

    static void readLaws(CompoundTag t, Map<String, String> laws, Map<String, Pending> pending) {
        CompoundTag cur = t.getCompound("current");
        for (String k : cur.getAllKeys()) laws.put(k, cur.getString(k));
        CompoundTag pen = t.getCompound("pending");
        for (String k : pen.getAllKeys()) {
            CompoundTag p = pen.getCompound(k);
            pending.put(k, new Pending(p.getString("level"), p.getLong("readyAt")));
        }
    }
}
