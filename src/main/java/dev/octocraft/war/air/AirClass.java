package dev.octocraft.war.air;

import dev.octocraft.vehicle.VehicleSizes;

/**
 * The aeroplanes of 1909 to 1918: what each kind is good for. Speeds in blocks a second, range in blocks out from the airfield.
 */
public enum AirClass {
    /** a steady two-seater: it finds the enemy, and drops a few hand bombs (aeroplane, 1909) */
    RECON("aeroplane", "recon_air", "recon", 14, 1300, 1, 4, 3, 1.2, 0, 12, 1, 0),
    /** a fast single-seater with guns through its propeller (fighter, 1915) */
    FIGHTER("fighter_plane", "fighter", "fighter", 20, 900, 8, 4, 9, 2, 0, 3, 1, 0),
    /** two engines, three men and a load of bombs (bomber, 1917) */
    BOMBER("bomber_plane", "bomber", "bomber", 13, 2200, 1, 9, 1, 2, 5, 3, 3, 1);

    public final String item, symbol, model;
    public final double speed, range, airAttack, airDefence, agility, ground, strategic, detection;
    /** petrol and bombs a machine takes for one sortie */
    public final int fuel, bombs;

    AirClass(String item, String symbol, String model, double speed, double range, double airAttack, double airDefence, double agility, double ground,
             double strategic, double detection, int fuel, int bombs) {
        this.item = item; this.symbol = symbol; this.model = model; this.speed = speed; this.range = range; this.airAttack = airAttack;
        this.airDefence = airDefence; this.agility = agility; this.ground = ground; this.strategic = strategic; this.detection = detection;
        this.fuel = fuel; this.bombs = bombs;
    }

    public String title() { return switch (this) { case RECON -> "scout aeroplane"; case FIGHTER -> "fighter"; case BOMBER -> "bomber"; }; }

    /** the machine an air service of this culture flew */
    public String model(String culture) {
        String own = model + "_" + culture;
        if (VehicleSizes.has(own)) return own;
        return model + "_" + switch (culture) {
            case "german", "austrian", "ottoman", "central_european" -> "german";
            case "french", "italian", "spanish", "south_american" -> this == FIGHTER ? "french" : "british";
            default -> "british";
        };
    }
}
