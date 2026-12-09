package dev.octocraft.war.navy;

/**
 * The warship classes and their numbers in the fleet model (HOI-style): speed (blocks a tick), surface attack, torpedo
 * attack, anti-submarine attack, anti-air, hit points, armour and piercing, visibility (how easily it is seen and
 * hit), detection (how far it sees, and whether it finds submarines), air (a carrier's strike), divisions it carries,
 * and the steel a 5 % repair costs. One table to balance.
 */
public enum ShipClass {
    SUBMARINE("submarine", "ship_submarine", 0.55, 2, 14, 0, 0.5, 40, 1, 4, 2, 2, 0, 0, 1),
    DESTROYER("destroyer", "ship_destroyer", 0.95, 6, 8, 10, 4, 70, 2, 8, 6, 9, 0, 0, 2),
    CRUISER("cruiser", "ship_cruiser", 0.8, 14, 3, 2, 8, 200, 9, 16, 10, 4, 0, 0, 5),
    BATTLESHIP("battleship", "ship_battleship", 0.7, 42, 0, 0, 12, 520, 32, 44, 16, 3, 0, 0, 14),
    CARRIER("carrier", "ship_carrier", 0.75, 2, 0, 5, 10, 320, 6, 6, 14, 8, 32, 0, 10),
    LANDING("landing_ship", "ship_landing", 0.5, 0.5, 0, 0, 2, 90, 2, 2, 8, 1, 0, 2, 2);

    public final String item, model;
    public final double speed, surface, torpedo, asw, aa, hp, armour, piercing, visibility, detection, air;
    public final int carries, repairSteel;

    ShipClass(String item, String model, double speed, double surface, double torpedo, double asw, double aa, double hp, double armour,
              double piercing, double visibility, double detection, double air, int carries, int repairSteel) {
        this.item = item;
        this.model = model;
        this.speed = speed;
        this.surface = surface;
        this.torpedo = torpedo;
        this.asw = asw;
        this.aa = aa;
        this.hp = hp;
        this.armour = armour;
        this.piercing = piercing;
        this.visibility = visibility;
        this.detection = detection;
        this.air = air;
        this.carries = carries;
        this.repairSteel = repairSteel;
    }

    public static ShipClass byItem(String item) {
        for (ShipClass c : values()) if (c.item.equals(item) || c.name().equalsIgnoreCase(item)) return c;
        return null;
    }

    /** coal its bunkers hold */
    public int bunker() {
        return switch (this) {
            case SUBMARINE -> 200;
            case DESTROYER -> 300;
            case CRUISER -> 600;
            case BATTLESHIP -> 1200;
            case CARRIER -> 1000;
            case LANDING -> 250;
        };
    }

    /** coal burned per 1000 blocks steamed */
    public double burn() {
        return switch (this) {
            case SUBMARINE -> 12;
            case DESTROYER -> 30;
            case CRUISER -> 40;
            case BATTLESHIP -> 80;
            case CARRIER -> 70;
            case LANDING -> 20;
        };
    }

    /** coal it carries in its holds for the rest of the fleet (coaling at sea) */
    public int spareCoal() { return this == LANDING ? 1500 : 0; }

    public boolean capital() { return this == BATTLESHIP || this == CRUISER || this == CARRIER; }
}
