package dev.octocraft.war.navy;

import dev.octocraft.Octocraft;
import dev.octocraft.logistics.LogisticsService;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.TownData;
import dev.octocraft.war.Division;
import dev.octocraft.war.Field;
import dev.octocraft.war.Operations;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Relation;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Admirals and their commands, the navy's counterpart of war.Operations: raising, naming, hoisting the flag in a
 * ship, attaching fleets, officer school at a Naval Academy, losing an admiral when his flagship sinks, and the
 * operations an admiral carries out with his fleets.
 *
 * <p>The player gives the admiral an operation on the navy map; the admiral gives his fleets their missions,
 * re-thinking every {@link #INTERVAL} ticks with plain sums, no dice, and says why in his log:
 * <ul>
 *   <li><b>Hunt</b> an area (or one enemy fleet): he looks for enemy fleets there that his ships can see, weighs the
 *   odds (his command's fighting power against theirs) and attacks when they are good enough ({@link Admiral#needOdds}:
 *   an Aggressive admiral fights at worse odds, a Cautious one wants better), else keeps out of reach; with no
 *   enemy in sight he patrols round the area.</li>
 *   <li><b>Blockade</b> an enemy port: his fleets lie off it (its shipping is stopped while they are the stronger,
 *   Fleets.blockade) and sink the merchantmen that try their luck; an enemy squadron coming to lift it is engaged at
 *   good odds, or he stands off when it is too strong.</li>
 *   <li><b>Escort</b> our shipping in an area: his fleets guard the sea lanes there (spoiling raids) and go for enemy
 *   raiders at good odds.</li>
 *   <li><b>Bombard</b> a shore target: his fleets shell enemy troops within reach of the point, in battle or not
 *   (monitors' heavy guns count half again).</li>
 *   <li><b>Halt</b> (hold where they are) and <b>Return</b> (back to port) end the operation.</li>
 * </ul>
 * Each time he also keeps his ships fit: a fleet short of coal goes home to coal, a badly hurt one goes home to
 * repair, a badly hurt ship is detached and sent home alone; each rejoins when fit. A direct order from the player to
 * one of his fleets takes it out of his hands (its id goes on {@link Admiral#released}) until it is attached again or
 * he is given a new operation.
 */
public final class NavalOps {
    private NavalOps() {}

    /** ticks between an admiral's decisions */
    public static int INTERVAL = 100;
    /** blocks round the objective that count as it */
    public static double RADIUS = 600;
    /** odds an ordinary admiral wants before giving battle; an Aggressive one and a Cautious one */
    public static double NEED_ODDS = 1.2, AGGRESSIVE_ODDS = 0.9, CAUTIOUS_ODDS = 1.6;
    /** a fleet below this share of its strength goes home to repair, and a ship below SHIP_REFIT is sent home alone */
    public static double REFIT = 0.5, SHIP_REFIT = 0.4, REFITTED = 0.95;
    /** a steaming fleet below this share of its coal goes home to coal */
    public static double COAL_LOW = 0.3;
    /** learning: a second in battle (Gunnery, Seamanship half), the battle's end (to the skill used most), win/loss */
    public static double LEARN_BATTLE = 0.6, BATTLE_XP = 10, VICTORY = 1.5, DEFEAT = 0.6;
    /** learning: Seamanship and Logistics each VOYAGE_XP for every VOYAGE_BLOCKS sailed; Blockade a second on station */
    public static double VOYAGE_BLOCKS = 500, VOYAGE_XP = 2, LEARN_BLOCKADE = 0.05;
    /** seconds without fighting before a battle is over and its lessons counted */
    public static int BATTLE_OVER = 20;
    /** what happened to the last admiral lost with his flagship (for the devtests) */
    public static String LAST_FATE = "";

    // ------------------------------------------------------------------------------------------- lookups

    /** the admiral commanding fleet {@code f} (his own or attached), or null */
    public static Admiral commander(WorldSnapshot w, UUID f) {
        for (Admiral a : w.admirals) if (a.commands(f)) return a;
        return null;
    }

    public static Admiral admiral(WorldSnapshot w, UUID nation, String id) {
        for (Admiral a : w.admirals) if (a.nation.equals(nation) && a.id.toString().equals(id)) return a;
        return null;
    }

    static Fleet fleet(WorldSnapshot w, UUID id) {
        if (id == null) return null;
        for (Fleet f : w.fleets) if (f.id.equals(id)) return f;
        return null;
    }

    /**
     * a fleet's rough fighting power: guns, hull and armour, times what is left of each ship; its admiral's gunnery
     * on top
     */
    public static double power(WorldSnapshot w, Fleet f) {
        double p = 0;
        for (Fleet.Ship s : f.ships) p += s.share() * (s.cls.surface * 2 + s.cls.hp / 10) * (1 + s.cls.armour / 40);
        Admiral a = w == null ? null : commander(w, f.id);
        return a == null || a.atSchool() ? p : p * a.fireMul();
    }

    // ------------------------------------------------------------------------------------------- requests

    static String nameRule() { return "An admiral's name is 1 to " + Admiral.NAME_MAX + " letters, numbers and simple punctuation."; }

    /** an admiral for the nation, paid from the treasury; {@code rawName} blank: a period name */
    public static String raise(MinecraftServer server, WorldSnapshot w, Nation n, String rawName) {
        if (w.admirals.stream().filter(a -> a.nation.equals(n.id)).count() >= Admiral.MAX_PER_NATION)
            return "The nation has " + Admiral.MAX_PER_NATION + " admirals already.";
        if (n.treasury < Admiral.COST)
            return "An admiral costs " + Math.round(Admiral.COST) + " from the treasury; it holds " + Math.round(n.treasury) + ".";
        Random r = new Random();
        String name;
        if (rawName == null || rawName.isBlank()) name = Admiral.randomName(n.culture, r);
        else {
            name = Admiral.clean(rawName);
            if (name == null) return nameRule();
        }
        Admiral a = new Admiral(UUID.randomUUID(), n.id, name);
        a.traits.addAll(Admiral.randomTraits(r));
        a.rollSkills(r);
        n.treasury -= Admiral.COST;
        w.admirals.add(a);
        tell(server, n, "§6" + a.title() + " joins the navy (" + a.traitList() + ").");
        return null;
    }

    public static String rename(WorldSnapshot w, Nation n, String id, String rawName) {
        Admiral a = admiral(w, n.id, id);
        if (a == null) return "No such admiral.";
        String name = Admiral.clean(rawName);
        if (name == null) return nameRule();
        a.name = name;
        return null;
    }

    public static String dismiss(MinecraftServer server, WorldSnapshot w, Nation n, String id) {
        Admiral a = admiral(w, n.id, id);
        if (a == null) return "No such admiral.";
        w.admirals.remove(a);
        tell(server, n, a.title() + " retires.");
        return null;
    }

    /**
     * admiral {@code id} hoists his flag: {@code arg} "fleet|ship" (ship blank: the fleet's biggest), or "" to come
     * ashore. The fleet becomes his own; another admiral there is relieved, and it leaves any other command.
     */
    public static String assign(WorldSnapshot w, Nation n, String id, String arg) {
        Admiral a = admiral(w, n.id, id);
        if (a == null) return "No such admiral.";
        if (arg == null || arg.isBlank()) { a.flagship = null; a.fleet = null; return null; }
        if (a.atSchool()) return away(a);
        String[] p = arg.split("\\|", -1);
        Fleet f = fleet(w, parse(p[0]));
        if (f == null || !f.nation.equals(n.id)) return "No such fleet.";
        Fleet.Ship s = p.length > 1 && !p[1].isBlank() ? f.ship(parse(p[1])) : biggest(f, null);
        if (s == null) return "No such ship in " + f.name + ".";
        free(w, f.id);
        for (Admiral o : w.admirals) if (o != a && s.id.equals(o.flagship)) { o.flagship = null; o.fleet = null; }
        a.attached.remove(f.id);
        a.flagship = s.id;
        a.fleet = f.id;
        a.released.remove(f.id);
        return null;
    }

    /** attaches fleet {@code fid} to admiral {@code id}'s command (or detaches it, when it is attached already) */
    public static String attach(WorldSnapshot w, Nation n, String id, String fid) {
        Admiral a = admiral(w, n.id, id);
        if (a == null) return "No such admiral.";
        if (a.atSchool()) return away(a);
        Fleet f = fleet(w, parse(fid));
        if (f == null || !f.nation.equals(n.id)) return "No such fleet.";
        if (a.attached.remove(f.id)) { a.released.remove(f.id); a.refitting.remove(f.id); return null; }
        if (f.id.equals(a.fleet)) return null;
        free(w, f.id);
        a.attached.add(f.id);
        a.released.remove(f.id);
        return null;
    }

    /** takes a fleet out of every admiral's command (an admiral flying his flag in it goes ashore) */
    private static void free(WorldSnapshot w, UUID f) {
        for (Admiral o : w.admirals) {
            if (f.equals(o.fleet)) { o.fleet = null; o.flagship = null; }
            o.attached.remove(f);
            o.released.remove(f);
            o.refitting.remove(f);
        }
    }

    /** the biggest ship of the fleet but {@code not}, or null */
    static Fleet.Ship biggest(Fleet f, Fleet.Ship not) {
        Fleet.Ship best = null;
        for (Fleet.Ship s : f.ships) if (s != not && s.hp > 0 && (best == null || s.cls.hp > best.cls.hp)) best = s;
        return best;
    }

    /**
     * advise only ("on") or in command ("off"): advising, he drops any operation and fights none of his ships in
     * battle (the player orders them, their captains fight the rest); his bonuses still count
     */
    public static String advise(MinecraftServer server, WorldSnapshot w, Nation n, String id, String arg) {
        Admiral a = admiral(w, n.id, id);
        if (a == null) return "No such admiral.";
        boolean on = "on".equals(arg);
        if (a.adviseOnly == on) return null;
        long now = server.overworld().getGameTime();
        a.adviseOnly = on;
        if (on) {
            if (a.plan != Admiral.Plan.NONE) for (Fleet f : members(w, a)) order(f, Fleet.Mission.HOLD);
            a.plan = Admiral.Plan.NONE;
            a.refitting.clear();
            a.released.clear();
            say(server, w, a, "You have the command of the squadron; I will advise.", now);
        } else say(server, w, a, "I am ready to command the squadron again, in battle and out.", now);
        NavalBattles.recommand(w);
        news = true;
        return null;
    }

    /** a player's own order to these fleets: those under an admiral's operation leave his hands */
    public static void directOrder(MinecraftServer server, WorldSnapshot w, List<Fleet> sel) {
        long now = server.overworld().getGameTime();
        for (Fleet f : sel) {
            Admiral a = commander(w, f.id);
            if (a == null || a.plan == Admiral.Plan.NONE || a.released.contains(f.id)) continue;
            a.released.add(f.id);
            a.refitting.remove(f.id);
            say(server, w, a, f.name + " is under your direct command now.", now);
        }
    }

    // ------------------------------------------------------------------------------------------- officer school

    static String away(Admiral a) {
        return a.name + " is at the naval academy at " + a.schoolName + " until his course ends (or recall him).";
    }

    public static List<Admiral.Academy> academies(MinecraftServer server, UUID nation) {
        return Admiral.academies(OctoWorld.get(server).towns(), t -> TownData.get(server).state(t), nation, Admiral.ACADEMIES, true);
    }

    /**
     * sends admiral {@code id} to the Naval Academy: {@code arg} "SKILL|town" (town blank: the first with a free place)
     * or "RECALL". The rules are the Military Academy's (war.Operations.school): he gives up his flag and command (the
     * fleets keep their missions), pays the fee, is away for the course and comes back a level better, up to
     * {@link Admiral#SCHOOL_CAP}. One student a building; the academy must stand in a town with a port.
     */
    public static String school(MinecraftServer server, WorldSnapshot w, Nation n, String id, String arg) {
        Admiral a = admiral(w, n.id, id);
        if (a == null) return "No such admiral.";
        long now = server.overworld().getGameTime();
        String[] p = (arg == null ? "" : arg).split("\\|", -1);
        if (p[0].equals("RECALL")) {
            if (!a.atSchool()) return a.name + " is not at the naval academy.";
            say(server, w, a, "Recalled from the naval academy at " + a.schoolName + " before the course ended.", now);
            a.school = null;
            a.studying = null;
            return null;
        }
        if (a.atSchool()) return away(a);
        Admiral.Skill s = parseEnum(Admiral.Skill.class, p[0]);
        if (s == null) return "Pick the skill he is to study.";
        int to = a.level(s) + 1;
        if (to > Admiral.SCHOOL_CAP)
            return a.name + "'s " + s.title + " is " + a.level(s) + ": the academy teaches up to " + Admiral.SCHOOL_CAP + ", beyond that only the sea does.";
        List<Admiral.Academy> list = academies(server, n.id);
        if (list.isEmpty()) return "The nation has no Naval Academy in a port town: build one first.";
        UUID want = p.length > 1 ? parse(p[1]) : null;
        Admiral.Academy at = null;
        for (Admiral.Academy x : list) {
            if (want != null && !x.town().equals(want)) continue;
            if (Admiral.students(w.admirals, x.town()) < x.places()) { at = x; break; }
        }
        if (at == null) return want != null ? "That naval academy has a student already (one a building)." : "Every naval academy has a student already (one a building).";
        double cost = Admiral.schoolCost(to);
        if (n.treasury < cost) return "The course costs " + Math.round(cost) + " from the treasury; it holds " + Math.round(n.treasury) + ".";
        n.treasury -= cost;
        a.flagship = null;
        a.fleet = null;
        a.attached.clear();
        a.refitting.clear();
        a.released.clear();
        a.plan = Admiral.Plan.NONE;
        a.school = at.town();
        a.studying = s;
        a.schoolFrom = now;
        a.schoolUntil = now + Admiral.schoolTicks(to);
        a.schoolName = at.name();
        say(server, w, a, "Off to the naval academy at " + at.name() + " to study " + s.title + " (" + (Admiral.schoolTicks(to) / 1200) + " min, "
                + Math.round(cost) + ").", now);
        return null;
    }

    static boolean schoolDone(MinecraftServer server, WorldSnapshot w, long now) {
        boolean any = false;
        for (Admiral a : w.admirals) {
            if (!a.atSchool() || now < a.schoolUntil) continue;
            boolean stands = academies(server, a.nation).stream().anyMatch(x -> x.town().equals(a.school));
            Admiral.Skill s = a.studying == null ? Admiral.Skill.GUNNERY : a.studying;
            if (stands && a.level(s) < Admiral.SCHOOL_CAP) {
                a.level[s.ordinal()]++;
                say(server, w, a, "Returned from the naval academy at " + a.schoolName + ": " + s.title + " " + a.level(s) + ".", now);
            } else if (stands) say(server, w, a, "Returned from the naval academy at " + a.schoolName + ": it had nothing more to teach him.", now);
            else say(server, w, a, "The naval academy at " + a.schoolName + " is lost: back without finishing the course.", now);
            a.school = null;
            a.studying = null;
            any = true;
        }
        return any;
    }

    // ------------------------------------------------------------------------------------------- operations

    /**
     * an operation: "HUNT|x|z[|fleet]", "BLOCKADE|x|z[|town]", "ESCORT|x|z", "BOMBARD|x|z[|town]", "HALT" or "RETURN"
     */
    public static String operation(MinecraftServer server, WorldSnapshot w, Nation n, String id, String arg) {
        Admiral a = admiral(w, n.id, id);
        if (a == null) return "No such admiral.";
        if (a.atSchool()) return away(a);
        if (a.adviseOnly && !arg.startsWith("HALT") && !arg.startsWith("RETURN"))
            return a.name + " only advises: switch him to command to give him an operation.";
        tidy(w);
        if (a.fleets().isEmpty()) return a.name + " has no ships: hoist his flag in a fleet or attach fleets first.";
        long now = server.overworld().getGameTime();
        String[] p = arg.split("\\|");
        switch (p[0]) {
            case "HALT", "RETURN" -> {
                boolean home = p[0].equals("RETURN");
                for (Fleet f : members(w, a)) order(f, home ? Fleet.Mission.RETURN : Fleet.Mission.HOLD);
                a.plan = Admiral.Plan.NONE;
                a.refitting.clear();
                say(server, w, a, home ? "Returning to port." : "Heaving to where we are.", now);
                return null;
            }
            case "HUNT", "BLOCKADE", "ESCORT", "BOMBARD" -> {
                if (p.length < 3) return "Pick the objective on the map.";
                double x, z;
                try { x = Double.parseDouble(p[1]); z = Double.parseDouble(p[2]); } catch (NumberFormatException e) { return "Bad objective."; }
                Admiral.Plan plan = Admiral.Plan.valueOf(p[0]);
                UUID target = p.length > 3 ? parse(p[3]) : null;
                if (plan == Admiral.Plan.BLOCKADE) {
                    TownRecord t = target == null ? null : OctoWorld.get(server).town(target).orElse(null);
                    if (t == null) t = enemyPort(server, w, n.id, x, z, RADIUS);
                    if (t == null || t.nation() == null || w.relation(n.id, t.nation()) != Relation.WAR) return "Pick an enemy port (of a nation at war with you) to blockade.";
                    BlockPos quay = quay(server, t.id());
                    if (quay == null) return t.name() + " has no port to blockade.";
                    double[] st = station(server, quay);
                    target = t.id();
                    x = st[0];
                    z = st[1];
                }
                a.plan = plan;
                a.tx = x;
                a.tz = z;
                a.radius = RADIUS;
                a.target = target;
                a.released.clear();
                a.last = "";
                String what = switch (plan) {
                    case HUNT -> "Ordered to hunt the enemy off ";
                    case BLOCKADE -> "Ordered to blockade ";
                    case ESCORT -> "Ordered to escort our shipping off ";
                    default -> "Ordered to bombard ";
                };
                say(server, w, a, what + place(server, w, a) + ".", now);
                think(server, w, a, now);
                return null;
            }
            default -> { return "Unknown operation."; }
        }
    }

    /** the town's port quay, or null */
    static BlockPos quay(MinecraftServer server, UUID town) {
        BlockPos term = LogisticsService.terminal(TownData.get(server).state(town), Octocraft.id("port"));
        if (term == null) return null;
        BlockPos q = dev.octocraft.logistics.Harbour.quay(server.overworld(), term);
        return q != null ? q : term;
    }

    /** where a blockading fleet lies: open water 120 blocks off the quay (the quay itself if none is found) */
    static double[] station(MinecraftServer server, BlockPos quay) {
        for (int i = 0; i < 16; i++) {
            double ang = i * Math.PI / 8;
            double x = quay.getX() + Math.cos(ang) * 120, z = quay.getZ() + Math.sin(ang) * 120;
            if (Fleets.water(server.overworld(), x, z)) return new double[] {x, z};
        }
        return new double[] {quay.getX() + 0.5, quay.getZ() + 0.5};
    }

    /** the enemy town with a port nearest the point within {@code r} */
    static TownRecord enemyPort(MinecraftServer server, WorldSnapshot w, UUID nation, double x, double z, double r) {
        TownRecord best = null;
        double bd = r;
        for (TownRecord t : OctoWorld.get(server).towns()) {
            if (t.nation() == null || w.relation(nation, t.nation()) != Relation.WAR) continue;
            double d = Math.hypot(t.centre().getX() - x, t.centre().getZ() - z);
            if (d <= bd && quay(server, t.id()) != null) { bd = d; best = t; }
        }
        return best;
    }

    /** the objective in words: the town or fleet aimed at, a town near the point, or the map position */
    static String place(MinecraftServer server, WorldSnapshot w, Admiral a) {
        if (a.target != null) {
            Fleet f = fleet(w, a.target);
            if (f != null) return "the " + f.name;
            TownRecord t = OctoWorld.get(server).town(a.target).orElse(null);
            if (t != null) return t.name();
        }
        TownRecord best = null;
        double bd = 400;
        for (TownRecord t : OctoWorld.get(server).towns()) {
            double d = Math.hypot(t.centre().getX() - a.tx, t.centre().getZ() - a.tz);
            if (d < bd) { bd = d; best = t; }
        }
        return best != null ? best.name() : Math.round(a.tx) + ", " + Math.round(a.tz);
    }

    static String home(MinecraftServer server, Fleet f) {
        if (f.home == null) return "port";
        return OctoWorld.get(server).town(f.home).map(TownRecord::name).orElse("port");
    }

    /** the fleets of his command that exist */
    static List<Fleet> members(WorldSnapshot w, Admiral a) {
        List<Fleet> out = new ArrayList<>();
        for (UUID id : a.fleets()) {
            Fleet f = fleet(w, id);
            if (f != null && !f.ships.isEmpty()) out.add(f);
        }
        return out;
    }

    private static void order(Fleet f, Fleet.Mission m, double[]... pts) {
        boolean same = f.mission == m && f.points.size() == pts.length;
        for (int i = 0; same && i < pts.length; i++) same = Math.hypot(f.points.get(i)[0] - pts[i][0], f.points.get(i)[1] - pts[i][1]) < 24;
        if (same) return;
        f.mission = m;
        f.points.clear();
        for (double[] p : pts) f.points.add(p);
        f.leg = 0;
        f.region = null;
        f.resume = null;
        if (f.status == Fleet.Status.RETREATING && m != Fleet.Mission.RETURN) f.status = Fleet.Status.SAILING;
    }

    /** the flagships' fleets brought up to date (a merged fleet), and fleets that are gone dropped from every command */
    static boolean tidy(WorldSnapshot w) {
        boolean changed = false;
        for (Admiral a : w.admirals) {
            if (a.flagship != null) {
                UUID in = null;
                for (Fleet f : w.fleets) if (f.ship(a.flagship) != null) in = f.id;
                if (in == null) { a.flagship = null; a.fleet = null; changed = true; }
                else if (!in.equals(a.fleet)) { a.attached.remove(in); a.fleet = in; changed = true; }
            } else if (a.fleet != null) { a.fleet = null; changed = true; }
            changed |= a.attached.removeIf(id -> fleet(w, id) == null);
            a.refitting.removeIf(id -> fleet(w, id) == null);
            a.released.removeIf(id -> fleet(w, id) == null);
        }
        return changed;
    }

    public static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (now % 20 != 15) return;
        OctoWorldData data = OctoWorldData.get(server);
        WorldSnapshot w = data.state;
        if (w.admirals.isEmpty()) return;
        boolean changed = tidy(w);
        settleBattles(server, w, now);
        if (now % INTERVAL == 75 % INTERVAL || INTERVAL <= 20) {
            if (schoolDone(server, w, now)) { changed = true; news = true; }
            for (Admiral a : new ArrayList<>(w.admirals)) {
                if (a.plan == Admiral.Plan.NONE || a.atSchool()) continue;
                think(server, w, a, now);
                changed = true;
            }
        }
        for (Admiral a : w.admirals) if (a.plan == Admiral.Plan.BOMBARD && !a.atSchool()) shore(server, w, a);
        if (changed) data.setDirty();
        if (news) {
            news = false;
            OctoNetwork.syncAll(server);
        }
    }

    /** one decision for admiral a (his fleets' missions and a line in his log when something changed) */
    static void think(MinecraftServer server, WorldSnapshot w, Admiral a, long now) {
        List<Fleet> cmd = new ArrayList<>();
        for (Fleet f : members(w, a)) if (!a.released.contains(f.id)) cmd.add(f);
        if (cmd.isEmpty()) {
            say(server, w, a, "No ships left under my command: the operation is over.", now);
            a.plan = Admiral.Plan.NONE;
            return;
        }
        List<Fleet> active = new ArrayList<>();
        for (Fleet f : cmd) {
            if (a.refitting.contains(f.id)) {
                if ((f.status == Fleet.Status.IN_PORT || f.mission != Fleet.Mission.RETURN) && f.strengthShare() >= REFITTED && f.coalShare() >= 0.9) {
                    a.refitting.remove(f.id);
                    say(server, w, a, f.name + " is repaired and coaled, and rejoins.", now);
                    active.add(f);
                } else if (f.mission != Fleet.Mission.RETURN) { f.mission = Fleet.Mission.RETURN; f.points.clear(); }
                continue;
            }
            if (f.mission == Fleet.Mission.RETURN && f.resume != null) {        // turned for home by its own captains
                a.refitting.add(f.id);
                say(server, w, a, "Returning to " + home(server, f) + ": " + f.name + " is low on coal (" + Math.round(f.coalShare() * 100) + "%).", now);
                continue;
            }
            if (f.strengthShare() < REFIT && f.home != null) {
                order(f, Fleet.Mission.RETURN);
                a.refitting.add(f.id);
                say(server, w, a, "Sending " + f.name + " home to " + home(server, f) + " to repair (hull " + Math.round(f.strengthShare() * 100) + "%).", now);
                continue;
            }
            if (f.home != null && f.status != Fleet.Status.IN_PORT && !allRigged(f) && f.coalShare() < COAL_LOW) {
                Fleet.Mission was = f.mission;
                order(f, Fleet.Mission.RETURN);
                f.resume = was == Fleet.Mission.RETURN || was == Fleet.Mission.HOLD ? null : was;
                a.refitting.add(f.id);
                say(server, w, a, "Returning to " + home(server, f) + ": coal low (" + Math.round(f.coalShare() * 100) + "%).", now);
                continue;
            }
            detachDamaged(server, w, a, f, now);
            active.add(f);
        }
        if (active.isEmpty()) {
            say(server, w, a, "Every ship is going home to repair or coal: waiting for them.", now);
            return;
        }
        double ours = 0, cx = 0, cz = 0;
        for (Fleet f : active) { ours += power(w, f); cx += f.x; cz += f.z; }
        cx /= active.size();
        cz /= active.size();
        switch (a.plan) {
            case HUNT -> hunt(server, w, a, active, ours, cx, cz, now);
            case BLOCKADE -> blockade(server, w, a, active, ours, cx, cz, now);
            case ESCORT -> {
                if (!engage(server, w, a, active, ours, cx, cz, now, false)) {
                    for (Fleet f : active) order(f, Fleet.Mission.ESCORT, new double[] {a.tx, a.tz});
                    say(server, w, a, "Escorting our shipping off " + place(server, w, a) + ".", now);
                }
            }
            case BOMBARD -> {
                if (!engage(server, w, a, active, ours, cx, cz, now, true)) {
                    for (Fleet f : active) order(f, Fleet.Mission.BOMBARD, new double[] {a.tx, a.tz});
                    say(server, w, a, "Bombarding " + place(server, w, a) + ".", now);
                }
            }
            default -> { }
        }
    }

    private static boolean allRigged(Fleet f) {
        for (Fleet.Ship s : f.ships) if (!s.cls.rigged()) return false;
        return true;
    }

    /** a badly hurt ship (not the flagship) of a fleet of several is detached and sent home alone to repair */
    private static void detachDamaged(MinecraftServer server, WorldSnapshot w, Admiral a, Fleet f, long now) {
        if (f.home == null || f.ships.size() < 2 || f.fighting != null) return;
        for (Fleet.Ship s : new ArrayList<>(f.ships)) {
            if (s.share() >= SHIP_REFIT || s.id.equals(a.flagship) || f.ships.size() < 2) continue;
            f.ships.remove(s);
            Fleet nf = new Fleet(UUID.randomUUID(), f.nation, s.name);
            nf.ships.add(s);
            nf.home = f.home;
            nf.x = f.x;
            nf.z = f.z;
            nf.mission = Fleet.Mission.RETURN;
            nf.status = Fleet.Status.SAILING;
            nf.priority = f.priority;
            w.fleets.add(nf);
            a.attached.add(nf.id);
            a.refitting.add(nf.id);
            say(server, w, a, "Sending " + s.name + " home to " + home(server, f) + " to repair (hull " + Math.round(s.share() * 100) + "%).", now);
        }
    }

    /** enemy fleets his ships can see within {@code r} of the point */
    static List<Fleet> enemiesNear(WorldSnapshot w, Admiral a, double x, double z, double r) {
        List<Fleet> out = new ArrayList<>();
        for (Fleet e : w.fleets) {
            if (e.ships.isEmpty() || w.relation(a.nation, e.nation) != Relation.WAR) continue;
            if (Math.hypot(e.x - x, e.z - z) > r || !Fleets.visible(w, a.nation, e)) continue;
            out.add(e);
        }
        return out;
    }

    private static Fleet nearest(List<Fleet> l, double x, double z) {
        Fleet best = null;
        for (Fleet e : l) if (best == null || Math.hypot(e.x - x, e.z - z) < Math.hypot(best.x - x, best.z - z)) best = e;
        return best;
    }

    /**
     * an enemy fleet in the objective's area: engaged at good odds (true), or kept away from at bad ones (true:
     * {@code standOff} moves the fleets off; else they keep their station); false if there is none
     */
    private static boolean engage(MinecraftServer server, WorldSnapshot w, Admiral a, List<Fleet> active, double ours, double cx, double cz,
                                  long now, boolean standOff) {
        List<Fleet> foes = enemiesNear(w, a, a.tx, a.tz, a.radius);
        Fleet e = nearest(foes, cx, cz);
        if (e == null) return false;
        double theirs = power(w, e);
        double odds = ours / Math.max(1, theirs);
        if (odds >= a.needOdds()) {
            for (Fleet f : active) order(f, Fleet.Mission.STRIKE, new double[] {e.x, e.z});
            say(server, w, a, "Engaging the " + e.name + " at " + Operations.odds(odds) + " odds.", now);
        } else {
            say(server, w, a, "The " + e.name + " is too strong for us (" + Operations.odds(odds) + "): keeping out of her reach.", now);
            for (Fleet f : active) {
                double d = Math.hypot(f.x - e.x, f.z - e.z);
                if (standOff || d < 400) {
                    double ux = d < 1 ? 1 : (f.x - e.x) / d, uz = d < 1 ? 0 : (f.z - e.z) / d;
                    order(f, Fleet.Mission.MOVE, new double[] {e.x + ux * 600, e.z + uz * 600});
                }
            }
        }
        return true;
    }

    private static void hunt(MinecraftServer server, WorldSnapshot w, Admiral a, List<Fleet> active, double ours, double cx, double cz, long now) {
        if (a.target != null) {                                      // one enemy fleet: the objective follows her
            Fleet t = fleet(w, a.target);
            if (t != null && w.relation(a.nation, t.nation) == Relation.WAR && Fleets.visible(w, a.nation, t)) { a.tx = t.x; a.tz = t.z; }
            else if (t == null) { a.target = null; say(server, w, a, "Our quarry is gone: hunting the area instead.", now); }
        }
        if (engage(server, w, a, active, ours, cx, cz, now, false)) return;
        double r = a.radius * 0.5;
        for (Fleet f : active)
            order(f, Fleet.Mission.PATROL, new double[] {a.tx + r, a.tz}, new double[] {a.tx, a.tz + r}, new double[] {a.tx - r, a.tz},
                    new double[] {a.tx, a.tz - r});
        say(server, w, a, "Patrolling off " + place(server, w, a) + ": no enemy in sight.", now);
    }

    private static void blockade(MinecraftServer server, WorldSnapshot w, Admiral a, List<Fleet> active, double ours, double cx, double cz, long now) {
        TownRecord t = a.target == null ? null : OctoWorld.get(server).town(a.target).orElse(null);
        if (t == null || t.nation() == null || w.relation(a.nation, t.nation()) != Relation.WAR) {
            say(server, w, a, "The blockade is over: " + (t == null ? "the port is gone" : t.name() + " is no longer an enemy port") + ".", now);
            a.plan = Admiral.Plan.NONE;
            return;
        }
        // an enemy squadron coming out or coming to lift it: fought at good odds, else stood off from
        List<Fleet> foes = enemiesNear(w, a, a.tx, a.tz, a.radius);
        if (!foes.isEmpty() && engage(server, w, a, active, ours, cx, cz, now, true)) return;
        boolean onStation = false;
        for (Fleet f : active) {
            order(f, Fleet.Mission.RAID, new double[] {a.tx, a.tz});
            if (f.status == Fleet.Status.ON_STATION && Math.hypot(f.x - a.tx, f.z - a.tz) < 120) onStation = true;
        }
        if (!onStation) {
            say(server, w, a, "Making for our station off " + t.name() + ".", now);
            return;
        }
        BlockPos q = quay(server, t.id());
        boolean shut = q != null && Fleets.blockade(w, t.nation(), q, t.name()) != null;
        say(server, w, a, shut ? "Holding the blockade off " + t.name() + ": its shipping is stopped."
                : "Off " + t.name() + ", but not strong enough to close the port.", now);
        for (int l : a.learn(Admiral.Skill.BLOCKADE, LEARN_BLOCKADE * INTERVAL / 20.0))
            say(server, w, a, "Promoted Blockade to " + l + " off " + t.name() + ".", now);
    }

    /** bombarding: his fleets near the point shell enemy troops within reach that are not already in battle */
    private static void shore(MinecraftServer server, WorldSnapshot w, Admiral a) {
        java.util.Set<Division> inBattle = new java.util.HashSet<>();
        for (Field.Contact c : Field.CONTACTS) { inBattle.add(c.attacker()); inBattle.add(c.defender()); }
        for (Fleet f : members(w, a)) {
            if (a.released.contains(f.id) || f.mission != Fleet.Mission.BOMBARD || f.fighting != null) continue;
            if (Math.hypot(f.x - a.tx, f.z - a.tz) > Fleets.BOMBARD_RANGE) continue;
            double guns = Fleets.bombardGuns(w, f);
            for (Division d : w.divisions) {
                if (inBattle.contains(d) || !d.embarked.isEmpty() || !d.placed || w.relation(d.nation, f.nation) != Relation.WAR) continue;
                if (Math.hypot(d.x - f.x, d.z - f.z) > Fleets.BOMBARD_RANGE) continue;
                Field.navalBombard(d, guns * 0.5);
            }
        }
    }

    // ------------------------------------------------------------------------------------------- learning and fate

    /** a second of battle for admiral a's fleet (from Fleets.round): counted, and maybe a promotion in rank */
    static void inBattle(MinecraftServer server, WorldSnapshot w, Admiral a, Fleet f, long now) {
        if (a.atSchool()) return;
        if (a.fought < 0) {
            a.battleAt = dev.octocraft.war.Field.placeName(new ArrayList<>(OctoWorld.get(server).towns()), f.x, f.z);
            a.beaten = false;
            java.util.Arrays.fill(a.pending, 0);
            String before = a.rank();
            a.battles++;
            if (!a.rank().equals(before)) say(server, w, a, a.name + " is promoted " + a.rank() + " after " + a.battles + " battles.", now);
        }
        a.fought = now;
        a.pending[Admiral.Skill.GUNNERY.ordinal()] += LEARN_BATTLE;
        a.pending[Admiral.Skill.SEAMANSHIP.ordinal()] += LEARN_BATTLE * 0.5;
        if (f.strengthShare() < a.breakOff()) a.beaten = true;
    }

    /** battles over: what they taught is counted, a win more than a defeat */
    static void settleBattles(MinecraftServer server, WorldSnapshot w, long now) {
        for (Admiral a : w.admirals) {
            if (a.fought < 0 || now - a.fought < BATTLE_OVER * 20L) continue;
            a.pending[Admiral.Skill.GUNNERY.ordinal()] += BATTLE_XP;
            double mul = a.beaten ? DEFEAT : VICTORY;
            for (Admiral.Skill s : Admiral.Skill.values())
                for (int l : a.learn(s, a.pending[s.ordinal()] * mul))
                    say(server, w, a, "Promoted " + s.title + " to " + l + " after the battle off " + a.battleAt + ".", now);
            java.util.Arrays.fill(a.pending, 0);
            a.fought = -1;
            a.beaten = false;
            a.xp = Math.min(1, a.xp + 0.05);
        }
    }

    /** blocks sailed by his own fleet (from Fleets each second): long voyages teach Seamanship and Logistics */
    public static void sailed(MinecraftServer server, WorldSnapshot w, Admiral a, double blocks, long now) {
        if (blocks <= 0 || a.atSchool()) return;
        a.voyage += blocks;
        while (a.voyage >= VOYAGE_BLOCKS) {
            a.voyage -= VOYAGE_BLOCKS;
            for (int l : a.learn(Admiral.Skill.SEAMANSHIP, VOYAGE_XP)) say(server, w, a, "Promoted Seamanship to " + l + " at sea.", now);
            for (int l : a.learn(Admiral.Skill.LOGISTICS, VOYAGE_XP)) say(server, w, a, "Promoted Logistics to " + l + " at sea.", now);
        }
    }

    /**
     * ship {@code s} of fleet {@code f} has gone down: an admiral flying his flag in her is killed, taken, or escapes
     * (shifting his flag to the biggest ship left, or coming ashore when none is)
     */
    public static void flagshipLost(MinecraftServer server, WorldSnapshot w, Fleet f, Fleet.Ship s, long now) {
        for (Admiral a : new ArrayList<>(w.admirals)) {
            if (!s.id.equals(a.flagship)) continue;
            Nation n = w.nations.get(a.nation);
            double roll = Admiral.ROLL.getAsDouble();
            String fate = roll < 0.25 ? "captured" : roll < 0.6 ? "killed" : "escaped";
            if (fate.equals("escaped")) {
                Fleet.Ship next = biggest(f, s);
                if (next != null) {
                    a.flagship = next.id;
                    say(server, w, a, "Escaped when " + s.name + " went down; my flag is in " + next.name + " now.", now);
                } else {
                    a.flagship = null;
                    a.fleet = null;
                    a.plan = Admiral.Plan.NONE;
                    say(server, w, a, "Escaped when " + s.name + " went down, and made it ashore.", now);
                }
            } else {
                w.admirals.remove(a);
                if (n != null) tell(server, n, "§4" + a.title() + " was " + fate + " when his flagship " + s.name + " went down.");
                news = true;
            }
            LAST_FATE = fate;
        }
    }

    // ------------------------------------------------------------------------------------------- messages

    static void say(MinecraftServer server, WorldSnapshot w, Admiral a, String msg, long now) {
        if (!a.note(msg, now)) return;
        news = true;
        Nation n = w.nations.get(a.nation);
        if (n != null) tell(server, n, "§6" + a.name + ":§r " + msg);
    }

    private static void tell(MinecraftServer server, Nation n, String msg) {
        Component c = Component.literal(msg);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (n.members.contains(p.getUUID())) p.sendSystemMessage(c);
    }

    private static boolean news;

    private static UUID parse(String s) {
        try { return UUID.fromString(s); } catch (IllegalArgumentException | NullPointerException e) { return null; }
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> c, String s) {
        try { return Enum.valueOf(c, s); } catch (IllegalArgumentException | NullPointerException e) { return null; }
    }
}
