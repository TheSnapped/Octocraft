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
    public enum Op { ORDER, FORMATION, STANCE, ATTACK_TACTIC, DEFENCE_TACTIC, ROE, GROUP, RENAME, STOP, SQUAD }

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
        List<double[]> points = new ArrayList<>();
        for (int i = 0; i + 1 < pts.size(); i += 2) points.add(new double[] {pts.get(i), pts.get(i + 1)});
        // a direct order takes a division out of its general's operation (until it is reassigned to him)
        if (op == Op.ORDER || op == Op.STOP) Operations.directOrder(p.server, w, sel);
        switch (op) {
            case ORDER -> {
                Order.Type type = Doctrine.parse(Order.Type.class, arg.split("\\|")[0], null);
                if (type == null) return;
                String err = order(sel, type, points, arg, queue);
                if (err != null) { reply(p, err); return; }
            }
            case STOP -> sel.forEach(d -> d.order = Order.hold());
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

    static String order(List<Division> sel, Order.Type type, List<double[]> points, String arg, boolean queue) {
        int n = sel.size();
        if (type.moves() || type == Order.Type.FIRE_MISSION) {
            if (points.isEmpty()) return "The order needs a place on the map.";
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
        // one route; several divisions fan out across the end of it
        double[] end = points.getLast();
        double cx = 0, cz = 0;
        for (Division d : sel) { cx += d.x; cz += d.z; }
        cx /= n; cz /= n;
        double[] before = points.size() > 1 ? points.get(points.size() - 2) : new double[] {cx, cz};
        double hx = end[0] - before[0], hz = end[1] - before[1], hl = Math.max(1e-6, Math.hypot(hx, hz));
        double px = -hz / hl, pz = hx / hl;                           // square to the way they're heading
        // order them along that line by where they stand now, so their paths don't cross
        List<Division> order = new ArrayList<>(sel);
        final double fpx = px, fpz = pz;
        order.sort((x, y) -> Double.compare(x.x * fpx + x.z * fpz, y.x * fpx + y.z * fpz));
        for (int k = 0; k < n; k++) {
            double off = (k - (n - 1) / 2.0) * Field.FRONTAGE;
            Order o = new Order(type);
            for (int i = 0; i < points.size(); i++) {
                double[] q = points.get(i);
                o.points.add(new double[] {q[0] + px * off, q[1] + pz * off});
            }
            give(order.get(k), o, queue);
        }
        return null;
    }

    private static void give(Division d, Order o, boolean queue) {
        if (queue && d.order.type != Order.Type.HOLD) d.order.then.add(o);
        else d.order = o;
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
