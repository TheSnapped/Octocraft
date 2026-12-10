package dev.octocraft.vehicle;

import net.minecraft.world.phys.Vec3;

import java.util.Map;

/**
 * Armour and guns, War Thunder style but coarse: each vehicle has plates (mm, front plates as their effective
 * thickness where sloped) for the hull and turret front, sides and rear, and the roof. A round meets the plate
 * facing it at an angle: the line-of-sight thickness is plate / cos(angle); armour-piercing rounds glance off
 * past 70 degrees. A penetration knocks out the module behind the plate (engine, tracks, turret drive, gun
 * breech, ammunition, fuel) and hurts the vehicle; a non-penetration only breaks tracks or does nothing.
 */
public final class Armour {
    /** hull front, side, rear, turret front, side, rear, roof (mm) */
    private static final Map<String, float[]> PLATES = Map.ofEntries(
            Map.entry("tank_german", new float[] {80, 30, 20, 50, 30, 30, 10}),     // Pz IV G (add-on plate)
            // warships: belt (the "hull side"), bow and stern ends, turret faces, deck
            // 1850-1880: oak sides (as plate, roughly), the ironclad's wrought-iron belt on teak backing
            Map.entry("ship_ironclad", new float[] {200, 300, 150, 300, 250, 250, 50}),
            Map.entry("ship_man_of_war", new float[] {40, 60, 30, 40, 40, 40, 15}),
            Map.entry("ship_clipper", new float[] {15, 20, 15, 10, 10, 10, 8}),
            Map.entry("ship_steam_clipper", new float[] {15, 20, 15, 10, 10, 10, 8}),
            Map.entry("tank_british", new float[] {95, 38, 38, 76, 51, 51, 19}),       // M4A3, 63 mm at 47°
            Map.entry("tank_russian", new float[] {75, 45, 40, 52, 45, 40, 20}),     // T-34/76, 45 mm at 60°
            Map.entry("tank_french", new float[] {47, 40, 35, 56, 46, 46, 20}),               // SOMUA S35, cast
            Map.entry("tank_dutch", new float[] {13, 13, 10, 13, 13, 13, 8}),         // AMR 35
            Map.entry("tank_italian", new float[] {30, 25, 25, 40, 25, 25, 15}),        // M13/40
            Map.entry("tank_east_asian", new float[] {25, 25, 20, 33, 25, 25, 10}),           // Chi-Ha
            Map.entry("tank_swedish", new float[] {50, 25, 20, 50, 30, 25, 10}),               // Strv m/41
            Map.entry("tank_ottoman", new float[] {51, 28, 28, 51, 28, 28, 10}),        // Crusader III
            Map.entry("tank_south_american", new float[] {93, 38, 38, 89, 63, 63, 19}),       // M4A1(76)W, 51 mm at 56°
            // light tanks
            Map.entry("ltank_german", new float[] {35, 20, 15, 30, 15, 15, 10}),    // Pz II F
            Map.entry("ltank_russian", new float[] {35, 15, 10, 35, 25, 25, 10}),    // T-60
            Map.entry("ltank_french", new float[] {40, 40, 40, 40, 40, 40, 12}),              // R35, cast
            Map.entry("ltank_dutch", new float[] {34, 34, 22, 45, 40, 40, 12}),       // H39
            Map.entry("ltank_italian", new float[] {14, 9, 9, 0, 0, 0, 6}),             // L3/35, no turret
            Map.entry("ltank_british", new float[] {76, 25, 19, 63, 25, 25, 13}),      // M24, 25 mm at 60°
            Map.entry("ltank_ottoman", new float[] {16, 14, 10, 16, 14, 14, 6}),        // Tetrarch
            Map.entry("ltank_south_american", new float[] {60, 28, 25, 51, 32, 32, 13}),      // M5A1, 29 mm at 48°
            Map.entry("ltank_east_asian", new float[] {12, 12, 10, 12, 12, 12, 9}),           // Ha-Go
            Map.entry("ltank_swedish", new float[] {15, 15, 10, 15, 15, 15, 8}),               // Strv m/38
            // heavy tanks
            Map.entry("htank_german", new float[] {100, 80, 80, 120, 80, 80, 25}),  // Tiger I
            Map.entry("htank_russian", new float[] {75, 75, 70, 90, 75, 75, 30}),    // KV-1
            Map.entry("htank_french", new float[] {60, 55, 55, 56, 46, 46, 25}),              // B1 bis
            Map.entry("htank_italian", new float[] {60, 45, 40, 60, 45, 45, 15}),       // P26/40
            Map.entry("htank_british", new float[] {150, 76, 51, 115, 76, 76, 22}),    // M26, 102 mm at 46°
            Map.entry("htank_south_american", new float[] {150, 76, 51, 115, 76, 76, 22}),
            Map.entry("htank_ottoman", new float[] {152, 95, 50, 152, 95, 95, 20}),     // Churchill VII
            Map.entry("htank_dutch", new float[] {152, 95, 50, 152, 95, 95, 20}),
            Map.entry("htank_east_asian", new float[] {25, 25, 20, 33, 25, 25, 10}),          // Shinhoto Chi-Ha
            Map.entry("htank_swedish", new float[] {55, 30, 20, 55, 40, 40, 15}),              // Strv m/42
            // tank destroyers (casemates: no turret plates; open-topped ones no roof)
            Map.entry("td_german", new float[] {120, 40, 20, 0, 0, 0, 10}),         // Jagdpanzer IV, 80 mm at 50°
            Map.entry("td_russian", new float[] {70, 45, 45, 0, 0, 0, 20}),          // SU-85
            Map.entry("td_french", new float[] {40, 40, 30, 0, 0, 0, 15}),                    // SAu 40
            Map.entry("td_italian", new float[] {75, 25, 25, 0, 0, 0, 15}),             // Semovente 75/18, 50 + 25 mm
            Map.entry("td_british", new float[] {19, 13, 13, 25, 13, 13, 0}),          // M18, open turret
            Map.entry("td_south_american", new float[] {19, 13, 13, 25, 13, 13, 0}),
            Map.entry("td_ottoman", new float[] {60, 30, 17, 20, 10, 10, 0}),           // Archer, open
            Map.entry("td_dutch", new float[] {60, 30, 17, 20, 10, 10, 0}),
            Map.entry("td_east_asian", new float[] {25, 12, 12, 25, 12, 12, 0}),              // Ho-Ni I, shield
            Map.entry("td_swedish", new float[] {50, 20, 20, 0, 0, 0, 10}),                    // Pvkv m/43
            // self-propelled AA: lorries and half-tracks unarmoured, the tank-based ones lightly
            Map.entry("spaa_german", new float[] {8, 0, 0, 8, 0, 0, 0}),            // Sd.Kfz 10/4, gun shield
            Map.entry("spaa_british", new float[] {13, 6, 6, 6, 6, 6, 0}),             // M17
            Map.entry("spaa_south_american", new float[] {13, 6, 6, 6, 6, 6, 0}),
            Map.entry("spaa_ottoman", new float[] {33, 28, 28, 20, 10, 10, 0}),         // Crusader AA
            Map.entry("spaa_dutch", new float[] {33, 28, 28, 20, 10, 10, 0}),
            Map.entry("spaa_swedish", new float[] {24, 15, 15, 13, 13, 13, 0}),                // Lvkv fm/43, open turret
            Map.entry("apc_russian", new float[] {10, 8, 6, 10, 10, 10, 6}),         // BA-10
            Map.entry("apc_italian", new float[] {15, 9, 9, 18, 9, 9, 6}),              // AB 41
            Map.entry("apc_swedish", new float[] {18, 9, 9, 18, 9, 9, 6}),                     // Lynx
            Map.entry("apc_south_american", new float[] {19, 9, 9, 19, 19, 19, 6}),           // M8 Greyhound
            Map.entry("apc_dutch", new float[] {16, 12, 7, 16, 12, 12, 7}),           // Daimler
            Map.entry("apc_german", new float[] {14, 8, 8, 0, 0, 0, 0}),            // Sd.Kfz. 251
            Map.entry("apc_british", new float[] {13, 6, 6, 0, 0, 0, 0}),              // M9A1
            Map.entry("apc_east_asian", new float[] {8, 6, 6, 0, 0, 0, 0}),                   // Ho-Ha
            Map.entry("apc_french", new float[] {9, 9, 9, 0, 0, 0, 0}),                       // Renault UE
            Map.entry("apc_ottoman", new float[] {10, 7, 7, 0, 0, 0, 0}));              // Universal Carrier

