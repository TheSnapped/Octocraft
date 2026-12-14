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
    /** blocks a second per km/h of the division's road speed (foot 4 km/h: 1 block a second) */
    public static final double PACE = 0.25;
    /** blocks: a town this close supplies and reinforces a division */
    public static final double SUPPLY_RANGE = 480;
    /** blocks: frontage one division holds when spread along a line */
    public static final double FRONTAGE = 40;
    /** ranges of indirect fire, blocks */
    public static final double MORTAR_RANGE = 250, GUN_RANGE = 600;

    private Field() {}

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

    public static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        long now = level.getGameTime();
        if (now % 20 != 0) return;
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
            if (d.afloat()) { dev.octocraft.war.navy.Landings.step(server, w, d, now); continue; }   // in the landing craft
            if (!d.placed) place(d, towns);
            if (d.org < 0) d.org = d.orgMax();
            field.add(d);
        }
        CONTACTS.clear();
        // ---- contacts
        Map<Division, List<Division>> attackers = new HashMap<>();
        Set<Division> fighting = new HashSet<>();
        for (int i = 0; i < field.size(); i++)
            for (int j = i + 1; j < field.size(); j++) {
                Division a = field.get(i), b = field.get(j);
                if (w.relation(a.nation, b.nation) != Relation.WAR) continue;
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

        // ---- combat: everyone fires at once, damage applied after
        Map<Division, double[]> dmg = new HashMap<>();     // org, strength
        for (Contact c : CONTACTS) {
            Division a = c.attacker(), d = c.defender();
            if (a.deployed && d.deployed) continue;        // both on the ground: the real soldiers fight it out
            Terrain t = terrain(level, d.x, d.z, towns);
            List<Division> flank = attackers.getOrDefault(d, List.of());
            double rate = c.skirmish() ? 0.3 : 1;
            hit(a, d, true, t, flank, now, rate, dmg);
            hit(d, a, false, t, List.of(), now, rate, dmg);   // the defender fires back
        }
        // artillery standing back joins friendly battles in reach
        for (Division g : field) {
            double range = fireRange(g);
            if (range <= 0 || fighting.contains(g) || g.roe == Roe.HOLD_FIRE || g.supply <= 0) continue;
            if (g.order.type == Order.Type.FIRE_MISSION) continue;
            boolean support = g.order.type == Order.Type.SUPPORT || g.order.type == Order.Type.HOLD || g.order.type == Order.Type.DEFEND_LINE
                    || g.order.type == Order.Type.RESERVE;
            if (!support) continue;
            for (Contact c : CONTACTS) {
                Division enemy = c.attacker().nation.equals(g.nation) ? c.defender() : c.defender().nation.equals(g.nation) ? c.attacker() : null;
                if (enemy == null || dist(g, enemy) > range) continue;
                bombard(g, enemy, 0.5, dmg);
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
            if (tgt == null || range <= 0) { g.order = Order.hold(); continue; }
            double r = Math.hypot(tgt[0] - g.x, tgt[1] - g.z);
            if (r > range) { tell(server, w, g, g.name + ": target out of range (" + Math.round(r) + " of " + Math.round(range) + " blocks)."); g.order = Order.hold(); continue; }
            if (g.supply <= 0.02) { tell(server, w, g, g.name + ": out of shells, fire mission ended."); g.order = Order.hold(); continue; }
            g.status = Status.FIRING;
            g.facing = yaw(tgt[0] - g.x, tgt[1] - g.z);
            g.supply = Math.max(0, g.supply - 0.004);
            Artillery.missionSalvo(level, g, tgt, g.order.spread);
            for (Division e : field)
                if (w.relation(g.nation, e.nation) == Relation.WAR && Math.hypot(e.x - tgt[0], e.z - tgt[1]) < g.order.spread + 30)
                    bombard(g, e, 1, dmg);
            if (--g.order.rounds <= 0) { tell(server, w, g, g.name + ": fire mission complete."); next(g); }
        }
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
            General gen = d.general;
            if (d.men <= 0 || d.equipment <= 0.02) { destroyed.add(d); continue; }
            List<Division> foes = attackers.getOrDefault(d, List.of());
            if (!foes.isEmpty() && d.order.type != Order.Type.FALL_BACK) {
                double share = d.orgShare();
                double at = d.defenceTactic == Tactic.HOLD ? 0 : d.defenceTactic == Tactic.ELASTIC ? 0.5
                        : d.defenceTactic == Tactic.DELAY ? 0.6 : d.stance.retreatAt;
                if (d.order.type == Order.Type.SCREEN) at = Math.max(at, 0.6);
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
            move(d, level, towns, inCombat, server, w);
            if (d.order.type == Order.Type.FALL_BACK && d.org <= 0.001) d.status = Status.ROUTED;
            // dig in standing still
            boolean still = !d.order.type.moves() || d.order.next() == null;
            if (still) d.entrench = Math.min(1, d.entrench + (has(d, "engineers") || has(d, "engineer_company") ? 0.006 : 0.004)
                    * (gen == null ? 1 : gen.entrenchMul()));
            else d.entrench = 0;
            // organisation (hungry men rally slowly)
            if (!inCombat) {
                double rec = d.orgMax() * 0.008 * (d.supply > 0.1 ? 1 : 0.2) * (has(d, "radio_company") ? 1.25 : 1)
                        * (d.order.type == Order.Type.RESERVE ? 2 : 1) * (d.order.type.moves() && d.order.next() != null ? 0.5 : 1)
                        * (d.food > 0 ? 1 : 0.3) * (gen == null ? 1 : gen.orgRecoveryMul());
                d.org = Math.min(d.orgMax(), d.org + rec);
            }
            // supplies: ammunition, food and fodder each run down on their own (war.Logistics)
            double genUse = gen == null ? 1 : gen.useMul();
            boolean marching = d.order.next() != null && d.order.type.moves();
            double use = 0.0006 + (inCombat ? 0.003 : 0) + (motorised(d) && d.order.next() != null ? 0.0008 : 0);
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
            if (!inCombat && now % 200 == 0) Logistics.resupply(server, w, d, towns);
            if (inCombat) d.status = foes.isEmpty() ? Status.DEFENDING : attacking(d) ? Status.ATTACKING : Status.DEFENDING;
            else if (d.status != Status.FIRING || d.order.type != Order.Type.FIRE_MISSION)
                d.status = d.order.type == Order.Type.FALL_BACK ? (d.org <= 0.001 ? Status.ROUTED : Status.RETREATING)
                        : d.order.next() != null && d.order.type.moves() ? Status.MOVING
                        : d.entrench > 0.5 ? Status.DUG_IN : Status.IDLE;
        }
        // ---- on the march, motorised infantry ride; they get down when an enemy is near
        for (Division d : field) {
            boolean enemyNear = false;
            for (Division e : field)
                if (e != d && w.relation(d.nation, e.nation) == Relation.WAR && dist(d, e) < DISMOUNT) { enemyNear = true; break; }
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
        Live.send(server, w, field);
    }

    private static String key(Division a, Division b) {
        return a.id.compareTo(b.id) < 0 ? a.id + "|" + b.id : b.id + "|" + a.id;
    }

    static boolean attacking(Division d) {
        if (d.status == Status.ROUTED || d.roe == Roe.HOLD_FIRE) return false;
        return switch (d.order.type) {
            case ATTACK, PATROL, SUPPORT -> true;
            case FALL_BACK, REDEPLOY, RESERVE, SCREEN, FIRE_MISSION -> false;
            default -> d.stance == Stance.AGGRESSIVE && d.roe == Roe.FIRE_AT_WILL;
        };
    }

    // ------------------------------------------------------------------------------------------- combat maths

    /** a fires on b for one second; {@code attack}: a is the attacker (b defends with defence, else breakthrough) */
    private static void hit(Division a, Division b, boolean attack, Terrain t, List<Division> flank, long now, double rate, Map<Division, double[]> dmg) {
        if (a.status == Status.ROUTED) return;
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
            // flanks: attackers from well apart directions
            if (flank.size() > 1 && b.formation != Formation.ECHELON && b.formation != Formation.HEDGEHOG) {
                double spread = bearingSpread(b, flank);
                if (spread > 70) atk *= 1 + (tac == Tactic.ENVELOPMENT ? 0.5 : 0.25) * Math.min(2, spread / 90);
            }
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
        double cavA = cavShareA * fed, infB = armShare(b, UnitType.Tag.FOOT);   // starved horses don't charge
        boolean square = infB >= 0.5 && b.status != Status.ROUTED && b.orgShare() >= 0.5;   // steady foot forms square
        if (attack && cavA > 0) {
            if (square) {
                // horse can't break a formed square, and the square's volleys empty saddles; unless guns are
                // battering it (the square is the gunners' best target), which is "Guns and the charge"
                boolean guns = fireRange(a) > 0;
                atk *= 1 - cavA * (guns ? 0.2 : 0.6);
                casualties *= 1 + cavA * (guns ? 0.2 : 0.8);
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
        if (sa.armour > 0 && sb.piercing < sa.armour && !attack) raw *= 1;     // (handled by the defender's own hit)
        double[] x = dmg.computeIfAbsent(b, k -> new double[2]);
        x[0] += raw * 0.05 * orgMul;
        x[1] += raw * 0.00012 * casualties * (sb.hp > 0 ? 100 / Math.max(20, sb.hp) : 1);
    }

    /** a fleet's guns on division b in battle near the coast (war.navy.Fleets, once a second) */
    public static void navalBombard(Division b, double guns) {
        double s = guns * 0.4 * b.formation.bombardment * (1 - 0.5 * b.entrench);
        if (b.org < 0) b.org = b.orgMax();
        b.org = Math.max(0, b.org - s * 0.015);
        b.equipment = Math.max(0.05, b.equipment - s * 0.00004 * (1 - b.stats().hardness * 0.7));
    }

    private static void bombard(Division a, Division b, double share, Map<Division, double[]> dmg) {
        double s = artillerySoft(a) * share * (0.5 + 0.5 * Math.min(1, a.supply * 4)) * b.formation.bombardment;
        s *= 1 - 0.5 * b.entrench;
        double[] x = dmg.computeIfAbsent(b, k -> new double[2]);
        x[0] += s * 0.015;
        x[1] += s * 0.00004 * (1 - b.stats().hardness * 0.7);
    }

    private static double bearingSpread(Division d, List<Division> from) {
        List<Double> b = new ArrayList<>();
        for (Division f : from) b.add(Math.toDegrees(Math.atan2(f.z - d.z, f.x - d.x)));
        double best = 0;
        for (double p : b) for (double q : b) best = Math.max(best, Math.abs(((p - q + 540) % 360) - 180));
        return best;
    }

    /** hostile divisions on every side (no gap of 150 degrees to slip out through) */
    static boolean encircled(Division d, List<Division> field, WorldSnapshot w) {
        if (d.formation == Formation.HEDGEHOG && d.org > 0) return false;
        List<Double> b = new ArrayList<>();
        for (Division e : field)
            if (w.relation(d.nation, e.nation) == Relation.WAR && dist(d, e) < CONTACT * 3) b.add(Math.toDegrees(Math.atan2(e.z - d.z, e.x - d.x)));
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

    private static void move(Division d, ServerLevel level, List<TownRecord> towns, boolean inCombat, MinecraftServer server, WorldSnapshot w) {
        double[] tgt = d.order.next();
        if (tgt == null || !d.order.type.moves()) return;
        // attackers stop to fight what they've met; everyone else keeps going (and is shot at on the way)
        if (inCombat && d.order.type == Order.Type.ATTACK) return;
        if (inCombat && (d.order.type == Order.Type.MOVE || d.order.type == Order.Type.PATROL) && d.stance != Stance.CAUTIOUS) return;
        double dx = tgt[0] - d.x, dz = tgt[1] - d.z, dist = Math.hypot(dx, dz);
        Terrain here = terrain(level, d.x, d.z, towns);
        double step = speed(d, here == Terrain.WATER ? Terrain.PLAINS : here);
        if (dist <= Math.max(step, 2)) {
            d.x = tgt[0];
            d.z = tgt[1];
            arrived(d, server, w);
            return;
        }
        double heading = Math.atan2(dz, dx);
        for (int k = 0; k <= 8; k++) {                                 // steer round water
            double off = Math.toRadians((k + 1) / 2 * 25.0) * (k % 2 == 0 ? 1 : -1);
            if (k == 0) off = 0;
            double hx = Math.cos(heading + off), hz = Math.sin(heading + off);
            double nx = d.x + hx * step, nz = d.z + hz * step;
            Terrain t = terrain(level, nx, nz, towns);
            if (t == Terrain.WATER) continue;
            double v = speed(d, t);
            d.x += hx * Math.min(v, dist);
            d.z += hz * Math.min(v, dist);
            d.facing = yaw(hx, hz);
            return;
        }
        tell(server, w, d, d.name + " can't find a way across the water and has halted.");
        d.order = Order.hold();
    }

    private static void arrived(Division d, MinecraftServer server, WorldSnapshot w) {
        Order o = d.order;
        o.at++;
        if (o.at < o.points.size()) return;
        switch (o.type) {
            case PATROL -> o.at = 0;
            case FALL_BACK, REDEPLOY, MOVE, ATTACK, SCREEN, SUPPORT -> {
                if (!o.then.isEmpty()) { next(d); return; }
                Order h = new Order(o.type == Order.Type.SCREEN ? Order.Type.SCREEN : Order.Type.HOLD);
                d.order = h;
                if (o.type == Order.Type.FALL_BACK) d.status = Status.IDLE;
            }
            case DEFEND_LINE -> { }                                     // stays on its stretch of the line, digging in
            default -> { }
        }
    }

    /** the next queued order, or hold */
    static void next(Division d) {
        if (d.order.then.isEmpty()) { d.order = Order.hold(); return; }
        Order n = d.order.then.removeFirst();
        n.then.addAll(d.order.then);
        d.order = n;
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

    private static void place(Division d, List<TownRecord> towns) {
        for (TownRecord t : towns)
            if (t.id().equals(d.home)) {
                // a ring round the town centre so a new division doesn't sit on another
                double a = (d.id.getLeastSignificantBits() & 0xffff) / 65536.0 * Math.PI * 2;
                d.x = t.centre().getX() + 0.5 + Math.cos(a) * 30;
                d.z = t.centre().getZ() + 0.5 + Math.sin(a) * 30;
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
        t.putInt("men", d.men);
        t.putString("status", d.status.name());
        if (own) {
            t.put("order", d.order.toTag());
            t.putString("formation", d.formation.name());
            t.putString("stance", d.stance.name());
            t.putString("attackTactic", d.attackTactic.name());
            t.putString("defenceTactic", d.defenceTactic.name());
            t.putString("roe", d.roe.name());
            t.putString("group", d.group);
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
