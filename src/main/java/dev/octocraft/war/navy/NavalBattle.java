package dev.octocraft.war.navy;

import dev.octocraft.war.navy.NavalTactics.Ammo;
import dev.octocraft.war.navy.NavalTactics.Slot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * A sea battle fought ship by ship, in real time: when hostile fleets meet (Fleets.battles, NavalBattles), every
 * ship of theirs becomes a unit with her own place, heading and way on her, her own orders, guns, crew and morale.
 *
 * <ul>
 *   <li>Under sail she makes the same speed on every heading (there is no wind in the mod) for no coal; a steamer burns
 *   coal, more at full ahead; a ship with both uses whichever is faster, or the one she is told to.</li>
 *   <li>Her guns bear in arcs ({@link NavalTactics#inArc}): the broadsides abeam, a few chasers at bow and stern, an
 *   ironclad's or monitor's turrets nearly all round; each battery reloads on its own. Fire from ahead or astern of
 *   a ship rakes her (crossing her T): more hull, far more crew and guns, and a blow to morale.</li>
 *   <li>Each kind of shot ({@link Ammo}) does its own harm: round shot the hull, chain the rigging, grape the crew,
 *   shell wooden hulls and fire; armour turns most of it ({@link NavalTactics#penetration}).</li>
 *   <li>She can be holed (leaks), fired (it spreads; the magazine may go up), dismasted, have her guns dismounted and
 *   her crew cut down; she sinks at no hull. Her crew's morale falls with all that and with friends lost, rises near
 *   the flagship and with the enemy beaten; broken, she strikes her colours. A struck ship, or one carried by
 *   boarding, is a prize: she changes hands with a prize crew.</li>
 * </ul>
 * Ships with no order of the player's are fought by their admiral or, without one, each by her captain
 * ({@link NavalAi}). The simulation needs no server (the devtests run it directly); NavalBattles ties it to the fleets.
 * Angles are map degrees: 0 is east (+x), 90 south (+z); a positive bearing off the bow is to starboard.
 */
public final class NavalBattle {
    public final UUID id = UUID.randomUUID();
    public final List<Warship> ships = new ArrayList<>();
    /** what each fleet's commander brings (its admiral, or the plain captains): by fleet id */
    public final Map<UUID, Command> commands = new HashMap<>();
    /** each admiral's line: the ship leading it (his flagship, or the strongest when she is gone), kept between decisions */
    public final Map<Object, UUID> leaders = new HashMap<>();
    /** is a point open water (the manager uses the sea mask; devtests the test coast) */
    public BiPredicate<Double, Double> water = (x, z) -> true;
    /** fleets out in the open sea (a monitor's poor platform there) */
    public final java.util.Set<UUID> openSea = new java.util.HashSet<>();
    /** fleets breaking off for home (beaten, or ordered back): their ships left to the AI run */
    public final java.util.Set<UUID> withdrawing = new java.util.HashSet<>();
    public Random rnd = new Random();
    /** seconds fought, and seconds since a shot was fired */
    public double time, quiet;
    public boolean over;
    /** what happened this step, for the manager (messages, moving ships between fleets) and the devtests */
    public final List<Event> events = new ArrayList<>();
    /** the shots of the last two seconds, for the map and the world: from, to, the slot, when */
    public final List<Shot> shots = new ArrayList<>();
    /** where it is fought (a town's name), for the reports */
    public String place = "";
    /** the tally by side: salvoes fired, hull points knocked off the enemy, raking salvoes */
    public final double[] salvoes = new double[2], harm = new double[2], raked = new double[2];
    private double thought = -99;

    public record Event(Kind kind, Warship ship, Warship by) {}

    public enum Kind { SUNK, STRUCK, CAPTURED, EXPLODED, RAKED, BOARDED, REPELLED, ESCAPED, SCUTTLED, TORPEDOED }

    public record Shot(UUID from, UUID to, Slot slot, Ammo ammo, double time, boolean rake) {}

    /** what a fleet's commander gives his ships: an admiral's skills, or the plain defaults of captains on their own */
    public static final class Command {
        /** an admiral fights the ships with no orders of the player's (false: their captains do, each on her own) */
        public boolean ai;
        public UUID admiral, flagship;
        public String name = "";
        public double fireMul = 1, takenMul = 1, reloadMul = 1, accuracy = 1, morale = 0, turnMul = 1, speedMul = 1,
                burnMul = 1, range = NavalTactics.RANGE_NORMAL, flee = 0;
    }

    /** a player's (or the AI's) order for one ship */
    public enum Order {
        /** none of the player's: her admiral or captain fights her */
        AUTO,
        /** to a point, then turn to a heading (NaN: any) and heave to */
        MOVE,
        /** keep station on another ship (offsets ahead and to starboard of her) */
        FOLLOW,
        /** heave to where she is */
        HOLD,
        /** close with a ship and fight her broadside to broadside at a range */
        CLOSE,
        /** keep a distance from a ship, broadside on */
        KEEP,
        /** run from the enemy */
        FLEE,
        /** lay her alongside a ship and board */
        BOARD,
        /** (the AI) steer a heading */
        STEER
    }

    public static final class Plan {
        public Order order = Order.AUTO;
        public double tx, tz, heading = Double.NaN, dist, offF, offR;
        public UUID target;

        public void set(Order o, UUID target) {
            order = o;
            this.target = target;
        }
    }

    public enum Propulsion { AUTO, SAIL, STEAM }

    /** one ship in the battle */
    public static final class Warship {
        public final Fleet.Ship ship;
        public final ShipClass cls;
        public final NavalTactics.Battery battery;
        public UUID fleet, nation;
        public int side;
        public double x, z, heading, speed;
        public double morale = NavalTactics.MORALE, fire, leaks;
        /** each slot's guns still mounted (a share), and the seconds until it is loaded */
        public final double[] guns = {1, 1, 1, 1, 1, 1}, reload = new double[6];
        /** torpedoes left */
        public int torpedoes;
        public Ammo ammo = Ammo.ROUND;
        public boolean fireAtWill = true;
        public Propulsion propulsion = Propulsion.AUTO;
        public double throttle = 1;
        /** the player's order (AUTO: none) and the AI's plan */
        public final Plan order = new Plan(), ai = new Plan();
        /** the ship she prefers to fire on (the player's or the AI's), or null */
        public UUID aim;
        public boolean struck, sunk, out, prize;
        /** the ship she is grappled with and boarding, or null; seconds an enemy has lain by her since she struck */
        public UUID boarding;
        public double taking;
        public double lastHit = -99;
        /** the side's ship she struck to keeps her: who has her (for the reports) */
        public boolean flagship, steaming;

        public Warship(Fleet.Ship ship, UUID fleet, UUID nation, int side) {
            this.ship = ship;
            this.cls = ship.cls;
            this.battery = NavalTactics.battery(ship.cls);
            this.torpedoes = ship.cls.torpedoes();
            this.fleet = fleet;
            this.nation = nation;
            this.side = side;
            for (Slot s : Slot.values()) if (battery.weight(s) > 0) reload[s.ordinal()] = battery.reload(s) * 0.3;   // a first broadside ready soon
        }

        public UUID id() { return ship.id; }

        public double hull() { return Math.max(0, ship.hp / cls.hp); }

        public double crew() { return ship.crew; }

        public double sails() { return NavalTactics.sails(cls) ? ship.sails : 0; }

        /** still fighting: afloat, colours flying, not escaped */
        public boolean active() { return !sunk && !struck && !out; }

        /** a warship (not a transport) */
        public boolean armed() { return battery.broadside() + battery.turret() >= 2 || cls.torpedoes() > 0; }

        /** a submarine, below */
        public boolean submerged() { return cls == ShipClass.SUBMARINE && !struck; }

        /** men able to board or repel boarders, marines counting more */
        public double boarders() {
            return NavalTactics.crew(cls) * ship.crew * (1 + (NavalTactics.MARINE_WEIGHT - 1) * NavalTactics.marines(cls)) * (0.5 + morale);
        }

        /** her player order, or the AI's when she has none */
        public Plan plan() { return order.order == Order.AUTO ? ai : order; }
    }

    // ------------------------------------------------------------------------------------------- setting up

    /** a fleet's ships join, in line ahead astern of the fleet's position along its heading */
    public void join(Fleet f, int side, Command c) {
        commands.put(f.id, c);
        double h = f.heading, hr = Math.toRadians(h);
        int i = 0;
        for (Fleet.Ship s : f.ships) {
            if (find(s.id) != null) continue;
            Warship w = new Warship(s, f.id, f.nation, side);
            double[] at = f.formation.place(i);                    // as she sailed, unless that is ashore
            for (int go = 0; go < 2; go++) {
                w.x = f.x - (Math.cos(hr) * at[0] + Math.sin(hr) * at[1]) * NavalTactics.SPACING;
                w.z = f.z - (Math.sin(hr) * at[0] - Math.cos(hr) * at[1]) * NavalTactics.SPACING;
                if (water == null || water.test(w.x, w.z)) break;
                at = Formation.COLUMN.place(i);
            }
            w.heading = h;
            w.flagship = s.id.equals(c.flagship);
            w.morale = baseMorale(w);
            w.speed = maxSpeed(w) * 0.5;
            ships.add(w);
            i++;
        }
    }

    public Command command(Warship w) {
        Command c = commands.get(w.fleet);
        return c == null ? DEFAULT : c;
    }

    private static final Command DEFAULT = new Command();

    double baseMorale(Warship w) { return Math.min(1, NavalTactics.MORALE + command(w).morale); }

    public Warship find(UUID id) {
        if (id == null) return null;
        for (Warship w : ships) if (w.id().equals(id)) return w;
        return null;
    }

    public List<Warship> side(int s) {
        List<Warship> out = new ArrayList<>();
        for (Warship w : ships) if (w.side == s) out.add(w);
        return out;
    }

    public int active(int side) {
        int n = 0;
        for (Warship w : ships) if (w.side == side && w.active()) n++;
        return n;
    }

    public boolean hostile(Warship a, Warship b) { return a.side != b.side; }

    // ------------------------------------------------------------------------------------------- geometry

    /** a - b in degrees, -180..180 */
    public static double diff(double a, double b) {
        double d = ((a - b) % 360 + 540) % 360 - 180;
        return d == -180 ? 180 : d;
    }

    public static double bearing(double x0, double z0, double x1, double z1) { return Math.toDegrees(Math.atan2(z1 - z0, x1 - x0)); }

    public static double dist(Warship a, Warship b) { return Math.hypot(a.x - b.x, a.z - b.z); }

    /** where b lies off a's bow (degrees, positive to starboard) */
    public static double offBow(Warship a, Warship b) { return diff(bearing(a.x, a.z, b.x, b.z), a.heading); }

    /** raked: b fires from within the cone off a's bow or stern */
    public static boolean rakes(Warship b, Warship a) {
        double o = Math.abs(offBow(a, b));
        return o <= NavalTactics.RAKE_CONE || o >= 180 - NavalTactics.RAKE_CONE;
    }

    // ------------------------------------------------------------------------------------------- sailing

    /** her sail speed's base: a sailing ship's own, a steam-and-sail ship's under canvas alone */
    static double sailBase(ShipClass c) { return c.sail() ? c.speed : NavalTactics.sails(c) ? 0.6 : 0; }

    /** blocks a second under sail, the same on every heading (0 for a ship with no sails) */
    public double sailSpeed(Warship w) {
        if (!NavalTactics.sails(w.cls)) return 0;
        Command c = command(w);
        return sailBase(w.cls) * NavalTactics.PACE * (0.15 + 0.85 * w.ship.sails) * condition(w) * c.speedMul;
    }

    /** blocks a second under steam (0: no engine or no coal) */
    public double steamSpeed(Warship w) {
        if (!NavalTactics.engine(w.cls) || w.ship.coal <= 0) return 0;
        double open = w.cls.coastal() && openSea.contains(w.fleet) ? ShipClass.OPEN_SEA_SPEED : 1;
        return w.cls.speed * NavalTactics.PACE * condition(w) * command(w).speedMul * open * (w.throttle >= 0.99 ? 1 : NavalTactics.HALF_AHEAD);
    }

    /** a battered, flooding ship is slower */
    static double condition(Warship w) { return (0.6 + 0.4 * w.hull()) * (1 - 0.3 * Math.min(1, w.leaks)); }

    /** her best speed now, by the propulsion chosen (and whether she steams for it) */
    public double maxSpeed(Warship w) {
        double sail = w.propulsion == Propulsion.STEAM && w.ship.coal > 0 ? 0 : sailSpeed(w);
        double steam = w.propulsion == Propulsion.SAIL && NavalTactics.sails(w.cls) ? 0 : steamSpeed(w);
        w.steaming = steam > sail;
        return Math.max(sail, steam);
    }

    /** she goes under canvas, not steam */
    boolean underSail(Warship w) {
        return NavalTactics.sails(w.cls) && (w.propulsion == Propulsion.SAIL || steamSpeed(w) <= 0
                || w.propulsion == Propulsion.AUTO && sailSpeed(w) >= steamSpeed(w));
    }

    // ------------------------------------------------------------------------------------------- the step

    /** dt seconds of battle */
    public void step(double dt) {
        events.clear();
        time += dt;
        quiet += dt;
        shots.removeIf(s -> time - s.time() > 2);
        if (time - thought >= NavalTactics.THINK) {
            thought = time;
            NavalAi.think(this);
        }
        for (Warship w : ships) if (!w.sunk && !w.out) sail(w, dt);
        separate();
        for (Warship w : ships) if (w.active() && w.fireAtWill) gunnery(w, dt);
        for (Warship w : ships) if (w.active() && w.boarding != null) board(w, dt);
        for (Warship w : ships) if (!w.sunk) damage(w, dt);
        possession(dt);
        for (Warship w : ships) {
            if (!w.active()) continue;
            Warship e = nearestEnemy(w, false);
            if (e == null || dist(w, e) > NavalTactics.DISENGAGE) {
                if (e != null) {
                    w.out = true;
                    events.add(new Event(Kind.ESCAPED, w, null));
                }
            }
        }
        boolean near = false;
        for (Warship a : ships)
            if (a.active())
                for (Warship b : ships) if (b.active() && hostile(a, b) && dist(a, b) < NavalTactics.LONG_RANGE * 1.6 * Math.max(NavalTactics.reach(a.cls), NavalTactics.reach(b.cls))) near = true;
        if (active(0) == 0 || active(1) == 0 || !near && quiet > NavalTactics.QUIET) over = true;
    }

    // ------------------------------------------------------------------------------------------- the helm

    private void sail(Warship w, double dt) {
        double wantH = w.heading, wantV;
        double max = maxSpeed(w);
        if (w.struck) {
            w.speed = Math.max(0, w.speed - NavalTactics.ACCEL * dt);
        } else {
            Warship grappled = find(w.boarding);
            if (grappled != null) {                                      // lashed together
                w.speed = grappled.speed = 0;
                return;
            }
            double[] hv = navigate(w, w.plan(), max);
            wantH = avoidLand(w, hv[0]);
            wantV = Math.min(max, hv[1]);
            if (underSail(w)) wantV = Math.max(wantV, max * NavalTactics.HOVE_TO);
            double turn = NavalTactics.turnRate(w.cls) * command(w).turnMul * (0.5 + 0.5 * w.crew())
                    * (underSail(w) ? 0.4 + 0.6 * w.ship.sails : 1) * (0.35 + 0.65 * Math.min(1, w.speed / 1.5)) * dt;
            double d = diff(wantH, w.heading);
            w.heading = norm(w.heading + Math.max(-turn, Math.min(turn, d)));
            w.speed += Math.max(-NavalTactics.ACCEL * dt * 2, Math.min(NavalTactics.ACCEL * dt, wantV - w.speed));
            w.speed = Math.max(0, Math.min(w.speed, Math.max(max, 0)));
        }
        double hr = Math.toRadians(w.heading), step = w.speed * dt;
        double nx = w.x + Math.cos(hr) * step, nz = w.z + Math.sin(hr) * step;
        if (step > 0 && !water.test(nx, nz)) {
            w.speed *= 0.3;                                               // touching ground: she bears away
            w.heading = norm(w.heading + 25 * dt);
        } else {
            w.x = nx;
            w.z = nz;
        }
        if (w.steaming && step > 0) {                                     // coal: by the block, more at full ahead
            Command c = command(w);
            double open = w.cls.coastal() && openSea.contains(w.fleet) ? ShipClass.OPEN_SEA_BURN : 1;
            w.ship.coal = Math.max(0, w.ship.coal - w.cls.burn() * step / 1000 * (w.throttle >= 0.99 ? NavalTactics.FULL_BURN : 1) * c.burnMul * open);
        }
    }

    static double norm(double a) { return ((a % 360) + 360) % 360; }

    /** a heading clear of the land ahead: the wanted one, else turned by more and more either way */
    private double avoidLand(Warship w, double h) {
        for (double off : new double[] {0, 25, -25, 50, -50, 80, -80, 120, -120}) {
            double r = Math.toRadians(h + off);
            if (water.test(w.x + Math.cos(r) * 20, w.z + Math.sin(r) * 20) && water.test(w.x + Math.cos(r) * 8, w.z + Math.sin(r) * 8)) return h + off;
        }
        return h;
    }

    /** ships don't sail through each other (except two grappled) */
    private void separate() {
        for (int i = 0; i < ships.size(); i++)
            for (int j = i + 1; j < ships.size(); j++) {
                Warship a = ships.get(i), b = ships.get(j);
                if (a.sunk || b.sunk || a.out || b.out) continue;
                double d = dist(a, b);
                if (d >= 4 || d < 1e-6) continue;
                double push = (4 - d) / 2, ux = (a.x - b.x) / d, uz = (a.z - b.z) / d;
                a.x += ux * push;
                a.z += uz * push;
                b.x -= ux * push;
                b.z -= uz * push;
            }
    }

    /** {heading, speed} wanted by a plan */
    double[] navigate(Warship w, Plan p, double max) {
        Warship t = find(p.target);
        switch (p.order) {
            case MOVE -> {
                double d = Math.hypot(p.tx - w.x, p.tz - w.z);
                if (d > 8) return new double[] {bearing(w.x, w.z, p.tx, p.tz), Math.min(max, max * (0.35 + d / 30))};
                if (!Double.isNaN(p.heading)) return new double[] {p.heading, Math.abs(diff(p.heading, w.heading)) > 10 ? max * 0.3 : 0};
                return new double[] {w.heading, 0};
            }
            case HOLD -> { return new double[] {Double.isNaN(p.heading) ? w.heading : p.heading, 0}; }
            case STEER -> { return new double[] {p.heading, max * (p.dist > 0 ? p.dist : 1)}; }
            case FOLLOW -> {
                if (t == null || t.sunk || t.side != w.side) return new double[] {w.heading, max};
                double hr = Math.toRadians(t.heading), rr = Math.toRadians(t.heading + 90);
                double sx = t.x + Math.cos(hr) * p.offF + Math.cos(rr) * p.offR, sz = t.z + Math.sin(hr) * p.offF + Math.sin(rr) * p.offR;
                double d = Math.hypot(sx - w.x, sz - w.z);
                // ahead of station: ease off; astern of it: crowd on
                double along = (sx - w.x) * Math.cos(hr) + (sz - w.z) * Math.sin(hr);
                double v = Math.max(max * 0.35, Math.min(max, t.speed + along * 0.25));
                if (d < 5) return new double[] {t.heading, v};
                double h = bearing(w.x, w.z, sx, sz);
                if (along < -3) h = t.heading + Math.max(-60, Math.min(60, diff(h, t.heading)));   // overshot: fall back into line
                return new double[] {h, d > 20 ? max : v};
            }
            case CLOSE, KEEP -> {
                if (t == null || t.sunk || t.side == w.side) return new double[] {w.heading, max};
                double want = p.dist > 0 ? p.dist : p.order == Order.CLOSE ? 20 : 55;
                if (t.struck && t.side != w.side) want = 6;                  // to take possession
                return new double[] {engage(w, t, want), max};
            }
            case BOARD -> {
                if (t == null || t.sunk || t.side == w.side) return new double[] {w.heading, max};
                double lead = Math.min(4, dist(w, t) / Math.max(1, w.speed));
                double hr = Math.toRadians(t.heading);
                return new double[] {bearing(w.x, w.z, t.x + Math.cos(hr) * t.speed * lead, t.z + Math.sin(hr) * t.speed * lead), max};
            }
            case FLEE -> {
                double ex = 0, ez = 0;
                int n = 0;
                for (Warship e : ships) if (e.active() && hostile(e, w)) { ex += e.x; ez += e.z; n++; }
                if (n == 0) return new double[] {w.heading, max};
                double away = bearing(ex / n, ez / n, w.x, w.z);
                return new double[] {away, max};
            }
            default -> { return new double[] {w.heading, max * 0.5}; }
        }
    }

    /** the heading that brings t abeam (on the side she lies on now) at {@code want} blocks: closing or opening by up to 40 degrees */
    public double engage(Warship w, Warship t, double want) {
        double brg = bearing(w.x, w.z, t.x, t.z), d = dist(w, t);
        double rb = diff(brg, w.heading);
        boolean turret = w.battery.turret() > w.battery.broadside();
        double side = rb >= 0 ? 1 : -1;
        double beam = brg - side * 90;
        double err = (d - want) / Math.max(5, want);
        double corr = Math.max(-40, Math.min(turret ? 60 : 40, err * 60));
        // far off: make for her; a squadron in hand comes down obliquely, a captain on his own bows-on (and is raked)
        if (d > want * 2.5) corr = w.order.order == Order.AUTO && !command(w).ai ? NavalTactics.CAPTAIN_APPROACH : NavalTactics.APPROACH;
        return beam + side * corr;
    }

    // ------------------------------------------------------------------------------------------- the guns

    private void gunnery(Warship w, double dt) {
        for (Slot s : Slot.values()) {
            int i = s.ordinal();
            if (w.battery.weight(s) <= 0 || w.guns[i] <= 0.01 || s == Slot.TORPEDO && w.torpedoes <= 0) continue;
            w.reload[i] = Math.max(0, w.reload[i] - dt);
            if (w.reload[i] > 0) continue;
            Warship t = target(w, s);
            if (t == null) continue;
            fire(w, s, t);
        }
    }

    /** whom slot s of ship w fires on: her chosen target if it bears, else the nearest enemy that does */
    Warship target(Warship w, Slot s) {
        if (s == Slot.TORPEDO) {                                          // kept for a ship worth one: the biggest that bears
            Warship big = null;
            for (Warship e : ships)
                if (e.active() && hostile(w, e) && !e.submerged() && (e.cls.hp >= 180 || e.cls.transport()) && bears(w, s, e)
                        && (big == null || e.cls.hp > big.cls.hp)) big = e;
            return big;
        }
        Warship pick = find(w.aim);
        if (pick != null && bears(w, s, pick)) return pick;
        Warship best = null;
        double bd = Double.MAX_VALUE;
        for (Warship e : ships) {
            if (!e.active() || !hostile(w, e) || !bears(w, s, e)) continue;
            double d = dist(w, e);
            if (d < bd) { bd = d; best = e; }
        }
        return best;
    }

    /** slot s of w can fire on t: in range of her shot and in the slot's arc (port and starboard each their own side) */
    public boolean bears(Warship w, Slot s, Warship t) {
        if (!t.active()) return false;
        double d = dist(w, t);
        if (d > (s == Slot.TORPEDO ? NavalTactics.TORPEDO_RANGE : NavalTactics.reach(w.cls, w.ammo))) return false;
        if (t.submerged() && d > (w.cls.hunter() ? NavalTactics.HUNTED : NavalTactics.SUBMERGED)) return false;
        double ob = offBow(w, t);
        if (s == Slot.PORT && ob > 0 || s == Slot.STARBOARD && ob < 0) return false;
        return NavalTactics.inArc(w.cls, s, ob) && !masked(w, t);
    }

    /** a friendly ship lies in the line of fire from w to t (a crowded melee masks its own guns; a line does not) */
    public boolean masked(Warship w, Warship t) {
        double dx = t.x - w.x, dz = t.z - w.z, len = Math.hypot(dx, dz);
        if (len < 1e-6) return false;
        for (Warship f : ships) {
            if (f == w || f == t || f.sunk || f.out || f.side != w.side) continue;
            double along = ((f.x - w.x) * dx + (f.z - w.z) * dz) / len;
            if (along <= 2 || along >= len - 2) continue;
            double across = Math.abs((f.x - w.x) * dz - (f.z - w.z) * dx) / len;
            if (across < NavalTactics.MASK) return true;
        }
        return false;
    }

    /** the share of a salvo that hits */
    public double hitShare(Warship w, Warship t) {
        double d = dist(w, t), reach = NavalTactics.reach(w.cls, w.ammo);
        double range = 1 - NavalTactics.RANGE_FALLOFF * Math.pow(Math.min(1, d / reach), 1.5);
        double sea = !w.cls.coastal() ? 1 : openSea.contains(w.fleet) ? ShipClass.OPEN_SEA_FIRE : ShipClass.INSHORE_FIRE;
        return NavalTactics.ACCURACY * range * NavalTactics.size(t.cls) * (0.6 + 0.4 * w.crew()) * command(w).accuracy * sea;
    }

    /** a salvo from slot s of w at t (the dice: 0.75..1.25 of the expected harm) */
    public void fire(Warship w, Slot s, Warship t) {
        if (s == Slot.TORPEDO) {
            torpedo(w, t);
            return;
        }
        double luck = 0.75 + 0.5 * rnd.nextDouble();
        double hits = w.battery.weight(s) * w.guns[s.ordinal()] * hitShare(w, t) * luck;
        hit(w, s, t, hits, w.ammo);
        quiet = 0;
        salvoes[w.side]++;
        Command c = command(w);
        w.reload[s.ordinal()] = w.battery.reload(s) * c.reloadMul / (NavalTactics.CREW_RELOAD_FLOOR + (1 - NavalTactics.CREW_RELOAD_FLOOR) * w.crew())
                * (1 + 0.3 * w.fire);
    }

    /** a torpedo at t: a near, slow, big ship is hard to miss, a fast one dodges; armour is no help below the water */
    void torpedo(Warship w, Warship t) {
        w.torpedoes--;
        w.reload[Slot.TORPEDO.ordinal()] = NavalTactics.TORPEDO_RELOAD * command(w).reloadMul;
        quiet = 0;
        salvoes[w.side]++;
        double chance = NavalTactics.TORPEDO_HIT * NavalTactics.size(t.cls) * (1 - 0.5 * dist(w, t) / NavalTactics.TORPEDO_RANGE)
                * (1 - 0.4 * Math.min(1, t.speed / (NavalTactics.PACE * 1.4))) * command(w).accuracy;
        shots.add(new Shot(w.id(), t.id(), Slot.TORPEDO, Ammo.SHELL, time, false));
        if (rnd.nextDouble() >= chance) return;
        double hull = NavalTactics.TORPEDO_HULL * (0.75 + 0.5 * rnd.nextDouble()) * command(t).takenMul;
        t.ship.hp -= hull;
        harm[w.side] += hull;
        t.leaks = Math.min(2, t.leaks + NavalTactics.TORPEDO_LEAK);
        t.ship.crew = Math.max(0, t.ship.crew - 0.05);
        t.morale -= 0.18;
        t.lastHit = time;
        events.add(new Event(Kind.TORPEDOED, t, w));
    }

    /** {@code hits} (gun weight that struck home) of shot {@code a} from w's slot s on t: the harm done */
    public void hit(Warship w, Slot s, Warship t, double hits, Ammo a) {
        boolean rake = rakes(w, t);
        double ob = Math.abs(offBow(t, w));
        boolean stern = ob >= 180 - NavalTactics.RAKE_CONE;
        double rh = rake ? NavalTactics.RAKE_HULL * (stern ? NavalTactics.RAKE_STERN : 1) : 1;
        double rc = rake ? NavalTactics.RAKE_CREW * (stern ? NavalTactics.RAKE_STERN : 1) : 1;
        double rg = rake ? NavalTactics.RAKE_GUNS : 1;
        double pen = NavalTactics.penetration(w.cls, t.cls, a);
        boolean iron = NavalTactics.armoured(t.cls);
        double size = Math.max(0.5, t.cls.hp / 260);
        double hull = hits * NavalTactics.HULL_DAMAGE * a.hull * pen * rh * command(w).fireMul * command(t).takenMul * NavalTactics.quickFirers(w.cls, t.cls);
        t.ship.hp -= hull;
        harm[w.side] += hull;
        if (rake) raked[w.side]++;
        if (a == Ammo.ROUND || a == Ammo.SHELL) t.leaks += NavalTactics.LEAK * hull / t.cls.hp;
        double crew = hits * NavalTactics.CREW_DAMAGE * a.crew * (iron ? pen : 1) * rc / size * (0.5 + 0.5 * t.ship.crew);
        t.ship.crew = Math.max(0, t.ship.crew - crew);
        t.morale -= NavalTactics.CASUALTY_MORALE * crew;
        if (NavalTactics.sails(t.cls)) t.ship.sails = Math.max(0, t.ship.sails - hits * NavalTactics.SAIL_DAMAGE * a.sails / size);
        double g = hits * NavalTactics.GUN_DAMAGE * a.guns * pen * rg / size;
        Slot facing = ob <= 30 ? Slot.BOW : ob >= 150 ? Slot.STERN : offBow(t, w) > 0 ? Slot.STARBOARD : Slot.PORT;
        t.guns[facing.ordinal()] = Math.max(0, t.guns[facing.ordinal()] - g);
        if (t.battery.turret() > 0) t.guns[Slot.TURRET.ordinal()] = Math.max(0, t.guns[Slot.TURRET.ordinal()] - g * 0.5);
        t.fire = Math.min(1, t.fire + hits * NavalTactics.FIRE_START * a.fire * (t.cls.steel() ? 0.2 : 1));
        if (rake) {
            t.morale -= NavalTactics.RAKE_MORALE;
            events.add(new Event(Kind.RAKED, t, w));
        }
        t.lastHit = time;
        shots.add(new Shot(w.id(), t.id(), s, a, time, rake));
    }

    // ------------------------------------------------------------------------------------------- harm over time

    private void damage(Warship w, double dt) {
        // fire: grows, fought by the crew, spreads to wooden ships alongside, may reach the magazine
        if (w.fire > 0) {
            w.fire = Math.max(0, Math.min(1, w.fire + (NavalTactics.FIRE_GROW * w.fire - NavalTactics.FIRE_FIGHT * w.ship.crew * (w.struck ? 0.5 : 1)) * dt));
            w.ship.hp -= NavalTactics.FIRE_HULL * w.cls.hp * w.fire * dt;
            w.ship.crew = Math.max(0, w.ship.crew - NavalTactics.FIRE_CREW * w.fire * dt);
            w.morale -= NavalTactics.FIRE_MORALE * w.fire * dt;
            for (Warship o : ships)
                if (o != w && !o.sunk && !o.cls.steel() && dist(o, w) < NavalTactics.SPREAD_RANGE
                        && rnd.nextDouble() < NavalTactics.SPREAD * w.fire * dt) o.fire = Math.min(1, o.fire + 0.1);
            if (w.fire > NavalTactics.MAGAZINE_AT && rnd.nextDouble() < NavalTactics.MAGAZINE * w.fire * dt) {
                explode(w);
                return;
            }
        }
        // leaks: the sea comes in, the pumps fight it
        if (w.leaks > 0) {
            w.ship.hp -= NavalTactics.LEAK_RATE * w.cls.hp * w.leaks * dt;
            w.leaks = Math.max(0, w.leaks - NavalTactics.PUMP * w.ship.crew * dt);
        }
        if (w.ship.hp <= 0) {
            sink(w, Kind.SUNK);
            return;
        }
        if (!w.active()) return;
        // morale: the hull, the flag, the rally when the firing slackens
        double base = baseMorale(w);
        if (w.hull() < 0.33) w.morale -= NavalTactics.HULL_MORALE * dt;
        Warship flag = null;
        for (Warship o : ships) if (o.flagship && o.side == w.side && o.active() && o != w) flag = o;
        if ((flag != null && dist(flag, w) < NavalTactics.FLAG_RANGE || w.flagship) && w.morale < base + 0.1) w.morale += NavalTactics.FLAG_MORALE * dt;
        if (time - w.lastHit > 10 && w.morale < base) w.morale += NavalTactics.RALLY * dt;
        if (active(w.side) > 0 && active(1 - w.side) > 0 && strength(w.side) > 1.5 * strength(1 - w.side)) w.morale += 0.002 * dt;
        w.morale = Math.max(0, Math.min(1, w.morale));
        if (w.morale < NavalTactics.STRIKE || w.hull() < 0.08 && w.morale < 0.35) strike(w);
    }

    /** the fighting power of a side (its active ships' hull and guns) */
    public double strength(int side) {
        double s = 0;
        for (Warship w : ships) if (w.side == side && w.active()) s += w.ship.hp * (1 + (w.battery.broadside() + w.battery.turret()) / 10);
        return s;
    }

    private void strike(Warship w) {
        if (w.struck) return;
        w.struck = true;
        w.boarding = null;
        w.aim = null;
        events.add(new Event(Kind.STRUCK, w, null));
        shaken(w, NavalTactics.FRIEND_LOST * 0.75);
    }

    void sink(Warship w, Kind how) {
        if (w.sunk) return;
        w.sunk = true;
        w.struck = false;
        w.ship.hp = 0;
        w.speed = 0;
        events.add(new Event(how, w, null));
        shaken(w, NavalTactics.FRIEND_LOST);
        for (Warship o : ships) if (w.id().equals(o.boarding)) o.boarding = null;
    }

    private void explode(Warship w) {
        events.add(new Event(Kind.EXPLODED, w, null));
        for (Warship o : ships)
            if (o != w && !o.sunk && dist(o, w) < NavalTactics.BLAST_RANGE) {
                o.ship.hp -= o.cls.hp * NavalTactics.BLAST * (1 - dist(o, w) / NavalTactics.BLAST_RANGE);
                o.ship.crew = Math.max(0, o.ship.crew - 0.08);
                o.morale -= 0.1;
                if (!NavalTactics.armoured(o.cls)) o.fire = Math.min(1, o.fire + 0.3);
            }
        sink(w, Kind.EXPLODED);
    }

    /** a ship lost (sunk or struck): her friends near her lose heart, her enemies near take it */
    private void shaken(Warship w, double amount) {
        for (Warship o : ships) {
            if (o == w || !o.active() || dist(o, w) > NavalTactics.FRIEND_RANGE) continue;
            o.morale += o.side == w.side ? -amount : NavalTactics.ENEMY_LOST;
            o.morale = Math.min(1, o.morale);
        }
    }

    // ------------------------------------------------------------------------------------------- boarding and prizes

    private void board(Warship w, double dt) {
        Warship t = find(w.boarding);
        if (t == null || t.sunk || t.side == w.side || dist(w, t) > NavalTactics.BOARD_RANGE * 1.5) {
            w.boarding = null;
            return;
        }
        if (t.struck) {
            capture(t, w);
            return;
        }
        double a = w.boarders(), d = t.boarders() * NavalTactics.boardDefence(t.cls);
        double sum = Math.max(1e-6, a + d);
        double def = NavalTactics.boardDefence(t.cls);                // behind iron the defenders are hard to get at
        double lossT = NavalTactics.BOARD_LOSS * a / sum * dt / def, lossW = NavalTactics.BOARD_LOSS * d / sum * dt;
        t.ship.crew = Math.max(0, t.ship.crew - lossT * Math.max(0.2, t.ship.crew));
        w.ship.crew = Math.max(0, w.ship.crew - lossW * Math.max(0.2, w.ship.crew));
        t.morale -= NavalTactics.BOARD_MORALE * 2 * a / sum * dt / def;
        w.morale -= NavalTactics.BOARD_MORALE * d / sum * dt;
        if (t.boarders() * NavalTactics.boardDefence(t.cls) < NavalTactics.BOARD_WIN * w.boarders() || t.ship.crew < NavalTactics.BOARD_LAST
                || t.morale < NavalTactics.STRIKE) {
            events.add(new Event(Kind.BOARDED, t, w));
            capture(t, w);
        } else if (a < 0.5 * d || w.morale < NavalTactics.WAVER) {
            w.boarding = null;
            w.morale -= 0.1;
            if (w.order.order == Order.BOARD) w.order.order = Order.AUTO;
            if (w.ai.order == Order.BOARD) w.ai.order = Order.AUTO;
            events.add(new Event(Kind.REPELLED, w, t));
        }
    }

    /** struck ships with an enemy close by for TAKE seconds are taken possession of; boarders grapple when alongside */
    private void possession(double dt) {
        for (Warship w : ships) {
            if (!w.active()) continue;
            Plan p = w.plan();
            if (p.order == Order.BOARD && w.boarding == null) {
                Warship t = find(p.target);
                if (t != null && !t.sunk && t.side != w.side && dist(w, t) <= NavalTactics.BOARD_RANGE) {
                    w.boarding = t.id();
                    w.speed = t.speed = 0;
                }
            }
        }
        for (Warship t : ships) {
            if (!t.struck || t.sunk) continue;
            Warship by = null;
            for (Warship w : ships)
                if (w.active() && w.side != t.side && dist(w, t) < NavalTactics.POSSESSION_RANGE && (by == null || dist(w, t) < dist(by, t))) by = w;
            t.taking = by == null ? 0 : t.taking + dt;
            if (by != null && t.taking >= NavalTactics.TAKE) capture(t, by);
        }
    }

    /** t changes hands: by's side, by's fleet, a prize crew out of by's own, her colours re-hoisted */
    public void capture(Warship t, Warship by) {
        double men = Math.min(NavalTactics.crew(t.cls), NavalTactics.crew(by.cls) * by.ship.crew * NavalTactics.PRIZE_CREW);
        men = Math.max(men, NavalTactics.crew(t.cls) * 0.05);
        by.ship.crew = Math.max(0, by.ship.crew - men / NavalTactics.crew(by.cls));
        t.ship.crew = Math.min(1, men / NavalTactics.crew(t.cls));
        t.side = by.side;
        t.nation = by.nation;
        UUID old = t.fleet;
        t.fleet = by.fleet;
        t.struck = false;
        t.prize = true;
        t.flagship = false;
        t.morale = NavalTactics.PRIZE_MORALE;
        t.order.order = Order.HOLD;
        t.order.heading = Double.NaN;
        t.ai.order = Order.HOLD;
        t.aim = null;
        t.taking = 0;
        t.boarding = null;
        by.boarding = null;
        if (by.order.order == Order.BOARD) by.order.order = Order.AUTO;
        events.add(new Event(Kind.CAPTURED, t, by));
        prizeFrom.put(t.id(), old);
    }

    /** prizes: the fleet each was taken from */
    public final Map<UUID, UUID> prizeFrom = new HashMap<>();

    /** the captor burns a prize (or a struck enemy alongside) rather than keep her */
    public void scuttle(Warship t) {
        if (t.sunk) return;
        sink(t, Kind.SCUTTLED);
    }

    // ------------------------------------------------------------------------------------------- lookups

    public Warship nearestEnemy(Warship w, boolean includeStruck) {
        Warship best = null;
        double bd = Double.MAX_VALUE;
        for (Warship e : ships) {
            if (e.sunk || e.out || !hostile(w, e) || !e.active() && !(includeStruck && e.struck)) continue;
            double d = dist(w, e);
            if (d < bd) { bd = d; best = e; }
        }
        return best;
    }

    /** the fleets in the battle, by side */
    public java.util.Set<UUID> fleets(int side) {
        java.util.Set<UUID> out = new java.util.LinkedHashSet<>();
        for (Warship w : ships) if (w.side == side) out.add(w.fleet);
        return out;
    }
}
