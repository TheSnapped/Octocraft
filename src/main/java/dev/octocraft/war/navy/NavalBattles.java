package dev.octocraft.war.navy;

import dev.octocraft.war.navy.NavalBattle.Event;
import dev.octocraft.war.navy.NavalBattle.Order;
import dev.octocraft.war.navy.NavalBattle.Warship;
import dev.octocraft.war.navy.NavalTactics.Ammo;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Relation;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The tactical sea battles going on ({@link NavalBattle}), tied to the fleets: hostile fleets that meet (Fleets.battles)
 * start one or join the one already there, friendly fleets on an aggressive mission nearby join their side; every
 * {@link NavalTactics#STEP_TICKS} ticks each is stepped, ships sunk leave their fleet, prizes move to the captor's
 * fleet, the fleets' map positions follow their ships; when it is over, struck ships nobody took re-hoist their
 * colours (or go to the side holding the sea), beaten fleets make for home and each side hears the tally. The player
 * orders his ships through {@link #order}. Battles are not saved: after a reload the fleets (with their ships' hull,
 * crew and sails) meet again.
 */
public final class NavalBattles {
    private NavalBattles() {}

    public static final List<NavalBattle> ACTIVE = new ArrayList<>();

    /** the battle fleet {@code id} is in, or null */
    public static NavalBattle of(UUID fleet) {
        for (NavalBattle b : ACTIVE) for (Warship w : b.ships) if (w.fleet.equals(fleet) && !w.sunk) return b;
        return null;
    }

    public static NavalBattle byId(String id) {
        for (NavalBattle b : ACTIVE) if (b.id.toString().equals(id)) return b;
        return null;
    }

    // ------------------------------------------------------------------------------------------- the step

    /** every tick from Fleets.tick */
    public static void tick(MinecraftServer server, long now) {
        if (ACTIVE.isEmpty() || now % NavalTactics.STEP_TICKS != 0) return;
        WorldSnapshot w = OctoWorldData.get(server).state;
        ServerLevel level = server.overworld();
        Map<UUID, Fleet> fleets = new HashMap<>();
        for (Fleet f : w.fleets) fleets.put(f.id, f);
        double dt = NavalTactics.STEP_TICKS / 20.0;
        for (NavalBattle b : new ArrayList<>(ACTIVE)) {
            // ships whose fleet is gone (laid up, merged, removed) leave the battle
            b.ships.removeIf(s -> { Fleet f = fleets.get(s.fleet); return f == null || !s.sunk && !f.ships.contains(s.ship); });
            if (!w.safe.isEmpty() && b.ships.stream().anyMatch(s -> w.safe.contains(s.nation))) b.over = true;   // a truce: they part
            if (now % 20 == 0) {
                b.openSea.clear();
                b.withdrawing.clear();
                for (UUID id : fleets.keySet()) {
                    Fleet f = fleets.get(id);
                    if (Fleets.openSea(f)) b.openSea.add(id);
                    if (f.mission == Fleet.Mission.RETURN) b.withdrawing.add(id);
                }
                for (Warship s : b.ships) {
                    Fleet f = fleets.get(s.fleet);
                    if (f != null) b.commands.put(f.id, command(w, f));
                    s.flagship = f != null && s.id().equals(b.commands.get(f.id).flagship);
                }
            }
            b.water = (x, z) -> Fleets.water(level, x, z);
            if (!b.over && b.active(0) > 0 && b.active(1) > 0) b.step(dt);
            else b.over = true;
            for (Event e : b.events) event(server, w, b, e, fleets, now);
            effects(level, b, now);
            follow(b, fleets);
            if (b.over) finish(server, w, b, fleets);
        }
        OctoWorldData.get(server).setDirty();
    }

    /** the battle's middle */
    static double[] centre(NavalBattle b) {
        double x = 0, z = 0;
        int n = 0;
        for (Warship s : b.ships) if (!s.sunk) { x += s.x; z += s.z; n++; }
        return n == 0 ? new double[] {0, 0} : new double[] {x / n, z / n};
    }

    /** each fleet's map position: the middle of its ships afloat */
    static void follow(NavalBattle b, Map<UUID, Fleet> fleets) {
        Map<UUID, double[]> sum = new HashMap<>();
        for (Warship s : b.ships) {
            if (s.sunk) continue;
            double[] a = sum.computeIfAbsent(s.fleet, k -> new double[4]);
            a[0] += s.x;
            a[1] += s.z;
            a[2]++;
            a[3] = s.heading;
        }
        sum.forEach((id, a) -> {
            Fleet f = fleets.get(id);
            if (f == null || a[2] == 0) return;
            f.x = a[0] / a[2];
            f.z = a[1] / a[2];
            f.heading = (float) a[3];
        });
    }

    /** what a fleet's commander brings to the battle */
    public static NavalBattle.Command command(WorldSnapshot w, Fleet f) {
        NavalBattle.Command c = new NavalBattle.Command();
        Admiral a = NavalOps.commander(w, f.id);
        if (a == null || a.atSchool()) return c;
        c.admiral = a.id;
        c.flagship = a.flagship;
        c.name = a.name;
        c.ai = !a.adviseOnly;
        c.fireMul = a.fireMul();
        c.takenMul = a.damageTakenMul();
        c.reloadMul = a.reloadMul();
        c.accuracy = a.accuracyMul();
        c.morale = a.moraleBonus();
        c.turnMul = a.turnMul();
        c.speedMul = a.speedMul();
        c.burnMul = a.burnMul();
        c.range = a.battleRange();
        c.flee = a.fleeSooner();
        return c;
    }

    /** an admiral changed (advise only, or his command): every battle takes it up at once */
    public static void recommand(WorldSnapshot w) {
        for (NavalBattle b : ACTIVE)
            for (Warship s : b.ships) {
                Fleet f = NavalOps.fleet(w, s.fleet);
                if (f != null) b.commands.put(f.id, command(w, f));
            }
    }

    // ------------------------------------------------------------------------------------------- starting and joining

    /** hostile fleets a and b meet (Fleets.battles): a new battle, or one joins the other's */
    public static void engage(MinecraftServer server, WorldSnapshot w, Fleet a, Fleet b) {
        NavalBattle ba = of(a.id), bb = of(b.id);
        if (ba != null && bb != null) return;
        if (ba == null && bb == null) {
            NavalBattle n = new NavalBattle();
            n.place = dev.octocraft.war.Field.placeName(new ArrayList<>(OctoWorld.get(server).towns()), (a.x + b.x) / 2, (a.z + b.z) / 2);
            ServerLevel level = server.overworld();
            n.water = (x, z) -> Fleets.water(level, x, z);
            // each fleet comes on in line ahead heading for the other
            a.heading = (float) NavalBattle.bearing(a.x, a.z, b.x, b.z);
            b.heading = (float) NavalBattle.bearing(b.x, b.z, a.x, a.z);
            n.join(a, 0, command(w, a));
            n.join(b, 1, command(w, b));
            ACTIVE.add(n);
            String an = nationName(w, a.nation), bn = nationName(w, b.nation);
            Fleets.tell(server, w, a.nation, "§6Battle off " + n.place + ":§r " + a.name + " engages " + bn + "'s " + b.name + ". Open the navy map to command your ships.");
            Fleets.tell(server, w, b.nation, "§6Battle off " + n.place + ":§r " + b.name + " is engaged by " + an + "'s " + a.name + ". Open the navy map to command your ships.");
            return;
        }
        NavalBattle n = ba != null ? ba : bb;
        Fleet joiner = ba != null ? b : a, other = ba != null ? a : b;
        int side = 1 - sideOf(n, other.id);
        joiner.heading = (float) NavalBattle.bearing(joiner.x, joiner.z, other.x, other.z);
        n.join(joiner, side, command(w, joiner));
        for (int s = 0; s < 2; s++)
            for (UUID nat : nations(n, s)) Fleets.tell(server, w, nat, joiner.name + " (" + nationName(w, joiner.nation) + ") joins the battle off " + n.place + ".");
    }

    static int sideOf(NavalBattle n, UUID fleet) {
        for (Warship s : n.ships) if (s.fleet.equals(fleet)) return s.side;
        return 0;
    }

    static java.util.Set<UUID> nations(NavalBattle n, int side) {
        java.util.Set<UUID> out = new java.util.LinkedHashSet<>();
        for (Warship s : n.ships) if (s.side == side) out.add(s.nation);
        return out;
    }

    /** friendly fleets on an aggressive mission within reach of a battle join their side (once a second, Fleets) */
    static void reinforce(MinecraftServer server, WorldSnapshot w) {
        for (NavalBattle n : ACTIVE) {
            double[] c = centre(n);
            for (Fleet f : w.fleets) {
                if (f.ships.isEmpty() || of(f.id) != null || f.status == Fleet.Status.IN_PORT || f.status == Fleet.Status.RETREATING) continue;
                if (f.mission != Fleet.Mission.STRIKE && f.mission != Fleet.Mission.ESCORT && f.mission != Fleet.Mission.PATROL) continue;
                if (Math.hypot(f.x - c[0], f.z - c[1]) > Fleets.ENGAGE * 1.5) continue;
                for (int s = 0; s < 2; s++) {
                    boolean friend = false, foe = false;
                    for (UUID nat : nations(n, s)) if (nat.equals(f.nation) || w.relation(nat, f.nation) == Relation.ALLIANCE) friend = true;
                    for (UUID nat : nations(n, 1 - s)) if (w.fights(nat, f.nation)) foe = true;
                    if (!friend || !foe) continue;
                    f.heading = (float) NavalBattle.bearing(f.x, f.z, c[0], c[1]);
                    n.join(f, s, command(w, f));
                    for (UUID nat : nations(n, s)) Fleets.tell(server, w, nat, f.name + " comes up to join the battle off " + n.place + ".");
                    break;
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------- what happened

    private static void event(MinecraftServer server, WorldSnapshot w, NavalBattle b, Event e, Map<UUID, Fleet> fleets, long now) {
        Warship s = e.ship();
        String name = s.ship.name + " (" + s.cls.title() + ")";
        switch (e.kind()) {
            case SUNK, EXPLODED, SCUTTLED -> {
                Fleet f = fleets.get(s.fleet);
                if (f != null) f.ships.remove(s.ship);
                String how = e.kind() == NavalBattle.Kind.EXPLODED ? " blew up when the fire reached her magazine" : e.kind() == NavalBattle.Kind.SCUTTLED ? " was scuttled" : " went down";
                tellSides(server, w, b, s.side, "§c" + name + how + " off " + b.place + ".", "§a" + "The enemy " + name + how + " off " + b.place + ".");
                if (f != null) NavalOps.flagshipLost(server, w, f, s.ship, now);
            }
            case STRUCK -> tellSides(server, w, b, s.side, "§c" + name + " has struck her colours.", "§aThe enemy " + name + " has struck her colours: close with her to take possession.");
            case CAPTURED -> {
                UUID from = b.prizeFrom.get(s.id());
                Fleet old = fleets.get(from), now2 = fleets.get(s.fleet);
                if (old != null) old.ships.remove(s.ship);
                if (now2 != null && !now2.ships.contains(s.ship)) now2.ships.add(s.ship);
                if (old != null) NavalOps.flagshipLost(server, w, old, s.ship, now);
                Warship by = e.by();
                tellSides(server, w, b, s.side, "§a" + by.ship.name + " has taken the " + s.cls.title() + " " + s.ship.name + " as a prize.",
                        "§c" + name + " has been taken by the enemy " + by.ship.name + ".");
            }
            case TORPEDOED -> {
                Warship by = e.by();
                tellSides(server, w, b, s.side, "§c" + name + " has been torpedoed" + (by.submerged() ? " by a submarine." : "."),
                        "§a" + by.ship.name + " has put a torpedo into " + name + ".");
            }
            case BOARDED -> tellSides(server, w, b, e.by().side, "§a" + e.by().ship.name + "'s boarders have carried " + name + ".", "§c" + name + " was carried by boarders.");
            case REPELLED -> tellSides(server, w, b, s.side, "§c" + name + "'s boarders were driven back.", "§aWe drove off the boarders of " + name + ".");
            default -> { }
        }
    }

    /** a message to side {@code side}'s nations and another to their enemies */
    private static void tellSides(MinecraftServer server, WorldSnapshot w, NavalBattle b, int side, String ours, String theirs) {
        for (UUID n : nations(b, side)) Fleets.tell(server, w, n, ours);
        for (UUID n : nations(b, 1 - side)) Fleets.tell(server, w, n, theirs);
    }

    /** in loaded water: the smoke and thunder of the broadsides */
    private static void effects(ServerLevel level, NavalBattle b, long now) {
        double cut = b.time - NavalTactics.STEP_TICKS / 20.0;
        for (NavalBattle.Shot sh : b.shots) {
            if (sh.time() <= cut) continue;
            Warship from = b.find(sh.from());
            if (from == null) continue;
            BlockPos p = BlockPos.containing(from.x, 63, from.z);
            if (!level.isLoaded(p)) continue;
            int y = level.getSeaLevel() + 2;
            double side = sh.slot() == NavalTactics.Slot.PORT ? -90 : sh.slot() == NavalTactics.Slot.STARBOARD ? 90 : 0;
            double r = Math.toRadians(from.heading + side);
            if (sh.slot() == NavalTactics.Slot.TORPEDO) {                // no smoke: the track of bubbles
                Warship at = b.find(sh.to());
                if (at == null) continue;
                for (int k = 1; k < 24; k++)
                    level.sendParticles(net.minecraft.core.particles.ParticleTypes.BUBBLE_POP, from.x + (at.x - from.x) * k / 24, level.getSeaLevel(),
                            from.z + (at.z - from.z) * k / 24, 3, 0.4, 0.05, 0.4, 0);
                continue;
            }
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, from.x + Math.cos(r) * 4, y, from.z + Math.sin(r) * 4, 12, 3, 1, 3, 0.02);
            level.playSound(null, from.x, y, from.z, dev.octocraft.registry.ModSounds.CANNON.get(), net.minecraft.sounds.SoundSource.HOSTILE, 6f, 0.7f + level.random.nextFloat() * 0.2f);
            Warship to = b.find(sh.to());
            if (to != null && level.isLoaded(BlockPos.containing(to.x, 63, to.z)))
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.SPLASH, to.x, y, to.z, 20, 4, 0.5, 4, 0.1);
        }
        for (Warship s : b.ships)
            if (s.fire > 0.1 && !s.sunk && now % 20 == 0 && level.isLoaded(BlockPos.containing(s.x, 63, s.z)))
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, s.x, level.getSeaLevel() + 4, s.z, (int) (4 + 10 * s.fire), 2, 2, 2, 0.02);
    }

    // ------------------------------------------------------------------------------------------- the end

    private static void finish(MinecraftServer server, WorldSnapshot w, NavalBattle b, Map<UUID, Fleet> fleets) {
        ACTIVE.remove(b);
        long now = server.overworld().getGameTime();
        // struck ships nobody took: the side holding the sea takes them, else they re-hoist their colours
        for (Warship s : new ArrayList<>(b.ships)) {
            if (!s.struck || s.sunk) continue;
            int foe = 1 - s.side;
            Warship by = null;
            if (b.active(s.side) == 0 && b.active(foe) > 0)
                for (Warship o : b.ships) if (o.side == foe && o.active() && (by == null || NavalBattle.dist(o, s) < NavalBattle.dist(by, s))) by = o;
            if (by != null) {
                b.events.clear();
                b.capture(s, by);
                for (Event e : b.events) event(server, w, b, e, fleets, now);
            } else {
                s.struck = false;
                s.morale = 0.3;
            }
        }
        follow(b, fleets);
        int[] sunk = new int[2], taken = new int[2];
        for (Warship s : b.ships) {
            if (s.sunk) sunk[s.side]++;
            if (s.prize) taken[s.side]++;
        }
        boolean[] lost = {b.active(0) == 0 && b.active(1) > 0, b.active(1) == 0 && b.active(0) > 0};
        for (UUID id : collectFleets(b)) {
            Fleet f = fleets.get(id);
            if (f == null || f.ships.isEmpty()) continue;
            int side = sideOf(b, id);
            boolean allOut = true;
            for (Warship s : b.ships) if (s.fleet.equals(id) && !s.sunk && !s.out) allOut = false;
            if ((lost[side] || allOut) && f.home != null && f.mission != Fleet.Mission.RETURN) {
                f.mission = Fleet.Mission.RETURN;
                f.status = Fleet.Status.RETREATING;
            }
        }
        for (int s = 0; s < 2; s++) {
            String tally = "§6The battle off " + b.place + " is over" + (lost[s] ? " (we were beaten)" : lost[1 - s] ? " (the enemy is beaten)" : "") + ":§r "
                    + count(sunk[1 - s], "enemy ship") + " sunk and " + count(taken[s], "prize") + " taken; we lost " + sunk[s] + " sunk and "
                    + taken[1 - s] + " taken.";
            for (UUID n : nations(b, s)) Fleets.tell(server, w, n, tally);
        }
    }

    private static java.util.Set<UUID> collectFleets(NavalBattle b) {
        java.util.Set<UUID> out = new java.util.LinkedHashSet<>(b.fleets(0));
        out.addAll(b.fleets(1));
        return out;
    }

    private static String count(int n, String what) { return n + " " + what + (n == 1 ? "" : "s"); }

    static String nationName(WorldSnapshot w, UUID id) {
        Nation n = w.nations.get(id);
        return n == null ? "an enemy" : n.name;
    }

    // ------------------------------------------------------------------------------------------- the player's orders

    /**
     * an order to the player's ships in battle ({@code ids}: their ids), {@code arg} "KIND|..." :
     * MOVE|heading (pts: the point; several ships form a line ahead ending there), HOLD, FLEE, AUTO (back to the
     * admiral or captain), ATTACK|ship, CLOSE|ship, KEEP|ship|blocks, BOARD|ship, FOLLOW|ship, AMMO|ROUND..,
     * FIRE|on/off, LINE_AHEAD, LINE_ABREAST, SCREEN, PROP|AUTO/SAIL/STEAM, SPEED|full/half, SCUTTLE
     */
    public static String order(WorldSnapshot w, Nation n, List<String> ids, List<Double> pts, String arg) {
        String[] a = (arg == null ? "" : arg).split("\\|");
        List<Warship> sel = new ArrayList<>();
        NavalBattle bt = null;
        for (String id : ids)
            for (NavalBattle b : ACTIVE) {
                Warship s = b.find(parse(id));
                if (s != null && s.nation.equals(n.id) && !s.sunk) {
                    if (bt == null) bt = b;
                    if (b == bt) sel.add(s);
                }
            }
        if (sel.isEmpty() || bt == null) return "No ships of yours in battle selected.";
        Warship tgt = a.length > 1 ? bt.find(parse(a[1])) : null;
        switch (a[0]) {
            case "MOVE" -> {
                if (pts.size() < 2) return null;
                double h = a.length > 1 ? num(a[1]) : Double.NaN;
                double px = pts.get(0), pz = pts.get(1);
                double lineH = Double.isNaN(h) ? NavalBattle.bearing(centreOf(sel)[0], centreOf(sel)[1], px, pz) : h, r = Math.toRadians(lineH);
                for (int i = 0; i < sel.size(); i++) {
                    Warship s = sel.get(i);
                    s.order.set(Order.MOVE, null);
                    s.order.tx = px - Math.cos(r) * NavalTactics.SPACING * i;
                    s.order.tz = pz - Math.sin(r) * NavalTactics.SPACING * i;
                    s.order.heading = h;
                }
            }
            case "HOLD" -> sel.forEach(s -> { s.order.set(Order.HOLD, null); s.order.heading = Double.NaN; });
            case "FLEE" -> sel.forEach(s -> s.order.set(Order.FLEE, null));
            case "AUTO" -> sel.forEach(s -> s.order.set(Order.AUTO, null));
            case "ATTACK", "CLOSE", "KEEP", "BOARD", "FOLLOW" -> {
                if (tgt == null || tgt.sunk) return "Pick a ship.";
                boolean foe = tgt.side != sel.getFirst().side;
                if (!a[0].equals("FOLLOW") && !foe) return "Pick an enemy ship.";
                if (a[0].equals("FOLLOW") && foe) return "Pick one of your own ships to follow.";
                for (int i = 0; i < sel.size(); i++) {
                    Warship s = sel.get(i);
                    if (s == tgt) continue;
                    Order o = switch (a[0]) {
                        case "KEEP" -> Order.KEEP;
                        case "BOARD" -> Order.BOARD;
                        case "FOLLOW" -> Order.FOLLOW;
                        default -> Order.CLOSE;
                    };
                    s.order.set(o, tgt.id());
                    s.order.dist = a[0].equals("ATTACK") ? 30 : a[0].equals("KEEP") ? (a.length > 2 ? num(a[2]) : 55) : 0;
                    s.order.offF = -NavalTactics.SPACING * (i + 1);
                    s.order.offR = 0;
                    if (foe) s.aim = tgt.id();
                }
            }
            case "AMMO" -> {
                Ammo am;
                try { am = Ammo.valueOf(a.length > 1 ? a[1] : ""); } catch (IllegalArgumentException e) { return "Unknown shot."; }
                for (Warship s : sel) NavalAi.setAmmo(s, am);
            }
            case "FIRE" -> {
                boolean on = a.length > 1 ? a[1].equals("on") : !sel.getFirst().fireAtWill;
                for (Warship s : sel) s.fireAtWill = on;
            }
            case "LINE_AHEAD", "LINE_ABREAST", "SCREEN" -> formation(sel, a[0]);
            case "PROP" -> {
                NavalBattle.Propulsion p;
                try { p = NavalBattle.Propulsion.valueOf(a.length > 1 ? a[1] : ""); } catch (IllegalArgumentException e) { return "Sail, steam or auto."; }
                for (Warship s : sel) s.propulsion = p;
            }
            case "SPEED" -> sel.forEach(s -> s.throttle = a.length > 1 && a[1].equals("half") ? NavalTactics.HALF_AHEAD : 1);
            case "SCUTTLE" -> {
                for (Warship s : sel) bt.scuttle(s);
            }
            default -> { return "Unknown order."; }
        }
        return null;
    }

    /** a formation on the first ship selected: the others in her wake, abreast of her, or screening ahead of her */
    static void formation(List<Warship> sel, String kind) {
        Warship lead = sel.getFirst();
        int n = sel.size();
        for (int i = 1; i < n; i++) {
            Warship s = sel.get(i);
            switch (kind) {
                case "LINE_AHEAD" -> {
                    s.order.set(Order.FOLLOW, sel.get(i - 1).id());
                    s.order.offF = -NavalTactics.SPACING;
                    s.order.offR = 0;
                }
                case "LINE_ABREAST" -> {
                    s.order.set(Order.FOLLOW, lead.id());
                    int k = (i + 1) / 2;
                    s.order.offF = 0;
                    s.order.offR = (i % 2 == 1 ? 1 : -1) * NavalTactics.SPACING * k;
                }
                default -> {
                    s.order.set(Order.FOLLOW, lead.id());
                    s.order.offF = NavalTactics.SPACING * 2.5;
                    s.order.offR = (i - 1 - (n - 2) / 2.0) * NavalTactics.SPACING * 1.5;
                }
            }
        }
    }

    static double[] centreOf(List<Warship> l) {
        double x = 0, z = 0;
        for (Warship s : l) { x += s.x; z += s.z; }
        return new double[] {x / l.size(), z / l.size()};
    }

    private static UUID parse(String s) {
        try { return UUID.fromString(s); } catch (IllegalArgumentException | NullPointerException e) { return null; }
    }

    private static double num(String s) {
        try { return Double.parseDouble(s); } catch (NumberFormatException e) { return Double.NaN; }
    }

    // ------------------------------------------------------------------------------------------- the map

    /** fleet f's ships in battle, for the map: everything for its own side, the outside of them for the enemy */
    public static void live(CompoundTag t, Fleet f, boolean own) {
        NavalBattle b = of(f.id);
        if (b == null) return;
        t.putString("battle", b.id.toString());
        t.putInt("side", sideOf(b, f.id));
        NavalBattle.Command c = b.commands.get(f.id);
        if (c != null && c.ai) t.putBoolean("admiralFights", true);
        ListTag l = new ListTag();
        for (Warship s : b.ships) {
            if (!s.fleet.equals(f.id) || s.sunk) continue;
            CompoundTag x = new CompoundTag();
            x.putString("id", s.id().toString());
            x.putString("n", s.ship.name);
            x.putString("k", s.cls.name());
            x.putFloat("x", (float) s.x);
            x.putFloat("z", (float) s.z);
            x.putFloat("h", (float) s.heading);
            x.putFloat("v", (float) s.speed);
            x.putFloat("hull", (float) s.hull());
            x.putFloat("sails", (float) s.sails());
            x.putFloat("fire", (float) s.fire);
            if (s.struck) x.putBoolean("struck", true);
            if (s.out) x.putBoolean("out", true);
            if (s.prize) x.putBoolean("prize", true);
            if (s.flagship) x.putBoolean("flag", true);
            if (s.boarding != null) x.putString("boarding", s.boarding.toString());
            if (own) {
                x.putFloat("crew", (float) s.crew());
                x.putFloat("morale", (float) s.morale);
                x.putFloat("leaks", (float) Math.min(1, s.leaks));
                x.putString("ammo", s.ammo.name());
                x.putBoolean("faw", s.fireAtWill);
                x.putString("order", s.order.order.name());
                x.putString("plan", s.plan().order.name());
                if (s.plan().target != null) x.putString("target", s.plan().target.toString());
                if (s.plan().order == Order.MOVE) { x.putFloat("tx", (float) s.plan().tx); x.putFloat("tz", (float) s.plan().tz); }
                x.putString("prop", s.propulsion.name());
                x.putBoolean("steam", s.steaming);
                x.putFloat("thr", (float) s.throttle);
                x.putFloat("coal", (float) s.ship.coalShare());
                int slots = NavalTactics.Slot.values().length;
                float[] rl = new float[slots], g = new float[slots];
                for (NavalTactics.Slot sl : NavalTactics.Slot.values()) {
                    double full = s.battery.reload(sl);
                    rl[sl.ordinal()] = full <= 0 ? 0 : (float) Math.min(1, s.reload[sl.ordinal()] / full);
                    g[sl.ordinal()] = (float) s.guns[sl.ordinal()];
                }
                ListTag rt = new ListTag(), gt = new ListTag();
                for (int i = 0; i < slots; i++) { rt.add(net.minecraft.nbt.FloatTag.valueOf(rl[i])); gt.add(net.minecraft.nbt.FloatTag.valueOf(g[i])); }
                x.put("reload", rt);
                x.put("guns", gt);
            }
            ListTag fired = new ListTag();                      // the shots of the last two seconds: "target|rake"
            for (NavalBattle.Shot sh : b.shots) if (sh.from().equals(s.id())) fired.add(StringTag.valueOf(sh.to() + "|" + (sh.rake() ? 1 : 0)));
            x.put("fired", fired);
            l.add(x);
        }
        t.put("tac", l);
    }
}