    /**
     * a vehicle's main gun: armour-piercing penetration (mm at the muzzle), the harm a penetrating round does,
     * high-explosive penetration, the high-explosive burst (damage, radius) and the muzzle velocity (m/s)
     */
    public record Gun(String name, float ap, float apDamage, float he, float heDamage, float heRadius, float velocity) {}

    private static final Map<String, Gun> GUNS = Map.ofEntries(
            // field guns, 1850-1880 (tools/blender_period_artillery.py): solid shot, shell and case
            Map.entry("fgun_british", new Gun("Armstrong RBL 12-pdr", 45, 170, 7, 75, 4.5f, 380)),
            Map.entry("fgun_american", new Gun("12-pdr Napoleon", 40, 190, 6, 70, 4.5f, 440)),
            Map.entry("fgun_french", new Gun("Canon de 4 La Hitte", 35, 150, 6, 65, 4f, 330)),
            Map.entry("fgun_german", new Gun("Krupp 6 cm C/64", 50, 170, 7, 75, 4.5f, 400)),
            Map.entry("fgun_austrian", new Gun("4-Pfünder M1863", 35, 150, 6, 65, 4f, 330)),
            Map.entry("fgun_italian", new Gun("Cannone da 8 BR", 38, 160, 6, 70, 4f, 340)),
            Map.entry("fgun_spanish", new Gun("Cañón de 8 cm Rayado", 38, 160, 6, 70, 4f, 340)),
            Map.entry("fgun_russian", new Gun("4-pdr M1867", 42, 160, 7, 70, 4.5f, 380)),
            Map.entry("fgun_swedish", new Gun("6-pundig kanon m/1863", 45, 165, 7, 72, 4.5f, 390)),
            Map.entry("fgun_dutch", new Gun("Getrokken 8 cm", 38, 160, 6, 70, 4f, 340)),
            Map.entry("fgun_ottoman", new Gun("Krupp 8 cm", 50, 175, 7, 78, 4.5f, 410)),
            Map.entry("fgun_south_american", new Gun("Krupp 7.85 cm", 50, 175, 7, 78, 4.5f, 410)),
            Map.entry("fgun_japanese", new Gun("4-pdr mountain gun", 30, 130, 5, 55, 3.5f, 300)),
            Map.entry("fgun_chinese", new Gun("Bronze field gun", 35, 170, 5, 60, 4f, 400)),
            Map.entry("fgun_indian", new Gun("Armstrong RBL 9-pdr", 40, 150, 6, 65, 4f, 370)),
            // the coehorn mortar: a 24-pounder shell lobbed over the parapet
            Map.entry("mortar_british", new Gun("Coehorn mortar", 0, 0, 8, 85, 5, 150)),
            Map.entry("mortar_american", new Gun("Coehorn mortar", 0, 0, 8, 85, 5, 150)),
            Map.entry("mortar_french", new Gun("Coehorn mortar", 0, 0, 8, 85, 5, 150)),
            Map.entry("mortar_german", new Gun("Coehorn mortar", 0, 0, 8, 85, 5, 150)),
            Map.entry("mortar_austrian", new Gun("Coehorn mortar", 0, 0, 8, 85, 5, 150)),
            Map.entry("mortar_italian", new Gun("Coehorn mortar", 0, 0, 8, 85, 5, 150)),
            Map.entry("mortar_spanish", new Gun("Coehorn mortar", 0, 0, 8, 85, 5, 150)),
            Map.entry("mortar_russian", new Gun("Coehorn mortar", 0, 0, 8, 85, 5, 150)),
            Map.entry("mortar_swedish", new Gun("Coehorn mortar", 0, 0, 8, 85, 5, 150)),
            Map.entry("mortar_dutch", new Gun("Coehorn mortar", 0, 0, 8, 85, 5, 150)),
            Map.entry("mortar_ottoman", new Gun("Coehorn mortar", 0, 0, 8, 85, 5, 150)),
            Map.entry("mortar_south_american", new Gun("Coehorn mortar", 0, 0, 8, 85, 5, 150)),
            Map.entry("mortar_japanese", new Gun("Coehorn mortar", 0, 0, 8, 85, 5, 150)),
            Map.entry("mortar_chinese", new Gun("Coehorn mortar", 0, 0, 8, 85, 5, 150)),
            Map.entry("mortar_indian", new Gun("Coehorn mortar", 0, 0, 8, 85, 5, 150)),
            Map.entry("tank_german", new Gun("7.5 cm KwK 40", 106, 260, 9, 70, 4, 740)),
            // warships' main batteries (one design per class, war.navy)
            Map.entry("ship_clipper", new Gun("6-pounder signal guns", 30, 60, 4, 20, 2, 420)),
            Map.entry("ship_steam_clipper", new Gun("6-pounder signal guns", 30, 60, 4, 20, 2, 420)),
            Map.entry("ship_man_of_war", new Gun("32-pounder broadside", 90, 400, 14, 60, 6, 480)),
            Map.entry("ship_ironclad", new Gun("12-inch rifled muzzle-loaders", 300, 1400, 50, 400, 14, 450)),
            Map.entry("tank_british", new Gun("75 mm M3", 91, 250, 10, 75, 4, 620)),
            Map.entry("tank_russian", new Gun("76 mm F-34", 75, 250, 10, 75, 4, 650)),
            Map.entry("tank_french", new Gun("47 mm SA35", 50, 170, 5, 35, 2.5f, 660)),
            Map.entry("tank_dutch", new Gun("13.2 mm Hotchkiss", 20, 40, 0, 0, 0, 800)),
            Map.entry("tank_italian", new Gun("47/32", 55, 170, 5, 35, 2.5f, 630)),
            Map.entry("tank_east_asian", new Gun("57 mm Type 97", 30, 180, 8, 60, 3.5f, 350)),
            Map.entry("tank_swedish", new Gun("37 mm Bofors", 48, 140, 4, 25, 2, 760)),
            Map.entry("tank_ottoman", new Gun("QF 6-pounder", 100, 220, 6, 45, 3, 850)),
            Map.entry("tank_south_american", new Gun("76 mm M1", 116, 260, 10, 70, 4, 792)),
            Map.entry("ltank_german", new Gun("2 cm KwK 30", 25, 50, 3, 10, 1, 780)),
            Map.entry("ltank_russian", new Gun("20 mm TNSh", 30, 50, 3, 10, 1, 815)),
            Map.entry("ltank_french", new Gun("37 mm SA18", 22, 120, 4, 25, 2, 388)),
            Map.entry("ltank_dutch", new Gun("37 mm SA38", 38, 130, 4, 25, 2, 701)),
            Map.entry("ltank_british", new Gun("75 mm M6", 91, 250, 10, 75, 4, 619)),
            Map.entry("ltank_ottoman", new Gun("QF 2-pounder", 65, 150, 4, 20, 2, 790)),
            Map.entry("ltank_south_american", new Gun("37 mm M6", 60, 140, 4, 25, 2, 880)),
            Map.entry("ltank_east_asian", new Gun("37 mm Type 94", 35, 120, 4, 25, 2, 575)),
            Map.entry("ltank_swedish", new Gun("37 mm Bofors", 48, 140, 4, 25, 2, 760)),
            Map.entry("htank_german", new Gun("8,8 cm KwK 36", 160, 330, 12, 110, 5, 773)),
            Map.entry("htank_russian", new Gun("76 mm L-11", 66, 250, 10, 75, 4, 612)),
            Map.entry("htank_french", new Gun("47 mm SA35", 50, 170, 5, 35, 2.5f, 660)),
            Map.entry("htank_italian", new Gun("75/34", 70, 240, 10, 75, 4, 700)),
            Map.entry("htank_british", new Gun("90 mm M3", 165, 320, 12, 100, 5, 853)),
            Map.entry("htank_south_american", new Gun("90 mm M3", 165, 320, 12, 100, 5, 853)),
            Map.entry("htank_ottoman", new Gun("OQF 75 mm", 68, 240, 10, 75, 4, 620)),
            Map.entry("htank_dutch", new Gun("OQF 75 mm", 68, 240, 10, 75, 4, 620)),
            Map.entry("htank_east_asian", new Gun("47 mm Type 1", 65, 170, 5, 35, 2.5f, 810)),
            Map.entry("htank_swedish", new Gun("75 mm kan m/41", 60, 240, 10, 75, 4, 500)),
            Map.entry("td_german", new Gun("7,5 cm PaK 39", 106, 260, 9, 70, 4, 750)),
            Map.entry("td_russian", new Gun("85 mm D-5S", 120, 290, 11, 90, 4.5f, 792)),
            Map.entry("td_french", new Gun("75 mm SA35", 40, 240, 10, 80, 4.5f, 470)),
            Map.entry("td_italian", new Gun("75/18", 60, 240, 10, 80, 4, 430)),
            Map.entry("td_british", new Gun("76 mm M1", 116, 260, 10, 70, 4, 792)),
            Map.entry("td_south_american", new Gun("76 mm M1", 116, 260, 10, 70, 4, 792)),
            Map.entry("td_ottoman", new Gun("QF 17-pounder", 171, 300, 9, 70, 4, 884)),
            Map.entry("td_dutch", new Gun("QF 17-pounder", 171, 300, 9, 70, 4, 884)),
            Map.entry("td_east_asian", new Gun("75 mm Type 90", 85, 240, 10, 75, 4, 683)),
            Map.entry("td_swedish", new Gun("7,5 cm pvkan m/43", 110, 260, 9, 70, 4, 800)),
            Map.entry("spaa_german", new Gun("2 cm FlaK 30", 25, 50, 3, 10, 1, 900)),
            Map.entry("spaa_ottoman", new Gun("20 mm Oerlikon", 25, 50, 3, 10, 1, 830)),
            Map.entry("spaa_dutch", new Gun("20 mm Oerlikon", 25, 50, 3, 10, 1, 830)),
            Map.entry("spaa_italian", new Gun("20 mm Breda", 30, 60, 3, 12, 1.2f, 840)),
            Map.entry("spaa_east_asian", new Gun("20 mm Type 98", 30, 55, 3, 12, 1.2f, 830)),
            Map.entry("spaa_french", new Gun("25 mm Hotchkiss", 40, 70, 4, 15, 1.5f, 900)),
            Map.entry("spaa_swedish", new Gun("40 mm Bofors", 50, 80, 5, 25, 2, 850)),
            // towed guns
            Map.entry("atgun_german", new Gun("5 cm PaK 38", 90, 200, 6, 40, 3, 835)),
            Map.entry("atgun_russian", new Gun("45 mm 53-K", 60, 150, 5, 30, 2.5f, 760)),
            Map.entry("atgun_french", new Gun("47 mm SA37", 70, 170, 5, 35, 2.5f, 855)),
            Map.entry("atgun_dutch", new Gun("QF 17-pounder", 171, 300, 9, 70, 4, 884)),
            Map.entry("atgun_ottoman", new Gun("QF 17-pounder", 171, 300, 9, 70, 4, 884)),
            Map.entry("atgun_italian", new Gun("47/32", 55, 170, 5, 35, 2.5f, 630)),
            Map.entry("atgun_british", new Gun("37 mm M3", 60, 140, 4, 25, 2, 884)),
            Map.entry("atgun_south_american", new Gun("37 mm M3", 60, 140, 4, 25, 2, 884)),
            Map.entry("atgun_east_asian", new Gun("47 mm Type 1", 65, 170, 5, 35, 2.5f, 830)),
            Map.entry("atgun_swedish", new Gun("37 mm pvkan m/34", 48, 140, 4, 25, 2, 760)),
            Map.entry("aagun_german", new Gun("8,8 cm Flak 36", 150, 320, 12, 110, 5, 820)),
            Map.entry("haa_ottoman", new Gun("QF 3.7-inch AA", 150, 330, 13, 115, 5, 792)),
            Map.entry("haa_russian", new Gun("85 mm 52-K", 140, 310, 11, 100, 5, 800)),
            Map.entry("haa_italian", new Gun("90/53", 150, 330, 12, 110, 5, 830)),
            Map.entry("haa_east_asian", new Gun("75 mm Type 88", 110, 260, 9, 80, 4, 720)),
            Map.entry("aagun_russian", new Gun("37 mm 61-K", 45, 80, 5, 22, 2, 880)),
            Map.entry("aagun_french", new Gun("40 mm Bofors", 50, 80, 5, 25, 2, 850)),
            Map.entry("aagun_dutch", new Gun("40 mm Bofors", 50, 80, 5, 25, 2, 850)),
            Map.entry("aagun_ottoman", new Gun("40 mm Bofors", 50, 80, 5, 25, 2, 850)),
            Map.entry("aagun_british", new Gun("40 mm M1", 50, 80, 5, 25, 2, 850)),
            Map.entry("aagun_south_american", new Gun("40 mm M1", 50, 80, 5, 25, 2, 850)),
            Map.entry("aagun_swedish", new Gun("40 mm lvakan m/36", 50, 80, 5, 25, 2, 850)),
            Map.entry("aagun_italian", new Gun("20 mm Breda", 30, 60, 3, 12, 1.2f, 840)),
            Map.entry("aagun_east_asian", new Gun("20 mm Type 98", 30, 55, 3, 12, 1.2f, 830)),
            // mortars: high-explosive bombs, slow
            Map.entry("apc_russian", new Gun("45 mm 20-K", 60, 150, 5, 30, 2.5f, 760)),
            Map.entry("apc_italian", new Gun("20 mm Breda", 30, 60, 3, 12, 1.2f, 840)),
            Map.entry("apc_swedish", new Gun("20 mm Bofors", 30, 60, 3, 12, 1.2f, 830)),
            Map.entry("apc_south_american", new Gun("37 mm M6", 60, 140, 4, 25, 2, 880)),
            Map.entry("apc_dutch", new Gun("QF 2-pounder", 65, 150, 4, 20, 2, 790)));

