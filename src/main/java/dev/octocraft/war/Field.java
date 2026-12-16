package dev.octocraft.war;

import dev.octocraft.town.TownData;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
import dev.octocraft.war.Doctrine.Formation;
import dev.octocraft.war.Doctrine.Roe;
import dev.octocraft.war.Doctrine.Stance;
import dev.octocraft.war.Doctrine.Tactic;
import dev.octocraft.war.Division.Status;
import dev.octocraft.vehicle.Artillery;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Relation;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Divisions in the field, simulated where no player is watching (the packed half of the hybrid model): each one
 * stands somewhere real, marches at its real pace over the real terrain, and fights hostile divisions it meets
 * with combat maths built from its actual men and equipment (HOI-style attack against defence or breakthrough,
 * organisation and strength damage, terrain, entrenchment, flanks, formation, stance and tactics).
 *
 * <p>Stepped once a second. Near a player a division unpacks into real soldiers and vehicles (see Deploy) and
 * this maths stands aside for it.
 */
public final class Field {
    /** blocks: hostile divisions closer than this are in contact and fight */
    public static final double CONTACT = 48;
    /** blocks: a mounted division gets down from its lorries when an enemy division is this close */
    public static final double DISMOUNT = CONTACT * 1.6;
    /** blocks a second per km/h of the division's road speed (foot 4 km/h: 3 blocks a second) */
    public static final double PACE = 0.75;
    /** near the enemy a division drops back to this share of its marching pace (or the drill book's, {@link #battlePace}) */
    private static final double DEPLOYED = 1 / 3.0;
    /** blocks: a town this close supplies and reinforces a division */
    public static final double SUPPLY_RANGE = 480;
    /** blocks: frontage one division holds when spread along a line */
    public static final double FRONTAGE = 40;
    /** ranges of indirect fire, blocks */
    public static final double MORTAR_RANGE = 250, GUN_RANGE = 600;

    private Field() {}

    /** the game time of the last field second (for what clients are sent) */
    public static long NOW;

    /** a running battle between an attacker and a defender (one pair; a division can be in several) */
    public record Contact(Division attacker, Division defender, boolean skirmish) {}

    /** the last second's battles, for the map and the reports */
    public static final List<Contact> CONTACTS = new ArrayList<>();
    /** game time a pair first met (for the ambush bonus and battle reports) */
    private static final Map<String, Long> MET = new HashMap<>();

    public enum Terrain {
        PLAINS("Plains", 1.0, 1.0), FOREST("Forest", 0.7, 0.85), HILLS("Hills", 0.7, 0.75), MOUNTAINS("Mountains", 0.4, 0.6),
        MARSH("Marsh", 0.5, 0.7), DESERT("Desert", 0.9, 1.0), URBAN("Town", 0.9, 0.7), RIVER("River", 0.3, 0.6), WATER("Sea", 0, 0);

        public final String title;
        /** march speed and attack against a defender standing here, multipliers */
        public final double speed, attack;

        Terrain(String title, double speed, double attack) { this.title = title; this.speed = speed; this.attack = attack; }
    }

    // ------------------------------------------------------------------------------------------- terrain

    /** the ground at x, z, read from the biome (never loads a chunk: unloaded ones use the generator's biome) */
    public static Terrain terrain(ServerLevel level, double x, double z, List<TownRecord> towns) {
        for (TownRecord t : towns) {
            double dx = t.centre().getX() - x, dz = t.centre().getZ() - z;
            if (dx * dx + dz * dz < 60 * 60) return Terrain.URBAN;
        }
        // where the chunk is loaded the blocks say more than the biome: a wood, a ford (war.March)
        Terrain g = March.ground(level, x, z);
        if (g != null) return g;
        // an unloaded chunk's biome is the world generator's, not the map's: the map's sea mask knows the sea
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        if (level.getChunkSource().getChunkNow(bx >> 4, bz >> 4) == null) {
            switch (dev.octocraft.world.LandChart.at(bx >> 4, bz >> 4) & ~48) {       // (-1, no chart, falls through)
                case 0 -> { return Terrain.WATER; }
                case 1, 9 -> { return Terrain.PLAINS; }
                case 2, 10 -> { return Terrain.FOREST; }
                case 3, 11 -> { return Terrain.HILLS; }
                case 4, 12 -> { return Terrain.MOUNTAINS; }
                default -> { }
            }
            Boolean sea = dev.octocraft.world.SeaMask.isSea(bx >> 4, bz >> 4);
            if (sea != null && sea) return Terrain.WATER;
        }
        Holder<Biome> b = level.getBiome(BlockPos.containing(x, 64, z));
        if (b.is(BiomeTags.IS_OCEAN) || b.is(BiomeTags.IS_DEEP_OCEAN)) return Terrain.WATER;
        if (b.is(BiomeTags.IS_RIVER)) return Terrain.RIVER;
        if (b.is(BiomeTags.IS_MOUNTAIN)) return Terrain.MOUNTAINS;
        if (b.is(BiomeTags.IS_HILL) || b.is(BiomeTags.IS_BADLANDS)) return Terrain.HILLS;
        if (b.is(BiomeTags.IS_FOREST) || b.is(BiomeTags.IS_JUNGLE) || b.is(BiomeTags.IS_TAIGA)) return Terrain.FOREST;
        String path = b.unwrapKey().map(k -> k.location().getPath()).orElse("");
        if (path.contains("swamp") || path.contains("marsh") || path.contains("mangrove")) return Terrain.MARSH;
        if (path.contains("desert") || path.contains("savanna")) return Terrain.DESERT;
        if (path.contains("peak") || path.contains("slope")) return Terrain.MOUNTAINS;
        return Terrain.PLAINS;
    }

    // ------------------------------------------------------------------------------------------- composition

    private static long count(Division d, UnitType.Tag tag) {
        return d.slots.stream().map(UnitType::get).filter(u -> u != null && u.has(tag)).count();
    }

    private static boolean has(Division d, String unit) { return d.slots.contains(unit); }

    /** the NATO symbol for the division's main arm: infantry, armour, mech, motor, cavalry, artillery, recon, at, aa, engineer */
    public static String symbol(List<String> slots) {
        int n = Math.min(DivisionTemplate.LINE, slots.size());
        Map<String, Integer> score = new HashMap<>();
        for (String s : slots.subList(0, n)) {
            UnitType u = UnitType.get(s);
            if (u == null) continue;
            String k = u.has(UnitType.Tag.TANK) ? "armour"
                    : u.has(UnitType.Tag.MECHANISED) && u.has(UnitType.Tag.INFANTRY) ? "mech"
                    : u.has(UnitType.Tag.CAVALRY) ? "cavalry"
                    : u.has(UnitType.Tag.RECON) ? "recon"
                    : u.has(UnitType.Tag.ARTILLERY) ? "artillery"
                    : u.has(UnitType.Tag.ANTI_TANK) ? "at"
                    : u.has(UnitType.Tag.AA) ? "aa"
                    : u.has(UnitType.Tag.ENGINEER) ? "engineer"
                    : u.has(UnitType.Tag.MOTORISED) && u.has(UnitType.Tag.INFANTRY) ? "motor"
                    : "infantry";
            score.merge(k, k.equals("armour") ? 3 : 1, Integer::sum);   // a few tanks make an armoured division
        }
        return score.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("infantry");
    }

    /** the share of a division's line units carrying this tag (0..1) */
    static double armShare(Division d, UnitType.Tag tag) {
        int n = 0, k = 0;
        for (int i = 0; i < Math.min(DivisionTemplate.LINE, d.slots.size()); i++) {
            UnitType u = UnitType.get(d.slots.get(i));
            if (u == null) continue;
            n++;
            if (u.has(tag)) k++;
        }
        if (n == 0)                                                   // a detachment of horse artillery or scouts: its support units
            for (String s : d.slots) {
                UnitType u = UnitType.get(s);
                if (u == null || !Drill.fighting(u)) continue;
                n++;
                if (u.has(tag)) k++;
            }
        return n == 0 ? 0 : k / (double) n;
    }

    /** the share of a division's line units that fight with firearms (0..1) */
    static double firearmShare(Division d) {
        int n = 0, k = 0;
        for (int i = 0; i < Math.min(DivisionTemplate.LINE, d.slots.size()); i++) {
            UnitType u = UnitType.get(d.slots.get(i));
            if (u == null) continue;
            n++;
            if (u.firearms()) k++;
        }
        return n == 0 ? 0 : k / (double) n;
    }

    /**
     * the pike rule as a multiplier on a melee force's attack: {@code melee} share of spears and pikes, against a foe with
     * {@code cavalry} share of horse and {@code firearms} share of firearms. Up to x2 against all-cavalry; against foot
     * with firearms the spearmen are shot down before they close (down to x0.3); horse with carbines is in between.
     */
    public static double meleeEdge(double melee, double cavalry, double firearms) {
        double vsHorse = 1 + cavalry;                                      // x2 against an all-cavalry force
        double vsFire = 1 - 0.7 * firearms * (1 - cavalry);                // riflemen on foot: x0.3
        return 1 + melee * (vsHorse * vsFire - 1);
    }

    /** the pike rule for the native villages' fights with a division in the field maths (world.Tribes) */
    public static double meleeEdge(Division foe) {
        return meleeEdge(1, armShare(foe, UnitType.Tag.CAVALRY), firearmShare(foe));
    }

    /** reach of its own indirect fire, blocks (0 = none) */
    public static double fireRange(Division d) {
        if (has(d, "artillery") || has(d, "artillery_company")) return GUN_RANGE;
        if (has(d, "mortar_team")) return MORTAR_RANGE;
        if (armShare(d, UnitType.Tag.ARTILLERY) > 0) return GUN_RANGE;   // the designer's other batteries (howitzers, rockets, siege)
        return 0;
    }

