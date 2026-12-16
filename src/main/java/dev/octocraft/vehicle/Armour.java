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
            // 1914-1918: boiler plate that stops rifle bullets and shell splinters, not a field gun
            Map.entry("armcar_british", new float[] {9, 8, 8, 9, 8, 8, 5}),
            Map.entry("armcar_german", new float[] {9, 7, 7, 9, 7, 7, 5}),
            Map.entry("armcar_french", new float[] {7, 6, 6, 7, 6, 6, 1}),
            Map.entry("tank_british", new float[] {14, 12, 10, 14, 12, 12, 8}),
            Map.entry("tank_german", new float[] {30, 18, 20, 18, 18, 18, 8}),
            Map.entry("tank_french", new float[] {17, 17, 12, 17, 17, 17, 6}),
            Map.entry("ltank_british", new float[] {14, 13, 10, 14, 13, 13, 7}),
            Map.entry("ltank_french", new float[] {18, 16, 16, 18, 18, 18, 8}),
            // warships: belt (the "hull side"), bow and stern ends, turret faces, deck
            // 1850-1880: oak sides (as plate, roughly), the ironclad's wrought-iron belt on teak backing
            Map.entry("ship_ironclad", new float[] {200, 300, 150, 300, 250, 250, 50}),
            Map.entry("ship_man_of_war", new float[] {40, 60, 30, 40, 40, 40, 15}),
            Map.entry("ship_clipper", new float[] {15, 20, 15, 10, 10, 10, 8}),
            Map.entry("ship_steam_clipper", new float[] {15, 20, 15, 10, 10, 10, 8}),
            Map.entry("ship_frigate", new float[] {15, 20, 15, 10, 10, 10, 8}),
            Map.entry("ship_steam_corvette", new float[] {15, 20, 15, 10, 10, 10, 8}),
            Map.entry("ship_steel_steamer", new float[] {12, 12, 12, 8, 8, 8, 6}),
            Map.entry("ship_troopship", new float[] {14, 14, 14, 8, 8, 8, 6}),
            Map.entry("ship_torpedo_cruiser", new float[] {20, 15, 15, 12, 10, 10, 25}),
            Map.entry("ship_destroyer", new float[] {10, 10, 10, 8, 8, 8, 6}),
            Map.entry("ship_submarine", new float[] {12, 12, 12, 8, 8, 8, 8}),
            Map.entry("ship_battleship", new float[] {230, 230, 200, 250, 200, 200, 70}),
            Map.entry("ship_dreadnought", new float[] {280, 280, 200, 280, 240, 240, 80}),
            // the monitor: 5-inch side armour on a low raft, the turret 8 inches of laminated plate
            Map.entry("ship_monitor", new float[] {130, 130, 100, 280, 280, 280, 25}));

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
            // 1897-1916 (tools/ww1_land.py)
            Map.entry("qfgun_british", new Gun("QF 18-pounder", 70, 220, 10, 100, 5.5f, 500)),
            Map.entry("qfgun_french", new Gun("Canon de 75 mle 1897", 75, 210, 10, 95, 5.5f, 530)),
            Map.entry("qfgun_german", new Gun("7.7 cm FK 16", 72, 215, 10, 95, 5.5f, 540)),
            Map.entry("hhow_german", new Gun("15 cm sFH 13", 90, 380, 24, 190, 8.5f, 380)),
            Map.entry("siege_german", new Gun("42 cm M-Gerät", 160, 900, 70, 420, 13f, 330)),
            Map.entry("siege_british", new Gun("BL 9.2-inch howitzer", 130, 640, 45, 300, 11f, 360)),
            Map.entry("lrgun_german", new Gun("15 cm Schnelladekanone", 120, 420, 26, 210, 9f, 620)),
            Map.entry("lrgun_french", new Gun("155 mm GPF", 120, 430, 26, 215, 9f, 610)),
            Map.entry("fturret_british", new Gun("15 cm cupola gun", 90, 380, 20, 160, 7.5f, 420)),
            Map.entry("aagun_british", new Gun("QF 13-pounder", 60, 180, 8, 80, 5f, 520)),
            Map.entry("aagun_german", new Gun("7.7 cm L/35 Flak", 60, 180, 8, 80, 5f, 520)),
            Map.entry("tank_british", new Gun("6-pounder Hotchkiss", 45, 150, 6, 55, 4f, 410)),
            Map.entry("tank_german", new Gun("5.7 cm Maxim-Nordenfelt", 45, 150, 6, 55, 4f, 400)),
            Map.entry("tank_french", new Gun("75 mm Blockhaus Schneider", 35, 190, 9, 80, 4.5f, 220)),
            Map.entry("ltank_french", new Gun("37 mm Puteaux", 25, 80, 4, 30, 2.5f, 365)),
            // warships' main batteries (one design per class, war.navy)
            Map.entry("ship_clipper", new Gun("6-pounder signal guns", 30, 60, 4, 20, 2, 420)),
            Map.entry("ship_steam_clipper", new Gun("6-pounder signal guns", 30, 60, 4, 20, 2, 420)),
            Map.entry("ship_man_of_war", new Gun("32-pounder broadside", 90, 400, 14, 60, 6, 480)),
            Map.entry("ship_ironclad", new Gun("12-inch rifled muzzle-loaders", 300, 1400, 50, 400, 14, 450)),
            Map.entry("ship_frigate", new Gun("8-inch shell guns and 32-pounders", 80, 330, 14, 70, 6, 480)),
            Map.entry("ship_steam_corvette", new Gun("7-inch Armstrong pivot gun", 110, 420, 16, 90, 7, 400)),
            Map.entry("ship_steel_steamer", new Gun("6-pounder", 40, 80, 5, 30, 3, 500)),
            Map.entry("ship_troopship", new Gun("4.7-inch gun", 90, 260, 12, 90, 6, 650)),
            Map.entry("ship_torpedo_cruiser", new Gun("4.7-inch quick-firer", 90, 260, 12, 90, 6, 650)),
            Map.entry("ship_destroyer", new Gun("4-inch quick-firer", 80, 230, 11, 80, 6, 700)),
            Map.entry("ship_submarine", new Gun("8.8 cm deck gun", 75, 210, 10, 75, 5, 650)),
            Map.entry("ship_battleship", new Gun("12-inch breech-loaders", 420, 2200, 70, 560, 16, 730)),
            Map.entry("ship_dreadnought", new Gun("12-inch Mark X", 480, 2600, 80, 640, 17, 830)),
            Map.entry("ship_monitor", new Gun("11-inch Dahlgren smoothbores", 220, 1100, 40, 330, 12, 400)));


    public static float[] plates(String model) { return PLATES.getOrDefault(model, new float[7]); }

    public static Gun gun(String model) { return GUNS.getOrDefault(model, new Gun("light gun", 30, 60, 3, 12, 1.2f, 800)); }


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
        boolean gear = false;                                      // no tracked running gear in 1850-1880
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
}
