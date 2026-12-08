package dev.octocraft.war;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * A division's standing order: where it is to go and what it is to do there. {@code points} are block x, z pairs
 * (a route of waypoints, a line to hold, a patrol loop or a fire mission's target); {@code at} the next one.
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
        SUPPORT("Support attack", "Joins the nearest friendly battle within reach without taking ground");

        public final String title, help;

        Type(String title, String help) { this.title = title; this.help = help; }

        public boolean moves() { return this != HOLD && this != RESERVE && this != FIRE_MISSION; }
    }

    public Type type;
    public final List<double[]> points = new ArrayList<>();
    public int at;
    /** a fire mission's rounds left (per gun) and spread in blocks */
    public int rounds;
    public double spread;
    /** the following orders (shift-click queues them) */
    public final List<Order> then = new ArrayList<>();

    public Order(Type type) { this.type = type; }

    public static Order hold() { return new Order(Type.HOLD); }

    public double[] next() { return at < points.size() ? points.get(at) : null; }

    public double[] last() { return points.isEmpty() ? null : points.getLast(); }

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putString("type", type.name());
        ListTag p = new ListTag();
        for (double[] xz : points) { p.add(DoubleTag.valueOf(xz[0])); p.add(DoubleTag.valueOf(xz[1])); }
        t.put("points", p);
        t.putInt("at", at);
        if (rounds > 0) t.putInt("rounds", rounds);
        if (spread > 0) t.putDouble("spread", spread);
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
        for (Tag x : t.getList("then", Tag.TAG_COMPOUND)) o.then.add(fromTag((CompoundTag) x));
        return o;
    }
}
