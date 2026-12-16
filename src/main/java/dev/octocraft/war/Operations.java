package dev.octocraft.war;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Relation;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Generals and their armies (playtest Q10): raising, naming, assigning and losing generals, and the operational
 * orders a general carries out with his army (his own division and the divisions attached to him).
 *
 * <p>The player gives the general an operation on the army map; the general gives the divisions their orders,
 * re-thinking every {@link #INTERVAL} ticks with plain sums, no dice, and says why in his log:
 * <ul>
 *   <li><b>Offensive</b> toward a town, an area or an enemy force: he picks the enemy division in and around the
 *   objective nearest his army, weighs the odds (his army's strength against the enemy's there) and attacks with the
 *   whole army together when they are good enough for the risk his orders allow ({@link General.Risk}; an Aggressive general goes in at worse odds, a
 *   Defensive one wants better and digs in rather than attack). With no enemy there he marches on the objective; it is
 *   taken when no enemy division is within its radius (a beaten one falling back out of it doesn't count) and one
 *   of his divisions stands on it. He halts while
 *   ammunition, food or fodder is low (a Logistician waits for less), closes up a straggling army before going on,
 *   sends a badly hurt division back to its home town to refit (it rejoins when whole), and gives up when the army is
 *   spent (a third of the strength it started with). A Cavalry Leader sends his cavalry round the flank and lets it
 *   pursue a beaten enemy whatever the odds.</li>
 *   <li><b>Defend</b> a town or an area: the army takes post round it and digs in, and counter-attacks enemies who
 *   come within the radius when the odds allow.</li>
 *   <li><b>Halt</b> (stand where they are) and <b>Return</b> (march home) end the operation.</li>
 * </ul>
 * A direct order from the player to one of the army's divisions takes it out of the general's hands (its id goes on
 * {@link General#released}) until it is attached or assigned again, or the general is given a new operation.
 */
public final class Operations {
    /** ticks between a general's decisions */
    public static int INTERVAL = 100;
    /** blocks round the objective that count as it */
    public static double RADIUS = 160;
    /** how an Aggressive general and a Defensive one shade the odds their orders ask for ({@link General.Risk}) */
    public static double AGGRESSIVE_ODDS = 0.8, DEFENSIVE_ODDS = 1.2;
    /** a division this hurt is sent back to refit; whole again it rejoins */
    public static double REFIT_ORG = 0.25, REFIT_EQUIPMENT = 0.45, REFITTED = 0.85;
    /** the offensive is spent below this share of the army's starting strength */
    public static double SPENT = 0.35;
    /** blocks: an army spread wider than this round its centre closes up before advancing */
    public static double COHESION = 140;

    private Operations() {}

    // ------------------------------------------------------------------------------------------- lookups

    /** the general commanding division {@code div} (his own or attached), or null */
    public static General commander(WorldSnapshot w, UUID div) {
        for (General g : w.generals) if (g.commands(div)) return g;
        return null;
    }

    public static General general(WorldSnapshot w, UUID nation, String id) {
        for (General g : w.generals) if (g.nation.equals(nation) && g.id.toString().equals(id)) return g;
        return null;
    }

    private static Division division(WorldSnapshot w, UUID id) {
        for (Division d : w.divisions) if (d.id.equals(id)) return d;
        return null;
    }

    /** a rough fighting strength: attack and defence, times what is left of its men, kit, morale and skill */
    public static double power(Division d) {
        DivisionStats s = d.stats();
        return (s.soft + 0.5 * s.breakthrough + 0.5 * s.defence) * Math.max(0, d.equipment) * (0.4 + 0.6 * d.orgShare())
                * (0.8 + 0.4 * d.xp) * Math.min(1, d.men / (double) Math.max(1, d.menRaised)) * Logistics.foodFactor(d);
    }

    /** "3:2" for 1.5: the nearest small fraction */
    public static String odds(double r) {
        if (r <= 0) return "0:1";
        int bp = 1, bq = 1;
        double best = Double.MAX_VALUE;
        for (int q = 1; q <= 4; q++)
            for (int p = 1; p <= 16; p++) {
                double e = Math.abs(Math.log(p / (double) q) - Math.log(r));
                if (e < best - 1e-9) { best = e; bp = p; bq = q; }
            }
        return bp + ":" + bq;
    }

    private static double temper(General g) { return g.has(General.Trait.AGGRESSIVE) ? AGGRESSIVE_ODDS : g.has(General.Trait.DEFENSIVE) ? DEFENSIVE_ODDS : 1; }

    /** the risk a general may take from now on */
    public static String risk(MinecraftServer server, WorldSnapshot w, Nation n, String id, String arg) {
        General g = general(w, n.id, id);
        if (g == null) return "No such general.";
        General.Risk r = Doctrine.parse(General.Risk.class, arg, null);
        if (r == null || r == g.risk) return null;
        g.risk = r;
        g.waitSince = 0;
        say(server, w, g, "Understood: " + r.title.toLowerCase() + " risk. I attack at " + odds(needOdds(g)) + " or better.", server.overworld().getGameTime());
        return null;
    }

    public static double needOdds(General g) {
        return g.risk.odds * temper(g);
    }

    // ------------------------------------------------------------------------------------------- requests

    /** a general for the nation, paid from the treasury; {@code rawName} blank: a period name */
    public static String raise(MinecraftServer server, WorldSnapshot w, Nation n, String rawName) {
        if (w.generals.stream().filter(g -> g.nation.equals(n.id)).count() >= General.MAX_PER_NATION)
            return "The nation has " + General.MAX_PER_NATION + " generals already.";
        if (n.treasury < General.COST)
            return "A general costs " + Math.round(General.COST) + " from the treasury; it holds " + Math.round(n.treasury) + ".";
        Random r = new Random();
        String name;
        if (rawName == null || rawName.isBlank()) name = General.randomName(n.culture, r);
        else {
            name = General.clean(rawName);
            if (name == null) return "A general's name is 1 to " + General.NAME_MAX + " letters, numbers and simple punctuation.";
        }
        General g = new General(UUID.randomUUID(), n.id, name);
        g.traits.addAll(General.randomTraits(r));
        g.rollSkills(r);
        n.treasury -= General.COST;
        w.generals.add(g);
        tell(server, n, "§6" + g.title() + " joins the army (" + g.traitList() + ").");
        return null;
    }

    public static String rename(WorldSnapshot w, Nation n, String id, String rawName) {
        General g = general(w, n.id, id);
        if (g == null) return "No such general.";
        String name = General.clean(rawName);
        if (name == null) return "A general's name is 1 to " + General.NAME_MAX + " letters, numbers and simple punctuation.";
        g.name = name;
        return null;
    }

    public static String dismiss(MinecraftServer server, WorldSnapshot w, Nation n, String id) {
        General g = general(w, n.id, id);
        if (g == null) return "No such general.";
        w.generals.remove(g);
        tell(server, n, g.title() + " retires.");
        return null;
    }

    /**
     * puts general {@code id} at the head of division {@code div} ("" relieves him of it). At most one general a division:
     * one already there is relieved, and the division leaves any other general's army.
     */
    public static String assign(WorldSnapshot w, Nation n, String id, String div) {
        General g = general(w, n.id, id);
        if (g == null) return "No such general.";
        if (div == null || div.isEmpty()) { g.division = null; return null; }
        if (g.atSchool()) return away(g);
        Division d = division(w, parse(div));
        if (d == null || !d.nation.equals(n.id)) return "No such division.";
        free(w, d.id);
        g.division = d.id;
        g.released.remove(d.id);
        return null;
    }

    /** attaches division {@code div} to general {@code id}'s army (or detaches it, when it is attached already) */
    public static String attach(WorldSnapshot w, Nation n, String id, String div) {
        General g = general(w, n.id, id);
        if (g == null) return "No such general.";
        if (g.atSchool()) return away(g);
        Division d = division(w, parse(div));
        if (d == null || !d.nation.equals(n.id)) return "No such division.";
        if (g.attached.remove(d.id)) { g.released.remove(d.id); g.refitting.remove(d.id); return null; }
        if (d.id.equals(g.division)) return null;
        free(w, d.id);
        g.attached.add(d.id);
        g.released.remove(d.id);
        return null;
    }

    /** takes a division out of every general's army */
    static void free(WorldSnapshot w, UUID div) {
        for (General o : w.generals) {
            if (div.equals(o.division)) o.division = null;
            o.attached.remove(div);
            o.released.remove(div);
            o.refitting.remove(div);
        }
    }

    // ------------------------------------------------------------------------------------------- officer school

    /** why a general at school can't be given a command */
    static String away(General g) {
        return g.name + " is at the academy at " + g.schoolName + " until his course ends (or recall him).";
    }

    /**
     * sends general {@code id} to officer school: {@code arg} "SKILL|town" (town: the academy's town id, blank: the first
     * with a free place) or "RECALL" (back early, without the skill; the fee is not refunded). He gives up his division
     * and army (they keep the orders they have), pays the fee from the treasury, and after the course
     * ({@link General#schoolTicks}) comes back one level better in the skill, up to {@link General#SCHOOL_CAP}.
     * One student an academy building at a time.
     */
    public static String school(MinecraftServer server, WorldSnapshot w, Nation n, String id, String arg) {
        General g = general(w, n.id, id);
        if (g == null) return "No such general.";
        long now = server.overworld().getGameTime();
        String[] p = (arg == null ? "" : arg).split("\\|", -1);
        if (p[0].equals("RECALL")) {
            if (!g.atSchool()) return g.name + " is not at the academy.";
            say(server, w, g, "Recalled from the academy at " + g.schoolName + " before the course ended.", now);
            g.school = null;
            g.studying = null;
            return null;
        }
        if (g.atSchool()) return away(g);
        General.Skill s = Doctrine.parse(General.Skill.class, p[0], null);
        if (s == null) return "Pick the skill he is to study.";
        int to = g.level(s) + 1;
        if (to > General.SCHOOL_CAP)
            return g.name + "'s " + s.title + " is " + g.level(s) + ": the academy teaches up to " + General.SCHOOL_CAP + ", beyond that only battle does.";
        List<General.Academy> academies = General.academies(OctoWorld.get(server).towns(),
                t -> dev.octocraft.town.TownData.get(server).state(t), n.id);
        if (academies.isEmpty()) return "The nation has no Military Academy: build one in a town first.";
        UUID want = p.length > 1 ? parse(p[1]) : null;
        General.Academy at = null;
        for (General.Academy a : academies) {
            if (want != null && !a.town().equals(want)) continue;
            if (General.students(w.generals, a.town()) < a.places()) { at = a; break; }
        }
        if (at == null) return want != null ? "That academy has a student already (one a building)." : "Every academy has a student already (one a building).";
        double cost = General.schoolCost(to);
        if (n.treasury < cost) return "The course costs " + Math.round(cost) + " from the treasury; it holds " + Math.round(n.treasury) + ".";
        n.treasury -= cost;
        // he leaves his command; the divisions keep the orders they have
        g.division = null;
        g.attached.clear();
        g.refitting.clear();
        g.released.clear();
        g.plan = General.Plan.NONE;
        g.school = at.town();
        g.studying = s;
        g.schoolFrom = now;
        g.schoolUntil = now + General.schoolTicks(to);
        g.schoolName = at.name();
        say(server, w, g, "Off to the academy at " + at.name() + " to study " + s.title + " (" + (General.schoolTicks(to) / 1200) + " min, "
                + Math.round(cost) + ").", now);
        return null;
    }

    /** students whose course is over come back (from tick); true if any did */
    static boolean schoolDone(MinecraftServer server, WorldSnapshot w, long now) {
        boolean any = false;
        for (General g : w.generals) {
            if (!g.atSchool() || now < g.schoolUntil) continue;
            boolean stands = General.academies(OctoWorld.get(server).towns(), t -> dev.octocraft.town.TownData.get(server).state(t), g.nation)
                    .stream().anyMatch(a -> a.town().equals(g.school));
            General.Skill s = g.studying == null ? General.Skill.ATTACK : g.studying;
            if (stands && g.level(s) < General.SCHOOL_CAP) {
                g.level[s.ordinal()]++;
                say(server, w, g, "Returned from the academy at " + g.schoolName + ": " + s.title + " " + g.level(s) + ".", now);
            } else if (stands) say(server, w, g, "Returned from the academy at " + g.schoolName + ": it had nothing more to teach him.", now);
            else say(server, w, g, "The academy at " + g.schoolName + " is lost: back without finishing the course.", now);
            g.school = null;
            g.studying = null;
            any = true;
        }
        return any;
    }

    private static UUID parse(String s) {
        try { return UUID.fromString(s); } catch (IllegalArgumentException | NullPointerException e) { return null; }
    }

    /**
     * an operational order: "OFFENSIVE|x|z[|target]", "DEFEND|x|z[|target]", "HALT" or "RETURN" (target: an enemy
     * division or a town id, or none for an area)
     */
    public static String operation(MinecraftServer server, WorldSnapshot w, Nation n, String id, String arg) {
        General g = general(w, n.id, id);
        if (g == null) return "No such general.";
        if (g.atSchool()) return away(g);
        if (g.army().isEmpty()) return g.name + " has no divisions: give him a division or attach some first.";
        long now = server.overworld().getGameTime();
        // "+OP|...": queued after the operation in hand (begun at once if he has none); "UNQUEUE|i" / "UNQUEUE|all"
        if (arg.startsWith("UNQUEUE|")) {
            String k = arg.substring(8);
            if (k.equals("all")) g.queue.clear();
            else try { int i = Integer.parseInt(k); if (i >= 0 && i < g.queue.size()) g.queue.remove(i); } catch (NumberFormatException ignored) {}
            return null;
        }
        if (arg.startsWith("+")) {
            String op = arg.substring(1);
            if (g.adviseOnly) return g.name + " only advises: switch him to command to plan operations.";
            if (!op.startsWith("OFFENSIVE|") && !op.startsWith("DEFEND|") && !op.startsWith("MARCH|")) return "Only offensives, defences and marches can be queued.";
            if (g.plan != General.Plan.NONE) {
                if (g.queue.size() >= 8) return g.name + "'s plan is long enough (8 steps).";
                g.queue.add(op);
                say(server, w, g, "Then: " + describe(server, w, op) + " (step " + (g.queue.size() + 1) + " of the plan).", now);
                return null;
            }
            arg = op;
        }
        String[] p = arg.split("\\|");
        switch (p[0]) {
            case "HALT", "RETURN" -> {
                boolean home = p[0].equals("RETURN");
                for (Division d : members(w, g)) {
                    if (home) sendHome(server, d);
                    else d.order = Order.hold();
                }
                g.plan = General.Plan.NONE;
                g.queue.clear();
                g.refitting.clear();
                say(server, w, g, home ? "Returning to quarters." : "Halting where we stand.", now);
                return null;
            }
            case "OFFENSIVE", "DEFEND", "MARCH" -> {
                if (g.adviseOnly) return g.name + " only advises: switch him to command to give him an operation.";
                if (p.length < 3) return "Pick the objective on the map.";
                double x, z;
                try { x = Double.parseDouble(p[1]); z = Double.parseDouble(p[2]); } catch (NumberFormatException e) { return "Bad objective."; }
                if (!arg.equals(nextStep)) g.queue.clear();                  // a fresh operation replaces his plan
                g.quietSince = 0;
                g.waitSince = 0;
                g.plan = p[0].equals("OFFENSIVE") ? General.Plan.OFFENSIVE : p[0].equals("MARCH") ? General.Plan.MARCH : General.Plan.DEFEND;
                g.tx = x;
                g.tz = z;
                g.radius = RADIUS;
                g.target = p.length > 3 ? parse(p[3]) : null;
                if (g.target == null && g.plan == General.Plan.OFFENSIVE) {
                    // an area: the general picks the enemy town or native village at war in it nearest the point
                    Object[] t = enemyPlace(server, w, g.nation, x, z, RADIUS);
                    if (t != null) {
                        g.tx = (Double) t[0];
                        g.tz = (Double) t[1];
                        g.target = (UUID) t[3];
                        say(server, w, g, "Choosing " + t[2] + " as the objective.", now);
                    }
                }
                g.startPower = 0;
                g.released.clear();                                    // a new operation: the whole army again
                g.last = "";
                if (!arg.equals(nextStep))
                    say(server, w, g, (g.plan == General.Plan.OFFENSIVE ? "Offensive ordered toward " : g.plan == General.Plan.MARCH ? "Ordered to march to "
                            : "Ordered to defend ") + place(server, w, g) + ".", now);
                think(server, w, g, now);
                return null;
            }
            default -> { return "Unknown operation."; }
        }
    }

    /** the queued step being begun (so it doesn't clear the rest of the plan) */
    private static String nextStep;

    /** seconds a defence must be held, in post and quiet, before the next step of the plan begins */
    public static int DEFEND_DONE = 30;

    /** "the offensive on Redburg" for a queued operation */
    static String describe(MinecraftServer server, WorldSnapshot w, String op) {
        String[] p = op.split("\\|");
        General tmp = new General(UUID.randomUUID(), UUID.randomUUID(), "");
        try { tmp.tx = Double.parseDouble(p[1]); tmp.tz = Double.parseDouble(p[2]); } catch (Exception ignored) {}
        if (p.length > 3) tmp.target = parse(p[3]);
        String where = place(server, w, tmp);
        return switch (p[0]) { case "OFFENSIVE" -> "an offensive on " + where; case "MARCH" -> "march to " + where; default -> "defend " + where; };
    }

    /**
     * the step in hand is done: the next one in his plan begins, with a word in his log ({@code done}: what was
     * achieved, e.g. "Objective Redburg taken"); false if the plan is empty
     */
    static boolean nextOp(MinecraftServer server, WorldSnapshot w, General g, String done, long now) {
        if (g.queue.isEmpty()) return false;
        String op = g.queue.removeFirst();
        Nation n = w.nations.get(g.nation);
        String[] p = op.split("\\|");
        String verb = switch (p[0]) { case "OFFENSIVE" -> "attacking "; case "MARCH" -> "marching on to "; default -> "taking post round "; };
        String where = describe(server, w, op).replaceFirst("^(an offensive on |march to |defend )", "");
        say(server, w, g, done + ": " + verb + where + ".", now);
        nextStep = op;
        try {
            if (n != null) operation(server, w, n, g.id.toString(), op);
        } finally { nextStep = null; }
        return true;
    }

    /** the army marching to a point as a body (spread across its front), then the next step */
    private static void march(MinecraftServer server, WorldSnapshot w, General g, List<Division> active, double cx, double cz, long now) {
        if (Math.hypot(cx - g.tx, cz - g.tz) <= 40) {
            String where = place(server, w, g);
            if (!nextOp(server, w, g, "Arrived at " + where, now)) {
                say(server, w, g, "Arrived at " + where + ". Awaiting orders.", now);
                for (Division d : active) hold(d);
                g.plan = General.Plan.NONE;
            }
            return;
        }
        spreadOut(active, Order.Type.MOVE, g.tx, g.tz, cx, cz);
        say(server, w, g, "Marching to " + place(server, w, g) + ".", now);
    }

    /** a player's own order to these divisions: those under a general's operation leave his control */
    public static void directOrder(MinecraftServer server, WorldSnapshot w, List<Division> sel) {
        long now = server.overworld().getGameTime();
        for (Division d : sel) {
            General g = commander(w, d.id);
            if (g == null || g.plan == General.Plan.NONE || g.released.contains(d.id)) continue;
            g.released.add(d.id);
            g.refitting.remove(d.id);
            say(server, w, g, d.name + " is under your direct command now.", now);
        }
    }

    /** division d is gone (destroyed or surrendered): its general's fate, and it leaves every army */
    public static void lost(MinecraftServer server, WorldSnapshot w, Division d, boolean surrendered) {
        long now = server.overworld().getGameTime();
        for (General g : new ArrayList<>(w.generals)) {
            if (d.id.equals(g.division)) {
                Nation n = w.nations.get(g.nation);
                double roll = General.ROLL.getAsDouble();
                String fate;
                if (surrendered || roll < 0.25) fate = "captured";
                else if (roll < 0.75) fate = "killed";
                else fate = "escaped";
                List<Division> left = members(w, g);
                left.removeIf(o -> o.id.equals(d.id) || o.men <= 0 || !o.placed);
                Division next = null;                                  // the steadiest foot left to him, or whoever there is
                for (Division o : left)
                    if (next == null || (Brigades.role(o) == Brigades.Role.FOOT ? 1 : 0) + o.orgShare()
                            > (Brigades.role(next) == Brigades.Role.FOOT ? 1 : 0) + next.orgShare()) next = o;
                if (fate.equals("escaped")) {
                    g.division = next == null ? null : next.id;
                    if (next != null) g.attached.remove(next.id);
                    g.note("Escaped when " + d.name + " was destroyed.", now);
                    if (n != null) tell(server, n, "§e" + g.title() + " escaped the destruction of " + d.name + ".");
                } else {
                    w.generals.remove(g);
                    if (n != null) tell(server, n, "§4" + g.title() + " was " + fate + " when " + d.name
                            + (surrendered ? " surrendered." : " was destroyed."));
                    LAST_FATE = fate;
                    if (n != null && next != null && left.size() > 1) succeed(server, w, n, g, d, next, now);
                }
            }
            if (g.attached.remove(d.id) || g.refitting.remove(d.id)) g.note(d.name + " is lost.", now);
            g.released.remove(d.id);
        }
    }

    /**
     * the senior colonel takes over the army of a general who fell: a new man, without his record, but the orders stand
     * (the army would otherwise stop where it is in the middle of its battle)
     */
    private static void succeed(MinecraftServer server, WorldSnapshot w, Nation n, General g, Division lost, Division next, long now) {
        Random r = new Random();
        General s = new General(UUID.randomUUID(), n.id, General.randomName(n.culture, r));
        s.traits.addAll(General.randomTraits(r));
        s.rollSkills(r);
        s.division = next.id;
        for (UUID id : g.attached) if (!id.equals(next.id) && !id.equals(lost.id)) s.attached.add(id);
        s.brigade = g.brigade;
        s.adviseOnly = g.adviseOnly;
        s.risk = g.risk;
        s.plan = g.plan;
        s.tx = g.tx;
        s.tz = g.tz;
        s.radius = g.radius;
        s.target = g.target;
        s.startPower = g.startPower;
        s.queue.addAll(g.queue);
        s.refitting.addAll(g.refitting);
        s.released.addAll(g.released);
        s.refitting.remove(lost.id);
        s.released.remove(lost.id);
        w.generals.add(s);
        Brigades.succeed(g, s);
        s.note("Took over the army when " + g.name + " fell.", now);
        tell(server, n, "§e" + s.title() + " takes over " + (g.brigade.isEmpty() ? "the army" : "the " + g.brigade) + " of " + g.title() + ".");
    }

    /** what happened to the last general killed or captured (for the devtests) */
    public static String LAST_FATE = "";

    // ------------------------------------------------------------------------------------------- the decisions

    /** advise only ("on") or in command ("off"): advising, he drops any operation and leaves every order to the player */
    public static String advise(MinecraftServer server, WorldSnapshot w, Nation n, String id, String arg) {
        General g = general(w, n.id, id);
        if (g == null) return "No such general.";
        boolean on = "on".equals(arg);
        if (g.adviseOnly == on) return null;
        long now = server.overworld().getGameTime();
        g.adviseOnly = on;
        if (on) {
            if (g.plan != General.Plan.NONE) for (Division d : members(w, g)) d.order = Order.hold();
            g.plan = General.Plan.NONE;
            g.queue.clear();                                            // advising: he plans nothing of his own
            g.refitting.clear();
            g.released.clear();
            say(server, w, g, "You have the command; I will advise.", now);
        } else say(server, w, g, "I am ready to command the army again: give me an operation.", now);
        return null;
    }

    public static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (now % 20 != 10) return;
        OctoWorldData data = OctoWorldData.get(server);
        WorldSnapshot w = data.state;
        boolean changed = false;
        // battles in hand are fought every second, not at the pace of the campaign
        if (now % INTERVAL != 50) {
            for (General g : new ArrayList<>(w.generals))
                if (Brigades.fighting(g) && g.plan != General.Plan.NONE && !g.adviseOnly) { think(server, w, g, now); changed = true; }
            if (changed) data.setDirty();
            if (news) { news = false; OctoNetwork.syncAll(server); }
            return;
        }
        // tidy: divisions gone (disbanded, lost elsewhere) leave their generals
        for (General g : w.generals) {
            if (g.division != null && division(w, g.division) == null) { g.division = null; changed = true; }
            changed |= g.attached.removeIf(id -> division(w, id) == null);
        }
        if (schoolDone(server, w, now)) { changed = true; news = true; }
        for (General g : new ArrayList<>(w.generals)) {
            if (g.plan == General.Plan.NONE || g.adviseOnly) continue;
            think(server, w, g, now);
            changed = true;
        }
        if (changed) data.setDirty();
        if (news) {                                                     // the generals' logs to the army map
            news = false;
            OctoNetwork.syncAll(server);
        }
    }

    /** the army's divisions that can be ordered (not training, not at sea) */
    static List<Division> members(WorldSnapshot w, General g) {
        List<Division> out = new ArrayList<>();
        for (UUID id : g.army()) {
            Division d = division(w, id);
            if (d != null && !d.training() && d.embarked.isEmpty() && !d.afloat()) out.add(d);
        }
        return out;
    }

    /** one decision for general g (the army's orders and a line in his log when something changed) */
    static void think(MinecraftServer server, WorldSnapshot w, General g, long now) {
        for (Division d : members(w, g))                                  // his divisions in barracks turn out for the operation
            if (d.stationed() && d.railTo == null && !g.released.contains(d.id)) {
                Barracks.muster(server, w, d, now);
                say(server, w, g, d.name + " musters out of its barracks for the operation.", now);
            }
        List<Division> army = new ArrayList<>();
        for (Division d : members(w, g)) if (!g.released.contains(d.id) && !d.routing && !d.shattered) army.add(d);   // the routed run, whatever he says
        if (army.isEmpty()) {
            say(server, w, g, "No divisions left under my command: the operation is over.", now);
            g.plan = General.Plan.NONE;
            return;
        }
        // refits: back whole, or sent back now
        List<Division> active = new ArrayList<>();
        for (Division d : army) {
            if (g.refitting.contains(d.id)) {
                if (d.orgShare() >= REFITTED && d.equipment >= REFITTED && d.men >= d.menRaised * REFITTED) {
                    g.refitting.remove(d.id);
                    say(server, w, g, d.name + " has refitted and rejoins the army.", now);
                    active.add(d);
                }
                continue;
            }
            if (!Brigades.fighting(g) && d.orgShare() < REFIT_ORG || d.equipment < REFIT_EQUIPMENT) {   // (in battle the brigadier rallies it)
                g.refitting.add(d.id);
                String home = sendHome(server, d);
                say(server, w, g, "Pulling " + d.name + " back to refit" + (home == null ? "" : " at " + home)
                        + " (organisation " + Math.round(d.orgShare() * 100) + "%, equipment " + Math.round(d.equipment * 100) + "%).", now);
                continue;
            }
            active.add(d);
        }
        if (active.isEmpty()) {
            if (g.plan == General.Plan.OFFENSIVE) {
                say(server, w, g, "Every division is refitting: the offensive is spent.", now);
                g.plan = General.Plan.NONE;
            } else say(server, w, g, "Holding on: every division is refitting.", now);
            return;
        }
        double power = 0, cx = 0, cz = 0;
        for (Division d : active) { power += power(d); cx += d.x; cz += d.z; }
        cx /= active.size();
        cz /= active.size();
        // the objective follows an enemy division aimed at
        if (g.target != null) {
            Division t = division(w, g.target);
            if (t != null && w.fights(g.nation, t.nation)) { g.tx = t.x; g.tz = t.z; }
        }
        List<Division> enemies = Brigades.enemies(w, g);
        // a battle: begun by the offensive at odds he likes, or wherever the enemy comes upon a defence or a march
        if ((Brigades.fighting(g) || g.plan != General.Plan.OFFENSIVE) && Brigades.step(server, w, g, active, enemies, needOdds(g), now)) return;
        if (g.plan == General.Plan.OFFENSIVE) offensive(server, w, g, active, enemies, power, cx, cz, now);
        else if (g.plan == General.Plan.MARCH) march(server, w, g, active, cx, cz, now);
        else defend(server, w, g, active, enemies, power, now);
    }

    /** an offensive that waits for better odds settles for the least its risk allows after {@code PATIENCE} seconds */
    static final int PATIENCE = 90;

    private static void offensive(MinecraftServer server, WorldSnapshot w, General g, List<Division> active, List<Division> enemies,
                                  double power, double cx, double cz, long now) {
        if (g.startPower <= 0) g.startPower = power;
        if (power < g.startPower * SPENT) {
            say(server, w, g, "The army is spent (" + Math.round(power / g.startPower * 100) + "% of its strength): ending the offensive and falling back.", now);
            String home = null;
            for (Division d : active) { String h = sendHome(server, d); if (h != null) home = h; }
            g.plan = General.Plan.NONE;
            if (home == null) {                                        // no town to go to: he gathers what is left, well back, and holds
                double ex = 0, ez = 0;
                int k = 0;
                for (Division e : enemies) if (Math.hypot(e.x - cx, e.z - cz) < 400) { ex += e.x; ez += e.z; k++; }
                double ux = k == 0 ? 0 : cx - ex / k, uz = k == 0 ? 0 : cz - ez / k, l = Math.max(1, Math.hypot(ux, uz));
                double[] at = March.landNear(server.overworld(), cx + ux / l * 150, cz + uz / l * 150, 60);
                g.plan = General.Plan.DEFEND;
                g.target = null;
                g.tx = at == null ? cx : at[0];
                g.tz = at == null ? cz : at[1];
                g.startPower = 0;
                g.quietSince = 0;
            }
            if (!g.queue.isEmpty()) say(server, w, g, "The rest of the plan (" + g.queue.size() + " steps) is given up.", now);
            g.queue.clear();
            return;
        }
        // short of ammunition, food or fodder: wait for it to come up (a Logistician presses on with less)
        String low = low(g, active);
        if (low != null) {
            for (Division d : active) hold(d);
            say(server, w, g, "Holding: " + low + ".", now);
            return;
        }
        // enemy forces in and round the objective
        List<Division> there = new ArrayList<>();
        for (Division e : enemies) {
            double r = Math.hypot(e.x - g.tx, e.z - g.tz);
            if (r > g.radius + 120) continue;
            // a beaten enemy falling back out of the objective no longer holds it (with the rout and fall-back rules of
            // 0.3.0 a broken garrison runs instead of dying in place, and the army chased it round the town for ever)
            boolean beaten = e.routing || e.order.type == Order.Type.FALL_BACK || e.status == Division.Status.ROUTED
                    || e.status == Division.Status.RETREATING;
            if (beaten && r > Field.CONTACT) continue;
            there.add(e);
        }
        if (there.isEmpty()) {
            boolean on = false;
            for (Division d : active) if (Math.hypot(d.x - g.tx, d.z - g.tz) <= 50) on = true;
            if (on) {
                if (nextOp(server, w, g, "Objective " + place(server, w, g) + " taken", now)) return;
                say(server, w, g, "Objective taken: " + place(server, w, g) + ". Holding it.", now);
                for (Division d : active) hold(d);
                g.plan = General.Plan.DEFEND;
                g.target = null;
                return;
            }
            if (spread(active, cx, cz) > COHESION && Math.hypot(cx - g.tx, cz - g.tz) > g.radius) {
                for (Division d : active) go(d, Order.Type.MOVE, cx, cz);
                say(server, w, g, "Closing up the army before the advance.", now);
                return;
            }
            spreadOut(active, Order.Type.ATTACK, g.tx, g.tz, cx, cz);
            say(server, w, g, "Advancing on " + place(server, w, g) + ": no enemy force in the way.", now);
            return;
        }
        // the enemy nearest the army, and his friends round him
        Division target = there.getFirst();
        for (Division e : there) if (Math.hypot(e.x - cx, e.z - cz) < Math.hypot(target.x - cx, target.z - cz)) target = e;
        double theirs = 0;
        for (Division e : enemies) if (Math.hypot(e.x - target.x, e.z - target.z) <= 120) theirs += power(e);
        double odds = theirs <= 0 ? 99 : power / theirs;
        boolean beaten = target.order.type == Order.Type.FALL_BACK || target.status == Division.Status.ROUTED
                || target.status == Division.Status.RETREATING;
        boolean cavalryLeader = g.has(General.Trait.CAVALRY_LEADER);
        boolean engaged = false;                                        // already at grips: latecomers march straight in
        for (Division d : active) if (Math.hypot(d.x - target.x, d.z - target.z) <= Field.CONTACT * 1.5) engaged = true;
        double need = needOdds(g);
        double least = g.risk.least * temper(g);
        if (g.waitSince > 0 && need > least)                                 // he was told to attack: patience runs out
            need = Math.max(least, need - (need - least) * (now - g.waitSince) / (PATIENCE * 20.0));
        if (odds >= need) {
            if (!engaged && spread(active, cx, cz) > COHESION && Math.hypot(cx - target.x, cz - target.z) > Field.CONTACT * 2) {
                for (Division d : active) go(d, Order.Type.MOVE, cx, cz);
                say(server, w, g, "Closing up before attacking " + target.name + ".", now);
                return;
            }
            if (active.size() > 1 && Math.hypot(cx - target.x, cz - target.z) < Brigades.NEAR
                    && Brigades.step(server, w, g, active, enemies, need, now)) return;   // the brigadier fights it arm by arm
            attack(active, target, cavalryLeader, cx, cz);
            say(server, w, g, "Attacking " + target.name + " at " + odds(odds) + " odds"
                    + (cavalryLeader && anyCavalry(active) ? ", the cavalry round the flank." : "."), now);
            return;
        }
        if (cavalryLeader && beaten && anyCavalry(active)) {
            for (Division d : active) if (cavalry(d)) go(d, Order.Type.ATTACK, target.x, target.z);
            say(server, w, g, "Pursuing the beaten " + target.name + " with the cavalry.", now);
            return;
        }
        if (g.waitSince <= 0) g.waitSince = now;
        for (Division d : active) hold(d);
        if (g.has(General.Trait.DEFENSIVE)) {
            for (Division d : active) d.stance = Doctrine.Stance.CAUTIOUS;
            say(server, w, g, "Refusing to attack " + target.name + " at " + odds(odds) + " odds (" + g.risk.title.toLowerCase() + " risk): digging in.", now);
        } else say(server, w, g, "Waiting: the odds against " + target.name + " are " + odds(odds) + ", too long for " + g.risk.title.toLowerCase() + " risk.", now);
    }

    private static void defend(MinecraftServer server, WorldSnapshot w, General g, List<Division> active, List<Division> enemies,
                               double power, long now) {
        List<Division> inside = new ArrayList<>();
        for (Division e : enemies) if (Math.hypot(e.x - g.tx, e.z - g.tz) <= g.radius) inside.add(e);
        if (!inside.isEmpty()) {
            Division target = inside.getFirst();
            double theirs = 0;
            for (Division e : inside) theirs += power(e);
            double odds = theirs <= 0 ? 99 : power / theirs;
            if (odds >= needOdds(g) && low(g, active) == null) {
                attack(active, target, g.has(General.Trait.CAVALRY_LEADER), g.tx, g.tz);
                say(server, w, g, "Counter-attacking " + target.name + " at " + odds(odds) + " odds.", now);
                return;
            }
            for (Division d : active) hold(d);
            say(server, w, g, "Holding against " + target.name + " (odds " + odds(odds) + ").", now);
            return;
        }
        // take post round the objective and dig in
        boolean moving = false;
        for (int i = 0; i < active.size(); i++) {
            Division d = active.get(i);
            double a = active.size() == 1 ? 0 : 2 * Math.PI * i / active.size();
            double r = active.size() == 1 ? 0 : Math.min(g.radius * 0.4, Field.FRONTAGE * 1.2);
            double px = g.tx + Math.cos(a) * r, pz = g.tz + Math.sin(a) * r;
            if (Math.hypot(d.x - px, d.z - pz) > 12) { go(d, Order.Type.MOVE, px, pz); moving = true; }
            else hold(d);
        }
        String low = low(g, active);
        // in post and quiet: with a next step planned, it begins once the ground has been held a while
        if (moving) g.quietSince = 0;
        else if (g.quietSince <= 0) g.quietSince = now;
        else if (!g.queue.isEmpty() && now - g.quietSince >= DEFEND_DONE * 20L) {
            String where = place(server, w, g);
            g.quietSince = 0;
            if (nextOp(server, w, g, where + " is held", now)) return;
        }
        if (!inside.isEmpty()) g.quietSince = 0;
        say(server, w, g, moving ? "Taking post round " + place(server, w, g) + "."
                : "Holding " + place(server, w, g) + (low == null ? ", dug in." : ": " + low + "."), now);
    }

    // ------------------------------------------------------------------------------------------- helpers

    /** what the army is short of, or null: ammunition, food or fodder below the general's threshold */
    private static String low(General g, List<Division> army) {
        double k = g.has(General.Trait.LOGISTICIAN) ? 0.5 : 1;
        double supply = 0, food = 0, fodder = 1;
        for (Division d : army) {
            supply += d.supply;
            food += d.food;
            if (Logistics.horses(d) > 0) fodder = Math.min(fodder, d.fodder);
        }
        supply /= army.size();
        food /= army.size();
        if (food < 0.25 * k) return "food low (" + Math.round(food * 100) + "%)";
        if (supply < 0.2 * k) return "ammunition low (" + Math.round(supply * 100) + "%)";
        if (fodder < 0.2 * k) return "fodder low (" + Math.round(fodder * 100) + "%)";
        return null;
    }

    private static double spread(List<Division> army, double cx, double cz) {
        double m = 0;
        for (Division d : army) m = Math.max(m, Math.hypot(d.x - cx, d.z - cz));
        return m;
    }

    private static boolean cavalry(Division d) { return Field.armShare(d, UnitType.Tag.CAVALRY) >= 0.5; }

    private static boolean anyCavalry(List<Division> army) {
        for (Division d : army) if (cavalry(d)) return true;
        return false;
    }

    /** the whole army goes in together; a Cavalry Leader's horse comes in from the flank */
    private static void attack(List<Division> army, Division target, boolean flank, double fromX, double fromZ) {
        double dx = target.x - fromX, dz = target.z - fromZ, l = Math.max(1, Math.hypot(dx, dz));
        double px = -dz / l, pz = dx / l;                               // square to the line of advance
        int side = 0;
        for (Division d : army) {
            if (flank && cavalry(d)) {
                double s = side++ % 2 == 0 ? 1 : -1;
                Order o = new Order(Order.Type.ATTACK);
                o.points.add(new double[] {target.x + px * 70 * s - dx / l * 20, target.z + pz * 70 * s - dz / l * 20});
                o.points.add(new double[] {target.x, target.z});
                if (!same(d.order, Order.Type.ATTACK, target.x, target.z)) d.order = o;
                continue;
            }
            go(d, Order.Type.ATTACK, target.x, target.z);
        }
    }

    /** the army spread across its front toward a point (one frontage apart) */
    private static void spreadOut(List<Division> army, Order.Type type, double x, double z, double fromX, double fromZ) {
        double dx = x - fromX, dz = z - fromZ, l = Math.max(1, Math.hypot(dx, dz));
        double px = -dz / l, pz = dx / l;
        for (int i = 0; i < army.size(); i++) {
            double off = (i - (army.size() - 1) / 2.0) * Field.FRONTAGE;
            go(army.get(i), type, x + px * off, z + pz * off);
        }
    }

    private static boolean same(Order o, Order.Type type, double x, double z) {
        double[] p = o.last();
        return o.type == type && p != null && Math.hypot(p[0] - x, p[1] - z) < 15;
    }

    /** an order to go somewhere, unless it already has one much the same (so it isn't restarted every few seconds) */
    private static void go(Division d, Order.Type type, double x, double z) {
        if (same(d.order, type, x, z)) return;
        Order o = new Order(type);
        o.points.add(new double[] {x, z});
        d.order = o;
    }

    private static void hold(Division d) {
        if (d.order.type != Order.Type.HOLD || !d.order.then.isEmpty()) d.order = Order.hold();
    }

    /** marches d back to its home town by road (or holds if it has none); the town's name */
    private static String sendHome(MinecraftServer server, Division d) {
        TownRecord t = OctoWorld.get(server).town(d.home).orElse(null);
        if (t == null) { hold(d); return null; }
        go(d, Order.Type.REDEPLOY, t.centre().getX() + 0.5, t.centre().getZ() + 0.5);
        return t.name();
    }

    /**
     * the enemy town (of a nation at war) or native village (of a people at war) within {@code r} of x, z nearest it:
     * {x, z, name, town id or null}; null if none
     */
    static Object[] enemyPlace(MinecraftServer server, WorldSnapshot w, UUID nation, double x, double z, double r) {
        Object[] best = null;
        double bd = r;
        for (TownRecord t : OctoWorld.get(server).towns()) {
            if (t.nation() == null || !w.fights(nation, t.nation())) continue;
            double dd = Math.hypot(t.centre().getX() - x, t.centre().getZ() - z);
            if (dd <= bd) { bd = dd; best = new Object[] {t.centre().getX() + 0.5, t.centre().getZ() + 0.5, t.name(), t.id()}; }
        }
        for (var e : dev.octocraft.world.Tribes.DEFS.server().entrySet()) {
            if (!w.fights(nation, dev.octocraft.world.Tribes.nationId(e.getKey()))) continue;
            for (var v : e.getValue().villages()) {
                double dd = Math.hypot(v.x() - x, v.z() - z);
                if (dd <= bd) { bd = dd; best = new Object[] {v.x() + 0.5, v.z() + 0.5, v.name(), null}; }
            }
        }
        return best;
    }

    /** the objective in words: the enemy division or a town there, or the map position */
    static String place(MinecraftServer server, WorldSnapshot w, General g) {
        if (g.target != null) {
            Division d = division(w, g.target);
            if (d != null) return d.name;
            TownRecord t = OctoWorld.get(server).town(g.target).orElse(null);
            if (t != null) return t.name();
        }
        TownRecord best = null;
        for (TownRecord t : OctoWorld.get(server).towns())
            if (Math.hypot(t.centre().getX() - g.tx, t.centre().getZ() - g.tz) < 80) best = t;
        return best != null ? best.name() : Math.round(g.tx) + ", " + Math.round(g.tz);
    }

    /** a line in the general's log, and to the nation's members on the army map when it is news */
    static void say(MinecraftServer server, WorldSnapshot w, General g, String msg, long now) {
        if (!g.note(msg, now)) return;
        news = true;
        Nation n = w.nations.get(g.nation);
        if (n != null) tell(server, n, "§6" + g.name + ":§r " + msg);
    }

    static void tell(MinecraftServer server, Nation n, String msg) {
        Component c = Component.literal(msg);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (n.members.contains(p.getUUID())) p.sendSystemMessage(c);
    }

    /** a general said something new since the last sync (the clients' logs are out of date) */
    private static boolean news;
}
