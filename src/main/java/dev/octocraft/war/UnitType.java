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
                       int trainSeconds, Stats stats, String description, String culture) {

    /** may a nation of this culture raise it? (culture units: only their own nation's culture) */
    public boolean availableTo(String nationCulture) { return culture == null || culture.equals(nationCulture); }

    /** MELEE: pikes, spears and lances, no firearms (the native warriors, war.Field#hit: the pike rule) */
    public enum Tag { INFANTRY, FOOT, MOTORISED, MECHANISED, ARMOUR, TANK, RECON, ARTILLERY, ANTI_TANK, AA, ENGINEER, CAVALRY, MG, MARINE, MELEE }

    public record Stats(double soft, double hard, double defence, double breakthrough, double armour, double piercing,
                        double hp, double org, double speed, double recon, double aa) {
        static Stats of(double soft, double hard, double def, double brk, double armour, double pierce, double hp, double org,
                        double speed, double recon, double aa) {
            return new Stats(soft, hard, def, brk, armour, pierce, hp, org, speed, recon, aa);
        }
    }

    public static final Map<String, UnitType> ALL = new LinkedHashMap<>();

    /** the culture of the native peoples' own units: no nation has it, so no nation raises them */
    public static final String NATIVE = "native";

    public static UnitType get(String id) {
        if (id == null) return null;
        UnitType u = ALL.get(id);
        if (u == null && id.equals("gurkhas")) u = ALL.get("grenadiers");   // old saves: the Indian culture's unit (removed)
        return u;
    }

    /** does it fight with firearms (rifles, muskets, guns)? the native warriors don't */
    public boolean firearms() {
        if (has(Tag.MELEE)) return false;
        for (String k : equipment.keySet())
            if (k.endsWith(":rifle") || k.endsWith(":musket") || k.endsWith("_gun") || k.endsWith(":cannon") || k.endsWith("_rifle")) return true;
        return has(Tag.ARTILLERY) || has(Tag.INFANTRY) || has(Tag.CAVALRY);   // every period unit carries rifles or carbines
    }

    public static List<UnitType> line() { return ALL.values().stream().filter(u -> !u.support).toList(); }

    public static List<UnitType> supportUnits() { return ALL.values().stream().filter(u -> u.support).toList(); }

    public boolean has(Tag t) { return tags.contains(t); }

    /** the optional battle and cost figures (war.UnitProfile): cost, upkeep, fire range, reload, charge, morale, ... */
    public UnitProfile profile() { return UnitProfile.of(this); }

    public boolean vehicle() { return has(Tag.ARMOUR) || has(Tag.MOTORISED) || has(Tag.MECHANISED); }

    private static Map<String, Integer> eq(Object... kv) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put("octocraft:" + kv[i], (Integer) kv[i + 1]);
        return m;
    }

    private static void add(String id, String name, boolean support, Set<Tag> tags, int men, Map<String, Integer> eq, int train,
                            Stats st, String desc) {
        ALL.put(id, new UnitType(id, name, support, tags, men, eq, train, st, desc, null));
    }

    /** a culture's own unit (decision 6 of the 1830s conversion): seen and raised only by nations of that culture */
    private static void unique(String culture, String id, String name, Set<Tag> tags, int men, Map<String, Integer> eq, int train,
                               Stats st, String desc) {
        ALL.put(id, new UnitType(id, name, false, tags, men, eq, train, st, desc, culture));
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
                eq("rifle", 8, "uniform", 8), 70,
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
        add("siege_battery", "Siege battery", false, Set.of(Tag.ARTILLERY), 8,
                eq("cannon", 2, "cavalry_horse", 6, "rifle", 2, "uniform", 8), 120,
                Stats.of(26, 8, 3, 1, 0, 60, 5, 35, 3, 0, 0), "Heavy guns on travelling carriages: slow, but they breach walls and silence forts.");
        add("cavalry", "Hussar squadron", false, Set.of(Tag.CAVALRY, Tag.RECON), 8,
                eq("rifle", 8, "cavalry_horse", 8, "uniform", 8), 60,
                Stats.of(5, 0.5, 6, 5, 0, 3, 8, 65, 10, 2, 0), "Light cavalry: hussars, chasseurs à cheval and uhlans. Scouting, screening and pursuit, with carbines and sabres.");
        add("heavy_cavalry", "Cuirassier squadron", false, Set.of(Tag.CAVALRY), 8,
                eq("rifle", 8, "cavalry_horse", 8, "uniform", 8), 80,
                Stats.of(7, 1, 6, 12, 0, 4, 9, 70, 8, 0, 0), "Heavy cavalry: cuirassiers and carabiniers in breastplates on big horses. Their charge breaks shaken infantry.");
        // mounted infantry: horses on the march (fodder, speed), foot in the fight (the square, the bayonet; no charge)
        add("dragoons", "Dragoon squadron", false, Set.of(Tag.INFANTRY, Tag.FOOT), 8,
                eq("rifle", 8, "cavalry_horse", 8, "uniform", 8), 70,
                Stats.of(7, 1, 9, 4, 0, 4, 8, 62, 9, 1, 0), "Mounted infantry: they ride to the fight and fight on foot with carbines, holding ground for the cavalry.");
        add("engineers", "Sapper company", false, Set.of(Tag.INFANTRY, Tag.FOOT, Tag.ENGINEER), 8,
                eq("rifle", 8, "explosives", 4, "uniform", 8), 80,
                Stats.of(6, 2, 10, 6, 0, 10, 8, 60, 4, 0, 0), "Sappers and miners: dig saps, blow gates, build and storm works.");
        add("marines", "Marine company", false, Set.of(Tag.INFANTRY, Tag.FOOT, Tag.MARINE), 8,
                eq("rifle", 8, "uniform", 8), 90,
                Stats.of(7, 1.5, 10, 4, 0, 5, 8, 65, 4, 0, 0),
                "Sea soldiers trained to land from boats: a force of them comes ashore far better organised.");
        // ---- the army designer's wider roster (2026-12-14): more arms of the period, all from existing kit -----------
        add("light_company", "Light infantry company", false, Set.of(Tag.INFANTRY, Tag.FOOT, Tag.RECON), 8,
                eq("rifle", 8, "uniform", 8), 60,
                Stats.of(6, 1, 8, 3, 0, 4, 7, 58, 5, 1, 0), "Voltigeurs and light companies: they screen the line in open order and move quickly over broken ground.");
        add("lancers", "Lancer squadron", false, Set.of(Tag.CAVALRY), 8,
                eq("rifle", 4, "cavalry_horse", 8, "uniform", 8), 70,
                Stats.of(6, 0.5, 5, 11, 0, 3, 8, 64, 9, 1, 0), "Uhlans and lancers: the lance reaches over the bayonet, deadly against infantry caught out of square.");
        add("mounted_rifles", "Mounted rifles", false, Set.of(Tag.INFANTRY, Tag.FOOT, Tag.RECON), 8,
                eq("rifle", 8, "cavalry_horse", 8, "uniform", 8), 70,
                Stats.of(8, 1, 8, 3, 0, 4, 8, 60, 9, 2, 0), "Riflemen on horseback: they ride far and fast, then dismount to shoot at long range.");
        add("howitzer_battery", "Howitzer battery", false, Set.of(Tag.ARTILLERY), 6,
                eq("cannon", 1, "cavalry_horse", 4, "rifle", 2, "uniform", 6), 90,
                Stats.of(22, 4, 3, 2, 0, 35, 4, 38, 4, 0, 0), "Short-barrelled howitzers lobbing shell over walls and hills onto men behind cover.");
        add("rocket_battery", "Rocket troop", false, Set.of(Tag.ARTILLERY), 6,
                eq("explosives", 6, "shell_casings", 4, "cavalry_horse", 2, "rifle", 4, "uniform", 6), 70,
                Stats.of(16, 1, 2, 3, 0, 15, 4, 40, 6, 0, 0), "War rockets on light frames: wildly inaccurate, but their shriek and fire break the nerve of men and horses.");
        add("gatling_section", "Gatling section", false, Set.of(Tag.INFANTRY, Tag.FOOT, Tag.MG), 6,
                eq("steel_ingot", 18, "cavalry_horse", 2, "rifle", 4, "uniform", 6), 100,
                Stats.of(18, 1, 8, 1, 0, 5, 5, 55, 4, 0, 0), "Hand-cranked many-barrelled guns of the 1860s: a hail of bullets in defence, but costly and prone to jam.");

        // ---- 1889-1909 (world.tech)
        add("mg_company", "Machine-gun company", false, Set.of(Tag.INFANTRY, Tag.FOOT, Tag.MG), 8,
                eq("machine_gun", 2, "cavalry_horse", 2, "rifle", 6, "uniform", 8), 110,
                Stats.of(24, 1.5, 28, 2, 0, 6, 7, 65, 4, 0, 0), "Two Maxims on their mounts: each fires like a company. Murder in defence, heavy to carry forward.");
        add("mortar_company", "Trench mortar company", false, Set.of(Tag.ARTILLERY), 6,
                eq("trench_mortar", 2, "rifle", 4, "uniform", 6), 90,
                Stats.of(26, 2, 8, 6, 0, 8, 5, 52, 4, 0, 0), "Stokes guns and Minenwerfer: bombs that fall straight down into the next trench, at two hundred blocks and no more.");
        add("storm_company", "Storm troops", false, Set.of(Tag.INFANTRY, Tag.FOOT), 8,
                eq("magazine_rifle", 8, "hand_grenade", 8, "uniform", 8), 160,
                Stats.of(14, 2, 10, 18, 0, 6, 8, 82, 5, 1, 0), "Picked men with grenades who go round the strong points. With them an attack takes a third of a trench's shelter away.");
        add("qf_battery", "Quick-firing battery", false, Set.of(Tag.ARTILLERY), 6,
                eq("qf_gun", 1, "cavalry_horse", 6, "rifle", 2, "uniform", 6), 110,
                Stats.of(38, 6, 7, 4, 0, 42, 5, 50, 5, 0, 0), "A 75 or an 18-pounder: the barrel runs back and the carriage stands still, so it stays laid and fires twelve shells a minute.");
        add("heavy_howitzer_battery", "Heavy howitzer battery", false, Set.of(Tag.ARTILLERY), 8,
                eq("heavy_howitzer", 1, "cavalry_horse", 8, "rifle", 2, "uniform", 8), 140,
                Stats.of(52, 9, 4, 7, 0, 50, 5, 42, 3, 0, 0), "Fifteen-centimetre shells dropped into trenches and forts from behind a hill. Slow to move and to load.");

        add("siege_howitzer_battery", "Siege howitzer battery", false, Set.of(Tag.ARTILLERY), 10,
                eq("siege_howitzer", 1, "cavalry_horse", 12, "rifle", 2, "uniform", 10), 220,
                Stats.of(70, 16, 2, 6, 0, 80, 5, 36, 2, 0, 0), "Big Bertha or the nine-point-two: one shell every twenty seconds, and forts are opened with it. Crawls to its place.");
        add("long_range_battery", "Long-range battery", false, Set.of(Tag.ARTILLERY), 8,
                eq("long_range_gun", 1, "cavalry_horse", 12, "rifle", 2, "uniform", 8), 200,
                Stats.of(48, 10, 3, 4, 0, 60, 5, 40, 3, 0, 0), "A long six-inch gun that shells depots, roads and reserves two thousand blocks off.");
        add("aa_battery", "Anti-aircraft battery", false, Set.of(Tag.ARTILLERY, Tag.AA), 6,
                eq("anti_aircraft_gun", 2, "cavalry_horse", 4, "rifle", 2, "uniform", 6), 120,
                Stats.of(10, 5, 5, 2, 0, 35, 5, 52, 5, 0, 18), "Two field guns on mounts that point at the sky. They bring down aeroplanes over the regiment and near it.");
        add("armoured_car_troop", "Armoured cars", false, Set.of(Tag.ARMOUR, Tag.RECON), 6,
                eq("armoured_car", 2, "rifle", 2, "uniform", 6), 130,
                Stats.of(18, 4, 10, 16, 8, 8, 8, 58, 10, 3, 0), "Two cars with a Maxim in the turret. Fast on roads and hard on infantry in the open; a trench or a field gun stops them.");
        add("tank_company", "Tank company", false, Set.of(Tag.ARMOUR, Tag.TANK), 16,
                eq("tank", 2, "uniform", 16), 260,
                Stats.of(36, 16, 12, 46, 14, 45, 18, 46, 3, 0, 0), "Two Mark IVs, A7Vs or Schneiders: over the trench and through the wire at a walk, with the infantry behind. An attack with them halves a trench's shelter.");
        add("light_tank_company", "Light tank company", false, Set.of(Tag.ARMOUR, Tag.TANK), 8,
                eq("light_tank", 3, "uniform", 8), 190,
                Stats.of(30, 10, 10, 38, 16, 25, 12, 56, 5, 1, 0), "Three Renaults or Whippets. Cheaper and quicker than the heavies, and there can be many of them.");

        // ---- each culture's own unit ------------------------------------------------------------ soft hard def brk arm pierce hp org spd rec aa
        unique("british", "highlanders", "Highland company", Set.of(Tag.INFANTRY, Tag.FOOT), 8, eq("rifle", 8, "uniform", 8), 90,
                Stats.of(8, 1, 12, 6, 0, 4, 9, 78, 4, 0, 0), "Kilted Highlanders: the thin red line that held at Balaklava. Very steady.");
        unique("american", "sharpshooters", "Sharpshooter company", Set.of(Tag.INFANTRY, Tag.FOOT, Tag.RECON), 8,
                eq("rifle", 8, "uniform", 8), 90,
                Stats.of(10, 1.5, 9, 3, 0, 6, 8, 62, 4, 2, 0), "Berdan's Sharpshooters in green: half of them with heavy target rifles.");
        unique("french", "zouaves", "Zouave company", Set.of(Tag.INFANTRY, Tag.FOOT), 8, eq("rifle", 8, "uniform", 8), 90,
                Stats.of(8, 1, 9, 9, 0, 4, 9, 75, 4.5, 0, 0), "Zouaves in baggy red trousers: the dash of the Alma and Magenta, best in the assault.");
        unique("german", "guard_infantry", "Guard company", Set.of(Tag.INFANTRY, Tag.FOOT), 8, eq("rifle", 8, "uniform", 8), 100,
                Stats.of(8, 1, 12, 7, 0, 5, 9, 80, 4, 0, 0), "The Prussian Guard: picked men, perfect drill, needle guns.");
        unique("austrian", "grenzer", "Grenzer company", Set.of(Tag.INFANTRY, Tag.FOOT, Tag.RECON), 8, eq("rifle", 8, "uniform", 8), 60,
                Stats.of(7, 1, 10, 3, 0, 4, 8, 62, 4.5, 2, 0), "Military Frontier borderers: born skirmishers who live off the country.");
        unique("italian", "bersaglieri", "Bersaglieri company", Set.of(Tag.INFANTRY, Tag.FOOT, Tag.RECON), 8, eq("rifle", 8, "uniform", 8), 80,
                Stats.of(8, 1, 8, 5, 0, 4, 8, 68, 6, 1, 0), "Plumed light infantry who move at the double: the fastest foot in Europe.");
        unique("spanish", "cazadores", "Cazadores company", Set.of(Tag.INFANTRY, Tag.FOOT, Tag.RECON), 8, eq("rifle", 8, "uniform", 8), 70,
                Stats.of(8, 1, 9, 4, 0, 4, 8, 64, 5, 1, 0), "Spanish light infantry, veterans of Morocco and the Carlist hills.");
        unique("russian", "cossacks", "Cossack sotnia", Set.of(Tag.CAVALRY, Tag.RECON), 8,
                eq("rifle", 8, "cavalry_horse", 8), 45,
                Stats.of(5, 0.5, 5, 6, 0, 3, 8, 60, 11, 3, 0), "Don and Kuban Cossacks with their own horses: cheap, tireless raiders and scouts.");
        unique("swedish", "fieldjagers", "Fältjägare company", Set.of(Tag.INFANTRY, Tag.FOOT, Tag.RECON), 8,
                eq("rifle", 8, "uniform", 8), 80,
                Stats.of(8, 1, 10, 3, 0, 5, 8, 66, 5, 2, 0), "Jämtland rangers on skis and snowshoes: at home in forest and winter.");
        unique("dutch", "colonial_infantry", "KNIL company", Set.of(Tag.INFANTRY, Tag.FOOT), 8, eq("rifle", 8, "uniform", 8), 70,
                Stats.of(7, 1, 10, 5, 0, 4, 9, 66, 4.5, 1, 0), "The Royal Netherlands East Indies Army: hardened in Aceh and Java's jungles.");
        unique("ottoman", "bashi_bazouks", "Bashi-bazouk horse", Set.of(Tag.CAVALRY), 8, eq("rifle", 8, "cavalry_horse", 8), 35,
                Stats.of(6, 0.5, 4, 8, 0, 3, 7, 45, 10, 1, 0), "Irregular horsemen raised for the war: fierce in the charge, hard to keep together.");
        unique("south_american", "gauchos", "Gaucho lancers", Set.of(Tag.CAVALRY, Tag.RECON), 8,
                eq("rifle", 8, "cavalry_horse", 8), 45,
                Stats.of(6, 0.5, 5, 10, 0, 3, 8, 62, 11, 2, 0), "Pampas horsemen with lance and bolas: the best riders in the world.");
        unique("japanese", "kiheitai", "Kiheitai company", Set.of(Tag.INFANTRY, Tag.FOOT), 8, eq("rifle", 8, "uniform", 8), 60,
                Stats.of(8, 1, 9, 6, 0, 4, 8, 70, 4.5, 0, 0), "Chōshū's mixed militia of samurai and commoners with Western rifles: the army of the Restoration.");
        unique("chinese", "ever_victorious", "Ever-Victorious company", Set.of(Tag.INFANTRY, Tag.FOOT), 8, eq("rifle", 8, "uniform", 8), 80,
                Stats.of(8, 1.5, 10, 6, 0, 5, 8, 68, 4, 0, 0), "Western-drilled troops of the Taiping war, under Ward and Gordon.");
        // (the Indian culture and its Gurkhas were removed 2026-12-13: India is native peoples now; see get())

        // ---- the native peoples' warriors (world.Tribes): never raised by a nation, used by the field maths -------
        unique(NATIVE, "native_warband", "Warband", Set.of(Tag.INFANTRY, Tag.FOOT, Tag.MELEE), 8, eq(), 10,
                Stats.of(4, 0, 6, 5, 0, 1, 7, 45, 5, 1, 0), "Warriors with spears and pikes: deadly to horsemen who ride into them, cut down by rifle fire.");
        unique(NATIVE, "native_bowmen", "Bowmen", Set.of(Tag.INFANTRY, Tag.FOOT, Tag.MELEE, Tag.RECON), 8, eq(), 10,
                Stats.of(3, 0, 4, 2, 0, 1, 6, 40, 5, 1, 0), "Archers: a short, slow shot, outranged by every firearm.");

        // ---- support companies ---------------------------------------------------------------- soft hard def brk arm pierce hp org spd rec aa
        add("hq", "Staff", true, Set.of(), 6,
                eq("rifle", 4, "cavalry_horse", 6, "uniform", 6), 90,
                Stats.of(1, 0, 2, 1, 0, 0, 2, 0, 10, 0, 0), "A general and his aides-de-camp: +10% organisation, +5% defence and breakthrough.");
        add("supply_company", "Commissariat train", true, Set.of(), 8,
                eq("truck", 3, "cavalry_horse", 6, "rifle", 4, "uniform", 8), 60,
                Stats.of(0, 0, 1, 0, 0, 0, 2, 0, 5, 0, 0), "Supply wagons with bread, forage and cartridges: they fetch supplies from towns and depots twice as far off, and the force fights 50% longer on what it carries.");
        add("radio_company", "Field telegraph company", true, Set.of(), 6,
                eq("radio_set", 2, "truck", 1, "uniform", 6), 60,
                Stats.of(0, 0, 1, 0, 0, 0, 1, 0, 5, 0, 0), "Wire wagons and telegraph keys linking headquarters: +10% attack, organisation recovers 25% faster.");
        add("field_hospital", "Ambulance and field hospital", true, Set.of(), 8,
                eq("medical_supplies", 10, "truck", 1, "uniform", 8), 60,
                Stats.of(0, 0, 0, 0, 0, 0, 1, 0, 5, 0, 0), "Surgeons, stretcher-bearers and ambulance wagons: 40% of the wounded recover and return.");
        add("engineer_company", "Pontoon train", true, Set.of(Tag.ENGINEER), 10,
                eq("explosives", 6, "truck", 2, "rifle", 8, "uniform", 10), 70,
                Stats.of(1, 0, 3, 1, 0, 0, 3, 0, 5, 0, 0), "Pontoons, trestles and entrenching tools: +10% defence, rivers crossed without penalty.");
        add("balloon_company", "Balloon company", true, Set.of(Tag.RECON), 8,
                eq("observation_balloon", 1, "cavalry_horse", 8, "uniform", 8), 90,
                Stats.of(0, 0, 2, 0, 0, 0, 1, 0, 4, 3, 0), "A tethered balloon over the regiment when it halts: it sees every enemy within seven hundred blocks and lays the guns. Fighters hunt it.");
        add("division_staff", "Divisional staff", true, Set.of(), 10,
                eq("radio_set", 1, "cavalry_horse", 8, "rifle", 4, "uniform", 10), 120,
                Stats.of(1, 0, 3, 1, 0, 0, 2, 0, 8, 0, 0), "The staff of a permanent division, in place of a plain staff: any mix of arms works together without loss, +15% organisation, +8% defence and breakthrough.");
        add("recon_company", "Cavalry scouts", true, Set.of(Tag.RECON, Tag.CAVALRY), 6,
                eq("rifle", 6, "cavalry_horse", 6, "uniform", 6), 60,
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