    private static double artillerySoft(Division d) {
        double s = 0;
        for (String id : d.slots) {
            UnitType u = UnitType.get(id);
            if (u != null && u.has(UnitType.Tag.ARTILLERY)) s += u.stats().soft();
        }
        return s * d.equipment;
    }

    /** the lorries and half-tracks it has to carry men in (as raised, times the equipment still in service) */
    public static int lift(Division d) {
        int n = 0;
        for (String slot : d.slots) {
            UnitType u = UnitType.get(slot.startsWith("+") ? slot.substring(1) : slot);
            if (u == null || u.support()) continue;                   // support lorries tow guns and carry stores
            n += u.equipment().getOrDefault("octocraft:truck", 0);
        }
        return (int) Math.floor(n * Math.max(0, d.equipment));
    }

    private static boolean motorised(Division d) { return count(d, UnitType.Tag.MOTORISED) + count(d, UnitType.Tag.MECHANISED) + count(d, UnitType.Tag.ARMOUR) > 0; }

    // ------------------------------------------------------------------------------------------- the tick

    /** milliseconds the last field second took, and the most any took since reset (devtests watch these) */
    public static double LAST_MS, MAX_MS;

    /**
     * forgets the last world's battles when the server stops (singleplayer: quitting one world and opening another
     * kept its running sea battles, land contacts, report timers and the march routes' picture of the ground)
     */
    public static void reset() {
        CONTACTS.clear();
        MET.clear();
        LAST_REPORT.clear();
        March.forget();
        dev.octocraft.war.navy.NavalBattles.ACTIVE.clear();
    }

    public static void tick(MinecraftServer server) {
        if (server.overworld().getGameTime() % 20 != 0) return;
        long t0 = System.nanoTime();
        second(server);
        LAST_MS = (System.nanoTime() - t0) / 1e6;
        MAX_MS = Math.max(MAX_MS, LAST_MS);
    }

