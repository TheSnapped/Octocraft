package dev.octocraft.war;

import dev.octocraft.world.Nation;
import dev.octocraft.world.Relation;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Brigades: several divisions of any arms under one brigadier (a {@link General} and his army) who fights the battle
 * himself. The player forms one from the selected divisions and gives it an offensive, a defence or a march
 * ({@link Operations}); once the enemy is near, the brigadier handles the units here, once a second:
 * <ul>
 *   <li>he forms the line of battle out of musket shot: foot abreast, the guns beside it, horse on the wings, one
 *   foot unit in reserve behind the middle (when he has four);</li>
 *   <li>the guns shell the enemy until he is shaken; then the foot goes in, each unit at its own opponent, and closes
 *   with the bayonet when he wavers;</li>
 *   <li>the horse waits on the wing for its moment (shaken or engaged foot, guns, enemy horse, a rout), rides round to
 *   the flank, charges, and draws off to form again before its horses are blown. It never charges a formed square;</li>
 *   <li>a tired unit is drawn back to rally and the reserve takes its place; when the fight is hopeless he breaks off.</li>
 * </ul>
 * On the defensive the line stands round the ground to be held, and the horse and the reserve answer the attack.
 */
public final class Brigades {
    private Brigades() {}

    /** blocks from the enemy at which the line forms up, and within which a battle begins */
    public static double FORM_UP = 95, NEAR = 230;
    /** seconds the guns prepare the attack at most, and the line waits for its stragglers */
    public static int BOMBARD = 40, WAIT = 45;
    /** organisation at which a unit is drawn back to rally, and fit to return; the enemy "shaken" */
    public static double TIRED = 0.33, RESTED = 0.65, SHAKEN = 0.5;
    /** strength against the enemy's at which he breaks off */
    public static double HOPELESS = 0.4;
    public static int MAX = 12;
    /** and with permanent divisions */
    public static int MAX_DIVISION = 20;

    enum Phase { FORM, BOMBARD, ASSAULT, HOLD, BREAK_OFF }

    /** a battle in hand (not saved: after a load the brigadier takes stock again) */
    static final class Battle {
        Phase phase = Phase.FORM;
        long since;
        /** the axis of the line: toward the enemy, unit length */
        double ux, uz;
        UUID reserve;
        boolean committed;
        final Set<UUID> rallying = new HashSet<>();
        /** horse drawing off to form again: until when */
        final Map<UUID, Long> reform = new HashMap<>();
    }

    private static final Map<UUID, Battle> BATTLES = new HashMap<>();

    public static void clear() { BATTLES.clear(); }

    /** the battle goes on under {@code to} */
    static void succeed(General from, General to) {
        Battle b = BATTLES.remove(from.id);
        if (b != null) BATTLES.put(to.id, b);
    }

    public static boolean fighting(General g) { return BATTLES.containsKey(g.id); }

    /** for the devtests */
    public static String phase(UUID general) { Battle b = BATTLES.get(general); return b == null ? "none" : b.phase.name(); }

    // ------------------------------------------------------------------------------------------- forming one

