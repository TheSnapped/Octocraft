package dev.octocraft.war.air;

/**
 * The aircraft types of an air wing and their numbers (HOI-style): cruise speed (blocks a second), range (blocks
 * from its airfield to the mission area), air attack and air defence (dogfights), agility, ground attack (close air
 * support), naval attack, strategic bombing, detection (recon), and what a sortie of one plane costs in fuel and
 * bombs from its airfield's stock. One table to balance.
 */
public enum AirClass {
    FIGHTER("fighter", "fighter", 40, 1400, 10, 6, 10, 0.5, 0.2, 0, 2, 1, 0),
    CAS("attack_aircraft", "cas", 30, 900, 3, 6, 5, 6, 3, 0.5, 2, 1, 1),
    BOMBER("bomber", "bomber", 28, 2400, 1, 12, 2, 2, 2.5, 6, 2, 3, 2),
    RECON("recon_aircraft", "recon_air", 38, 2000, 0, 4, 8, 0, 0, 0, 10, 1, 0),
    /** carries airborne divisions to a drop zone (AirWar.airdrop); slow, and easy prey for fighters */
    TRANSPORT("transport_aircraft", "transport_air", 30, 1800, 0, 5, 2, 0, 0, 0, 1, 2, 0);

    public final String item, symbol;
    public final double speed, range, airAttack, airDefence, agility, ground, naval, strategic, detection;
    public final int fuel, bombs;

    AirClass(String item, String symbol, double speed, double range, double airAttack, double airDefence, double agility, double ground,
             double naval, double strategic, double detection, int fuel, int bombs) {
        this.item = item;
        this.symbol = symbol;
        this.speed = speed;
        this.range = range;
        this.airAttack = airAttack;
        this.airDefence = airDefence;
        this.agility = agility;
        this.ground = ground;
        this.naval = naval;
        this.strategic = strategic;
        this.detection = detection;
        this.fuel = fuel;
        this.bombs = bombs;
    }

    public static AirClass byItem(String s) {
        for (AirClass c : values()) if (c.item.equals(s) || c.name().equalsIgnoreCase(s)) return c;
        return null;
    }

    public String title() {
        return switch (this) { case FIGHTER -> "fighter"; case CAS -> "attack aircraft"; case BOMBER -> "bomber"; case RECON -> "recon aircraft"; case TRANSPORT -> "transport"; };
    }
}