    private static void second(MinecraftServer server) {
        ServerLevel level = server.overworld();
        long now = level.getGameTime();
        NOW = now;
        OctoWorldData data = OctoWorldData.get(server);
        WorldSnapshot w = data.state;
        List<TownRecord> towns = new ArrayList<>(OctoWorld.get(server).towns());
        List<Division> field = new ArrayList<>();
        // every division's general (his own division; attached ones fight under their own officers)
        Map<UUID, General> heads = new HashMap<>();
        for (General g : w.generals) if (g.division != null) heads.put(g.division, g);
        for (Division d : w.divisions) d.general = heads.get(d.id);
        for (Division d : w.divisions) {
            if (d.training()) { d.status = Status.TRAINING; continue; }
            if (!d.embarked.isEmpty()) continue;                       // at sea aboard a fleet
            if (d.stationed()) continue;                               // in barracks (war.Barracks): off the field
            if (d.afloat()) { dev.octocraft.war.navy.Landings.step(server, w, d, now); continue; }   // in the landing craft
            if (!d.placed) place(server, w, d, towns);
            if (d.org < 0) d.org = d.orgMax();
            field.add(d);
        }
        CONTACTS.clear();
        // ---- orders that follow something (a target, the parent), timed holds, formation changes, the queue
        orders(server, w, field, towns, now);
        Map<Division, Terrain> ground = new HashMap<>();
        for (Division d : field) ground.put(d, terrain(level, d.x, d.z, towns));
        // ---- contacts
        Map<Division, List<Division>> attackers = new HashMap<>();
        Set<Division> fighting = new HashSet<>();
        for (int i = 0; i < field.size(); i++)
            for (int j = i + 1; j < field.size(); j++) {
                Division a = field.get(i), b = field.get(j);
                if (!w.fights(a.nation, b.nation)) continue;
                double dx = a.x - b.x, dz = a.z - b.z;
                if (dx * dx + dz * dz > CONTACT * CONTACT) continue;
                boolean aAtt = attacking(a), bAtt = attacking(b);
                if (!aAtt && !bAtt) {
                    // two defenders face to face: they trade fire if either is free to
                    if (a.roe == Roe.FIRE_AT_WILL || b.roe == Roe.FIRE_AT_WILL) {
                        CONTACTS.add(new Contact(a, b, true));
                        fighting.add(a); fighting.add(b);
                    }
                    continue;
                }
                if (aAtt) { CONTACTS.add(new Contact(a, b, false)); attackers.computeIfAbsent(b, k -> new ArrayList<>()).add(a); }
                if (bAtt) { CONTACTS.add(new Contact(b, a, false)); attackers.computeIfAbsent(a, k -> new ArrayList<>()).add(b); }
                fighting.add(a); fighting.add(b);
                String key = key(a, b);
                if (!MET.containsKey(key)) {
                    MET.put(key, now);
                    battle(server, w, a);                         // a battle on the generals' records
                    battle(server, w, b);
                    report(server, w, a, "§c" + a.name + " is in battle with " + b.name + " (" + terrain(level, b.x, b.z, towns).title + ").");
                    report(server, w, b, "§c" + b.name + " is in battle with " + a.name + " (" + terrain(level, b.x, b.z, towns).title + ").");
                }
            }
        MET.keySet().removeIf(k -> CONTACTS.stream().noneMatch(c -> key(c.attacker(), c.defender()).equals(k)));

        // ---- facing: each unit in battle faces the first enemy it met (wheeling at its formation's pace); a later
        // enemy can come at its flank or rear. A unit the player has faced keeps its facing.
        face(field, now);
        // ---- the guns limber to move and unlimber to fight; a general's divisions take up formations themselves
        for (Division d : field) drill(w, d, attackers.getOrDefault(d, List.of()), fighting.contains(d),
                !enemiesNear(d, field, w, CONTACT * 4).isEmpty(), now);

        // ---- combat: everyone fires at once, damage applied after
        Map<Division, double[]> dmg = new HashMap<>();     // org, strength
        Map<Division, List<Division>> melee = new HashMap<>();
        for (Contact c : CONTACTS) {
            Division a = c.attacker(), d = c.defender();
            if (a.deployed && d.deployed) continue;        // both on the ground: the real soldiers fight it out
            Terrain t = ground.getOrDefault(d, Terrain.PLAINS), ta = ground.getOrDefault(a, Terrain.PLAINS);
            double rate = c.skirmish() ? 0.3 : 1;
            hit(a, d, true, ta, t, now, rate, dmg);
            hit(d, a, false, t, ta, now, rate, dmg);       // the defender fires back
            if (dist(a, d) <= Drill.MELEE_RANGE) {
                melee.computeIfAbsent(a, k -> new ArrayList<>()).add(d);
                melee.computeIfAbsent(d, k -> new ArrayList<>()).add(a);
            }
        }
        for (Division d : field) {
            if (melee.containsKey(d)) { if (d.meleeSince <= 0) d.meleeSince = now; }
            else d.meleeSince = 0;
        }
        // artillery standing back joins friendly battles in reach (unlimbered, and laid onto them)
        for (Division g : field) {
            double range = fireRange(g);
            if (range <= 0 || fighting.contains(g) || g.roe == Roe.HOLD_FIRE || g.supply <= 0 || g.routing) continue;
            if (g.order.type == Order.Type.FIRE_MISSION) continue;
            boolean support = g.order.type == Order.Type.SUPPORT || g.order.type == Order.Type.HOLD || g.order.type == Order.Type.DEFEND_LINE
                    || g.order.type == Order.Type.RESERVE;
            if (!support) continue;
            if (Drill.mix(g).has(Drill.Arm.GUNS)) range = Drill.gunReach(g, ground.getOrDefault(g, Terrain.PLAINS));
            for (Contact c : CONTACTS) {
                Division enemy = c.attacker().nation.equals(g.nation) ? c.defender() : c.defender().nation.equals(g.nation) ? c.attacker() : null;
                if (enemy == null || dist(g, enemy) > range) continue;
                if (!gunsReady(g, now)) break;                              // limbered, or still unlimbering
                if (Drill.offFacing(g, enemy.x, enemy.z) > Drill.GUN_ARC) {    // out of its arc: the guns are laid round onto it first
                    if (!g.faceHeld) lay(g, yaw(enemy.x - g.x, enemy.z - g.z));
                    break;
                }
                DivisionVehicles.aim(g, enemy.x, enemy.z, 14, now);
                if (!(enemy.deployed && DivisionVehicles.serving(g.id))) bombard(g, enemy, 0.5, ground.getOrDefault(g, Terrain.PLAINS), now, dmg);
                g.status = Status.FIRING;
                g.supply = Math.max(0, g.supply - 0.002);
                break;
            }
        }
        // fire missions
        for (Division g : field) {
            if (g.order.type != Order.Type.FIRE_MISSION) continue;
            double[] tgt = g.order.last();
            double range = fireRange(g);
            if (tgt == null || range <= 0) { next(g); continue; }
            if (Drill.mix(g).has(Drill.Arm.GUNS) && fireRange(g) >= GUN_RANGE) range = Math.max(Drill.gunReach(g, ground.getOrDefault(g, Terrain.PLAINS)), MORTAR_RANGE);
            double r = Math.hypot(tgt[0] - g.x, tgt[1] - g.z);
            if (r > range) { tell(server, w, g, g.name + ": target out of range (" + Math.round(r) + " of " + Math.round(range) + " blocks)."); next(g); continue; }
            if (g.supply <= 0.02) { tell(server, w, g, g.name + ": out of shells, fire mission ended."); next(g); continue; }
            g.status = Status.FIRING;
            g.facing = yaw(tgt[0] - g.x, tgt[1] - g.z);
            if (!gunsReady(g, now)) continue;                                  // unlimbering first
            g.supply = Math.max(0, g.supply - 0.004);
            DivisionVehicles.aim(g, tgt[0], tgt[1], g.order.spread, now);
            boolean real = DivisionVehicles.serving(g.id);                     // its guns stand in the world: their own shells fly
            if (!real) Artillery.missionSalvo(level, g, tgt, g.order.spread);
            for (Division e : field)
                if (w.fights(g.nation, e.nation) && Math.hypot(e.x - tgt[0], e.z - tgt[1]) < g.order.spread + 30
                        && !(real && e.deployed))
                    bombard(g, e, 1, ground.getOrDefault(g, Terrain.PLAINS), now, dmg);
            if (--g.order.rounds <= 0) { tell(server, w, g, g.name + ": fire mission complete."); next(g); }
        }
        // a detachment near its division draws ammunition from it
        for (Division d : field) {
            if (d.parent == null) continue;
            Division p = Detachments.byId(w, d.parent);
            if (p == null || dist(d, p) > Drill.REJOIN_RANGE * 2 || p.supply <= d.supply) continue;
            double give = Math.min(Drill.AMMO_SHARE, (p.supply - d.supply) / 2);
            d.supply += give;
            p.supply -= give * d.men / Math.max(1.0, p.men);
        }
        // morale: a general close by, friends beside it and high ground steady a unit; fatigue unsettles it
        dmg.forEach((d, x) -> x[0] *= Drill.steadiness(d, field, ground.getOrDefault(d, Terrain.PLAINS)));
        Set<Division> wasRouting = new HashSet<>();
        for (Division d : field) if (d.routing) wasRouting.add(d);
        dmg.forEach((d, x) -> {
            d.org = Math.max(0, d.org - x[0]);
            double before = d.equipment;
            d.equipment = Math.max(0, d.equipment - x[1]);
            // men fall with the equipment they crew (a tenth of the losses are lightly wounded and stay)
            int alive = (int) Math.ceil(d.menRaised * (0.1 + 0.9 * d.equipment));
            if (d.equipment < before) d.men = Math.max(0, Math.min(d.men, alive));
            d.entrench = Math.max(0, d.entrench - x[1] * 2);
        });

        // ---- experience: fighting teaches most; drill at home brings raw men up to a regular standard
        for (Division d : field) {
            if (fighting.contains(d) || dmg.containsKey(d)) {
                d.xp = Math.min(1, d.xp + COMBAT_XP * (1 - d.xp));
                General g = Operations.commander(w, d.id);
                if (g != null) g.xp = Math.min(1, g.xp + GENERAL_XP * (1 - g.xp));
            }
            else if ((d.status == Status.IDLE || d.status == Status.DUG_IN) && d.xp < Division.DRILL_CAP && nearHome(d, towns))
                d.xp = Math.min(Division.DRILL_CAP, d.xp + DRILL_XP);
        }

        // ---- per division: retreat, move, dig in, recover, supply
        List<Division> destroyed = new ArrayList<>();
        Set<Division> surrendered = new HashSet<>();
        for (Division d : field) {
            boolean inCombat = fighting.contains(d) || dmg.containsKey(d);
            boolean shaken = inCombat || now - d.shotAt < 100;      // losing men to distant fire: it can break before the battle is joined
            General gen = d.general;
            if (d.men <= 0 || d.equipment <= 0.02) { destroyed.add(d); continue; }
            List<Division> foes = attackers.getOrDefault(d, List.of());
            // ---- morale: a friend running nearby shakes it; broken in battle it routs; away from the enemy it rallies
            if (shaken && !d.routing) {
                int running = 0;
                for (Division f : field)
                    if (f != d && f.routing && f.nation.equals(d.nation) && dist(f, d) <= Drill.ROUT_SPREAD) running++;
                d.org = Math.max(0, d.org - d.orgMax() * Drill.ROUT_SHOCK * Math.min(2, running));
            }
            if (shaken && !d.routing && d.orgShare() <= Drill.ROUT_AT * (d.guard ? 0.5 : 1) && !encircled(d, field, w)) {
                d.routing = true;
                d.routs++;
                retreat(d, foes.isEmpty() ? enemiesNear(d, field, w, inCombat ? CONTACT * 1.5 : 250) : foes, level, towns);
                d.order.run = true;
                report(server, w, d, "§c" + d.name + " is routing!");
                if (d.routs >= Drill.SHATTER_ROUTS || d.men < d.menRaised * Drill.SHATTER_MEN) {
                    d.shattered = true;
                    goHome(d, towns);
                    report(server, w, d, "§4" + d.name + " is shattered and leaves the field for home.");
                }
            } else if (d.routing && !d.shattered && d.orgShare() >= Drill.RALLY_AT && enemiesNear(d, field, w, Drill.RALLY_CLEAR).isEmpty()) {
                d.routing = false;
                d.order = Order.hold();
                d.order.run = false;
                report(server, w, d, "§a" + d.name + " has rallied.");
            }
            if (d.shattered && nearHome(d, towns)) { d.shattered = false; d.routing = false; d.routs = 0; d.order = Order.hold(); }
            if (!foes.isEmpty() && d.order.type != Order.Type.FALL_BACK && !d.routing) {
                double share = d.orgShare();
                double at = d.defenceTactic == Tactic.HOLD ? 0 : d.defenceTactic == Tactic.ELASTIC ? 0.5
                        : d.defenceTactic == Tactic.DELAY ? 0.6 : d.stance.retreatAt;
                if (d.order.type == Order.Type.SCREEN) at = Math.max(at, 0.6);
                if (d.guard) at = Math.min(at, Drill.ROUT_AT);                // guard mode: it stands until it breaks
                if (share <= at || share <= 0.001) {
                    if (encircled(d, field, w)) {
                        if (share <= 0.001) {
                            destroyed.add(d);
                            surrendered.add(d);
                            report(server, w, d, "§4" + d.name + " is surrounded and has surrendered.");
                            for (Division f : foes) report(server, w, f, "§a" + d.name + " has surrendered to " + f.name + ".");
                            continue;
                        }
                    } else {
                        retreat(d, foes, level, towns);
                        report(server, w, d, "§e" + d.name + " is falling back (" + Math.round(share * 100) + "% organisation).");
                    }
                }
            }
            double bx = d.x, bz = d.z;
            move(d, level, towns, inCombat, server, w, now);
            boolean moved = Math.hypot(d.x - bx, d.z - bz) > 0.05;
            d.vx = d.x - bx;
            d.vz = d.z - bz;
            d.steppedAt = now;
            if (d.order.type == Order.Type.CHARGE) d.chargeRun += Math.hypot(d.x - bx, d.z - bz);
            Drill.tire(d, moved, inCombat, melee.containsKey(d));
            Drill.smoke(d, inCombat && !melee.containsKey(d));
            // a melee won: the enemy broke and ran
            for (Division e : melee.getOrDefault(d, List.of()))
                if (e.routing && !wasRouting.contains(e) && !d.routing) d.org = Math.min(d.orgMax(), d.org + d.orgMax() * Drill.MELEE_WIN);
            if (d.order.type == Order.Type.FALL_BACK && d.org <= 0.001) { d.status = Status.ROUTED; d.routing = true; }
            // dig in standing still
            boolean still = !d.order.type.moves() || d.order.next() == null;
            if (still && Brigades.role(d) != Brigades.Role.HORSE) d.entrench = Math.min(1, d.entrench + (has(d, "engineers") || has(d, "engineer_company") ? 0.006 : 0.004)
                    * (gen == null ? 1 : gen.entrenchMul()));
            else d.entrench = 0;
            // organisation (hungry men rally slowly)
            if (!shaken) {
                double rec = d.orgMax() * 0.008 * (d.supply > 0.1 ? 1 : 0.2) * (has(d, "radio_company") ? 1.25 : 1)
                        * (d.order.type == Order.Type.RESERVE ? 2 : 1) * (d.order.type.moves() && d.order.next() != null ? 0.5 : 1)
                        * (d.food > 0 ? 1 : 0.3) * (gen == null ? 1 : gen.orgRecoveryMul());
                d.org = Math.min(d.orgMax(), d.org + rec);
            }
            // supplies: ammunition, food and fodder each run down on their own (war.Logistics)
            double genUse = gen == null ? 1 : gen.useMul();
            boolean marching = d.order.next() != null && d.order.type.moves();
            double use = inCombat ? 0.0036 : 0;                          // only fighting uses ammunition: not marching, not waiting
            if (has(d, "supply_company")) use *= 0.67;
            use *= Math.max(0.3, 1 - d.lawSupply) * genUse;           // logistics laws: less spilt and wasted on the way
            d.supply = Math.max(0, d.supply - use);
            double eat = Logistics.FOOD_USE * (inCombat ? 1.5 : 1) * genUse * Math.max(0.3, 1 - d.lawSupply);
            if (has(d, "supply_company")) eat *= 0.8;                 // the commissariat's ovens and cattle on the hoof
            d.food = Math.max(0, d.food - eat);
            if (Logistics.horses(d) > 0) {
                double fod = Logistics.FODDER_USE * (marching ? 1.5 : 1) * genUse * (gen != null && gen.has(General.Trait.CAVALRY_LEADER) ? 0.8 : 1);
                d.fodder = Math.max(0, d.fodder - fod);
            }
            // out of food: the men lose heart, and every 10 seconds some fall sick, desert or starve
            if (d.food <= 0) {
                double hunger = gen == null ? 1 : gen.hungerMul();
                d.org = Math.max(0, d.org - d.orgMax() * 0.006 * hunger);
                if (now % 200 == 100 && d.men > 0) {
                    int lost = Math.max(1, (int) Math.round(d.men * Logistics.STARVE_LOSS * hunger));
                    d.men = Math.max(0, d.men - lost);
                    report(server, w, d, "§c" + d.name + " is out of food: men are falling sick and deserting.");
                    if (d.men <= 0) { destroyed.add(d); continue; }
                }
            }
            if (!inCombat && now % 200 == 0 && !Logistics.resupply(server, w, d, towns) && d.order.type != Order.Type.RESUPPLY && Math.min(d.supply, d.food) < 0.2)
                report(server, w, d, "§6" + d.name + " is running out of " + (d.supply < 0.2 ? d.food < 0.2 ? "ammunition and food" : "ammunition" : "food")
                        + ", and no store within its reach has any. Give it the Resupply order, or park a supply wagon beside it.");
            if (inCombat) d.status = attacking(d) ? Status.ATTACKING : Status.DEFENDING;      // (was DEFENDING for an attacker nobody attacked back)
            else if (d.status != Status.FIRING || d.order.type != Order.Type.FIRE_MISSION)
                d.status = d.order.type == Order.Type.FALL_BACK ? (d.org <= 0.001 ? Status.ROUTED : Status.RETREATING)
                        : d.order.next() != null && d.order.type.moves() ? Status.MOVING
                        : d.entrench > 0.5 ? Status.DUG_IN : Status.IDLE;
            if (d.routing) d.status = Status.ROUTED;
        }
        // ---- on the march, motorised infantry ride; they get down when an enemy is near
        for (Division d : field) {
            boolean enemyNear = false;
            for (Division e : field)
                if (e != d && w.fights(d.nation, e.nation) && dist(d, e) < DISMOUNT) { enemyNear = true; break; }
            d.mounted = d.status == Status.MOVING && !enemyNear && d.supply > 0 && motorised(d) && lift(d) > 0;
        }
        // ---- the generals learn: in battle, on the march, and what a battle taught them once it is over
        generalsLearn(server, w, field, fighting, dmg.keySet(), attackers, towns, now);
        for (Division d : destroyed) {
            General lost = Operations.commander(w, d.id);
            if (lost != null && lost.fought >= 0) lost.beaten = true;   // a defeat on his record, if he lives
            w.divisions.remove(d);
            if (d.men <= 0 || d.equipment <= 0.02) report(server, w, d, "§4" + d.name + " has been destroyed.");
            Operations.lost(server, w, d, surrendered.contains(d));   // its general's fate; out of any army
        }
        data.setDirty();
        Commanders.second(server, w, now);
        Live.send(server, w, field);
    }