    /** a brigade of the divisions {@code ids} (comma-separated): a free general takes it, or a new one is raised */
    public static String form(MinecraftServer server, WorldSnapshot w, Nation n, String ids, String rawName) {
        List<Division> sel = new ArrayList<>();
        List<String> want = List.of(ids.split(","));
        for (Division d : w.divisions)
            if (d.nation.equals(n.id) && want.contains(d.id.toString()) && !d.training() && d.parent == null) sel.add(d);
        if (sel.size() < 2) return "Select two or more divisions to form a brigade (detachments and ones in training don't count).";
        boolean big = dev.octocraft.world.tech.TechService.allowed(w, n, "order:divisions");
        int max = big ? MAX_DIVISION : MAX;
        if (sel.size() > max) return big ? "One general commands at most " + max + " formations." : "A brigade has at most " + max + " divisions.";
        // the general who already leads the most of them, else one without a command, else a new one
        General g = null;
        int most = 0;
        for (General o : w.generals) {
            if (!o.nation.equals(n.id) || o.atSchool()) continue;
            int k = 0;
            for (Division d : sel) if (o.commands(d.id)) k++;
            if (k > most) { most = k; g = o; }
        }
        if (g == null) for (General o : w.generals) if (o.nation.equals(n.id) && !o.atSchool() && o.army().isEmpty()) { g = o; break; }
        if (g == null) {
            String err = Operations.raise(server, w, n, "");
            if (err != null) return "A brigade needs a general. " + err;
            g = w.generals.getLast();
        }
        String name = rawName == null || rawName.isBlank() ? null : General.clean(rawName);
        if (name == null)
            name = ordinal((int) w.generals.stream().filter(o -> o.nation.equals(n.id) && !o.brigade.isEmpty()).count() + 1) + " Brigade";
        for (Division d : sel) Operations.free(w, d.id);
        g.attached.clear();
        Division head = sel.getFirst();                                         // he rides with the foot, the body of the line
        for (Division d : sel) if (role(d) == Role.FOOT) { head = d; break; }
        g.division = head.id;
        for (Division d : sel) if (d != head) g.attached.add(d.id);
        for (Division d : w.divisions) if (d.nation.equals(n.id) && !g.brigade.isEmpty() && d.group.equals(g.brigade)) d.group = "";
        g.brigade = name;
        for (Division d : sel) d.group = name;
        g.released.clear();
        g.refitting.clear();
        g.queue.clear();
        g.adviseOnly = false;
        g.plan = General.Plan.NONE;
        BATTLES.remove(g.id);
        double x = 0, z = 0;
        for (Division d : sel) { x += d.x; z += d.z; }
        String err = Operations.operation(server, w, n, g.id.toString(), "DEFEND|" + Math.round(x / sel.size()) + "|" + Math.round(z / sel.size()));
        Operations.say(server, w, g, "Taken command of the " + name + ": " + sel.size() + " divisions. Give us an objective.", server.overworld().getGameTime());
        return err;
    }

    /** the brigade is broken up: its divisions take orders from the player again */
    public static String disband(MinecraftServer server, WorldSnapshot w, Nation n, String id) {
        General g = Operations.general(w, n.id, id);
        if (g == null) return "No such brigade.";
        for (UUID u : g.army()) {
            Division d = Detachments.byId(w, u);
            if (d == null) continue;
            if (d.group.equals(g.brigade)) d.group = "";
            if (!g.released.contains(u) && !d.routing && !d.shattered) d.order = Order.hold();
        }
        Operations.tell(server, n, "The " + (g.brigade.isEmpty() ? "brigade" : g.brigade) + " is broken up; " + g.title() + " awaits a command.");
        g.attached.clear();
        g.division = null;
        g.brigade = "";
        g.plan = General.Plan.NONE;
        g.queue.clear();
        BATTLES.remove(g.id);
        return null;
    }

    static String ordinal(int n) {
        return n + (n % 100 / 10 == 1 ? "th" : switch (n % 10) { case 1 -> "st"; case 2 -> "nd"; case 3 -> "rd"; default -> "th"; });
    }

    // ------------------------------------------------------------------------------------------- the battle

    enum Role { FOOT, HORSE, GUNS }

    static Role role(Division d) {
        Drill.Mix m = Drill.mix(d);
        if (m.bulk(Drill.Arm.HORSE) >= 0.5) return Role.HORSE;
        if (m.has(Drill.Arm.GUNS) && m.bulk(Drill.Arm.FOOT) < 0.5) return Role.GUNS;
        return Role.FOOT;
    }

    private static boolean beaten(Division e) {
        return e.routing || e.shattered || e.status == Division.Status.ROUTED || e.status == Division.Status.RETREATING
                || e.order.type == Order.Type.FALL_BACK;
    }

