package dev.octocraft.war.navy;

import dev.octocraft.war.navy.NavalBattle.Command;
import dev.octocraft.war.navy.NavalBattle.Order;
import dev.octocraft.war.navy.NavalBattle.Warship;
import dev.octocraft.war.navy.NavalTactics.Ammo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Who fights the ships the player gives no orders to (every {@link NavalTactics#THINK} seconds).
 *
 * <p><b>An admiral</b> (in command, not only advising) fights his ships as a squadron: in line ahead behind his
 * flagship; it makes for a point ahead of the enemy's van to cross his T, and once near fights
 * broadside to broadside at the range he likes (an Aggressive admiral closes, a Cautious one keeps off, ironclads
 * against wooden ships close in). Each ship picks her shot for her target: round shot at iron, shell at oak, chain at
 * a sailing ship running away, grape when close; she takes possession of struck enemies near her, boards a
 * crippled one she outnumbers, and a ship too badly hurt or shaken breaks off.
 *
 * <p><b>Captains on their own</b> (no admiral, or one who only advises) each make for the nearest enemy and fight
 * her broadside on with round shot (grape when close), and run when badly hurt: brave, but no line, no plan.
 * Transports run from the start.
 */
public final class NavalAi {
    private NavalAi() {}

    public static void think(NavalBattle b) {
        Map<Object, List<Warship>> squadrons = new LinkedHashMap<>();
        for (Warship w : b.ships) {
            if (!w.active()) continue;
            Command c = b.command(w);
            if (w.order.order != Order.AUTO) {                    // the player has her: only her shot, when he left it to us
                continue;
            }
            if (!w.armed() || retreating(b, w) || b.withdrawing.contains(w.fleet)) {
                flee(b, w);
                continue;
            }
            if (w.cls == ShipClass.SUBMARINE) {
                submarine(b, w);
                continue;
            }
            if (c.ai) squadrons.computeIfAbsent(c.admiral != null ? c.admiral : c, k -> new ArrayList<>()).add(w);
            else captain(b, w);
        }
        squadrons.forEach((key, line) -> admiral(b, key, b.command(line.getFirst()), line));
    }

    /** too badly hurt or shaken to fight on: break off */
    static boolean retreating(NavalBattle b, Warship w) {
        Command c = b.command(w);
        double brave = c.ai ? 0 : 0.03;
        return w.hull() < NavalTactics.FLEE_HULL + c.flee + brave || w.morale < NavalTactics.WAVER + c.flee + brave;
    }

    static void flee(NavalBattle b, Warship w) {
        w.ai.set(Order.FLEE, null);
        w.aim = null;
    }

    /** below: in on the biggest ship she can find, her bow on, until her tubes are empty; then away */
    static void submarine(NavalBattle b, Warship w) {
        Warship t = null;
        for (Warship e : b.ships)
            if (e.active() && e.side != w.side && !e.submerged()
                    && (t == null || e.cls.hp - 3 * NavalBattle.dist(w, e) > t.cls.hp - 3 * NavalBattle.dist(w, t))) t = e;
        if (t == null || w.torpedoes <= 0) {
            flee(b, w);
            return;
        }
        w.aim = t.id();
        if (NavalBattle.dist(w, t) < 20) w.ai.set(Order.FLEE, null);                 // too near: off, and round again
        else w.ai.set(Order.BOARD, t.id());                                          // a collision course, bow on
    }

    // ------------------------------------------------------------------------------------------- captains

    static void captain(NavalBattle b, Warship w) {
        Warship struck = struckNear(b, w, 40);
        if (struck != null) {
            w.ai.set(Order.CLOSE, struck.id());
            w.ai.dist = 6;
            return;
        }
        Warship t = b.nearestEnemy(w, false);
        if (t == null) {
            w.ai.set(Order.HOLD, null);
            return;
        }
        w.ai.set(Order.CLOSE, t.id());
        w.ai.dist = (NavalTactics.RANGE_NORMAL - 5) * NavalTactics.reach(w.cls);
        w.aim = t.id();
        Ammo want = NavalBattle.dist(w, t) < Ammo.GRAPE.reach() * 0.9 ? Ammo.GRAPE : Ammo.ROUND;
        switchAmmo(b, w, want);
    }

    // ------------------------------------------------------------------------------------------- an admiral

    static void admiral(NavalBattle b, Object key, Command c, List<Warship> line) {
        List<Warship> enemies = new ArrayList<>();
        for (Warship e : b.ships) if (e.active() && e.side != line.getFirst().side) enemies.add(e);
        if (enemies.isEmpty()) {
            for (Warship w : line) w.ai.set(Order.HOLD, null);
            return;
        }
        // the leader: the flagship, else the strongest
        Warship lead = null;
        UUID kept = b.leaders.get(key);
        for (Warship w : line) if (w.id().equals(kept)) lead = w;
        for (Warship w : line) if (w.flagship) lead = w;
        if (lead == null) for (Warship w : line) if (lead == null || w.ship.hp * (1 + w.battery.broadside() + w.battery.turret()) > lead.ship.hp * (1 + lead.battery.broadside() + lead.battery.turret())) lead = w;
        b.leaders.put(key, lead.id());
        // the line's order: the leader, then the others as they lie astern of her (so nobody has to cross the line)
        final Warship l0 = lead;
        double lh = Math.toRadians(lead.heading);
        List<Warship> order = new ArrayList<>(line);
        order.remove(lead);
        order.sort(java.util.Comparator.comparingDouble(w -> -((w.x - l0.x) * Math.cos(lh) + (w.z - l0.z) * Math.sin(lh))));
        order.addFirst(lead);

        double ex = 0, ez = 0, ehx = 0, ehz = 0;
        int iron = 0, wood = 0;
        for (Warship e : enemies) {
            ex += e.x;
            ez += e.z;
            ehx += Math.cos(Math.toRadians(e.heading));
            ehz += Math.sin(Math.toRadians(e.heading));
            if (NavalTactics.armoured(e.cls)) iron++; else wood++;
        }
        ex /= enemies.size();
        ez /= enemies.size();
        int ourIron = 0;
        for (Warship w : line) if (NavalTactics.armoured(w.cls)) ourIron++;
        double want = ourIron * 2 > line.size() && wood > iron ? Math.min(c.range, NavalTactics.RANGE_IRON) : c.range;
        want *= NavalTactics.reach(lead.cls);                             // long guns fight at long range

        Warship near = b.nearestEnemy(lead, false);
        // the line's target: the enemy nearest its middle, all its guns on her (concentration is the admiral's edge)
        double lx = 0, lz = 0;
        for (Warship w : line) { lx += w.x; lz += w.z; }
        lx /= line.size();
        lz /= line.size();
        Warship focus = null;
        for (Warship e : enemies)
            if (focus == null || Math.hypot(e.x - lx, e.z - lz) - 15 * (1 - e.hull()) < Math.hypot(focus.x - lx, focus.z - lz) - 15 * (1 - focus.hull())) focus = e;
        double d = Math.hypot(ex - lead.x, ez - lead.z);
        double heading;
        if (near != null && NavalBattle.dist(lead, near) > want * 2.2 && Math.abs(NavalBattle.offBow(near, lead)) > 60) {
            // far off and not across her bows yet: make for a point ahead of their van, to cross their T
            double eh = Math.toDegrees(Math.atan2(ehz, ehx)), er = Math.toRadians(eh);
            Warship van = enemies.getFirst();
            for (Warship e : enemies)
                if ((e.x - ex) * Math.cos(er) + (e.z - ez) * Math.sin(er) > (van.x - ex) * Math.cos(er) + (van.z - ez) * Math.sin(er)) van = e;
            double tx = van.x + Math.cos(er) * want, tz = van.z + Math.sin(er) * want;
            heading = NavalBattle.bearing(lead.x, lead.z, tx, tz);
        } else {
            // broadside on to the ship the line concentrates on
            heading = focus == null ? lead.heading : b.engage(lead, focus, want);
        }
        lead.ai.set(Order.STEER, null);
        lead.ai.heading = heading;
        lead.ai.dist = 0.85;                                         // the leader holds back a little so the line keeps up
        // the line: each ship in her next ahead's wake
        // in her next ahead's wake while closing; once in action each ship fights the line's target broadside on
        for (int i = 1; i < order.size(); i++) {
            Warship w = order.get(i);
            if (focus != null && NavalBattle.dist(w, focus) < want * NavalTactics.MELEE) {
                w.ai.set(Order.CLOSE, focus.id());
                w.ai.dist = want;
                continue;
            }
            w.ai.set(Order.FOLLOW, order.get(i - 1).id());
            w.ai.offF = -NavalTactics.SPACING;
            w.ai.offR = 0;
        }
        // each ship: her target and shot, prizes and boarding
        for (Warship w : order) {
            if (w != lead && w.torpedoes > 0 && focus != null && focus.cls.hp >= 180 && NavalBattle.dist(w, focus) < 110 && lead.cls.capital()) {
                w.ai.set(Order.CLOSE, focus.id());                        // the torpedo craft go in while the big ships hold her
                w.ai.dist = NavalTactics.TORPEDO_RANGE * 0.6;
                w.aim = focus.id();
                continue;
            }
            Warship struck = struckNear(b, w, 30);
            if (struck != null && w != lead) {
                w.ai.set(Order.CLOSE, struck.id());
                w.ai.dist = 6;
                continue;
            }
            Warship t = focus != null && NavalBattle.dist(w, focus) < NavalTactics.LONG_RANGE * NavalTactics.reach(w.cls) ? focus : b.nearestEnemy(w, false);
            if (t == null) continue;
            w.aim = t.id();
            double dt = NavalBattle.dist(w, t);
            if (w != lead && dt < 30 && t.ship.crew < NavalTactics.BOARD_CREW
                    && w.boarders() > NavalTactics.BOARD_ODDS * t.boarders() * NavalTactics.boardDefence(t.cls)) {
                w.ai.set(Order.BOARD, t.id());
                switchAmmo(b, w, Ammo.GRAPE);
                continue;
            }
            switchAmmo(b, w, ammoFor(b, w, t, dt));
        }
    }

    /** the shot for target t at d blocks: round at iron, grape close, chain at a sailing ship that runs, shell at oak */
    public static Ammo ammoFor(NavalBattle b, Warship w, Warship t, double d) {
        if (NavalTactics.armoured(t.cls)) return Ammo.ROUND;
        if (d < Ammo.GRAPE.reach() * 0.75 && t.ship.crew > 0.3) return Ammo.GRAPE;           // hull-to-hull: sweep her decks
        boolean running = t.plan().order == Order.FLEE;
        if (NavalTactics.sails(t.cls) && running && d < Ammo.CHAIN.reach() * 0.9 && t.ship.sails > 0.3) return Ammo.CHAIN;
        if (d < Ammo.SHELL.reach() * 0.95) return Ammo.SHELL;
        return Ammo.ROUND;
    }

    /**
     * change her shot, but not while a loaded battery is about to fire with what it has (a change draws the charges
     * and reloads them)
     */
    static void switchAmmo(NavalBattle b, Warship w, Ammo a) {
        if (w.ammo == a) return;
        for (NavalTactics.Slot s : NavalTactics.Slot.values()) {
            int i = s.ordinal();
            if (w.battery.weight(s) > 0 && w.guns[i] > 0.01 && w.reload[i] < w.battery.reload(s) * 0.5 && b.target(w, s) != null) return;
        }
        setAmmo(w, a);
    }

    /** a change of shot: every battery reloads */
    public static void setAmmo(Warship w, Ammo a) {
        if (w.ammo == a) return;
        w.ammo = a;
        for (NavalTactics.Slot s : NavalTactics.Slot.values())
            w.reload[s.ordinal()] = Math.max(w.reload[s.ordinal()], w.battery.reload(s) * 0.6);
    }

    static Warship struckNear(NavalBattle b, Warship w, double r) {
        Warship best = null;
        for (Warship e : b.ships)
            if (e.struck && !e.sunk && e.side != w.side && NavalBattle.dist(w, e) < r && (best == null || NavalBattle.dist(w, e) < NavalBattle.dist(w, best))) best = e;
        return best;
    }
}