    private static String key(Division a, Division b) {
        return a.id.compareTo(b.id) < 0 ? a.id + "|" + b.id : b.id + "|" + a.id;
    }

    static boolean attacking(Division d) {
        if (d.status == Status.ROUTED || d.routing || d.shattered || d.roe == Roe.HOLD_FIRE) return false;
        return switch (d.order.type) {
            case ATTACK, PATROL, SUPPORT, CHARGE -> true;
            case FALL_BACK, REDEPLOY, RESERVE, SCREEN, FIRE_MISSION, REJOIN, STATION -> false;
            default -> !d.guard && d.stance == Stance.AGGRESSIVE && d.roe == Roe.FIRE_AT_WILL;   // guard mode: never by itself
        };
    }

    /** hostile divisions within {@code r} blocks of d */
    static List<Division> enemiesNear(Division d, List<Division> field, WorldSnapshot w, double r) {
        List<Division> out = new ArrayList<>();
        for (Division e : field) if (e != d && w.fights(d.nation, e.nation) && dist(d, e) <= r) out.add(e);
        return out;
    }

    static List<Division> enemiesNear(Division d, List<Division> field, WorldSnapshot w) { return enemiesNear(d, field, w, CONTACT * 1.5); }

    /** a shattered unit makes for its home town to refit */
    private static void goHome(Division d, List<TownRecord> towns) {
        for (TownRecord t : towns)
            if (t.id().equals(d.home)) {
                Order o = new Order(Order.Type.FALL_BACK);
                o.points.add(new double[] {t.centre().getX() + 0.5, t.centre().getZ() + 0.5});
                o.run = false;
                d.order = o;
                return;
            }
    }

    /** are d's guns (if any) unlimbered and ready? (a division without field guns: its mortars are always ready) */
    static boolean gunsReady(Division d, long now) {
        if (!Drill.mix(d).has(Drill.Arm.GUNS)) return true;
        return d.guns == Drill.Form.UNLIMBERED && !Drill.forming(d, Drill.Arm.GUNS, now);
    }

    /** the guns re-laid toward a bearing at their slow pace */
    private static void lay(Division g, float bearing) {
        double diff = ((bearing - g.facing) % 360 + 540) % 360 - 180;
        g.facing = Math.abs(diff) <= Drill.LAY_RATE ? bearing : (float) (g.facing + Math.signum(diff) * Drill.LAY_RATE);
    }

    // ------------------------------------------------------------------------------------------- tactical command

    /**
     * orders that follow something: an attack or charge on a division follows it and is done once it is gone or broken;
     * a rejoin follows the parent and merges when near; a timed hold runs out; a formation change is done when formed.
     * Each then gives way to the next order in the queue.
     */
    private static void orders(MinecraftServer server, WorldSnapshot w, List<Division> field, List<TownRecord> towns, long now) {
        for (Division d : new ArrayList<>(field)) {
            Order o = d.order;
            if (o.type != Order.Type.CHARGE) { d.chargeAt = 0; d.chargeRun = 0; }
            if (d.routing) continue;
            if (o.target != null && (o.type == Order.Type.ATTACK || o.type == Order.Type.CHARGE || o.type == Order.Type.MOVE)) {
                Division t = Detachments.byId(w, o.target);
                boolean over = t == null || t.men <= 0 || !t.embarked.isEmpty()
                        || (o.type != Order.Type.MOVE && (t.routing || t.order.type == Order.Type.FALL_BACK || t.status == Status.ROUTED)
                        && !(Drill.mix(d).bulk(Drill.Arm.HORSE) >= 0.5 && o.type == Order.Type.CHARGE && dist(d, t) < PURSUIT));
                if (over) {
                    report(server, w, d, d.name + ": " + (t == null || t.men <= 0 ? "the enemy is destroyed." : t.name + " has broken."));
                    next(d);
                    continue;
                }
                if (o.points.isEmpty()) o.points.add(new double[] {t.x, t.z});
                else o.points.set(o.points.size() - 1, new double[] {t.x, t.z});
                o.at = Math.min(o.at, o.points.size() - 1);
                if (o.type == Order.Type.CHARGE && d.chargeAt <= 0 && dist(d, t) <= Drill.MELEE_RANGE) d.chargeAt = now;
            }
            switch (o.type) {
                case REJOIN -> {
                    Division p = Detachments.byId(w, d.parent);
                    if (p == null) { next(d); continue; }
                    if (dist(d, p) <= Drill.REJOIN_RANGE * 0.8) {
                        String err = Detachments.merge(server, w, d);
                        if (err == null) {
                            field.remove(d);
                            report(server, w, p, d.name + " has rejoined " + p.name + ".");
                        } else { tell(server, w, d, err); next(d); }
                        continue;
                    }
                    o.points.clear();
                    o.points.add(new double[] {p.x, p.z});
                    o.at = 0;
                }
                case RESUPPLY -> {
                    if (now % 100 == 0 && !engaged(d) && Logistics.step(server, w, d, towns)) next(d);
                }
                case DRILL -> {
                    Drill.Form f = Drill.Form.parse(o.arg, null);
                    if (f == null || !Drill.mix(d).has(f.arm)) { next(d); continue; }
                    if (Drill.form(d, f.arm) != f) {
                        Drill.set(d, f, now);
                        if (f == Drill.Form.LIMBERED) d.gunsHeld = true;
                    }
                    if (!Drill.forming(d, f.arm, now)) next(d);
                }
                case HOLD -> {
                    if (o.secs <= 0) { d.holdUntil = 0; continue; }
                    if (d.holdUntil <= 0) d.holdUntil = now + o.secs * 20L;
                    if (now >= d.holdUntil) { d.holdUntil = 0; next(d); }
                }
                default -> { }
            }
        }
    }

    /** each unit in battle faces the first enemy it met (at first sight at once, after that wheeling at its pace) */
    private static void face(List<Division> field, long now) {
        Map<Division, List<Division>> foes = new HashMap<>();
        for (Contact c : CONTACTS) {
            foes.computeIfAbsent(c.attacker(), k -> new ArrayList<>()).add(c.defender());
            foes.computeIfAbsent(c.defender(), k -> new ArrayList<>()).add(c.attacker());
        }
        for (Division d : field) {
            List<Division> l = foes.get(d);
            if (l == null || d.routing) { d.primary = null; continue; }
            Division p = null;
            for (Division e : l) if (e.id.equals(d.primary)) p = e;
            boolean first = d.primary == null;
            if (p == null) {                                           // the one met first (then the nearest)
                long best = Long.MAX_VALUE;
                for (Division e : l) {
                    long met = MET.getOrDefault(key(d, e), now);
                    if (p == null || met < best || met == best && dist(d, e) < dist(d, p)) { best = met; p = e; }
                }
            }
            d.primary = p.id;
            if (d.faceHeld) continue;
            Drill.turnToward(d, yaw(p.x - d.x, p.z - d.z), first);
        }
    }