    /**
     * a second of the battle; false when there is none (no enemy near, or one division alone: Operations sees to it).
     * {@code odds}: what he wants before going over to the attack from a defence.
     */
    static boolean step(MinecraftServer server, WorldSnapshot w, General g, List<Division> army, List<Division> enemies, double odds, long now) {
        Battle b = BATTLES.get(g.id);
        if (army.size() < 2) { BATTLES.remove(g.id); return false; }
        double cx = 0, cz = 0;
        for (Division d : army) { cx += d.x; cz += d.z; }
        cx /= army.size();
        cz /= army.size();
        boolean defensive = g.plan == General.Plan.DEFEND;
        // the enemy in this battle: those near the army (or, defending, near the ground held) and their neighbours
        Division nearest = null;
        double nd = NEAR;
        for (Division e : enemies) {
            if (e.stationed() || beaten(e)) continue;
            double r = Math.hypot(e.x - cx, e.z - cz);
            for (Division d : army) r = Math.min(r, Field.dist(d, e) + 40);
            if (defensive) r = Math.min(r, Math.hypot(e.x - g.tx, e.z - g.tz) + 20);
            if (r < nd) { nd = r; nearest = e; }
        }
        if (b != null && b.phase == Phase.BREAK_OFF) {
            if (now - b.since < 60 * 20 && nearest != null && nd < NEAR * 0.8) return true;   // still getting clear
            BATTLES.remove(g.id);
            for (Division d : army) order(d, Order.Type.HOLD, 0, 0, null, false);
            return false;
        }
        if (nearest == null) return b != null && pursue(server, w, g, army, enemies, cx, cz, now);
        if (b == null) {
            b = new Battle();
            b.since = now;
            BATTLES.put(g.id, b);
        }
        List<Division> foes = new ArrayList<>();
        double ex = 0, ez = 0, theirs = 0, shaken = 0;
        for (Division e : enemies) {
            if (e.stationed() || beaten(e) || Field.dist(e, nearest) > 150) continue;
            foes.add(e);
            ex += e.x;
            ez += e.z;
            theirs += Operations.power(e);
            shaken += e.orgShare();
        }
        ex /= foes.size();
        ez /= foes.size();
        shaken /= foes.size();
        double ours = 0;
        for (Division d : army) ours += Operations.power(d);

        // the axis: kept as it is unless the enemy has come round by 40 degrees (a line can't wheel every second)
        double bx = defensive ? g.tx : cx, bz = defensive ? g.tz : cz, l = Math.hypot(ex - bx, ez - bz);
        if (l < 25) { bx = cx; bz = cz; l = Math.max(1, Math.hypot(ex - bx, ez - bz)); }
        double ux = (ex - bx) / l, uz = (ez - bz) / l;
        if (b.ux == 0 && b.uz == 0 || ux * b.ux + uz * b.uz < 0.77) { b.ux = ux; b.uz = uz; }
        ux = b.ux;
        uz = b.uz;
        final double px = -uz, pz = ux;

        List<Division> foot = new ArrayList<>(), horse = new ArrayList<>(), guns = new ArrayList<>();
        for (Division d : army) switch (role(d)) { case FOOT -> foot.add(d); case HORSE -> horse.add(d); case GUNS -> guns.add(d); }
        Comparator<Division> across = Comparator.comparingDouble(d -> d.x * px + d.z * pz);
        foot.sort(across);
        horse.sort(across);
        guns.sort(across);
        boolean contact = false;
        for (Division d : army) for (Division e : foes) if (Field.dist(d, e) <= Field.CONTACT) contact = true;

        // hopeless: away while there is something to save (later from a place he was told to hold)
        double ratio = theirs <= 0 ? 99 : ours / theirs;
        if (contact && ratio < HOPELESS * (g.has(General.Trait.AGGRESSIVE) ? 0.7 : 1) * g.risk.breakOff * (defensive ? 0.6 : 1)) {
            next(b, Phase.BREAK_OFF, now);
            for (Division d : army) order(d, Order.Type.FALL_BACK, d.x - ux * 220, d.z - uz * 220, null, true);
            Operations.say(server, w, g, "Breaking off: they are too strong for us (" + Operations.odds(ratio) + ").", now);
            return true;
        }

        // the reserve: the middle one of four or more units of foot, until it is needed
        if (b.reserve == null && !b.committed && foot.size() >= 4) b.reserve = foot.get(foot.size() / 2).id;
        // tired units go back to rally; rested ones return
        for (Division d : army) {
            if (b.rallying.contains(d.id)) {
                if (d.orgShare() >= RESTED) b.rallying.remove(d.id);
            } else if (d.orgShare() < TIRED && role(d) != Role.GUNS && !(role(d) == Role.FOOT && foot.size() <= 1)) {
                b.rallying.add(d.id);
                if (role(d) == Role.FOOT) b.committed = true;
            }
        }
        List<Division> line = new ArrayList<>();
        for (Division d : foot)
            if (!b.rallying.contains(d.id) && (b.committed || !d.id.equals(b.reserve))) line.add(d);
        if (line.isEmpty()) for (Division d : foot) if (!b.rallying.contains(d.id)) line.add(d);

        // the middle of the line
        double lx, lz;
        if (defensive && b.phase != Phase.ASSAULT) { lx = g.tx + ux * 25; lz = g.tz + uz * 25; }
        else { lx = ex - ux * FORM_UP; lz = ez - uz * FORM_UP; }

        // ---- the phases
        long secs = (now - b.since) / 20;
        switch (b.phase) {
            case FORM, HOLD -> {
                if (defensive && (contact || b.phase == Phase.HOLD)) {
                    if (b.phase != Phase.HOLD) next(b, Phase.HOLD, now);
                    // the counter-stroke, when they waver or were weak from the start
                    if (contact && shaken < SHAKEN && ratio > 0.9 || ratio >= odds) {
                        next(b, Phase.ASSAULT, now);
                        Operations.say(server, w, g, "Counter-attacking " + nearest.name + " at " + Operations.odds(ratio) + " odds.", now);
                    } else if (secs % 15 == 0)
                        Operations.say(server, w, g, "Holding against " + nearest.name + " (odds " + Operations.odds(ratio) + ").", now);
                } else if (contact) {
                    next(b, Phase.ASSAULT, now);
                } else {
                    boolean ready = true;
                    for (int i = 0; i < line.size(); i++) {
                        double off = (i - (line.size() - 1) / 2.0) * Field.FRONTAGE;
                        if (Math.hypot(line.get(i).x - lx - px * off, line.get(i).z - lz - pz * off) > 20) ready = false;
                    }
                    if (secs < 1) Operations.say(server, w, g, "Forming line of battle against " + nearest.name + ".", now);
                    if (ready || secs > WAIT + l / 2) {
                        if (defensive) next(b, Phase.HOLD, now);
                        else if (guns.stream().anyMatch(d -> d.supply > 0.15)) {
                            next(b, Phase.BOMBARD, now);
                            Operations.say(server, w, g, "The guns open on " + nearest.name + ".", now);
                        } else next(b, Phase.ASSAULT, now);
                    }
                }
            }
            case BOMBARD -> {
                if (contact || shaken < SHAKEN + 0.1 || secs > (foes.stream().anyMatch(e -> role(e) == Role.GUNS) ? BOMBARD / 2 : BOMBARD)) next(b, Phase.ASSAULT, now);
            }
            case ASSAULT -> {
                if (secs == 1 && !defensive) Operations.say(server, w, g, "Attacking " + nearest.name + " at " + Operations.odds(ratio) + " odds"
                        + (horse.isEmpty() ? "." : ", the cavalry round the flank."), now);
                if (!b.committed && b.reserve != null && (secs > 45 || shaken < SHAKEN)) {
                    b.committed = true;
                    Operations.say(server, w, g, "Sending in the reserve.", now);
                }
            }
            default -> { }
        }
        boolean attack = b.phase == Phase.ASSAULT;

        // ---- the foot
        Map<UUID, Integer> on = new HashMap<>();
        for (int i = 0; i < line.size(); i++) {
            Division d = line.get(i);
            double off = (i - (line.size() - 1) / 2.0) * Field.FRONTAGE;
            if (!attack) { post(d, lx + px * off, lz + pz * off, ux, uz, foes); continue; }
            Division t = null;
            double best = 1e9;
            for (Division e : foes) {                                         // each his own opponent; two on one only when there are more of us
                double s = Field.dist(d, e) + 45 * on.getOrDefault(e.id, 0);
                if (e.id.equals(d.order.target)) s -= 25;
                if (s < best) { best = s; t = e; }
            }
            on.merge(t.id, 1, Integer::sum);
            // the bayonet: he wavers and we don't; never foot against horse
            // (a last stand we far outnumber is ended the same way, whoever makes it: shooting at it goes on for ever)
            boolean end = secs > 60 && ratio > 1.8;
            boolean bayonet = Field.dist(d, t) <= Field.CONTACT && (role(t) != Role.HORSE || end) && d.orgShare() > 0.5
                    && (t.orgShare() < SHAKEN && d.orgShare() > t.orgShare() + 0.1 || role(t) == Role.GUNS || end);
            if (bayonet || d.order.type == Order.Type.CHARGE && t.id.equals(d.order.target)) order(d, Order.Type.CHARGE, t.x, t.z, t.id, true);
            else order(d, Order.Type.ATTACK, t.x, t.z, t.id, false);
        }
        // ---- the reserve and the rallying, behind the middle
        int k = 0;
        for (Division d : foot) {
            if (line.contains(d)) continue;
            double off = (k++ - 0.5) * Field.FRONTAGE;
            boolean rally = b.rallying.contains(d.id);
            double back = rally ? 80 : 50;
            double rx = (attack ? cx : lx) - ux * back + px * off, rz = (attack ? cz : lz) - uz * back + pz * off;
            double near = nearest(d, foes);
            if (rally && near < Field.CONTACT + 25) order(d, Order.Type.FALL_BACK, rx, rz, null, true);
            else if (Math.hypot(d.x - rx, d.z - rz) > 25) order(d, Order.Type.MOVE, rx, rz, null, rally);
            else order(d, Order.Type.HOLD, 0, 0, null, false);
        }
        // ---- the guns: on the wings of the foot, out of the way of its advance
        for (int i = 0; i < guns.size(); i++) {
            Division d = guns.get(i);
            double side = i % 2 == 0 ? 1 : -1, off = side * (line.size() / 2.0 + i / 2 + 0.6) * Field.FRONTAGE;
            double sx = lx + px * off - ux * 10, sz = lz + pz * off - uz * 10;
            Division t = null;
            double best = 1e9;
            for (Division e : foes) {
                double s = Field.dist(d, e) * (role(e) == Role.GUNS ? 0.8 : 1);
                if (s < best) { best = s; t = e; }
            }
            double near = nearest(d, foes);
            if (near < 30 && !covered(d, line)) order(d, Order.Type.FALL_BACK, d.x - ux * 90, d.z - uz * 90, null, true);   // about to be taken
            else if (near > Field.CONTACT && Math.hypot(d.x - sx, d.z - sz) > 30 && (b.phase == Phase.FORM || near > 200))
                order(d, Order.Type.MOVE, sx, sz, null, false);
            else if (b.phase != Phase.FORM && d.supply > 0.05 && near > Field.CONTACT) {
                double[] laid = d.order.last();
                if (d.order.type != Order.Type.FIRE_MISSION || laid == null || Math.hypot(laid[0] - t.x, laid[1] - t.z) > 18) {
                    order(d, Order.Type.FIRE_MISSION, t.x, t.z, null, false);
                    d.order.rounds = 60;
                    d.order.spread = 14;
                }
            } else order(d, Order.Type.HOLD, 0, 0, null, false);
        }
        // ---- the horse
        Set<UUID> taken = new HashSet<>();
        for (int i = 0; i < horse.size(); i++) {
            Division d = horse.get(i);
            double side = horse.size() == 1 ? d.x * px + d.z * pz >= lx * px + lz * pz ? 1 : -1 : i < horse.size() / 2 ? -1 : 1;
            double off = side * ((line.size() + guns.size()) / 2.0 * Field.FRONTAGE + 45);
            double sx = lx + px * off - ux * 25, sz = lz + pz * off - uz * 25;
            // blown or beaten: draws off to form again
            Long until = b.reform.get(d.id);
            if (until != null && (now > until || Math.hypot(d.x - sx, d.z - sz) < 15)) { b.reform.remove(d.id); until = null; }
            if (until == null && (d.meleeSince > 0 && now - d.meleeSince > Drill.MELEE_TIRE * 20 || b.rallying.contains(d.id) && nearest(d, foes) < 100)) {
                until = now + 20 * 20;
                b.reform.put(d.id, until);
            }
            if (until != null) { order(d, Order.Type.FALL_BACK, sx, sz, null, true); continue; }
            Division prey = null;
            double best = attack ? 1.0 : 1.6;
            if (!b.rallying.contains(d.id)) for (Division e : enemies) {
                if (e.stationed() || taken.contains(e.id)) continue;
                double r = Field.dist(d, e);
                if (r > (beaten(e) ? Field.PURSUIT - 10 : 200) || defensive && Math.hypot(e.x - g.tx, e.z - g.tz) > g.radius + 60) continue;
                double s = worth(e, army, now) - r / 220;
                if (e.id.equals(d.order.target) && d.order.type == Order.Type.CHARGE) s += 0.6;   // once launched, home it goes
                if (s > best) { best = s; prey = e; }
            }
            if (prey == null) { post(d, sx, sz, ux, uz, foes); continue; }
            taken.add(prey.id);
            charge(d, prey);
        }
        return true;
    }

