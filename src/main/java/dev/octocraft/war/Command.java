package dev.octocraft.war;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * Orders from the map to the nation's divisions. Several divisions given one destination spread out across it
 * (one frontage apart, square to the way they're going); a line to defend is shared out among them in equal
 * stretches; queued orders (shift) follow the current one.
 */
public final class Command {
    /**
     * ORDER arg: "TYPE" then options "|face=deg" (facing at the end), "|run", "|width=blocks", "|target=uuid" (an enemy
     * division to follow), "|secs=n" (a timed hold), "|form=FORM" (DRILL); a fire mission "FIRE_MISSION|rounds|spread".
     * The tactical ops (war.Drill, war.Detachments): SPLIT (arg "ARM:FOOT|HORSE|GUNS", "UNIT:slot" or "HALF"), MERGE
     * (queue: a REJOIN order), DRILL (a Drill.Form name, or "LIMBER" to toggle the guns; queue: a DRILL order), FACE
     * (pts: a point to face, or arg degrees), FIRE (Drill.Fire), AMMO (Drill.Ammo), GUARD / SPACING ("on"/"off"/"toggle"),
     * RUN ("on"/"off"/"toggle" for the current order), FRONT (pts: two ends of a front: the units spread along it),
     * UNQUEUE (arg: the index in the queue, 0 = the current order; "all": clear the queue).
     */
    public enum Op { ORDER, FORMATION, STANCE, ATTACK_TACTIC, DEFENCE_TACTIC, ROE, GROUP, RENAME, STOP, SQUAD,
        SPLIT, MERGE, DRILL, FACE, FIRE, AMMO, GUARD, SPACING, RUN, FRONT, UNQUEUE, DIG }

    private Command() {}

    /** ids: divisions; pts: x, z pairs; arg: the order type / setting / name; queue: after the current order */
    public static void handle(ServerPlayer p, Op op, List<String> ids, List<Double> pts, String arg, boolean queue) {
        OctoWorldData data = OctoWorldData.get(p.server);
        WorldSnapshot w = data.state;
        Nation n = w.nationOf(p.getUUID());
        if (n == null) return;
        if (!n.isLeader(p.getUUID()) && !n.members.contains(p.getUUID())) return;
        List<Division> sel = new ArrayList<>();
        for (Division d : w.divisions) if (d.nation.equals(n.id) && ids.contains(d.id.toString()) && !d.training() && d.embarked.isEmpty()) sel.add(d);
        if (sel.isEmpty()) { reply(p, "No divisions selected (ones still training can't take orders)."); return; }
        // a shattered unit is making for home and takes no orders; a routing one only orders to fall back
        if (op == Op.ORDER || op == Op.DRILL || op == Op.FRONT || op == Op.SPLIT || op == Op.MERGE) {
            List<Division> broken = sel.stream().filter(d -> d.shattered || d.routing && !(op == Op.ORDER && arg.startsWith("FALL_BACK"))).toList();
            if (!broken.isEmpty()) {
                reply(p, broken.getFirst().name + (broken.getFirst().shattered ? " is shattered and making for home to refit." : " is routing: it must rally first."));
                sel.removeAll(broken);
                if (sel.isEmpty()) return;
            }
        }
        // a division in barracks takes a field order by mustering first (war.Barracks); not while on a troop train
        if (op == Op.ORDER || op == Op.DRILL || op == Op.FRONT || op == Op.FACE || op == Op.SPLIT || op == Op.MERGE || op == Op.SQUAD || op == Op.DIG) {
            List<Division> train = sel.stream().filter(d -> d.railTo != null).toList();
            if (!train.isEmpty()) {
                reply(p, train.getFirst().name + " is on a troop train.");
                sel.removeAll(train);
                if (sel.isEmpty()) return;
            }
            long t = p.server.overworld().getGameTime();
            for (Division d : sel) if (d.stationed()) Barracks.muster(p.server, w, d, t);
        }
        List<double[]> points = new ArrayList<>();
        for (int i = 0; i + 1 < pts.size(); i += 2) points.add(new double[] {pts.get(i), pts.get(i + 1)});
        // a direct order takes a division out of its general's operation (until it is reassigned to him)
        if (op == Op.ORDER || op == Op.STOP || op == Op.DRILL || op == Op.FACE || op == Op.FRONT || op == Op.UNQUEUE || op == Op.DIG)
            Operations.directOrder(p.server, w, sel);
        if (op == Op.ORDER || op == Op.STOP || op == Op.FRONT) sel.forEach(d -> d.front = null);       // and off its line
        long now = p.server.overworld().getGameTime();
        switch (op) {
            case ORDER -> {
                Order.Type type = Doctrine.parse(Order.Type.class, arg.split("\\|")[0], null);
                if (type == null) return;
                if (type == Order.Type.RESUPPLY) {
                    List<dev.octocraft.world.TownRecord> towns = List.copyOf(dev.octocraft.world.OctoWorld.get(p.server).towns());
                    for (Division d : sel) {
                        String no = Logistics.order(p.server, w, d, towns, queue);
                        reply(p, no != null ? no : queue ? d.name + " will resupply after its other orders." : d.name + " " + Logistics.heading(p.server, w, d, towns) + ".");
                    }
                    data.setDirty();
                    return;
                }
                String err = order(sel, type, points, arg, queue);
                if (err != null) { reply(p, err); return; }
            }
            case STOP -> sel.forEach(d -> { d.order = Order.hold(); d.holdUntil = 0; d.digging = 0; });
            case DIG -> {
                for (Division d : sel) {
                    String err = Trenches.dig(w, d);
                    if (err != null) { reply(p, err); return; }
                }
                reply(p, sel.size() == 1 ? sel.getFirst().name + " takes up its spades." : sel.size() + " divisions take up their spades.");
            }
            case SPLIT -> {
                for (Division d : List.copyOf(sel)) {
                    Detachments.Result r = Detachments.split(p.server, w, d, arg, now);
                    reply(p, r.error() != null ? r.error() : r.made().name + " detached (" + r.made().men + " men).");
                }
                OctoNetwork.syncAll(p.server);
            }
            case MERGE -> {
                for (Division d : List.copyOf(sel)) {
                    if (d.parent == null) { reply(p, d.name + " is not a detachment."); continue; }
                    Division par = Detachments.byId(w, d.parent);
                    if (par == null) { reply(p, d.name + "'s division is gone: it fights on its own."); continue; }
                    if (queue || Field.dist(d, par) > Drill.REJOIN_RANGE) {      // march to it first (or after the current order)
                        Operations.directOrder(p.server, w, List.of(d));
                        give(d, new Order(Order.Type.REJOIN), queue);
                        continue;
                    }
                    String err = Detachments.merge(p.server, w, d);
                    reply(p, err != null ? err : d.name + " has rejoined " + par.name + ".");
                }
                OctoNetwork.syncAll(p.server);
            }
            case DRILL -> {
                for (Division d : sel) {
                    Drill.Mix m = Drill.mix(d);
                    Drill.Form f = arg.equals("LIMBER") ? (d.guns == Drill.Form.LIMBERED ? Drill.Form.UNLIMBERED : Drill.Form.LIMBERED)
                            : Drill.Form.parse(arg, null);
                    // "LINE" and "COLUMN" order the horse too (its line is the charge formation)
                    List<Drill.Form> forms = new ArrayList<>();
                    if (f != null) forms.add(f);
                    if (f == Drill.Form.LINE) forms.add(Drill.Form.CHARGE);
                    if (f == Drill.Form.COLUMN) forms.add(Drill.Form.HORSE_COLUMN);
                    for (Drill.Form x : forms) {
                        if (!m.has(x.arm)) continue;
                        String no = Drill.refusal(d, x);                      // square and skirmish need the right companies
                        if (no != null) { reply(p, no); continue; }
                        if (queue) { Order o = new Order(Order.Type.DRILL); o.arg = x.name(); give(d, o, true); continue; }
                        if (Drill.set(d, x, now) && x.arm == Drill.Arm.GUNS) d.gunsHeld = x == Drill.Form.LIMBERED;
                    }
                }
            }
            case FACE -> {
                for (Division d : sel) {
                    float f;
                    if (!points.isEmpty()) f = Field.yaw(points.getFirst()[0] - d.x, points.getFirst()[1] - d.z);
                    else try { f = Float.parseFloat(arg.strip()); } catch (NumberFormatException e) { continue; }
                    d.facing = f;
                    d.faceHeld = true;
                }
            }
            case FIRE -> sel.forEach(d -> d.fire = Doctrine.parse(Drill.Fire.class, arg, d.fire == Drill.Fire.BY_RANK ? Drill.Fire.AT_WILL : Drill.Fire.BY_RANK));
            case AMMO -> sel.forEach(d -> d.ammo = Doctrine.parse(Drill.Ammo.class, arg, d.ammo));
            case GUARD -> sel.forEach(d -> d.guard = flag(arg, d.guard));
            case SPACING -> {
                for (Division d : sel) {
                    boolean loose = flag(arg, d.loose);
                    if (loose && Manual.of(d) == Manual.LINE) reply(p, d.name + " knows only close order: " + Manual.SCREENS.title + " (Sharpshooters) teaches it to open its files.");
                    else d.loose = loose;
                }
            }
            case RUN -> sel.forEach(d -> d.order.run = flag(arg, d.order.run) && d.fatigue < 0.95);
            case FRONT -> {
                if (points.size() < 2) return;
                front(sel, points.get(0), points.get(1), queue, arg.contains("run"));
            }
            case UNQUEUE -> {
                for (Division d : sel) {
                    if (arg.equals("all")) { d.order.then.clear(); continue; }
                    if (arg.startsWith("move:") && !points.isEmpty()) {     // a waypoint dragged on the map
                        int i;
                        try { i = Integer.parseInt(arg.substring(5)); } catch (NumberFormatException e) { continue; }
                        List<Order> chain = d.order.chain();
                        if (i < 0 || i >= chain.size() || chain.get(i).points.isEmpty()) continue;
                        Order o = chain.get(i);
                        o.points.set(o.points.size() - 1, points.getFirst());
                        o.target = null;
                        continue;
                    }
                    int i;
                    try { i = Integer.parseInt(arg.strip()); } catch (NumberFormatException e) { continue; }
                    if (i == 0) Field.next(d);
                    else if (i - 1 < d.order.then.size()) d.order.then.remove(i - 1);
                }
            }
            case SQUAD -> {
                // arg: squad numbers "0,2" or "all", then optionally "|ASSAULT" (with a point) or "|ROE:<roe>"
                // ("|ROE:" alone: back to the division's); a plain point is hold-and-take-cover, no point = rejoin
                String[] parts = arg.split("\\|", 2);
                String mod = parts.length > 1 ? parts[1] : "";
                for (Division d : sel) {
                    if (parts[0].equals("all")) { Soldiers.orderSquads(d, null, null, false); continue; }
                    List<Integer> squads = new ArrayList<>();
                    for (String x : parts[0].split(",")) try { squads.add(Integer.parseInt(x.strip())); } catch (NumberFormatException ignored) {}
                    if (mod.startsWith("ROE:")) {
                        Doctrine.Roe roe = Doctrine.parse(Doctrine.Roe.class, mod.substring(4), null);
                        Soldiers.squadRoe(d, squads, roe);
                        reply(p, "Squad" + (squads.size() > 1 ? "s " : " ") + squads.stream().map(x -> String.valueOf(x + 1))
                                .collect(java.util.stream.Collectors.joining(", ")) + ": " + (roe == null ? "the division's rules of engagement" : roe.title));
                        continue;
                    }
                    Soldiers.orderSquads(d, squads, points.isEmpty() ? null : points.getFirst(), mod.equals("ASSAULT"));
                }
            }
            case FORMATION -> sel.forEach(d -> d.formation = Doctrine.parse(Doctrine.Formation.class, arg, d.formation));
            case STANCE -> sel.forEach(d -> d.stance = Doctrine.parse(Doctrine.Stance.class, arg, d.stance));
            case ATTACK_TACTIC -> {
                Doctrine.Tactic t = Doctrine.parse(Doctrine.Tactic.class, arg, null);
                if (t == null || !t.attack) return;
                for (Division d : sel) {
                    if (t == Doctrine.Tactic.INFILTRATION && d.stats().hardness > 0.5) { reply(p, d.name + " is armour: infiltration is for infantry."); continue; }
                    d.attackTactic = t;
                }
            }
            case DEFENCE_TACTIC -> {
                Doctrine.Tactic t = Doctrine.parse(Doctrine.Tactic.class, arg, null);
                if (t == null || t.attack) return;
                sel.forEach(d -> d.defenceTactic = t);
            }
            case ROE -> sel.forEach(d -> d.roe = Doctrine.parse(Doctrine.Roe.class, arg, d.roe));
            case GROUP -> {
                String g = arg.strip();
                if (g.length() > 24) g = g.substring(0, 24);
                for (Division d : sel) d.group = g;
            }
            case RENAME -> {
                String name = arg.strip();
                if (name.isEmpty() || sel.size() != 1) return;
                sel.getFirst().name = name.length() > ArmyService.NAME_MAX ? name.substring(0, ArmyService.NAME_MAX) : name;
                OctoNetwork.syncAll(p.server);
            }
        }
        data.setDirty();
    }

    private static boolean flag(String arg, boolean was) {
        return switch (arg) { case "on" -> true; case "off" -> false; default -> !was; };
    }

    /** an option "|key=value" of an order's arg ("" when absent; "|run" gives "true" for "run") */
    static String opt(String arg, String key) {
        for (String part : arg.split("\\|")) {
            if (part.equals(key)) return "true";
            if (part.startsWith(key + "=")) return part.substring(key.length() + 1);
        }
        return "";
    }

    /** the options on an order: run, facing, width, target, timed hold, formation */
    private static void options(Order o, String arg) {
        o.run = opt(arg, "run").equals("true");
        try { if (!opt(arg, "face").isEmpty()) o.face = Float.parseFloat(opt(arg, "face")); } catch (NumberFormatException ignored) {}
        try { if (!opt(arg, "width").isEmpty()) o.width = Math.max(0, Math.min(400, Double.parseDouble(opt(arg, "width")))); } catch (NumberFormatException ignored) {}
        try { if (!opt(arg, "target").isEmpty()) o.target = java.util.UUID.fromString(opt(arg, "target")); } catch (IllegalArgumentException ignored) {}
        try { if (!opt(arg, "secs").isEmpty()) o.secs = Math.max(0, Math.min(3600, Integer.parseInt(opt(arg, "secs")))); } catch (NumberFormatException ignored) {}
        o.arg = opt(arg, "form");
        if (o.type == Order.Type.CHARGE) o.run = true;                  // a charge goes in at the run
    }

    /**
     * "form line on this front": the selected units march to the line from {@code a} to {@code b}, side by side in
     * equal stretches (nearest to a takes the first), and face away from where they came from
     */
    static void front(List<Division> sel, double[] a, double[] b, boolean queue, boolean run) {
        int n = sel.size();
        double cx = 0, cz = 0;
        for (Division d : sel) { cx += d.x; cz += d.z; }
        cx /= n; cz /= n;
        double lx = b[0] - a[0], lz = b[1] - a[1], len = Math.max(1e-6, Math.hypot(lx, lz));
        double nx = -lz / len, nz = lx / len;                         // square to the front, away from the units
        double mx = (a[0] + b[0]) / 2, mz = (a[1] + b[1]) / 2;
        if ((mx - cx) * nx + (mz - cz) * nz < 0) { nx = -nx; nz = -nz; }
        float face = Field.yaw(nx, nz);
        List<Division> order = new ArrayList<>(sel);
        order.sort((x, y) -> Double.compare(Math.hypot(x.x - a[0], x.z - a[1]), Math.hypot(y.x - a[0], y.z - a[1])));
        for (int k = 0; k < n; k++) {
            double f = (k + 0.5) / n;
            Order o = new Order(Order.Type.MOVE);
            o.points.add(new double[] {a[0] + lx * f, a[1] + lz * f});
            o.face = face;
            o.width = len / n;
            o.run = run;
            give(order.get(k), o, queue);
        }
    }

    /** devtest: the panel's Hold button */
    public static String hold(Division d) { return order(List.of(d), Order.Type.HOLD, List.of(), "HOLD", false); }

    static String order(List<Division> sel, Order.Type type, List<double[]> points, String arg, boolean queue) {
        int n = sel.size();
        if (type == Order.Type.REJOIN) {
            for (Division d : sel) if (d.parent != null) { Order o = new Order(type); give(d, o, queue); }
            return null;
        }
        if (type == Order.Type.DRILL) {
            for (Division d : sel) { Order o = new Order(type); options(o, arg); give(d, o, queue); }
            return null;
        }
        if (type == Order.Type.HOLD && !opt(arg, "secs").isEmpty()) {          // hold for so long, then the next order
            for (Division d : sel) {
                Order o = new Order(type);
                options(o, arg);
                if (!points.isEmpty()) o.points.add(points.getLast());
                give(d, o, queue);
            }
            return null;
        }
        if (type.moves() || type == Order.Type.FIRE_MISSION) {
            if (points.isEmpty()) return "The order needs a place on the map.";
        }
        if ((type == Order.Type.CHARGE || type == Order.Type.FIRE_MISSION) && points.isEmpty()) return "Click a target on the map.";
        if (type == Order.Type.CHARGE) {                                       // each charges the enemy clicked, or the point
            String tgt = opt(arg, "target");
            for (Division d : sel) {
                Order o = new Order(type);
                options(o, arg);
                o.points.add(points.getLast());
                give(d, o, queue);
            }
            return null;
        }
        if (type == Order.Type.FIRE_MISSION) {
            double[] tgt = points.getLast();
            String[] a = arg.split("\\|");
            int rounds = a.length > 1 ? parse(a[1], 20) : 20;
            double spread = a.length > 2 ? parse(a[2], 25) : 25;
            int firing = 0;
            for (Division d : sel) {
                double range = Field.fireRange(d);
                if (range <= 0) continue;
                if (Math.hypot(tgt[0] - d.x, tgt[1] - d.z) > range) continue;
                Order o = new Order(Order.Type.FIRE_MISSION);
                o.points.add(tgt);
                o.rounds = Math.max(1, Math.min(120, rounds));
                o.spread = Math.max(5, Math.min(80, spread));
                give(d, o, queue);
                firing++;
            }
            return firing == 0 ? "None of them has guns or mortars within reach of that target (mortars "
                    + Math.round(Field.MORTAR_RANGE) + ", field guns " + Math.round(Field.GUN_RANGE) + " blocks)." : null;
        }
        if (type == Order.Type.DEFEND_LINE && points.size() >= 2) {
            // share the line out in equal stretches, each division to the middle of its own
            double total = 0;
            for (int i = 1; i < points.size(); i++) total += Math.hypot(points.get(i)[0] - points.get(i - 1)[0], points.get(i)[1] - points.get(i - 1)[1]);
            // nearest division to the line's start takes the first stretch, and so on
            List<Division> order = new ArrayList<>(sel);
            double[] s0 = points.getFirst();
            order.sort((x, y) -> Double.compare(Math.hypot(x.x - s0[0], x.z - s0[1]), Math.hypot(y.x - s0[0], y.z - s0[1])));
            for (int k = 0; k < n; k++) {
                double[] at = along(points, total * (k + 0.5) / n);
                Order o = new Order(Order.Type.DEFEND_LINE);
                o.points.add(at);
                give(order.get(k), o, queue);
            }
            return null;
        }
        if (points.isEmpty()) {
            if (type.moves()) return "Click where to on the map.";
            for (Division d : sel) { Order o = new Order(type); options(o, arg); give(d, o, queue); }     // hold, where they stand
            return null;
        }
        // one route; several divisions fan out across the end of it
        double[] end = points.getLast();
        double cx = 0, cz = 0;
        for (Division d : sel) { cx += d.x; cz += d.z; }
        cx /= n; cz /= n;
        double[] before = points.size() > 1 ? points.get(points.size() - 2) : new double[] {cx, cz};
        double hx = end[0] - before[0], hz = end[1] - before[1], hl = Math.max(1e-6, Math.hypot(hx, hz));
        double px = -hz / hl, pz = hx / hl;                           // square to the way they're heading
        Order proto = new Order(type);
        options(proto, arg);
        if (!Float.isNaN(proto.face)) {                               // square to the facing they're given
            double y = Math.toRadians(proto.face);
            px = Math.cos(y);
            pz = Math.sin(y);
        }
        // order them along that line by where they stand now, so their paths don't cross
        List<Division> order = new ArrayList<>(sel);
        final double fpx = px, fpz = pz;
        order.sort((x, y) -> Double.compare(x.x * fpx + x.z * fpz, y.x * fpx + y.z * fpz));
        double gap = proto.width > 0 && n > 1 ? proto.width / n : Field.FRONTAGE;   // a dragged frontage is shared out
        for (int k = 0; k < n; k++) {
            double off = (k - (n - 1) / 2.0) * gap;
            Order o = new Order(type);
            options(o, arg);
            if (n > 1 && o.width > 0) o.width = gap;
            for (int i = 0; i < points.size(); i++) {
                double[] q = points.get(i);
                o.points.add(new double[] {q[0] + px * off, q[1] + pz * off});
            }
            give(order.get(k), o, queue);
        }
        return null;
    }

    /** gives d the order, or (queue) adds it to the end of d's queue: a plain order clears the queue */
    static void give(Division d, Order o, boolean queue) {
        if (queue && (d.order.type != Order.Type.HOLD || d.order.secs > 0 || !d.order.then.isEmpty())) { d.order.then.add(o); return; }
        d.order = o;
        d.holdUntil = 0;
        d.chargeAt = 0;
        d.chargeRun = 0;
        if (o.type.moves()) { d.faceHeld = false; d.gunsHeld = false; }
    }

    /** the point at distance s along a polyline */
    static double[] along(List<double[]> pts, double s) {
        for (int i = 1; i < pts.size(); i++) {
            double[] a = pts.get(i - 1), b = pts.get(i);
            double l = Math.hypot(b[0] - a[0], b[1] - a[1]);
            if (s <= l || i == pts.size() - 1) {
                double f = l <= 0 ? 0 : Math.min(1, s / l);
                return new double[] {a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f};
            }
            s -= l;
        }
        return pts.getLast().clone();
    }

    private static int parse(String s, int d) {
        try { return Integer.parseInt(s.strip()); } catch (Exception e) { return d; }
    }

    private static void reply(ServerPlayer p, String msg) { OctoNetwork.feedback(p, Component.literal(msg)); }
}
