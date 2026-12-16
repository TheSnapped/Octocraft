package dev.octocraft.war;

import dev.octocraft.logistics.LogisticsService;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownState;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Relation;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Barracks stationing: a division not in use lives in the barracks of one of its nation's towns, off the field.
 *
 * <ul>
 *   <li><b>Capacity</b>: a town's barracks beds (building effect {@code soldiers}: a barracks 96, a small barracks fewer).
 *   Every division belongs to one barracks ({@link Division#home}), in the field or not, and holds its men's beds there;
 *   a barracks takes a division only while its beds not already held (or promised to a division on its way) are enough
 *   for the division's men.</li>
 *   <li><b>Station at</b> (order {@link Order.Type#STATION}): the division marches to the town like any move order; on
 *   arrival it enters the barracks, which become its home. <b>Transfer</b> between barracks: by troop train when both
 *   towns' stations are joined by railway (it is off the map for the journey: {@link #RAIL_BOARD} s plus the train's
 *   time), else it musters and marches. <b>Muster</b> brings it out to the field beside the barracks.</li>
 *   <li><b>In garrison</b>: no soldiers in the world and no counter on the map (a badge on the town instead); fed and
 *   supplied from the town's stockpile (Logistics.resupply every 10 s, no supply line); pay x{@link #UPKEEP};
 *   organisation back at {@link #ORG_RECOVERY} of its full a second; drill experience x{@link #DRILL_MUL} up to
 *   Division.DRILL_CAP; it rests (no fatigue).</li>
 *   <li><b>Town defence</b>: when an enemy division comes within {@link #TURN_OUT} blocks of the town, the garrison
 *   turns out: it musters beside the barracks, holding, and fights; it marches back in once the danger is past (if
 *   "return to barracks when idle" is on).</li>
 *   <li><b>Raised in barracks</b>: a new division starts stationed in the barracks of the town that raised it.</li>
 *   <li><b>Return when idle</b> (per division, on for new divisions; off for divisions of older saves): once its orders
 *   are done and its battle is over, a division not under a general's operation, not in guard mode and with no enemy
 *   near, that has stood idle {@link #IDLE_RETURN} s, marches to the nearest barracks with room.</li>
 * </ul>
 */
public final class Barracks {
    private Barracks() {}

    /** pay while in barracks (x the field's) */
    public static double UPKEEP = 0.6;
    /** organisation recovered a second in barracks (share of its full) */
    public static double ORG_RECOVERY = 0.004;
    /** drill experience in barracks, x Field.DRILL_XP */
    public static double DRILL_MUL = 1.5;
    /** seconds idle after its orders are done before a division marches back to barracks */
    public static int IDLE_RETURN = 60;
    /** blocks from the town at which an enemy division makes the garrison turn out */
    public static double TURN_OUT = 200;
    /** seconds to entrain and detrain a division on a troop train, on top of the journey */
    public static int RAIL_BOARD = 30;

    /** the multiplier on d's pay: UPKEEP in barracks (and on the train between them), 1 in the field */
    public static double upkeep(Division d) { return d.stationed() ? UPKEEP : 1; }

    // ------------------------------------------------------------------------------------------- capacity

    /** barracks beds in town {@code t} (0: no finished barracks) */
    public static int beds(TownState st) { return st == null || st.stats == null ? 0 : st.stats.barracks; }

    /**
     * men holding or promised beds in town {@code town}'s barracks, {@code except} left out: the divisions it is home
     * to (in the field or not) and those on their way to be stationed there
     */
    public static int used(WorldSnapshot w, UUID town, Division except) {
        int men = 0;
        for (Division d : w.divisions) {
            if (d == except) continue;
            if (town.equals(d.home) || town.equals(d.railTo) || heading(d, town)) men += d.men;
        }
        return men;
    }

    /** is d marching to be stationed at town (its order or a queued one)? */
    static boolean heading(Division d, UUID town) {
        if (town.equals(d.home)) return false;
        for (Order o : d.order.chain()) if (o.type == Order.Type.STATION && o.arg.equals(town.toString())) return true;
        return false;
    }

    /** beds free for d in the town's barracks (it may be negative) */
    public static int room(WorldSnapshot w, TownState st, UUID town, Division d) { return beds(st) - used(w, town, d); }

    /** the nation's towns with barracks */
    public static List<TownRecord> towns(MinecraftServer server, UUID nation) {
        List<TownRecord> out = new ArrayList<>();
        for (TownRecord t : OctoWorld.get(server).towns())
            if (nation.equals(t.nation()) && beds(TownData.get(server).state(t.id())) > 0) out.add(t);
        return out;
    }

    private static TownRecord town(MinecraftServer server, UUID id) { return id == null ? null : OctoWorld.get(server).town(id).orElse(null); }

    /** the nearest of the nation's barracks with room for d, or null */
    public static TownRecord nearestWithRoom(MinecraftServer server, WorldSnapshot w, Division d) {
        TownRecord best = null;
        double bd = Double.MAX_VALUE;
        for (TownRecord t : towns(server, d.nation)) {
            if (room(w, TownData.get(server).state(t.id()), t.id(), d) < d.men) continue;
            double dd = Math.hypot(t.centre().getX() - d.x, t.centre().getZ() - d.z);
            if (dd < bd) { bd = dd; best = t; }
        }
        return best;
    }

    // ------------------------------------------------------------------------------------------- orders

    /**
     * station d at the barracks of {@code townId} (or transfer it there from another barracks): by train if the
     * railway joins the two, else it marches. Null when done, else why not.
     */
    public static String station(MinecraftServer server, WorldSnapshot w, Division d, String townId) {
        TownRecord t = OctoWorld.get(server).towns().stream().filter(x -> x.id().toString().equals(townId)).findFirst().orElse(null);
        if (t == null || !d.nation.equals(t.nation())) return "Not one of your towns.";
        TownState st = TownData.get(server).state(t.id());
        if (beds(st) == 0) return t.name() + " has no finished barracks.";
        String why = blocked(d);
        if (why != null) return why;
        if (t.id().equals(d.station)) return d.name + " is already stationed at " + t.name() + ".";
        if (t.id().equals(d.railTo)) return d.name + " is already on the train to " + t.name() + ".";
        int room = room(w, st, t.id(), d);
        if (room < d.men) return t.name() + "'s barracks are full: " + Math.max(0, room) + " beds free, " + d.name + " has " + d.men + " men.";
        long now = server.overworld().getGameTime();
        if (d.stationed()) {                                              // a transfer: by rail if the railway joins them
            TownRecord from = town(server, d.station);
            double secs = from == null ? -1 : LogisticsService.trainSeconds(server, d.nation, TownData.get(server).state(from.id()), st);
            if (secs >= 0) {
                d.railTo = t.id();
                d.railAt = now + Math.round((secs + RAIL_BOARD) * 20);
                Field.tell(server, w, d, d.name + " entrains at " + from.name() + " for " + t.name() + " (" + Math.round(secs + RAIL_BOARD) + " s).");
                return null;
            }
            muster(server, w, d, now);
        }
        Order o = new Order(Order.Type.STATION);
        o.points.add(new double[] {t.centre().getX() + 0.5, t.centre().getZ() + 0.5});
        o.arg = t.id().toString();
        Command.give(d, o, false);
        d.wasBusy = false;
        return null;
    }

    /** why d can't go to barracks now, or null */
    static String blocked(Division d) {
        if (d.training()) return d.name + " is still training.";
        if (!d.embarked.isEmpty() || d.afloat()) return d.name + " is at sea.";
        if (d.railTo != null) return d.name + " is on a troop train.";
        if (d.parent != null) return d.name + " is a detachment: rejoin it to its division first.";
        if (d.routing || d.shattered) return d.name + " is routing: rally it first.";
        return null;
    }

    /** brings stationed d out to the field beside its barracks, holding (null when done) */
    public static String muster(MinecraftServer server, WorldSnapshot w, Division d, long now) {
        if (!d.stationed()) return d.name + " is in the field already.";
        if (d.railTo != null) return d.name + " is on a troop train.";
        TownRecord t = town(server, d.station);
        d.station = null;
        if (t != null) {                                                  // on the parade ground, a ring round the town
            double a = (d.id.getLeastSignificantBits() & 0xffff) / 65536.0 * Math.PI * 2;
            d.x = t.centre().getX() + 0.5 + Math.cos(a) * 30;
            d.z = t.centre().getZ() + 0.5 + Math.sin(a) * 30;
        }
        d.placed = true;
        d.order = Order.hold();
        d.holdUntil = 0;
        d.status = Division.Status.IDLE;
        d.wasBusy = false;
        d.idleSince = 0;
        if (d.org < 0) d.org = d.orgMax();
        return null;
    }

    /** d arrived at the barracks its STATION order is for: in, if there is room; else it holds there */
    static void arrive(MinecraftServer server, WorldSnapshot w, Division d) {
        TownRecord t = town(server, parse(d.order.arg));
        if (t == null || !d.nation.equals(t.nation())) { Field.tell(server, w, d, d.name + ": that barracks is no longer ours."); Field.next(d); return; }
        TownState st = TownData.get(server).state(t.id());
        if (room(w, st, t.id(), d) < d.men) { Field.tell(server, w, d, d.name + ": " + t.name() + "'s barracks are full; it halts outside."); Field.next(d); return; }
        enter(d, t);
        Field.report(server, w, d, d.name + " is stationed in the barracks at " + t.name() + ".");
    }

    /** d goes into the barracks of town t (they become its home) */
    public static void enter(Division d, TownRecord t) {
        d.station = t.id();
        d.home = t.id();
        d.railTo = null;
        d.placed = false;
        d.x = t.centre().getX() + 0.5;
        d.z = t.centre().getZ() + 0.5;
        d.order = Order.hold();
        d.holdUntil = 0;
        d.status = Division.Status.STATIONED;
        d.routing = false;
        d.fatigue = 0;
        d.entrench = 0;
        d.faceHeld = false;
        d.gunsHeld = false;
        d.squads.clear();
        d.wasBusy = false;
        d.idleSince = 0;
    }

    private static UUID parse(String s) {
        try { return UUID.fromString(s); } catch (IllegalArgumentException e) { return null; }
    }

    // ------------------------------------------------------------------------------------------- each second

    public static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (now % 20 != 0) return;
        OctoWorldData data = OctoWorldData.get(server);
        WorldSnapshot w = data.state;
        List<TownRecord> towns = new ArrayList<>(OctoWorld.get(server).towns());
        boolean changed = false;
        List<Division> field = new ArrayList<>();
        for (Division d : w.divisions) if (d.placed && !d.stationed() && d.embarked.isEmpty() && !d.training()) field.add(d);
        for (Division d : w.divisions) {
            if (d.training()) continue;
            if (d.stationed()) { changed |= garrison(server, w, d, field, towns, now); continue; }
            changed |= idle(server, w, d, field, now);
        }
        if (changed) {
            data.setDirty();
            OctoNetwork.syncAll(server);
        }
    }

    /** a second in garrison: the train, the town gone, the enemy at the gates, rest, drill and supply */
    private static boolean garrison(MinecraftServer server, WorldSnapshot w, Division d, List<Division> field, List<TownRecord> towns, long now) {
        if (d.railTo != null && now >= d.railAt) {                        // off the train
            TownRecord t = town(server, d.railTo);
            if (t == null || !d.nation.equals(t.nation())) { d.railTo = null; return true; }
            enter(d, t);
            Field.report(server, w, d, d.name + " has arrived by train and is stationed at " + t.name() + ".");
            return true;
        }
        TownRecord t = town(server, d.station);
        if (t == null || !d.nation.equals(t.nation())) {                  // the town is gone or lost: out into the field
            d.railTo = null;
            muster(server, w, d, now);
            Field.tell(server, w, d, "§c" + d.name + " has lost its barracks and is in the field.");
            return true;
        }
        d.x = t.centre().getX() + 0.5;
        d.z = t.centre().getZ() + 0.5;
        d.status = Division.Status.STATIONED;
        if (d.org < 0) d.org = d.orgMax();
        // the enemy at the gates: the garrison turns out to defend the town
        if (d.railTo == null)
            for (Division e : field)
                if (w.fights(d.nation, e.nation) && Math.hypot(e.x - d.x, e.z - d.z) <= TURN_OUT) {
                    muster(server, w, d, now);
                    d.wasBusy = true;                                     // back in once the danger is past
                    Field.report(server, w, d, "§c" + d.name + " turns out to defend " + t.name() + " against " + e.name + ".");
                    return true;
                }
        // rest, drill and supply from the town
        d.fatigue = 0;
        d.routing = false;
        d.org = Math.min(d.orgMax(), d.org + d.orgMax() * ORG_RECOVERY);
        if (d.xp < Division.DRILL_CAP) d.xp = Math.min(Division.DRILL_CAP, d.xp + Field.DRILL_XP * DRILL_MUL);
        d.food = Math.max(0, d.food - Logistics.FOOD_USE);
        if (Logistics.horses(d) > 0) d.fodder = Math.max(0, d.fodder - Logistics.FODDER_USE);
        if (now % 200 == 0) { Logistics.resupply(server, w, d, towns); return true; }
        return false;
    }

    /** a division in the field: back to barracks once it has stood idle a while after its orders and battles */
    private static boolean idle(MinecraftServer server, WorldSnapshot w, Division d, List<Division> field, long now) {
        if (d.digging != 0 || d.trench != 0) return false;                  // it digs a trench, or holds one
        if (!d.placed || !d.embarked.isEmpty() || d.afloat()) return false;
        boolean holding = d.order.type == Order.Type.HOLD && d.order.secs <= 0 && d.order.then.isEmpty();
        boolean fighting = d.status == Division.Status.ATTACKING || d.status == Division.Status.DEFENDING || d.status == Division.Status.FIRING
                || d.status == Division.Status.RETREATING || d.status == Division.Status.ROUTED || d.routing || d.shattered;
        if (!holding || fighting || Field.auto(w, d)) { d.wasBusy = true; d.idleSince = 0; return false; }
        if (!d.wasBusy || !d.returnIdle || d.guard || d.parent != null) { d.idleSince = 0; return false; }
        for (Division e : field)
            if (w.fights(d.nation, e.nation) && Field.dist(d, e) <= Field.CONTACT * 4) { d.idleSince = 0; return false; }
        if (d.idleSince <= 0) { d.idleSince = now; return false; }
        if (now - d.idleSince < IDLE_RETURN * 20L) return false;
        d.wasBusy = false;
        d.idleSince = 0;
        TownRecord t = nearestWithRoom(server, w, d);
        if (t == null) { Field.report(server, w, d, d.name + " is idle, but no barracks has room for it: it holds where it stands."); return false; }
        String err = station(server, w, d, t.id().toString());
        if (err != null) return false;
        Field.report(server, w, d, d.name + " is idle and marches back to the barracks at " + t.name() + ".");
        return true;
    }

    // ------------------------------------------------------------------------------------------- requests

    /** STATION (a: division ids, comma-separated; b: town), MUSTER (a: ids), RETURN_IDLE (a: ids; b: "on", "off" or "toggle") */
    public static String request(MinecraftServer server, WorldSnapshot w, Nation n, ArmyService.Op op, String a, String b) {
        List<Division> sel = new ArrayList<>();
        for (String id : a.split(","))
            for (Division d : w.divisions) if (d.nation.equals(n.id) && d.id.toString().equals(id.strip())) sel.add(d);
        if (sel.isEmpty()) return "No such division.";
        long now = server.overworld().getGameTime();
        String err = null;
        int done = 0;
        for (Division d : sel) {
            String e = switch (op) {
                case STATION -> { Operations.directOrder(server, w, List.of(d)); yield station(server, w, d, b); }
                case MUSTER -> muster(server, w, d, now);
                case RETURN_IDLE -> { d.returnIdle = switch (b) { case "on" -> true; case "off" -> false; default -> !d.returnIdle; }; yield null; }
                default -> "Not a barracks order.";
            };
            if (e != null) err = e; else done++;
        }
        return done == 0 ? err : null;
    }
}