    /**
     * the drill each second: guns limber to move and unlimber when halted in a fight (unless the player limbered them);
     * a general's divisions (under his operation, not advising) take up formations by themselves: square against
     * charging horse, column for a long march, line to fight; their horse forms line to charge.
     */
    private static void drill(WorldSnapshot w, Division d, List<Division> attackers, boolean inCombat, boolean enemyClose, long now) {
        Drill.Mix m = Drill.mix(d);
        boolean halted = inCombat && engaged(d) && (d.order.type == Order.Type.ATTACK || (d.order.type == Order.Type.MOVE && !d.order.run || d.order.type == Order.Type.PATROL)
                && d.stance != Stance.CAUTIOUS);
        boolean wantsMove = d.order.type.moves() && d.order.next() != null && !halted;
        // a square told to march opens into line first (a square can't move)
        if (wantsMove && m.has(Drill.Arm.FOOT) && d.foot == Drill.Form.SQUARE && !d.routing) Drill.set(d, Drill.Form.LINE, now);
        if (m.has(Drill.Arm.GUNS)) {
            if (wantsMove && d.guns == Drill.Form.UNLIMBERED) Drill.set(d, Drill.Form.LIMBERED, now);
            else if (!wantsMove && d.guns == Drill.Form.LIMBERED && !d.gunsHeld && !d.routing
                    && (inCombat || d.order.type == Order.Type.FIRE_MISSION || nearBattle(d)))
                Drill.set(d, Drill.Form.UNLIMBERED, now);
        }
        if (!auto(w, d)) return;
        if (m.has(Drill.Arm.FOOT)) {
            boolean horse = false;
            for (Division a : attackers) if (Drill.mix(a).bulk(Drill.Arm.HORSE) >= 0.5) horse = true;
            for (Division a : w.divisions)                                // horse coming on at the gallop: the square is formed before it is there
                if (a.placed && a.order.type == Order.Type.CHARGE && d.id.equals(a.order.target) && dist(a, d) < 130
                        && Drill.mix(a).bulk(Drill.Arm.HORSE) >= 0.5) horse = true;
            double[] to = d.order.next();
            boolean longMarch = wantsMove && !inCombat && !enemyClose && to != null && Math.hypot(to[0] - d.x, to[1] - d.z) > 150;
            Drill.Form want = horse && d.orgShare() >= 0.4 && Drill.allowed(d, Drill.Form.SQUARE) ? Drill.Form.SQUARE
                    : longMarch ? Drill.Form.COLUMN : Drill.Form.LINE;
            if (want != d.foot && !Drill.forming(d, Drill.Arm.FOOT, now)) Drill.set(d, want, now);
        }
        if (m.has(Drill.Arm.HORSE)) {
            Drill.Form want = inCombat || d.order.type == Order.Type.CHARGE ? Drill.Form.CHARGE : Drill.Form.HORSE_COLUMN;
            if (want != d.horse && !Drill.forming(d, Drill.Arm.HORSE, now)) Drill.set(d, want, now);
        }
    }

    /** a friendly battle within its guns' reach */
    private static boolean nearBattle(Division d) {
        for (Contact c : CONTACTS) {
            Division e = c.attacker().nation.equals(d.nation) ? c.defender() : c.defender().nation.equals(d.nation) ? c.attacker() : null;
            if (e != null && dist(d, e) <= GUN_RANGE) return true;
        }
        return false;
    }

    /** is d under a general's own command (his operation, not advising, not released to the player)? */
    static boolean auto(WorldSnapshot w, Division d) {
        General g = Operations.commander(w, d.id);
        return g != null && g.plan != General.Plan.NONE && !g.adviseOnly && !g.released.contains(d.id);
    }

    // ------------------------------------------------------------------------------------------- combat maths

    /** a fires on b for one second; {@code attack}: a is the attacker (b defends with defence, else breakthrough) */
    private static void hit(Division a, Division b, boolean attack, Terrain ta, Terrain t, long now, double rate, Map<Division, double[]> dmg) {
        Blow x = exchange(a, b, attack, ta, t, now, rate);
        if (x == null) return;
        double[] d = dmg.computeIfAbsent(b, k -> new double[2]);
        d[0] += x.org();
        d[1] += x.strength();
    }

    /** one second of a's fire (or melee) on b: organisation and strength (equipment share) b loses, and how it landed */
    public record Blow(double org, double strength, boolean melee, Drill.Side side) {}

    /**
     * the combat maths of one exchange, without applying it (a devtest compares exchanges directly): a fires on b for
     * one second; {@code attack}: a is the attacker (b defends with defence, else breakthrough). {@code ta}, {@code t}:
     * the ground under a and under b. Null when a can't fire (routed).
     */
    public static Blow exchange(Division a, Division b, boolean attack, Terrain ta, Terrain t, long now, double rate) {
        if (a.status == Status.ROUTED || a.routing) return null;
        if (a.org < 0) a.org = a.orgMax();
        if (b.org < 0) b.org = b.orgMax();
        DivisionStats sa = a.stats(), sb = b.stats();
        double eff = (0.8 + 0.4 * a.xp) * a.equipment * (0.4 + 0.6 * a.orgShare()) * (0.5 + 0.5 * Math.min(1, a.supply * 4)) * a.stance.attack
                * Math.max(0.3, 1 + a.lawQuality);
        // hunger, and horses without fodder (cavalry fights at half without it), and the general's hand
        double cavShareA = armShare(a, UnitType.Tag.CAVALRY), fed = Logistics.fodderFactor(a);
        eff *= Logistics.foodFactor(a) * (1 - 0.5 * cavShareA * (1 - fed));
        if (a.general != null) eff *= a.general.attackMul(a, attack);
        double atk = (sa.soft * (1 - sb.hardness) + sa.hard * sb.hardness) * eff * a.formation.attack;
        double casualties = 1, orgMul = 1;
        if (attack) {
            atk *= t.attack;
            Tactic tac = a.attackTactic;
            boolean armour = sa.hardness >= 0.5;
            switch (tac) {
                case ASSAULT -> { atk *= 1.2; casualties *= 1.3; }
                case INFILTRATION -> { }
                case SHOCK -> atk *= armour ? 1.2 : 0.9;
                case ENVELOPMENT -> atk *= 0.9;
                case SUPPRESSION -> { orgMul *= 1.4; casualties *= 0.6; }
                case RECON_IN_FORCE -> { atk *= 0.7; casualties *= 0.5; }
                default -> { }
            }
            // flanks: now by facing (war.Drill.side: front, flank or rear), in the drill's blow below
            if (b.defenceTactic == Tactic.ELASTIC) orgMul *= 1.0;     // (the attacker pays: see below)
        } else {
            Tactic tac = a.defenceTactic;
            switch (tac) {
                case COUNTERATTACK -> { if (b.orgShare() < 0.4) atk *= 1.3; }
                case AMBUSH -> {
                    Long met = MET.get(key(a, b));
                    if (met != null && now - met < 1200 && (t == Terrain.FOREST || t == Terrain.URBAN) && a.roe != Roe.FIRE_AT_WILL) atk *= 2;
                }
                case DELAY -> atk *= 0.7;
                case ELASTIC -> orgMul *= 1.2;
                default -> { }
            }
        }
        // the period's shock (1850-1880): the cavalry charge, the square against it, the bayonet
        double cavA = cavShareA * fed;                                    // starved horses don't charge
        boolean square = Drill.formedSquare(b, now);                      // a square only when it has been formed (war.Drill)
        if (attack && cavA > 0) {
            if (square) {
                // horse can't break a formed square, and the square's volleys empty saddles; unless guns are
                // battering it (the square is the gunners' best target), which is "Guns and the charge"
                boolean guns = fireRange(a) > 0;
                atk *= 1 - cavA * (guns ? 0.2 : 0.6);
                casualties *= 1 - cavA * (guns ? 0.1 : 0.5);              // (a guess before 0.3.0 had this the wrong way round)
            } else if (b.orgShare() < 0.5 || b.order.type == Order.Type.FALL_BACK || b.status == Status.ROUTED) {
                atk *= 1 + cavA * 0.8;                                    // the charge into a shaken line or a retreat
                orgMul *= 1 + cavA * 0.5;
            }
        }
        // the pike rule: spears and pikes stop horsemen (x2 against cavalry), but are shot down before they close with
        // anyone who has firearms and the range to use them; and the riflemen firing on them find easy targets
        double meleeA = armShare(a, UnitType.Tag.MELEE), meleeB = armShare(b, UnitType.Tag.MELEE);
        if (meleeA > 0) atk *= meleeEdge(meleeA, armShare(b, UnitType.Tag.CAVALRY), firearmShare(b));
        if (meleeB > 0 && firearmShare(a) > 0) atk *= 1 + 0.5 * meleeB * firearmShare(a);
        if (attack && a.attackTactic == Tactic.ASSAULT && armShare(a, UnitType.Tag.FOOT) >= 0.5 && b.orgShare() < 0.4) {
            orgMul *= 1.5;                                                // the bayonet charge home: a wavering line breaks
        }
        // armour against piercing
        if (sb.armour > sa.piercing) atk *= 0.5;
        // what b shields with: defence when holding, breakthrough when attacking itself
        double shield = (attack ? sb.defence : sb.breakthrough) * b.formation.defence * b.equipment;
        if (b.general != null) {
            shield *= b.general.defenceMul();
            orgMul *= b.general.orgDamageMul();
            casualties *= b.general.casualtiesMul(!attack);           // b attacks when a is defending
        }
        if (attack) {
            double dig = b.entrench * (a.attackTactic == Tactic.INFILTRATION ? 0.5 : 1);
            shield *= 1 + 0.6 * dig;
            if (b.defenceTactic == Tactic.HOLD) shield *= 1.1;
            if (b.status == Status.ROUTED || b.order.type == Order.Type.REDEPLOY) shield *= 0.25;
            else if (b.order.type == Order.Type.FALL_BACK) shield *= 0.6;
        }
        double blocked = Math.min(atk, shield);
        double raw = blocked * 0.1 + (atk - blocked) * 0.4;
        raw *= rate;
        if (attack && b.defenceTactic == Tactic.HOLD) casualties *= 1.3;
        if (attack && b.defenceTactic == Tactic.DELAY) casualties *= 0.6;
        if (b.stance == Stance.CAUTIOUS) casualties *= 0.75;
        casualties *= 1.15 - 0.3 * b.xp;                         // veterans know when to keep their heads down
        if (attack) raw *= 1 - 0.3 * b.entrench;
        if (b.works > 0) {                                                // in a real trench (war.Trenches): the rifles see only hats
            double left = 1 - (1 - Trenches.fireLeft(b)) * Trenches.held(a);
            raw *= a.attackTactic == Tactic.INFILTRATION ? (1 + left) / 2 : left;
        }
        // the tactical part: formations, facing, melee or fire, the charge, the guns' shot, ground, fatigue, smoke
        Drill.Blow bw = Drill.blow(a, b, ta, t, attack && a.attackTactic == Tactic.ENVELOPMENT, now);
        raw *= bw.out();
        casualties *= bw.casualties();
        orgMul *= bw.org();
        // horse that charges a formed square is shot out of the saddle by it
        if (!attack || b.order.type == Order.Type.CHARGE) casualties *= Drill.squareRepulse(b, a, now);
        return new Blow(raw * 0.05 * orgMul, raw * 0.00012 * casualties * (sb.hp > 0 ? 100 / Math.max(20, sb.hp) : 1), bw.melee(), bw.side());
    }

