package dev.octocraft.war.navy;

/**
 * The ship classes of 1850-1880 and their numbers in the fleet model: speed (blocks a tick), surface attack (the
 * broadside or the turret guns), torpedo (the spar torpedo, unused), anti-submarine and anti-air (none in the period),
 * hit points, armour and piercing, visibility (how easily it is seen and hit), detection (how far it sees), air (none),
 * divisions it carries, and the iron a 5 % repair costs. One table to balance.
 *
 * <ul>
 *   <li>clipper: the sailing transport for cargo, troops, colonists and supply; needs no coal</li>
 *   <li>steam clipper: the same with an auxiliary screw engine: faster, burns coal</li>
 *   <li>man-of-war: the wooden sailing warship (a ship of the line or frigate), a broadside of smoothbores</li>
 *   <li>ironclad: the armoured steam warship with heavy rifled guns in turrets; very expensive</li>
 * </ul>
 */
public enum ShipClass {
    CLIPPER("clipper", "ship_clipper", 0.6, 0.5, 0, 0, 0, 90, 0, 1, 8, 6, 0, 2, 2),
    STEAM_CLIPPER("steam_clipper", "ship_steam_clipper", 0.8, 1, 0, 0, 0, 110, 0, 2, 9, 6, 0, 2, 3),
    MAN_OF_WAR("man_of_war", "ship_man_of_war", 0.55, 16, 0, 0, 0, 260, 4, 10, 12, 7, 0, 0, 6),
    IRONCLAD("ironclad", "ship_ironclad", 0.7, 30, 0, 0, 0, 420, 28, 40, 10, 5, 0, 0, 14);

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

    /** a saved class name, the 20th-century ones mapped onto their nearest period ship */
    public static ShipClass legacy(String name) {
        return switch (name) {
            case "BATTLESHIP", "CRUISER" -> IRONCLAD;
            case "DESTROYER", "SUBMARINE", "CARRIER" -> MAN_OF_WAR;
            case "LANDING" -> STEAM_CLIPPER;
            default -> valueOf(name);
        };
    }

    public static ShipClass byItem(String item) {
        for (ShipClass c : values()) if (c.item.equals(item) || c.name().equalsIgnoreCase(item)) return c;
        return null;
    }

    /** coal its bunkers hold (sailing ships: none, they need only wind) */
    public int bunker() {
        return switch (this) {
            case CLIPPER, MAN_OF_WAR -> 0;
            case STEAM_CLIPPER -> 300;
            case IRONCLAD -> 900;
        };
    }

    /** coal burned per 1000 blocks steamed */
    public double burn() {
        return switch (this) {
            case CLIPPER, MAN_OF_WAR -> 0;
            case STEAM_CLIPPER -> 18;
            case IRONCLAD -> 60;
        };
    }

    /** a sailing ship: no bunkers, never dead in the water for want of coal */
    public boolean sail() { return bunker() == 0; }

    /** coal it carries in its holds for the rest of the fleet (coaling at sea): the transports' */
    public int spareCoal() { return this == CLIPPER || this == STEAM_CLIPPER ? 800 : 0; }

    public boolean capital() { return this == IRONCLAD || this == MAN_OF_WAR; }
}