    /** what a charge on e promises: nothing against a formed square, little against steady foot nobody else holds */
    private static double worth(Division e, List<Division> army, long now) {
        if (Drill.formedSquare(e, now)) return -9;
        if (beaten(e)) return 2.6;                                               // ride them down
        boolean engaged = false;
        for (Division d : army) if (role(d) == Role.FOOT && Field.dist(d, e) <= Field.CONTACT) engaged = true;
        double s = (1 - e.orgShare()) * 2 + (engaged ? 1.1 : 0);
        Role r = role(e);
        if (r == Role.GUNS) s += 1.6;
        if (r == Role.HORSE) s += 1.5;
        if (e.foot == Drill.Form.SKIRMISH || e.loose) s += 0.8;
        return s;
    }

    /** the charge: straight at a broken enemy or one whose flank lies open; otherwise round to his flank first */
    private static void charge(Division d, Division e) {
        if (d.routing || d.shattered || d.order.type == Order.Type.CHARGE && e.id.equals(d.order.target)) return;
        Order c = new Order(Order.Type.CHARGE);
        c.points.add(new double[] {e.x, e.z});
        c.target = e.id;
        c.run = true;
        if (!beaten(e) && role(e) != Role.HORSE && Drill.offFacing(e, d.x, d.z) < 60) {
            if (d.order.type == Order.Type.MOVE && !d.order.then.isEmpty() && e.id.equals(d.order.then.getFirst().target)) return;   // on his way round
            double yaw = Math.toRadians(e.facing), fx = -Math.sin(yaw), fz = Math.cos(yaw), rx = -fz, rz = fx;
            double side = (d.x - e.x) * rx + (d.z - e.z) * rz >= 0 ? 1 : -1;
            Order m = new Order(Order.Type.MOVE);
            m.points.add(new double[] {e.x + rx * side * 75 + fx * 10, e.z + rz * side * 75 + fz * 10});
            m.run = true;
            m.then.add(c);
            d.order = m;
            d.route = null;
        } else d.order = c;
        d.faceHeld = false;
    }