    /** a fleet's guns on division b in battle near the coast (war.navy.Fleets, once a second) */
    public static void navalBombard(Division b, double guns) {
        double s = guns * 0.4 * b.formation.bombardment * (1 - 0.5 * b.entrench);
        if (b.org < 0) b.org = b.orgMax();
        b.org = Math.max(0, b.org - s * 0.015);
        b.equipment = Math.max(0.05, b.equipment - s * 0.00004 * (1 - b.stats().hardness * 0.7));
    }

    /** a ring fort's cupolas on division b (war.Forts, once a second) */
    public static void fortGuns(Division b, double guns) {
        double s = guns * 0.5 * b.formation.bombardment * (1 - 0.5 * b.entrench) * (b.trenchKind == null ? 1 : 1 - b.trenchKind.cover * b.works);
        if (b.org < 0) b.org = b.orgMax();
        b.org = Math.max(0, b.org - s * 0.05);
        b.equipment = Math.max(0.05, b.equipment - s * 0.00012 * (1 - b.stats().hardness * 0.7));
        b.men = Math.max(0, Math.min(b.men, (int) Math.ceil(b.menRaised * (0.1 + 0.9 * b.equipment))));
    }

    private static void bombard(Division a, Division b, double share, Terrain ga, long now, Map<Division, double[]> dmg) {
        double[] s = bombardment(a, b, share, ga, now);
        double[] x = dmg.computeIfAbsent(b, k -> new double[2]);
        x[0] += s[0];
        x[1] += s[1];
    }

    /**
     * guns standing back firing on b for a second: organisation and strength b loses. The shot (round shot, shell)
     * against b's formations, high ground under the guns, and loose order or a change of formation in b (war.Drill).
     */
    public static double[] bombardment(Division a, Division b, double share, Terrain ga, long now) {
        double s = artillerySoft(a) * share * (0.5 + 0.5 * Math.min(1, a.supply * 4)) * b.formation.bombardment
                * Drill.traits(a).fire(Drill.Arm.GUNS);                       // the battery's reload and accuracy (UnitProfile)
        Drill.Ammo shot = Drill.shot(a, dist(a, b));
        if (shot == Drill.Ammo.CANISTER && dist(a, b) > Drill.CANISTER_RANGE) shot = Drill.Ammo.ROUND_SHOT;
        Drill.Mix mb = Drill.mix(b);
        double vs = 0;
        for (Drill.Arm arm : Drill.Arm.values()) {
            if (mb.bulk(arm) <= 0) continue;
            Drill.Form f = Drill.form(b, arm);
            vs += mb.bulk(arm) * f.takenArty * Drill.shotVs(shot, f) * (Drill.forming(b, arm, now) ? Drill.FORMING_TAKEN : 1);
        }
        s *= vs * (b.loose ? Drill.LOOSE_TAKEN : 1) * (Drill.slope(ga) ? Drill.HIGH_FIRE : 1) * (Drill.cover(ga) ? Drill.BAD_GROUND_GUNS : 1);
        s *= 1 - (shot == Drill.Ammo.SHELL ? 0.25 : 0.5) * b.entrench;       // shell bursts behind the earthworks
        s *= Trenches.shellsLeft(b);
        return new double[] {s * 0.015 * Drill.traits(a).shock(Drill.Arm.GUNS), s * 0.00004 * (1 - b.stats().hardness * 0.7)};
    }

    /** hostile divisions on every side (no gap of 150 degrees to slip out through) */
    static boolean encircled(Division d, List<Division> field, WorldSnapshot w) {
        if (d.formation == Formation.HEDGEHOG && d.org > 0) return false;
        List<Double> b = new ArrayList<>();
        for (Division e : field)
            if (w.fights(d.nation, e.nation) && dist(d, e) < CONTACT * 3) b.add(Math.toDegrees(Math.atan2(e.z - d.z, e.x - d.x)));
        if (b.size() < 3) return false;
        b.sort(Double::compare);
        double gap = 360 - (b.getLast() - b.getFirst());
        for (int i = 1; i < b.size(); i++) gap = Math.max(gap, b.get(i) - b.get(i - 1));
        return gap < 150;
    }

    private static void retreat(Division d, List<Division> foes, ServerLevel level, List<TownRecord> towns) {
        double ax = 0, az = 0;
        for (Division f : foes) { ax += f.x - d.x; az += f.z - d.z; }
        double l = Math.hypot(ax, az);
        if (l < 1e-3) { ax = 1; l = 1; }
        double tx = d.x - ax / l * 160, tz = d.z - az / l * 160;
        // prefer a friendly town behind it, if one is roughly that way
        TownRecord best = null;
        double bestD = Double.MAX_VALUE;
        for (TownRecord t : towns) {
            if (!d.nation.equals(t.nation())) continue;
            double dx = t.centre().getX() - d.x, dz = t.centre().getZ() - d.z;
            double dd = Math.hypot(dx, dz);
            if (dd < 600 && (dx * ax + dz * az) < 0 && dd < bestD) { bestD = dd; best = t; }
        }
        if (best != null) { tx = best.centre().getX() + 0.5; tz = best.centre().getZ() + 0.5; }
        else {
            // not into a lake or the sea behind it: the nearest dry ground that way, or else straight back along its flank
            double[] dry = March.landNear(level, tx, tz, 64);
            if (dry == null) {
                for (int turn : new int[] {60, -60, 100, -100}) {
                    double a = Math.atan2(-az, -ax) + Math.toRadians(turn);
                    dry = March.landNear(level, d.x + Math.cos(a) * 160, d.z + Math.sin(a) * 160, 32);
                    if (dry != null) break;
                }
            }
            if (dry != null) { tx = dry[0]; tz = dry[1]; }
        }
        Order o = new Order(Order.Type.FALL_BACK);
        o.points.add(new double[] {tx, tz});
        d.order = o;
    }

    // ------------------------------------------------------------------------------------------- movement

    public static double speed(Division d, Terrain t) {
        DivisionStats s = d.stats();
        double kmh = s.speed;
        if (motorised(d) && d.supply <= 0) kmh = Math.min(kmh, 4);        // out of fuel: it walks
        if (d.fodder <= 0 && Logistics.horses(d) > 0) kmh = Math.min(kmh, 3);   // starved horses led on foot, guns dragged
        double v = kmh * PACE * t.speed * d.formation.speed;
        switch (d.order.type) {
            case FALL_BACK -> v *= 1.2;
            case REDEPLOY -> v *= 1.5;
            case SCREEN -> v *= 0.8;
            default -> { }
        }
        if (d.order.type == Order.Type.ATTACK && d.attackTactic == Tactic.INFILTRATION) v *= 0.8;
        if (t == Terrain.RIVER && (has(d, "engineers") || has(d, "engineer_company"))) v = kmh * PACE * 0.8 * d.formation.speed;
        if (d.general != null) v *= d.general.speedMul();           // a general who knows how to move an army
        return v * (0.6 + 0.4 * d.orgShare());
    }

    /** blocks a second of a charge: horse at the canter, and at the gallop for the last {@link #GALLOP_FROM}; foot at the double, then the rush */
    public static double HORSE_CANTER = 7, HORSE_GALLOP = 10.5, GALLOP_FROM = 90, FOOT_DOUBLE = 4.3, FOOT_RUSH = 5.8, RUSH_FROM = 35;

    /** blocks: charging horse rides down an enemy that breaks while he is this near */
    public static double PURSUIT = 160;
    /** blocks a second of manoeuvre in the enemy's presence (within {@link #PRESENCE}): foot, guns, horse at the trot */
    public static double FOOT_PACE = 2.2, GUN_PACE = 2.4, HORSE_PACE = 5, PRESENCE = 320;

