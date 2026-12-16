package dev.octocraft.war;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A division's standing order: where it is to go and what it is to do there. {@code points} are block x, z pairs
 * (a route of waypoints, a line to hold, a patrol loop or a fire mission's target); {@code at} the next one.
 * {@code then} is its queue: each order starts when the one before is done (see {@link Field#done}).
 */
public final class Order {
    public enum Type {
        HOLD("Hold", "Stay here and dig in; fight whatever comes"),
        MOVE("Move", "March along the route; fight if attacked"),
        ATTACK("Attack", "Advance and engage every enemy met on the way, then hold the objective"),
        DEFEND_LINE("Defend line", "Take up a stretch of the line and dig in"),
        FALL_BACK("Fall back", "Break contact and withdraw: faster, but defends poorly on the way"),
        REDEPLOY("Redeploy", "Strategic move by road: +50% speed, can't fight, very weak if caught"),
        PATROL("Patrol", "Walk the route round and round, engaging what it finds"),
        SCREEN("Screen", "Watch the line and give ground slowly when pushed"),
        RESERVE("Reserve", "Rest behind the line: recovers organisation faster, joins nearby defensive battles"),
        FIRE_MISSION("Fire mission", "Its guns and mortars bombard the target from where they stand"),
        SUPPORT("Support attack", "Joins the nearest friendly battle within reach without taking ground"),
        RESUPPLY("Resupply", "March to the nearest town, depot or parked supply wagon that has what it is short of, fill up, and come back"),
        CHARGE("Charge", "Close at the run and strike with bayonet or sabre: the longer the run-up, the harder the blow"),
        DRILL("Change formation", "Take up a formation (queued: when the order before is done)"),
        REJOIN("Rejoin", "March to the division it was detached from and rejoin it"),
        STATION("Station", "March to a barracks and go into garrison there (arg: the town)");

        public final String title, help;

        Type(String title, String help) { this.title = title; this.help = help; }

        public boolean moves() { return this != HOLD && this != RESERVE && this != FIRE_MISSION && this != DRILL; }

        /** offered as a button of its own on the order panel (formation changes and rejoining have their own) */
        public boolean button() { return this != DRILL && this != REJOIN && this != STATION; }
    }

    public Type type;
    public final List<double[]> points = new ArrayList<>();
    public int at;
    /** a fire mission's rounds left (per gun) and spread in blocks */
    public int rounds;
    public double spread;
    /** the following orders (shift-click queues them) */
    public final List<Order> then = new ArrayList<>();
    /** at the double (fatigue), the frontage to take up at the end (blocks, 0: its own), the facing there (NaN: the way it came) */
    public boolean run;
    public double width;
    public float face = Float.NaN;
    /** the enemy division it is sent against (followed as it moves; the order is done when it is gone or broken) */
    public UUID target;
    /** a hold for this many seconds, then the next order (0: until relieved) */
    public int secs;
    /** a formation change's formation (Drill.Form name) */
    public String arg = "";

    public Order(Type type) { this.type = type; }

    public static Order hold() { return new Order(Type.HOLD); }

    public double[] next() { return at < points.size() ? points.get(at) : null; }

    public double[] last() { return points.isEmpty() ? null : points.getLast(); }

    /** every order from this one on: this, then its queue */
    public List<Order> chain() {
        List<Order> l = new ArrayList<>();
        l.add(this);
        l.addAll(then);
        return l;
    }

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putString("type", type.name());
        ListTag p = new ListTag();
        for (double[] xz : points) { p.add(DoubleTag.valueOf(xz[0])); p.add(DoubleTag.valueOf(xz[1])); }
        t.put("points", p);
        t.putInt("at", at);
        if (rounds > 0) t.putInt("rounds", rounds);
        if (spread > 0) t.putDouble("spread", spread);
        if (run) t.putBoolean("run", true);
        if (width > 0) t.putDouble("width", width);
        if (!Float.isNaN(face)) t.putFloat("face", face);
        if (target != null) t.putUUID("target", target);
        if (secs > 0) t.putInt("secs", secs);
        if (!arg.isEmpty()) t.putString("arg", arg);
        if (!then.isEmpty()) {
            ListTag q = new ListTag();
            for (Order o : then) q.add(o.toTag());
            t.put("then", q);
        }
        return t;
    }

    public static Order fromTag(CompoundTag t) {
        Order o = new Order(Doctrine.parse(Type.class, t.getString("type"), Type.HOLD));
        ListTag p = t.getList("points", Tag.TAG_DOUBLE);
        for (int i = 0; i + 1 < p.size(); i += 2) o.points.add(new double[] {p.getDouble(i), p.getDouble(i + 1)});
        o.at = t.getInt("at");
        o.rounds = t.getInt("rounds");
        o.spread = t.getDouble("spread");
        o.run = t.getBoolean("run");
        o.width = t.getDouble("width");
        if (t.contains("face")) o.face = t.getFloat("face");
        if (t.hasUUID("target")) o.target = t.getUUID("target");
        o.secs = t.getInt("secs");
        o.arg = t.getString("arg");
        for (Tag x : t.getList("then", Tag.TAG_COMPOUND)) o.then.add(fromTag((CompoundTag) x));
        return o;
    }
}