    private static final Gun MG_BULLET = new Gun("machine gun", 9, 7, 0, 0, 0, 800);
    private static final Gun HEAVY_MG = new Gun(".50 calibre", 20, 10, 0, 0, 0, 880);

    public static float[] plates(String model) { return PLATES.getOrDefault(model, new float[7]); }

    public static Gun gun(String model) { return GUNS.getOrDefault(model, new Gun("light gun", 30, 60, 3, 12, 1.2f, 800)); }

    /** the machine guns: the Americans' .50s go through light armour, rifle-calibre guns don't */
    public static Gun bullet(String model) { return model.endsWith("british") || model.endsWith("south_american") ? HEAVY_MG : MG_BULLET; }

    public enum Module {
        ENGINE("engine"), TRACKS("tracks"), TURRET("turret drive"), GUN("gun breech"), AMMO("ammunition"), FUEL("fuel tank");

        public final String label;

        Module(String label) { this.label = label; }

        public int bit() { return 1 << ordinal(); }
    }

    public enum Outcome { RICOCHET, NO_PENETRATION, PENETRATION, HIT }

    /** what a round did: the outcome, the harm to apply, the module knocked out (or null), the plate it met */
    public record Result(Outcome outcome, float damage, Module module, String plate) {}

    /**
     * a round strikes vehicle t at world point hit travelling along dir: penetration mm (already for range) and
     * the harm it does if it gets through; he = an exploding round (no glancing, small penetration)
     */
    public static Result strike(VehicleEntity t, Vec3 hit, Vec3 dir, float pen, float damage, boolean he, java.util.Random rnd) {
        String model = t.model();
        float[] p = plates(model);
        double[] f = t.forward();
        // into the vehicle's frame: x to the bow, y up, z to the right
        Vec3 rel = hit.subtract(t.position());
        double lx = rel.x * f[0] + rel.z * f[1], lz = -rel.x * f[1] + rel.z * f[0], ly = rel.y;
        double dx = dir.x * f[0] + dir.z * f[1], dz = -dir.x * f[1] + dir.z * f[0], dy = dir.y;
        VehicleSizes.Size size = t.size();
        float[] g = VehicleSizes.gun(model);
        boolean turret = g != null && p[3] > 0 && ly > g[3] - 0.5 && Math.hypot(lx - g[0], lz - g[1]) < 1.4;
        if (turret) {                                              // the turret's own frame
            double a = Math.toRadians(t.turret());
            double c = Math.cos(a), s = Math.sin(a);
            double tx = lx - g[0], tz = lz - g[1];
            lx = tx * c + tz * s;
            lz = -tx * s + tz * c;
            double ndx = dx * c + dz * s, ndz = -dx * s + dz * c;
            dx = ndx;
            dz = ndz;
        }
        double front = -dx, rear = dx, side = Math.abs(dz), top = -dy;
        String plate;
        double thick, cos;
        if (top > front && top > rear && top > side) {
            plate = "roof"; thick = p[6]; cos = top;
        } else if (front >= rear && front >= side) {
            plate = turret ? "turret front" : "front"; thick = turret ? p[3] : p[0]; cos = front;
        } else if (rear >= side) {
            plate = turret ? "turret rear" : "rear"; thick = turret ? p[5] : p[2]; cos = rear;
        } else {
            plate = turret ? "turret side" : "side"; thick = turret ? p[4] : p[1]; cos = side;
        }
        float length = size.length();
        // the running gear is outside the armour: any heavy hit low on the side breaks a track
        boolean tracked = VehicleSizes.tracked(model) || TrainModelsInfo.tracked(model);
        boolean gear = tracked && !turret && ly < 1.0 && Math.abs(lz) > Math.min(size.width(), 3.2f) / 2 - 0.55 && plate.equals("side");
        if (thick <= 0) return new Result(Outcome.HIT, damage, null, plate);
        cos = Math.max(0.05, cos);
        double los = thick / cos;
        if (!he && cos < 0.34 && rnd.nextFloat() < 0.85)
            return new Result(Outcome.RICOCHET, 0, gear && damage > 30 ? Module.TRACKS : null, plate);
        if (pen < los) {
            Module m = gear && (he || damage > 30) ? Module.TRACKS : null;
            return new Result(Outcome.NO_PENETRATION, he ? damage * 0.08f : 0, m, plate);
        }
        // through: what lies behind the plate
        Module m;
        float r = rnd.nextFloat();
        if (turret) m = r < 0.4f ? Module.GUN : r < 0.75f ? Module.TURRET : r < 0.9f ? Module.AMMO : null;
        else if (lx < -length * 0.18) m = r < 0.6f ? Module.ENGINE : r < 0.85f ? Module.FUEL : null;     // the engine bay
        else if (gear) m = Module.TRACKS;
        else m = r < 0.3f ? Module.ENGINE : r < 0.42f ? Module.AMMO : r < 0.55f ? Module.FUEL : null;     // fighting compartment
        return new Result(Outcome.PENETRATION, damage, m, plate);
    }

    /** penetration falls off with range: a tenth or so per 500 m for full-calibre shot */
    public static float atRange(float pen, double metres) { return (float) (pen * Math.max(0.55, 1 - metres / 4500)); }

    private Armour() {}

    /** model facts the server keeps without the client's model files */
    static final class TrainModelsInfo {
        static boolean tracked(String model) {
            return model.equals("apc_british") || model.equals("apc_german") || model.equals("apc_east_asian")
                    || model.equals("apc_french") || model.equals("apc_ottoman");
        }
    }
}
