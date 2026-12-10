package dev.octocraft.war;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The units a force is built from (1850-1880): 16 line slots (companies, squadrons, batteries) and 4 support slots.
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

    public enum Tag { INFANTRY, FOOT, MOTORISED, MECHANISED, ARMOUR, TANK, RECON, ARTILLERY, ANTI_TANK, AA, ENGINEER, CAVALRY, MG, MARINE }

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
        // 1850-1880: line companies with single-shot breech-loaders, rifle (jäger) companies, Gatling sections,
        // cavalry squadrons, horse-drawn batteries; support companies of the period (commissariat wagons, field
        // telegraph, ambulances, sappers and the pontoon train). Ids kept from the earlier roster where code uses them.
        // ---- line units -------------------------------------------------------------------- soft hard def brk arm pierce hp org spd rec aa
        add("light_infantry", "Line infantry company", false, Set.of(Tag.INFANTRY, Tag.FOOT), 8,
                eq("rifle", 8, "uniform", 8), 60,
                Stats.of(7, 1, 10, 3, 0, 4, 8, 60, 4, 0, 0), "Eight men with breech-loading rifles and bayonets: the backbone of every army.");
        add("rifle_company", "Rifle company", false, Set.of(Tag.INFANTRY, Tag.FOOT, Tag.RECON), 8,
                eq("rifle", 6, "marksman_rifle", 2, "uniform", 8), 70,
                Stats.of(8, 1, 9, 3, 0, 5, 8, 65, 4, 1, 0), "Jäger, chasseurs and riflemen in open order: skirmishers and sharpshooters who pick off officers and gunners.");
        add("grenadiers", "Grenadier company", false, Set.of(Tag.INFANTRY, Tag.FOOT), 8,
                eq("rifle", 8, "uniform", 8), 80,
                Stats.of(7, 1, 11, 6, 0, 4, 9, 70, 4, 0, 0), "Picked men for the assault column: steadier under fire and better with the bayonet.");
        add("militia", "Militia company", false, Set.of(Tag.INFANTRY, Tag.FOOT), 8,
                eq("musket", 8), 30,
                Stats.of(4, 0.5, 7, 1, 0, 2, 7, 40, 4, 0, 0), "Townsmen with old muzzle-loaders and no uniform: quick to raise, quick to break.");
        add("artillery", "Field battery", false, Set.of(Tag.ARTILLERY), 6,
                eq("field_gun", 1, "cavalry_horse", 4, "rifle", 2, "uniform", 6), 80,
                Stats.of(20, 3, 4, 2, 0, 30, 4, 40, 5, 0, 0), "A rifled field gun and its limber behind a six-horse team: shell at long range, case shot up close.");
        add("mortar_team", "Mortar and rocket section", false, Set.of(Tag.FOOT, Tag.ARTILLERY), 4,
                eq("mortar", 1, "rifle", 2, "uniform", 4), 45,
                Stats.of(10, 1, 3, 2, 0, 5, 3, 40, 4, 0, 0), "Coehorn mortars and war rockets: high-angle fire into works and behind walls.");
        add("siege_battery", "Siege battery", false, Set.of(Tag.ARTILLERY), 8,
                eq("cannon", 2, "cavalry_horse", 6, "rifle", 2, "uniform", 8), 120,
                Stats.of(26, 8, 3, 1, 0, 60, 5, 35, 3, 0, 0), "Heavy guns on travelling carriages: slow, but they breach walls and silence forts.");
        add("cavalry", "Light cavalry squadron", false, Set.of(Tag.CAVALRY, Tag.RECON), 8,
                eq("submachine_gun", 8, "cavalry_horse", 8, "uniform", 8), 60,
                Stats.of(5, 0.5, 6, 5, 0, 3, 8, 65, 10, 2, 0), "Hussars, chasseurs à cheval, Cossacks: scouting, screening and pursuit, with carbines and sabres.");
        add("heavy_cavalry", "Heavy cavalry squadron", false, Set.of(Tag.CAVALRY), 8,
                eq("submachine_gun", 8, "cavalry_horse", 8, "uniform", 8), 80,
                Stats.of(7, 1, 6, 12, 0, 4, 9, 70, 8, 0, 0), "Cuirassiers, dragoons and lancers: the charge that breaks shaken infantry.");
        add("engineers", "Sapper company", false, Set.of(Tag.INFANTRY, Tag.FOOT, Tag.ENGINEER), 8,
                eq("rifle", 8, "explosives", 4, "uniform", 8), 80,
                Stats.of(6, 2, 10, 6, 0, 10, 8, 60, 4, 0, 0), "Sappers and miners: dig saps, blow gates, build and storm works.");
        add("marines", "Marine company", false, Set.of(Tag.INFANTRY, Tag.FOOT, Tag.MARINE), 8,
                eq("rifle", 8, "uniform", 8), 90,
                Stats.of(7, 1.5, 10, 4, 0, 5, 8, 65, 4, 0, 0),
                "Sea soldiers trained to land from boats: a force of them comes ashore far better organised.");

        // ---- support companies ---------------------------------------------------------------- soft hard def brk arm pierce hp org spd rec aa
        add("hq", "Staff", true, Set.of(), 6,
                eq("submachine_gun", 4, "cavalry_horse", 6, "uniform", 6), 90,
                Stats.of(1, 0, 2, 1, 0, 0, 2, 0, 10, 0, 0), "A general and his aides-de-camp: +10% organisation, +5% defence and breakthrough.");
        add("supply_company", "Commissariat train", true, Set.of(), 8,
                eq("truck", 3, "cavalry_horse", 6, "rifle", 4, "uniform", 8), 60,
                Stats.of(0, 0, 1, 0, 0, 0, 2, 0, 5, 0, 0), "Supply wagons with bread, forage and cartridges: the force fights 50% longer away from its magazines.");
        add("radio_company", "Field telegraph company", true, Set.of(), 6,
                eq("radio_set", 2, "truck", 1, "uniform", 6), 60,
                Stats.of(0, 0, 1, 0, 0, 0, 1, 0, 5, 0, 0), "Wire wagons and telegraph keys linking headquarters: +10% attack, organisation recovers 25% faster.");
        add("field_hospital", "Ambulance and field hospital", true, Set.of(), 8,
                eq("medical_supplies", 10, "truck", 1, "uniform", 8), 60,
                Stats.of(0, 0, 0, 0, 0, 0, 1, 0, 5, 0, 0), "Surgeons, stretcher-bearers and ambulance wagons: 40% of the wounded recover and return.");
        add("engineer_company", "Pontoon train", true, Set.of(Tag.ENGINEER), 10,
                eq("explosives", 6, "truck", 2, "rifle", 8, "uniform", 10), 70,
                Stats.of(1, 0, 3, 1, 0, 0, 3, 0, 5, 0, 0), "Pontoons, trestles and entrenching tools: +10% defence, rivers crossed without penalty.");
        add("recon_company", "Cavalry scouts", true, Set.of(Tag.RECON, Tag.CAVALRY), 6,
                eq("submachine_gun", 6, "cavalry_horse", 6, "uniform", 6), 60,
                Stats.of(2, 0, 1, 1, 0, 0, 2, 0, 10, 4, 0), "Vedettes and patrols ahead and on the flanks: wider vision on the strategic map.");
        add("artillery_company", "Horse artillery battery", true, Set.of(Tag.ARTILLERY), 10,
                eq("field_gun", 2, "cavalry_horse", 10, "uniform", 10), 90,
                Stats.of(16, 2, 2, 1, 0, 30, 2, 0, 9, 0, 0), "Light guns with every gunner mounted: keeps up with the cavalry.");
        add("military_police", "Provost", true, Set.of(), 8,
                eq("rifle", 8, "uniform", 8), 45,
                Stats.of(0, 0, 2, 0, 0, 0, 2, 0, 5, 0, 0), "Provost marshals: hold captured towns, round up stragglers, organisation loss -10%.");
        add("observers", "Signallers", true, Set.of(Tag.RECON), 4,
                eq("rifle", 4, "uniform", 4), 45,
                Stats.of(0, 0, 0, 0, 0, 0, 1, 0, 5, 1, 0), "Flag signallers and telescopes on high ground: the force's guns +15%, and it can call on friendly batteries nearby.");
    }

    /** every distinct equipment item some unit needs (the designer's cost column) */
    public static List<String> allEquipment() {
        List<String> out = new ArrayList<>();
        for (UnitType u : ALL.values()) for (String k : u.equipment.keySet()) if (!out.contains(k)) out.add(k);
        return out;
    }
}