    /** what d makes across the field of battle: quicker than the marching speed of the map, which is drawn small */
    static double battlePace(Division d, Terrain t) {
        Drill.Mix m = Drill.mix(d);
        double v = m.has(Drill.Arm.FOOT) ? FOOT_PACE : m.has(Drill.Arm.GUNS) ? GUN_PACE : d.fodder > 0 ? HORSE_PACE : FOOT_PACE;
        if (d.order.type == Order.Type.FALL_BACK) v *= 1.15;
        if (d.general != null) v *= d.general.speedMul();
        return v * t.speed * (0.7 + 0.3 * d.orgShare());
    }

    /** an enemy within musket range of d (a battle of its own, not shells from far off) */
    /** whether d's soldiers stand in the world against others' and none of them has an enemy in sight */
    private static boolean blind(Division d) {
        if (!d.deployed || Soldiers.sighted(d.id)) return false;
        boolean met = false;
        for (Contact c : CONTACTS) {
            Division e = c.attacker() == d ? c.defender() : c.defender() == d ? c.attacker() : null;
            if (e == null) continue;
            if (!e.deployed || dist(d, e) < 10) return false;
            met = true;
        }
        return met;
    }

    private static boolean engaged(Division d) {
        for (Contact c : CONTACTS) if (c.attacker() == d || c.defender() == d) return true;
        return false;
    }

    private static boolean nearEnemy(WorldSnapshot w, Division d) {
        for (Division e : w.divisions)
            if (e.placed && !e.nation.equals(d.nation) && !e.stationed() && e.embarked.isEmpty() && dist(d, e) < PRESENCE
                    && w.fights(d.nation, e.nation)) return true;
        return false;
    }

    /** the pace of d's charge with {@code left} blocks to go: the drill book's, not the marching pace of the map */
    public static double chargeSpeed(Division d, Terrain t, double left) {
        Drill.Mix m = Drill.mix(d);
        boolean horse = m.has(Drill.Arm.HORSE) && !m.has(Drill.Arm.FOOT) && !m.has(Drill.Arm.GUNS) && d.fodder > 0;
        double v = horse ? left <= GALLOP_FROM ? HORSE_GALLOP : HORSE_CANTER : left <= RUSH_FROM ? FOOT_RUSH : FOOT_DOUBLE;
        v *= Math.min(1, horse && (t == Terrain.FOREST || t == Terrain.MOUNTAINS) ? 0.5 : Math.max(0.5, t.speed));
        return v * (1 - 0.25 * d.fatigue) * (0.8 + 0.2 * d.orgShare());
    }

    private static void move(Division d, ServerLevel level, List<TownRecord> towns, boolean inCombat, MinecraftServer server, WorldSnapshot w, long now) {
        double[] tgt = d.order.next();
        if (tgt == null || !d.order.type.moves()) { d.route = null; d.far = null; return; }
        // attackers stop to fight what they've met; everyone else keeps going (and is shot at on the way)
        // (soldiers on the ground who see nobody to shoot at, for trees or houses between, close in until they do)
        if (inCombat && d.order.type == Order.Type.ATTACK && engaged(d) && !blind(d)) { March.excuse(d, now); return; }
        // (one ordered to go at the double, or only being shelled from afar, keeps moving)
        if (inCombat && (d.order.type == Order.Type.MOVE && !d.order.run || d.order.type == Order.Type.PATROL) && d.stance != Stance.CAUTIOUS && engaged(d)) { March.excuse(d, now); return; }
        if (d.order.type == Order.Type.CHARGE && d.order.target != null) {
            // the charge goes home: it halts at sword's length, or (horse) where the square's bayonets turn it
            Division t = Detachments.byId(w, d.order.target);
            if (t != null) {
                double r = dist(d, t);
                if (r <= Drill.MELEE_RANGE * 0.8) { March.excuse(d, now); return; }
                if (Drill.formedSquare(t, now) && Drill.mix(d).bulk(Drill.Arm.HORSE) >= 0.5 && r <= Drill.SQUARE_BALK) { March.excuse(d, now); return; }
            }
        }
        boolean charge = d.order.type == Order.Type.CHARGE && !d.routing;
        if (charge && !inCombat) d.chargeAt = 0;                            // a fresh run-up
        double mul = Drill.speedMul(d, now);                               // squares and deployed guns can't move; forming slows
        double stop = -1;                                                  // a charge on a division stops among its front rank
        if (charge && d.order.target != null) {
            Division t = Detachments.byId(w, d.order.target);
            if (t != null) stop = Drill.formedSquare(t, now) && Drill.mix(d).bulk(Drill.Arm.HORSE) >= 0.5 ? Drill.SQUARE_BALK * 0.95 : Drill.MELEE_RANGE * 0.6;
        }
        if (mul <= 0) { March.excuse(d, now); return; }
        // the way there (war.March): round lakes and cliffs, over bridges and fords, along the streets
        String[] why = {null};
        double[] aim = March.aim(level, d, tgt[0], tgt[1], now, why);
        if (aim == March.WAIT) return;
        if (aim == null) {
            report(server, w, d, why[0]);                                  // (rate-limited: a general may give it again)
            d.order = Order.hold();
            return;
        }
        double left = -1;
        for (int guard = 0; guard < 64 && aim != null; guard++) {
            double dx = aim[0] - d.x, dz = aim[1] - d.z, dist = Math.hypot(dx, dz);
            if (left < 0) {                                                // this second's pace: the ground just ahead of it
                double look = Math.min(dist, 4);
                Terrain t = dist < 1e-6 ? terrain(level, d.x, d.z, towns) : terrain(level, d.x + dx / dist * look, d.z + dz / dist * look, towns);
                if (t == Terrain.WATER) t = Terrain.PLAINS;
                left = speed(d, t);
                if (nearEnemy(w, d)) left = Math.max(left * DEPLOYED, battlePace(d, t));   // on the battlefield: the drill book's pace, not the map's
                left *= mul * (d.routing ? 1.2 : 1);                       // men running for their lives
                if (charge) {
                    double togo = Math.hypot(tgt[0] - d.x, tgt[1] - d.z);
                    left = chargeSpeed(d, t, togo);
                    if (stop > 0) left = Math.min(left, Math.max(0.1, togo - stop));
                } else if (Drill.mix(d).has(Drill.Arm.HORSE) && !Drill.mix(d).has(Drill.Arm.FOOT) && (t == Terrain.FOREST || t == Terrain.MOUNTAINS)) left *= 0.7;   // horse in woods and on steep ground
            }
            boolean last = March.finalLeg(d);
            if (dist <= left || last && dist <= 2) {
                d.x = aim[0];
                d.z = aim[1];
                left -= dist;
                if (last) { arrived(d, server, w); return; }
                March.passed(d, now);
                aim = March.after(d);
                continue;
            }
            d.x += dx / dist * left;
            d.z += dz / dist * left;
            d.facing = yaw(dx / dist, dz / dist);
            return;
        }
    }

    private static void arrived(Division d, MinecraftServer server, WorldSnapshot w) {
        Order o = d.order;
        o.at++;
        if (o.at < o.points.size()) return;
        // there: it takes up the facing it was given (a right-drag on the map)
        if (!Float.isNaN(o.face)) { d.facing = o.face; d.faceHeld = true; }
        switch (o.type) {
            case PATROL -> o.at = 0;
            case FALL_BACK, REDEPLOY, MOVE, ATTACK, SCREEN, SUPPORT, CHARGE -> {
                if (o.type == Order.Type.CHARGE && o.target != null) { o.at = o.points.size() - 1; return; }   // it follows its target
                if (!o.then.isEmpty()) { next(d); return; }
                Order h = new Order(o.type == Order.Type.SCREEN ? Order.Type.SCREEN : Order.Type.HOLD);
                d.order = h;
                d.wasBusy = true;
                if (o.type == Order.Type.FALL_BACK) d.status = Status.IDLE;
            }
            case DEFEND_LINE -> { }                                     // stays on its stretch of the line, digging in
            case STATION -> Barracks.arrive(server, w, d);              // into the barracks, if there is room
            default -> { }
        }
    }

    /** the next queued order, or hold */
    public static void next(Division d) {
        d.holdUntil = 0;
        d.chargeAt = 0;
        d.chargeRun = 0;
        d.wasBusy = true;                                             // even a march of a moment: Barracks looks only once a second
        if (d.order.then.isEmpty()) { d.order = Order.hold(); return; }
        Order n = d.order.then.removeFirst();
        n.then.addAll(d.order.then);
        d.order = n;
        if (n.type.moves()) { d.faceHeld = false; d.gunsHeld = false; }
    }

    public static float yaw(double dx, double dz) { return (float) Math.toDegrees(Math.atan2(-dx, dz)); }

    static double dist(Division a, Division b) { return Math.hypot(a.x - b.x, a.z - b.z); }

    /** experience a second: in battle (times what's left to learn), and drilling near home (up to Division.DRILL_CAP) */
    public static double COMBAT_XP = 0.0006, DRILL_XP = 0.00012;
    /** a general's experience a second while his army fights */
    public static double GENERAL_XP = 0.0008;

    /**
     * skill experience a general learns (General.Skill): a second of battle teaches the skill his division uses (Attack
     * attacking, Defence holding) LEARN_BATTLE, and Manoeuvre as much again when it falls on an enemy already engaged
     * (a flank) or one falling back (the pursuit); BATTLE_XP more to the skill used most when the battle ends. It is
     * credited when the battle is over (no fighting for BATTLE_OVER seconds): VICTORY times for a win, DEFEAT times for
     * a defeat (his division routed, falling back or destroyed). Marches teach Logistics at once: LEARN_MARCH a second
     * on the march, LEARN_SUPPLY more beyond the reach of the towns' supplies.
     */
    public static double LEARN_BATTLE = 0.6, BATTLE_XP = 10, VICTORY = 1.5, DEFEAT = 0.6, LEARN_MARCH = 0.04, LEARN_SUPPLY = 0.16;
    /** seconds without fighting after which a general's battle is over and what it taught him is counted */
    public static int BATTLE_OVER = 20;

