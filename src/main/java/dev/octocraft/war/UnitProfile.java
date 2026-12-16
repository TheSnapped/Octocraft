package dev.octocraft.war;

import java.util.HashMap;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * The optional figures of a {@link UnitType} beyond its summed stats: what it costs to raise and keep, and how it fights
 * in the detail a tactical battle can use. The army designer shows them; the treasury charges {@link #cost} and
 * {@link #upkeep}. The rest are for the land-tactics system to read (nothing else depends on them yet):
 * <ul>
 *   <li>{@code arm}: INFANTRY, CAVALRY, ARTILLERY or SUPPORT (the designer's card groups)</li>
 *   <li>{@code cost}: coins from the treasury to raise one, at drilled / standard kit / full strength</li>
 *   <li>{@code upkeep}: multiplier on its men's daily pay (horses eat, guns need gunners' pay)</li>
 *   <li>{@code fireRange}: blocks its weapons reach (Field.GUN_RANGE = 600 for a field gun)</li>
 *   <li>{@code reload}: seconds between volleys or rounds</li>
 *   <li>{@code accuracy}: 0..1, share of aimed shots that tell at half range</li>
 *   <li>{@code chargeBonus}: 0.. extra shock in the charge or the bayonet rush (1 = doubles it)</li>
 *   <li>{@code morale}: 0..100, base steadiness (by default the unit's organisation)</li>
 *   <li>{@code skirmish}: may fight in open order</li>
 *   <li>{@code square}: may form square against cavalry</li>
 *   <li>{@code pursuit}: rides down routed enemies</li>
 *   <li>{@code digIn}: multiplier on how fast it entrenches</li>
 *   <li>{@code indirect}: fires over cover and hills (howitzers, rockets)</li>
 *   <li>{@code shock}: multiplier on the morale damage its fire does</li>
 *   <li>{@code vsWorks}: multiplier against forts, walls and entrenchments</li>
 *   <li>{@code fromYear}: when it appears historically (informational: the game has no era gating)</li>
 * </ul>
 */
public record UnitProfile(String arm, int cost, double upkeep, double fireRange, double reload, double accuracy, double chargeBonus,
                          double morale, boolean skirmish, boolean square, boolean pursuit, double digIn, boolean indirect,
                          double shock, double vsWorks, int fromYear) {

    public static final String INFANTRY = "INFANTRY", CAVALRY = "CAVALRY", ARTILLERY = "ARTILLERY", SUPPORT = "SUPPORT";

    private static final Map<String, UnaryOperator<UnitProfile>> TUNE = new HashMap<>();
    private static final Map<String, UnitProfile> CACHE = new HashMap<>();

    /** the arm of a unit type, from its tags */
    public static String armOf(UnitType u) {
        if (u.support()) return SUPPORT;
        if (u.has(UnitType.Tag.CAVALRY)) return CAVALRY;
        if (u.has(UnitType.Tag.ARTILLERY) || u.has(UnitType.Tag.MG)) return ARTILLERY;
        return INFANTRY;
    }

    public static synchronized UnitProfile of(UnitType u) {
        return CACHE.computeIfAbsent(u.id(), k -> {
            UnitProfile base = base(u);
            UnaryOperator<UnitProfile> t = TUNE.get(k);
            return t == null ? base : t.apply(base);
        });
    }

    /** the defaults of the unit's arm */
    private static UnitProfile base(UnitType u) {
        double org = u.stats().org();
        boolean musket = u.equipment().containsKey("octocraft:musket");
        return switch (armOf(u)) {
            case CAVALRY -> new UnitProfile(CAVALRY, 20, 1.5, 60, 3.0, 0.35, 1.0, org, false, false, true, 0.5, false, 1.0, 0.5, 1830);
            case ARTILLERY -> new UnitProfile(ARTILLERY, 30, 1.4, 600, 6.0, 0.4, 0, org, false, false, false, 0.8, false, 1.2, 1.5, 1830);
            case SUPPORT -> new UnitProfile(SUPPORT, 15, 1.0, 0, 0, 0, 0, org, false, false, false, 1.0, false, 1.0, 1.0, 1830);
            default -> new UnitProfile(INFANTRY, 12, 1.0, musket ? 100 : 150, musket ? 4.0 : 1.5, musket ? 0.3 : 0.5, 0, org,
                    false, true, false, 1.0, false, 1.0, 1.0, 1830);
        };
    }

    // ---- withers (used by the table below) -------------------------------------------------------------------
    UnitProfile cost(int c) { return new UnitProfile(arm, c, upkeep, fireRange, reload, accuracy, chargeBonus, morale, skirmish, square, pursuit, digIn, indirect, shock, vsWorks, fromYear); }
    UnitProfile upkeep(double v) { return new UnitProfile(arm, cost, v, fireRange, reload, accuracy, chargeBonus, morale, skirmish, square, pursuit, digIn, indirect, shock, vsWorks, fromYear); }
    UnitProfile fire(double range, double rel, double acc) { return new UnitProfile(arm, cost, upkeep, range, rel, acc, chargeBonus, morale, skirmish, square, pursuit, digIn, indirect, shock, vsWorks, fromYear); }
    UnitProfile charge(double v) { return new UnitProfile(arm, cost, upkeep, fireRange, reload, accuracy, v, morale, skirmish, square, pursuit, digIn, indirect, shock, vsWorks, fromYear); }
    UnitProfile morale(double v) { return new UnitProfile(arm, cost, upkeep, fireRange, reload, accuracy, chargeBonus, v, skirmish, square, pursuit, digIn, indirect, shock, vsWorks, fromYear); }
    UnitProfile skirmisher() { return new UnitProfile(arm, cost, upkeep, fireRange, reload, accuracy, chargeBonus, morale, true, square, pursuit, digIn, indirect, shock, vsWorks, fromYear); }
    UnitProfile noSquare() { return new UnitProfile(arm, cost, upkeep, fireRange, reload, accuracy, chargeBonus, morale, skirmish, false, pursuit, digIn, indirect, shock, vsWorks, fromYear); }
    UnitProfile pursuit(boolean v) { return new UnitProfile(arm, cost, upkeep, fireRange, reload, accuracy, chargeBonus, morale, skirmish, square, v, digIn, indirect, shock, vsWorks, fromYear); }
    UnitProfile digIn(double v) { return new UnitProfile(arm, cost, upkeep, fireRange, reload, accuracy, chargeBonus, morale, skirmish, square, pursuit, v, indirect, shock, vsWorks, fromYear); }
    UnitProfile lobbing() { return new UnitProfile(arm, cost, upkeep, fireRange, reload, accuracy, chargeBonus, morale, skirmish, square, pursuit, digIn, true, shock, vsWorks, fromYear); }
    UnitProfile shock(double v) { return new UnitProfile(arm, cost, upkeep, fireRange, reload, accuracy, chargeBonus, morale, skirmish, square, pursuit, digIn, indirect, v, vsWorks, fromYear); }
    UnitProfile vsWorks(double v) { return new UnitProfile(arm, cost, upkeep, fireRange, reload, accuracy, chargeBonus, morale, skirmish, square, pursuit, digIn, indirect, shock, v, fromYear); }
    UnitProfile year(int y) { return new UnitProfile(arm, cost, upkeep, fireRange, reload, accuracy, chargeBonus, morale, skirmish, square, pursuit, digIn, indirect, shock, vsWorks, y); }

    private static void tune(String id, UnaryOperator<UnitProfile> t) { TUNE.put(id, t); }

    static {
        // ---- infantry
        tune("light_infantry", p -> p);                                                   // line infantry: the default
        tune("light_company", p -> p.cost(12).skirmisher().fire(150, 1.5, 0.55));
        tune("rifle_company", p -> p.cost(15).skirmisher().fire(200, 1.6, 0.7));
        tune("grenadiers", p -> p.cost(16).upkeep(1.1).charge(0.6));
        tune("militia", p -> p.cost(4).upkeep(0.6).noSquare());
        tune("dragoons", p -> p.cost(18).upkeep(1.4).fire(120, 1.8, 0.45).charge(0.2));
        tune("mounted_rifles", p -> p.cost(18).upkeep(1.4).skirmisher().fire(180, 1.6, 0.6).noSquare());
        tune("engineers", p -> p.cost(16).digIn(2.0).vsWorks(1.8));
        tune("marines", p -> p.cost(16).upkeep(1.1));
        tune("gatling_section", p -> p.cost(60).upkeep(1.8).fire(180, 0.25, 0.35).shock(1.3).noSquare().year(1862));
        tune("mg_company", p -> p.cost(70).upkeep(1.5).fire(300, 0.15, 0.5).shock(1.6).noSquare().year(1889));
        // ---- cavalry
        tune("cavalry", p -> p.cost(18).charge(0.8));                                     // hussars: fast, pursuit
        tune("lancers", p -> p.cost(20).charge(1.5).fire(40, 3, 0.3));
        tune("heavy_cavalry", p -> p.cost(26).upkeep(1.7).charge(1.8).pursuit(false));
        // ---- artillery
        tune("artillery", p -> p.cost(30));                                               // foot (field) battery
        tune("mortar_company", p -> p.cost(50).upkeep(1.2).fire(230, 5, 0.5).lobbing().vsWorks(1.8).shock(1.4).year(1915));
        tune("storm_company", p -> p.cost(40).upkeep(1.3).skirmisher().fire(180, 1.2, 0.6).charge(1.0).vsWorks(1.6).noSquare().year(1917));
        tune("qf_battery", p -> p.cost(70).upkeep(1.4).fire(850, 3, 0.6).shock(1.3).year(1897));
        tune("heavy_howitzer_battery", p -> p.cost(110).upkeep(1.8).fire(950, 14, 0.45).lobbing().vsWorks(2.6).shock(1.6).year(1909));
        tune("siege_howitzer_battery", p -> p.cost(260).upkeep(2.4).fire(1100, 22, 0.4).lobbing().vsWorks(5.0).shock(2.0).year(1914));
        tune("long_range_battery", p -> p.cost(220).upkeep(2.2).fire(2000, 16, 0.4).vsWorks(1.8).shock(1.4).year(1916));
        tune("aa_battery", p -> p.cost(90).upkeep(1.3).fire(400, 4, 0.4).year(1915));
        tune("armoured_car_troop", p -> p.cost(130).upkeep(1.8).fire(200, 0.3, 0.45).shock(1.4).noSquare().year(1914));
        tune("tank_company", p -> p.cost(320).upkeep(2.6).fire(220, 1.0, 0.4).charge(1.2).vsWorks(2.6).shock(2.2).noSquare().year(1916));
        tune("light_tank_company", p -> p.cost(220).upkeep(2.0).fire(220, 0.8, 0.4).charge(1.2).vsWorks(2.0).shock(1.8).noSquare().year(1917));
        tune("siege_battery", p -> p.cost(45).upkeep(1.6).fire(900, 12, 0.4).vsWorks(3.0));
        tune("howitzer_battery", p -> p.cost(36).fire(500, 8, 0.35).lobbing().vsWorks(2.0).shock(1.3));
        tune("rocket_battery", p -> p.cost(24).fire(700, 5, 0.15).lobbing().shock(2.0));
        // ---- support
        tune("artillery_company", p -> p.cost(40).upkeep(1.5).fire(500, 6, 0.4));         // horse artillery
        tune("supply_company", p -> p.cost(15));
        tune("hq", p -> p.cost(20).upkeep(1.5));
        tune("division_staff", p -> p.cost(60).upkeep(2.0).year(1890));
        tune("balloon_company", p -> p.cost(60).upkeep(1.6).year(1870));
        tune("engineer_company", p -> p.cost(18).digIn(1.5));
        // ---- the culture units
        tune("highlanders", p -> p.cost(18).upkeep(1.1).morale(88).charge(0.5));
        tune("sharpshooters", p -> p.cost(18).skirmisher().fire(220, 1.8, 0.85));
        tune("zouaves", p -> p.cost(17).skirmisher().charge(0.9).morale(80));
        tune("guard_infantry", p -> p.cost(20).upkeep(1.2).fire(160, 1.0, 0.6));       // the needle gun: fast reload
        tune("grenzer", p -> p.cost(10).skirmisher().fire(170, 1.6, 0.6));
        tune("bersaglieri", p -> p.cost(15).skirmisher().charge(0.4));
        tune("cazadores", p -> p.cost(13).skirmisher().fire(170, 1.5, 0.6));
        tune("cossacks", p -> p.cost(10).upkeep(0.9).charge(1.0).fire(60, 3, 0.4));
        tune("fieldjagers", p -> p.cost(15).skirmisher().fire(180, 1.6, 0.65).digIn(1.3));
        tune("colonial_infantry", p -> p.cost(14).digIn(1.4).charge(0.3));
        tune("bashi_bazouks", p -> p.cost(8).upkeep(0.8).charge(1.4).morale(40));
        tune("gauchos", p -> p.cost(12).upkeep(0.9).charge(1.6));
        tune("kiheitai", p -> p.cost(11).fire(150, 1.4, 0.55).charge(0.5));
        tune("ever_victorious", p -> p.cost(15).fire(160, 1.5, 0.6));
    }
}
