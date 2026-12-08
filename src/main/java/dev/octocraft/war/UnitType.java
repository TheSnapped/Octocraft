package dev.octocraft.war;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The units a division is built from: 16 line slots (squads, teams, vehicles) and 4 support slots (companies).
 * Each costs men (recruited from the towns, housed in barracks) and equipment out of the training town's stockpile.
 *
 * <p>Stats, summed over the division (except where noted):
 * <ul>
 *   <li>soft / hard: attack against soft targets (men, lorries) and hard ones (armour)</li>
 *   <li>defence: absorbs attacks while holding; breakthrough: absorbs them while attacking</li>
 *   <li>armour / piercing: thickness and penetration, mm (the division's is weighted toward its best)</li>
 *   <li>hp: strength (about the men); org: organisation, how long it fights before it breaks (averaged)</li>
 *   <li>speed: km/h on roads (the division moves at its slowest); recon: scouting; aa: air defence</li>
 * </ul>
 */
public record UnitType(String id, String name, boolean support, Set<Tag> tags, int men, Map<String, Integer> equipment,
                       int trainSeconds, Stats stats, String description) {

    public enum Tag { INFANTRY, FOOT, MOTORISED, MECHANISED, ARMOUR, TANK, RECON, ARTILLERY, ANTI_TANK, AA, ENGINEER, CAVALRY, MG, MARINE, AIRBORNE }

    public record Stats(double soft, double hard, double defence, double breakthrough, double armour, double piercing,
                        double hp, double org, double speed, double recon, double aa) {
        static Stats of(double soft, double hard, double def, double brk, double armour, double pierce, double hp, double org,
                        double speed, double recon, double aa) {
            return new Stats(soft, hard, def, brk, armour, pierce, hp, org, speed, recon, aa);
        }
    }

    public static final Map<String, UnitType> ALL = new LinkedHashMap<>();

    public static UnitType get(String id) { return id == null ? null : ALL.get(id); }

    public static List<UnitType> line() { return ALL.values().stream().filter(u -> !u.support).toList(); }

    public static List<UnitType> supportUnits() { return ALL.values().stream().filter(u -> u.support).toList(); }

    public boolean has(Tag t) { return tags.contains(t); }

    public boolean vehicle() { return has(Tag.ARMOUR) || has(Tag.MOTORISED) || has(Tag.MECHANISED); }

    private static Map<String, Integer> eq(Object... kv) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put("octocraft:" + kv[i], (Integer) kv[i + 1]);
        return m;
    }

    private static void add(String id, String name, boolean support, Set<Tag> tags, int men, Map<String, Integer> eq, int train,
                            Stats st, String desc) {
        ALL.put(id, new UnitType(id, name, support, tags, men, eq, train, st, desc));
    }

    static {
        // ---- line units (L1–L16) ---------------------------------------------------------- soft hard def brk arm pierce hp org spd rec aa
        add("light_infantry", "Light infantry squad", false, Set.of(Tag.INFANTRY, Tag.FOOT), 8,
                eq("rifle", 5, "submachine_gun", 1, "machine_gun", 1, "marksman_rifle", 1, "uniform", 8), 60,
                Stats.of(6, 1, 10, 2, 0, 4, 8, 60, 4, 0, 0.5), "Five riflemen, a sub-machine gunner, a machine gunner and a marksman. Cheap, holds ground.");
        add("motorised_infantry", "Motorised infantry squad", false, Set.of(Tag.INFANTRY, Tag.MOTORISED), 8,
                eq("rifle", 5, "submachine_gun", 1, "machine_gun", 1, "marksman_rifle", 1, "uniform", 8, "truck", 1), 70,
                Stats.of(6, 1, 10, 3, 0, 4, 8, 60, 12, 0, 0.5), "A rifle squad with its own lorry: as tough as foot infantry, three times as fast.");
        add("mechanised_infantry", "Mechanised infantry squad", false, Set.of(Tag.INFANTRY, Tag.MECHANISED), 8,
                eq("rifle", 4, "submachine_gun", 2, "machine_gun", 1, "marksman_rifle", 1, "uniform", 8, "half_track", 1), 80,
                Stats.of(7, 2, 12, 6, 8, 8, 9, 60, 12, 0, 1), "Panzergrenadiers in an armoured half-track: they fight from it and keep up with tanks.");
        add("mg_team", "Machine-gun team", false, Set.of(Tag.INFANTRY, Tag.FOOT, Tag.MG), 4,
                eq("machine_gun", 2, "rifle", 2, "uniform", 4), 45,
                Stats.of(8, 0.5, 14, 1, 0, 3, 4, 50, 4, 0, 1), "A heavy machine gun on a tripod. Murderous in defence.");
        add("mortar_team", "Mortar team", false, Set.of(Tag.FOOT, Tag.ARTILLERY), 4,
                eq("mortar", 1, "rifle", 2, "uniform", 4), 45,
                Stats.of(10, 1, 3, 2, 0, 5, 3, 40, 4, 0, 0), "Infantry's own artillery: high-angle fire on what the rifles can't reach.");
        add("at_gun", "Anti-tank gun crew", false, Set.of(Tag.ANTI_TANK, Tag.MOTORISED), 5,
                eq("anti_tank_gun", 1, "truck", 1, "rifle", 3, "uniform", 5), 60,
                Stats.of(2, 12, 6, 1, 0, 60, 4, 40, 10, 0, 0), "A towed anti-tank gun. Dug in, it kills armour that comes at it.");
        add("artillery", "Field artillery section", false, Set.of(Tag.ARTILLERY, Tag.MOTORISED), 6,
                eq("field_gun", 1, "truck", 1, "rifle", 3, "uniform", 6), 80,
                Stats.of(20, 3, 4, 2, 0, 30, 4, 40, 10, 0, 0), "A towed field howitzer and its lorry: the division's heavy soft attack.");
        add("scout_car", "Scout car", false, Set.of(Tag.RECON, Tag.ARMOUR), 3,
                eq("armoured_car", 1, "uniform", 3), 60,
                Stats.of(4, 1, 3, 4, 12, 15, 3, 50, 14, 3, 0.5), "A fast armoured car that finds the enemy before he finds you.");
        add("motorcycle_recon", "Motorcycle recon squad", false, Set.of(Tag.RECON, Tag.INFANTRY, Tag.MOTORISED), 4,
                eq("motorcycle", 2, "rifle", 3, "machine_gun", 1, "uniform", 4), 45,
                Stats.of(4, 0.5, 4, 2, 0, 4, 4, 55, 16, 2, 0), "Two sidecar combinations with a machine gun: the fastest eyes the division has.");
        add("light_tank", "Light tank", false, Set.of(Tag.ARMOUR, Tag.TANK), 3,
                eq("light_tank", 1, "uniform", 3), 80,
                Stats.of(6, 5, 3, 10, 25, 30, 3, 50, 10, 1, 0.5), "Fast and cheap, thin armour: exploits gaps and screens.");
        add("medium_tank", "Medium tank", false, Set.of(Tag.ARMOUR, Tag.TANK), 4,
                eq("tank", 1, "uniform", 4), 100,
                Stats.of(10, 10, 5, 16, 50, 60, 4, 50, 8, 0, 0.5), "The backbone of an armoured division.");
        add("heavy_tank", "Heavy tank", false, Set.of(Tag.ARMOUR, Tag.TANK), 5,
                eq("heavy_tank", 1, "uniform", 5), 140,
                Stats.of(12, 16, 8, 22, 100, 100, 6, 45, 5, 0, 0.5), "Thick armour and a big gun. Slow, thirsty, very hard to stop.");
        add("tank_destroyer", "Tank destroyer", false, Set.of(Tag.ARMOUR, Tag.ANTI_TANK), 4,
                eq("tank_destroyer", 1, "uniform", 4), 100,
                Stats.of(4, 18, 8, 6, 45, 100, 4, 45, 8, 0, 0), "A heavy gun on a tracked chassis, built to kill tanks.");
        add("spaa", "Self-propelled AA", false, Set.of(Tag.AA, Tag.MECHANISED), 4,
                eq("spaa", 1, "uniform", 4), 80,
                Stats.of(4, 1, 3, 1, 8, 10, 3, 45, 10, 0, 12), "Flak on a half-track: keeps enemy aircraft off a moving column.");
        add("engineers", "Combat engineer squad", false, Set.of(Tag.INFANTRY, Tag.FOOT, Tag.ENGINEER), 8,
                eq("rifle", 6, "submachine_gun", 2, "explosives", 4, "flamethrower", 1, "uniform", 8), 80,
                Stats.of(8, 2, 10, 6, 0, 10, 8, 60, 4, 0, 0.5), "Assault pioneers with charges and a flamethrower: clear bunkers, cross rivers.");
        add("marines", "Marine squad", false, Set.of(Tag.INFANTRY, Tag.FOOT, Tag.MARINE), 8,
                eq("rifle", 6, "submachine_gun", 2, "machine_gun", 1, "explosives", 2, "uniform", 8), 90,
                Stats.of(7, 1.5, 10, 4, 0, 6, 8, 65, 4, 0, 0.5),
                "Naval infantry trained for beach landings: a division of them comes ashore far better organised.");
        add("paratroopers", "Paratrooper squad", false, Set.of(Tag.INFANTRY, Tag.FOOT, Tag.AIRBORNE), 8,
                eq("rifle", 5, "submachine_gun", 3, "machine_gun", 1, "explosives", 2, "uniform", 8), 120,
                Stats.of(8, 1.5, 9, 5, 0, 6, 8, 70, 4, 0, 0.5),
                "Picked volunteers who jump from transport aircraft behind the line: light, hard, and short of heavy weapons. "
                        + "A division made only of them (and light support) can be dropped by transport wings.");
        add("cavalry", "Cavalry squad", false, Set.of(Tag.INFANTRY, Tag.CAVALRY), 8,
                eq("rifle", 8, "machine_gun", 1, "cavalry_horse", 8, "uniform", 8), 60,
                Stats.of(5, 0.5, 8, 3, 0, 4, 8, 65, 10, 1, 0), "Mounted riflemen: fast across any ground, needing no fuel.");

        // ---- support companies (S1–S12) --------------------------------------------------- soft hard def brk arm pierce hp org spd rec aa
        add("hq", "HQ company", true, Set.of(), 6,
                eq("rifle", 4, "submachine_gun", 2, "radio_set", 1, "armoured_car", 1, "uniform", 6), 90,
                Stats.of(1, 0, 2, 1, 0, 0, 2, 0, 14, 0, 0), "An officer and his staff: +10% organisation, +5% defence and breakthrough.");
        add("supply_company", "Supply company", true, Set.of(Tag.MOTORISED), 8,
                eq("truck", 3, "rifle", 4, "uniform", 8), 60,
                Stats.of(0, 0, 1, 0, 0, 0, 2, 0, 12, 0, 0), "Lorries that follow the division with fuel, food and ammunition: it fights 50% longer away from depots.");
        add("radio_company", "Radio company", true, Set.of(), 6,
                eq("radio_set", 3, "truck", 1, "uniform", 6), 60,
                Stats.of(0, 0, 1, 0, 0, 0, 1, 0, 12, 0, 0), "Wireless links between every unit: +10% soft and hard attack, organisation recovers 25% faster.");
        add("field_hospital", "Field hospital", true, Set.of(Tag.MOTORISED), 8,
                eq("medical_supplies", 10, "truck", 1, "uniform", 8), 60,
                Stats.of(0, 0, 0, 0, 0, 0, 1, 0, 12, 0, 0), "Surgeons and ambulances: 40% of casualties recover and go back to the manpower pool.");
        add("engineer_company", "Engineer company", true, Set.of(Tag.ENGINEER, Tag.MOTORISED), 10,
                eq("explosives", 8, "truck", 1, "rifle", 8, "uniform", 10), 70,
                Stats.of(1, 0, 3, 1, 0, 0, 3, 0, 12, 0, 0), "Bridges, minefields and fieldworks: +10% defence, river crossings without penalty.");
        add("recon_company", "Recon company", true, Set.of(Tag.RECON, Tag.MOTORISED), 6,
                eq("motorcycle", 2, "armoured_car", 1, "rifle", 4, "uniform", 6), 60,
                Stats.of(2, 0, 1, 1, 0, 0, 2, 0, 14, 4, 0), "Scouts ahead and on the flanks: wider vision on the strategic map.");
        add("maintenance_company", "Maintenance company", true, Set.of(Tag.MOTORISED), 8,
                eq("truck", 2, "engine", 1, "uniform", 8), 60,
                Stats.of(0, 0, 0, 0, 0, 0, 1, 0, 12, 0, 0), "Field workshops: 25% fewer vehicle losses, damaged vehicles repaired and wrecks recovered.");
        add("aa_company", "Anti-air company", true, Set.of(Tag.AA, Tag.MOTORISED), 6,
                eq("aa_gun", 2, "truck", 2, "uniform", 6), 60,
                Stats.of(1, 1, 1, 0, 0, 10, 2, 0, 10, 0, 10), "Towed flak guns: shields the division from air attack.");
        add("at_company", "Anti-tank company", true, Set.of(Tag.ANTI_TANK, Tag.MOTORISED), 6,
                eq("anti_tank_gun", 2, "truck", 2, "uniform", 6), 60,
                Stats.of(1, 8, 3, 0, 0, 60, 2, 0, 10, 0, 0), "Extra anti-tank guns without giving up a line slot.");
        add("artillery_company", "Artillery support company", true, Set.of(Tag.ARTILLERY, Tag.MOTORISED), 10,
                eq("field_gun", 3, "truck", 3, "uniform", 10), 90,
                Stats.of(18, 2, 2, 1, 0, 30, 2, 0, 10, 0, 0), "A battery of field guns attached to the division.");
        add("military_police", "Military police", true, Set.of(), 8,
                eq("rifle", 8, "uniform", 8), 45,
                Stats.of(0, 0, 2, 0, 0, 0, 2, 0, 10, 0, 0), "Traffic control and order: holds captured towns, organisation loss -10%.");
        add("observers", "Artillery observers", true, Set.of(Tag.RECON), 4,
                eq("radio_set", 1, "rifle", 4, "uniform", 4), 45,
                Stats.of(0, 0, 0, 0, 0, 0, 1, 0, 12, 1, 0), "Forward observers: the division's artillery +15%, and it can call in fire from friendly artillery nearby.");
    }

    /** every distinct equipment item some unit needs (the designer's cost column) */
    public static List<String> allEquipment() {
        List<String> out = new ArrayList<>();
        for (UnitType u : ALL.values()) for (String k : u.equipment.keySet()) if (!out.contains(k)) out.add(k);
        return out;
    }
}