    /** the last of them broken: the horse rides them down, the rest stand */
    private static boolean pursue(MinecraftServer server, WorldSnapshot w, General g, List<Division> army, List<Division> enemies,
                                  double cx, double cz, long now) {
        boolean riding = false;
        for (Division d : army) {
            if (role(d) == Role.HORSE && d.orgShare() > TIRED) {
                Division prey = null;
                double best = Field.PURSUIT - 10;
                for (Division e : enemies)
                    if ((e.routing || e.shattered) && Field.dist(d, e) < best && Math.hypot(e.x - cx, e.z - cz) < 320) { best = Field.dist(d, e); prey = e; }
                if (prey != null) { charge(d, prey); riding = true; continue; }
            }
            order(d, Order.Type.HOLD, 0, 0, null, false);
        }
        if (riding) Operations.say(server, w, g, "They are broken: the cavalry rides them down.", now);
        else {
            BATTLES.remove(g.id);
            Operations.say(server, w, g, "The field is ours.", now);
        }
        return riding;
    }

    private static void next(Battle b, Phase p, long now) { b.phase = p; b.since = now; }

    private static double nearest(Division d, List<Division> foes) {
        double near = 1e9;
        for (Division e : foes) near = Math.min(near, Field.dist(d, e));
        return near;
    }

