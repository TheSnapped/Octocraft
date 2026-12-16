package dev.octocraft.war.navy;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** a fleet at sea or in port: its ships, where it is, its mission and the divisions it carries */
public final class Fleet {
    public enum Mission {
        /** stay where it is (in port: repair) */
        HOLD,
        /** go to the point and wait */
        MOVE,
        /** sail round the area's points, seeing what passes */
        PATROL,
        /** seek out and fight enemy fleets in the area */
        STRIKE,
        /** sink enemy merchant shipping in the area */
        RAID,
        /** guard own shipping in the area: joins any fight there */
        ESCORT,
        /** shell the coast: supports land battles within range */
        BOMBARD,
        /** carry the embarked divisions to the point and land them */
        INVASION,
        /** back to the home port */
        RETURN
    }

    public enum Status { IN_PORT, SAILING, ON_STATION, IN_BATTLE, RETREATING, LANDING }

    public static final class Ship {
        public final ShipClass cls;
        /** her own id (an admiral's flagship is one ship); older saves get one on load */
        public UUID id = UUID.randomUUID();
        public String name;
        public double hp;            // hit points left
        public double coal;          // coal in her bunkers
        /** her crew and her sails and rigging, shares (battle damage: NavalBattle); a prize sails short-handed */
        public double crew = 1, sails = 1;

        public Ship(ShipClass cls, String name) {
            this.cls = cls;
            this.name = name;
            this.hp = cls.hp;
            this.coal = cls.bunker();
        }

        public double coalShare() { return cls.sail() ? 1 : Math.max(0, coal / cls.bunker()); }

        public double share() { return Math.max(0, hp / cls.hp); }
    }

    public final UUID id, nation;
    public String name;
    public final List<Ship> ships = new ArrayList<>();
    public double x, z;
    public float heading;
    public UUID home;                                   // the port town it returns to
    public Mission mission = Mission.HOLD;
    public final List<double[]> points = new ArrayList<>();
    public int leg;                                     // the patrol point it is making for
    public Status status = Status.IN_PORT;
    public final List<UUID> embarked = new ArrayList<>();
    /** the fleet's stores (the transports' spare coal: item id -> count), filled in its home port */
    public final java.util.Map<String, Integer> stores = new java.util.TreeMap<>();
    public UUID fighting;                               // the enemy fleet in battle with, or null
    public long lastRaid;
    /** the sea area it works in (null: its own points) and its call on coal and stores (1 high - 3 low) */
    public UUID region;
    public int priority = 2;
    public Formation formation = Formation.WEDGE;
    /** the mission it left to coal in port, taken up again once its bunkers are full (null: none) */
    public Mission resume;

    public Fleet(UUID id, UUID nation, String name) {
        this.id = id;
        this.nation = nation;
        this.name = name;
    }

    public double speed() {
        double s = Double.MAX_VALUE;
        for (Ship sh : ships) s = Math.min(s, (sh.coal <= 0 && !sh.cls.sail() ? sh.cls.sailSpeed() : sh.cls.speed) * (0.6 + 0.4 * sh.share()));
        return ships.isEmpty() ? 0 : s;
    }

    /** the spare coal in its holds */
    public int spareCoal() { return stores.getOrDefault(COAL, 0); }

    public static final String COAL = "minecraft:coal";

    /** coal burned per 1000 blocks by the whole fleet */
    public double burn() {
        double b = 0;
        for (Ship s : ships) b += s.cls.burn();
        return b;
    }

    /** blocks it can still steam: its shortest-legged ship, plus the spare coal shared out among the fleet */
    public double range() {
        if (ships.isEmpty()) return 0;
        double r = Double.MAX_VALUE;
        for (Ship s : ships) if (!s.cls.rigged()) r = Math.min(r, s.coal / s.cls.burn());     // a frigate sails on without coal
        if (r == Double.MAX_VALUE || burn() <= 0) return Double.MAX_VALUE;            // all sail: no coal needed
        return (r + spareCoal() / burn()) * 1000;
    }

    /** the fleet's coal against what its bunkers and holds hold */
    public double coalShare() {
        double have = spareCoal(), cap = 0;
        for (Ship s : ships) { have += s.coal; cap += s.cls.bunker() + s.cls.spareCoal(); }
        return cap <= 0 ? 1 : Math.min(1, have / cap);
    }

    public boolean deadInWater() {
        for (Ship s : ships) if (s.coal <= 0 && !s.cls.rigged()) return true;
        return false;
    }

    public double strength() {
        double s = 0;
        for (Ship sh : ships) s += sh.hp;
        return s;
    }

    public double strengthShare() {
        double s = 0, m = 0;
        for (Ship sh : ships) { s += sh.hp; m += sh.cls.hp; }
        return m <= 0 ? 0 : s / m;
    }