    private static void generalsLearn(MinecraftServer server, WorldSnapshot w, List<Division> field, Set<Division> fighting, Set<Division> hit,
                                      Map<Division, List<Division>> attackers, List<TownRecord> towns, long now) {
        Set<General> marched = new HashSet<>();
        for (Division d : field) {
            General g = Operations.commander(w, d.id);
            if (g == null || g.atSchool()) continue;
            if (fighting.contains(d) || hit.contains(d)) {
                if (g.fought < 0) { g.battleAt = placeName(towns, d.x, d.z); g.beaten = false; java.util.Arrays.fill(g.pending, 0); }
                g.fought = now;
                boolean att = attacking(d);
                g.pending[(att ? General.Skill.ATTACK : General.Skill.DEFENCE).ordinal()] += LEARN_BATTLE;
                if (att) {
                    boolean manoeuvre = false;
                    for (Contact c : CONTACTS) {
                        if (c.attacker() != d) continue;
                        Division foe = c.defender();
                        if (attackers.getOrDefault(foe, List.of()).size() >= 2 || foe.status == Status.ROUTED
                                || foe.status == Status.RETREATING || foe.order.type == Order.Type.FALL_BACK) manoeuvre = true;
                    }
                    if (manoeuvre) g.pending[General.Skill.MANOEUVRE.ordinal()] += LEARN_BATTLE;
                }
                if (d.status == Status.ROUTED || d.order.type == Order.Type.FALL_BACK) g.beaten = true;
            } else if (d.order.type.moves() && d.order.next() != null && marched.add(g)) {
                double x = LEARN_MARCH + (Logistics.source(server, d, towns) == null ? LEARN_SUPPLY : 0);
                for (int l : g.learn(General.Skill.LOGISTICS, x))
                    Operations.say(server, w, g, "Promoted Logistics to " + l + " on the march with " + d.name + ".", now);
            }
        }
        // battles over: what they taught is counted, a win more than a defeat
        for (General g : w.generals) {
            if (g.fought < 0 || now - g.fought < BATTLE_OVER * 20L) continue;
            int main = g.pending[General.Skill.ATTACK.ordinal()] >= g.pending[General.Skill.DEFENCE.ordinal()]
                    ? General.Skill.ATTACK.ordinal() : General.Skill.DEFENCE.ordinal();
            g.pending[main] += BATTLE_XP;
            double mul = g.beaten ? DEFEAT : VICTORY;
            for (General.Skill s : General.Skill.values())
                for (int l : g.learn(s, g.pending[s.ordinal()] * mul))
                    Operations.say(server, w, g, "Promoted " + s.title + " to " + l + " after the battle at " + g.battleAt + ".", now);
            java.util.Arrays.fill(g.pending, 0);
            g.fought = -1;
            g.beaten = false;
        }
    }

    /** "Lille" (the nearest town within 600 blocks) or "1200, -340" */
    public static String placeName(List<TownRecord> towns, double x, double z) {
        TownRecord best = null;
        double bd = 600;
        for (TownRecord t : towns) {
            double dd = Math.hypot(t.centre().getX() - x, t.centre().getZ() - z);
            if (dd < bd) { bd = dd; best = t; }
        }
        return best != null ? best.name() : Math.round(x) + ", " + Math.round(z);
    }

    /** a new battle for the general commanding d (his own division or an attached one): counted, and maybe a promotion */
    private static void battle(MinecraftServer server, WorldSnapshot w, Division d) {
        General g = Operations.commander(w, d.id);
        if (g == null) return;
        String before = g.rank();
        g.battles++;
        if (!g.rank().equals(before)) {
            String msg = g.name + " is promoted " + g.rank() + " after " + g.battles + " battles.";
            g.note(msg, server.overworld().getGameTime());
            tell(server, w, d, "§6" + msg);
        }
    }
    /** blocks from its home town a division drills */
    public static double DRILL_RANGE = 250;

    private static boolean nearHome(Division d, List<TownRecord> towns) {
        for (TownRecord t : towns)
            if (t.id().equals(d.home)) return Math.hypot(t.centre().getX() - d.x, t.centre().getZ() - d.z) < DRILL_RANGE;
        return false;
    }

    private static void place(MinecraftServer server, WorldSnapshot w, Division d, List<TownRecord> towns) {
        for (TownRecord t : towns)
            if (t.id().equals(d.home)) {
                Grounds.Ground g = Grounds.of(server, w, d, t, false);      // open ground outside the town, no two on the same
                d.x = g.x();
                d.z = g.z();
                d.facing = g.facing();
                d.placed = true;
                return;
            }
        d.placed = true;
    }

    // ------------------------------------------------------------------------------------------- messages

    /** to every online member of the division's nation */
    static void tell(MinecraftServer server, WorldSnapshot w, Division d, String msg) {
        Nation n = w.nations.get(d.nation);
        if (n == null) return;
        Component c = Component.literal(msg);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (n.members.contains(p.getUUID())) p.sendSystemMessage(c);
    }

    private static final Map<String, Long> LAST_REPORT = new HashMap<>();

    /** like tell, but the same news at most once every 30 seconds */
    static void report(MinecraftServer server, WorldSnapshot w, Division d, String msg) {
        long now = server.overworld().getGameTime();
        Long last = LAST_REPORT.get(msg);
        if (last != null && now - last < 600) return;
        LAST_REPORT.put(msg, now);
        if (LAST_REPORT.size() > 500) LAST_REPORT.clear();
        tell(server, w, d, msg);
    }

    // ------------------------------------------------------------------------------------------- what clients see

    /** a division as a counter on the map: what its owner (and allies) see of it, or an enemy that is in sight */
    public static CompoundTag live(Division d, boolean own) {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", d.id);
        t.putUUID("nation", d.nation);
        t.putString("name", d.name);
        t.putString("symbol", symbol(d.slots));
        t.putFloat("x", (float) d.x);
        t.putFloat("z", (float) d.z);
        t.putFloat("facing", d.facing);
        t.putFloat("org", (float) d.orgShare());
        t.putFloat("equipment", (float) d.equipment);
        if (own && d.works > 0 && d.trenchKind != null) t.putString("trench", d.trenchKind.title.toLowerCase(java.util.Locale.ROOT) + (d.works < 0.99 ? " (" + Math.round(d.works * 100) + "% of its front)" : ""));
        if (own && d.digging != 0) t.putBoolean("digging", true);
        if (own && !Rearm.readout(d).isEmpty()) t.putString("arming", Rearm.readout(d));
        t.putInt("men", d.men);
        t.putString("status", d.status.name());
        // the drill anyone who sees it can see: formations, morale, whether it is a detachment
        Drill.Mix mix = Drill.mix(d);
        int arms = 0;
        for (Drill.Arm a : Drill.Arm.values()) if (mix.has(a)) arms |= 1 << a.ordinal();
        t.putInt("arms", arms);
        t.putString("foot", d.foot.name());
        t.putString("horse", d.horse.name());
        t.putString("guns", d.guns.name());
        long now = NOW;
        int formingMask = 0;
        for (Drill.Arm a : Drill.Arm.values()) if (Drill.forming(d, a, now)) formingMask |= 1 << a.ordinal();
        t.putInt("forming", formingMask);
        t.putString("morale", Drill.morale(d));
        t.putBoolean("det", d.parent != null);
        if (own) {
            if (d.parent != null) t.putUUID("parent", d.parent);
            t.putString("fire", d.fire.name());
            t.putString("ammo", d.ammo.name());
            t.putBoolean("guard", d.guard);
            t.putBoolean("loose", d.loose);
            t.putFloat("fatigue", (float) d.fatigue);
            t.putBoolean("faceHeld", d.faceHeld);
            t.putBoolean("routing", d.routing);
            StringBuilder units = new StringBuilder();                 // slot:unit id, for the detach menu
            for (int i = 0; i < d.slots.size(); i++) if (!d.slots.get(i).isEmpty()) units.append(units.isEmpty() ? "" : ",").append(i).append(':').append(d.slots.get(i));
            t.putString("units", units.toString());
            t.put("order", d.order.toTag());
            t.putString("formation", d.formation.name());
            t.putString("stance", d.stance.name());
            t.putString("attackTactic", d.attackTactic.name());
            t.putString("defenceTactic", d.defenceTactic.name());
            t.putString("roe", d.roe.name());
            t.putString("group", d.group);
            if (d.front != null) t.putUUID("front", d.front);
            t.putFloat("entrench", (float) d.entrench);
            t.putFloat("xp", (float) d.xp);
            t.putString("grade", d.grade());
            t.putFloat("supply", (float) d.supply);
            t.putFloat("food", (float) d.food);
            t.putFloat("fodder", (float) d.fodder);
            t.putInt("horses", Logistics.horses(d));
            if (d.general != null) t.putString("general", d.general.title());
            t.putFloat("range", (float) fireRange(d));
            t.putBoolean("deployed", d.deployed);
        }
        return t;
    }

    static ListTag battles() {
        ListTag l = new ListTag();
        for (Contact c : CONTACTS) {
            CompoundTag t = new CompoundTag();
            t.putUUID("a", c.attacker().id);
            t.putUUID("d", c.defender().id);
            t.putBoolean("s", c.skirmish());
            l.add(t);
        }
        return l;
    }
}