    private static boolean covered(Division gun, List<Division> line) {
        for (Division d : line) if (Field.dist(d, gun) < Field.CONTACT) return true;
        return false;
    }

    /** to his post in the line, facing the enemy; one already at grips stands and fights where he is */
    private static void post(Division d, double x, double z, double ux, double uz, List<Division> foes) {
        double near = nearest(d, foes), off = Math.hypot(d.x - x, d.z - z);
        if (near <= Field.CONTACT || off <= (d.order.type == Order.Type.HOLD ? 18 : 4)) {
            order(d, Order.Type.HOLD, 0, 0, null, false);
            if (near > Field.CONTACT && !d.faceHeld) d.facing = Field.yaw(ux, uz);
        } else order(d, Order.Type.MOVE, x, z, null, off > 60);
    }

    /** gives an order unless the division is carrying out the same one (an order begun again stutters) */
    private static void order(Division d, Order.Type type, double x, double z, UUID target, boolean run) {
        if (d.routing || d.shattered) return;
        Order o = d.order;
        if (o.type == type && o.then.isEmpty() && Objects.equals(o.target, target)) {
            if (type == Order.Type.HOLD || target != null) return;
            double[] p = o.last();
            if (p != null && Math.hypot(p[0] - x, p[1] - z) < 12) return;
        }
        Order q = new Order(type);
        if (type != Order.Type.HOLD) q.points.add(new double[] {x, z});
        q.target = target;
        q.run = run;
        d.order = q;
        d.holdUntil = 0;
    }

    /** the enemies of g's nation in the field */
    static List<Division> enemies(WorldSnapshot w, General g) {
        List<Division> out = new ArrayList<>();
        for (Division e : w.divisions)
            if (!e.training() && e.embarked.isEmpty() && e.placed && w.fights(g.nation, e.nation)) out.add(e);
        return out;
    }
}