    public Ship ship(UUID shipId) {
        for (Ship s : ships) if (s.id.equals(shipId)) return s;
        return null;
    }

    public int count(ShipClass c) {
        int n = 0;
        for (Ship s : ships) if (s.cls == c) n++;
        return n;
    }

    public double best(java.util.function.ToDoubleFunction<ShipClass> f) {
        double b = 0;
        for (Ship s : ships) b = Math.max(b, f.applyAsDouble(s.cls));
        return b;
    }

    public int capacity() {
        int n = 0;
        for (Ship s : ships) n += s.cls.carries;
        return n;
    }

    /** the NATO symbol of its biggest ship */
    public String symbol() {
        ShipClass top = null;
        for (Ship s : ships) if (top == null || s.cls.hp > top.hp) top = s.cls;
        return top == null ? "ship_man_of_war" : top.model;
    }

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putUUID("nation", nation);
        t.putString("name", name);
        ListTag sl = new ListTag();
        for (Ship s : ships) {
            CompoundTag st = new CompoundTag();
            st.putString("c", s.cls.name());
            st.putString("n", s.name);
            st.putUUID("id", s.id);
            st.putDouble("hp", s.hp);
            st.putDouble("coal", s.coal);
            if (s.crew < 1) st.putDouble("crew", s.crew);              // only when short: older saves have full crews
            if (s.sails < 1) st.putDouble("sails", s.sails);
            sl.add(st);
        }
        t.put("ships", sl);
        t.putDouble("x", x);
        t.putDouble("z", z);
        t.putFloat("heading", heading);
        if (home != null) t.putUUID("home", home);
        t.putString("mission", mission.name());
        ListTag pl = new ListTag();
        for (double[] p : points) {
            CompoundTag pt = new CompoundTag();
            pt.putDouble("x", p[0]);
            pt.putDouble("z", p[1]);
            pl.add(pt);
        }
        t.put("points", pl);
        t.putInt("leg", leg);
        t.putString("status", status.name());
        ListTag el = new ListTag();
        for (UUID u : embarked) el.add(StringTag.valueOf(u.toString()));
        t.put("embarked", el);
        CompoundTag sc = new CompoundTag();
        stores.forEach(sc::putInt);
        t.put("stores", sc);
        if (region != null) t.putUUID("region", region);
        t.putInt("priority", priority);
        t.putString("formation", formation.name());
        if (resume != null) t.putString("resume", resume.name());
        return t;
    }

    public static Fleet fromTag(CompoundTag t) {
        Fleet f = new Fleet(t.getUUID("id"), t.getUUID("nation"), t.getString("name"));
        for (Tag x : t.getList("ships", Tag.TAG_COMPOUND)) {
            CompoundTag st = (CompoundTag) x;
            try {
                Ship s = new Ship(ShipClass.legacy(st.getString("c")), st.getString("n"));
                s.hp = st.getDouble("hp");
                if (st.hasUUID("id")) s.id = st.getUUID("id");
                if (st.contains("coal")) s.coal = st.getDouble("coal");      // from before coal: full bunkers
                if (st.contains("crew")) s.crew = st.getDouble("crew");
                if (st.contains("sails")) s.sails = st.getDouble("sails");
                f.ships.add(s);
            } catch (IllegalArgumentException ignored) {}
        }
        f.x = t.getDouble("x");
        f.z = t.getDouble("z");
        f.heading = t.getFloat("heading");
        if (t.hasUUID("home")) f.home = t.getUUID("home");
        try { f.mission = Mission.valueOf(t.getString("mission")); } catch (IllegalArgumentException gone) { f.mission = Mission.RETURN; }    // an order there is no more
        for (Tag x : t.getList("points", Tag.TAG_COMPOUND)) f.points.add(new double[] {((CompoundTag) x).getDouble("x"), ((CompoundTag) x).getDouble("z")});
        f.leg = t.getInt("leg");
        f.formation = Formation.of(t.getString("formation"));
        try { f.status = Status.valueOf(t.getString("status")); } catch (IllegalArgumentException ignored) {}
        for (Tag x : t.getList("embarked", Tag.TAG_STRING)) f.embarked.add(UUID.fromString(x.getAsString()));
        CompoundTag sc = t.getCompound("stores");
        for (String k : sc.getAllKeys()) if (!dev.octocraft.town.TownState.gone(k)) f.stores.put(k, sc.getInt(k));
        if (t.hasUUID("region")) f.region = t.getUUID("region");
        f.priority = t.contains("priority") ? t.getInt("priority") : 2;
        try { if (t.contains("resume")) f.resume = Mission.valueOf(t.getString("resume")); } catch (IllegalArgumentException ignored) {}
        return f;
    }
}
