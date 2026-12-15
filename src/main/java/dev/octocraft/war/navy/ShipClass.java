package dev.octocraft.war.navy;

/**
 * The ship classes of 1850-1880 and their numbers in the fleet model: speed (blocks a tick), surface attack (the
 * broadside or the turret guns), hit points, armour and piercing, visibility (how easily it is seen and hit),
 * detection (how far it sees), divisions it carries, and what a 5 % repair costs (steel for
 * armoured ships, timber for wooden ones). One table to balance.
 *
 * <ul>
 *   <li>clipper: the sailing transport for cargo, troops, colonists and supply; needs no coal</li>
 *   <li>steam clipper: the same with an auxiliary screw engine: faster, burns coal</li>
 *   <li>man-of-war: the wooden sailing warship (a ship of the line or frigate), a broadside of smoothbores</li>
 *   <li>ironclad: the armoured steam warship with heavy rifled guns in turrets; very expensive</li>
 *   <li>frigate: the light wooden warship, no armour at all: a steam frigate with full sail and one covered gun deck (30-50 guns): fast,
 *   long-legged (she sails when her coal is gone), lightly built of wood; cheap and quick to build. For raiding
 *   commerce, scouting, blockade and escort</li>
 *   <li>monitor: the light armoured warship, the low-freeboard turret ship of 1862 (USS Monitor): one revolving turret with two heavy smoothbores
 *   behind thick iron, barely a foot of hull above the water. Hard to hit and hard to hurt, but slow and coastal: far
 *   from land she makes half speed, burns twice the coal and shoots badly in the swell. A fraction of an ironclad's
 *   cost; strong in harbours, rivers and shore bombardment</li>
 * </ul>
 */
public enum ShipClass {
    CLIPPER("clipper", "ship_clipper", 0.6, 0.5, 90, 0, 1, 8, 6, 2, 2),
    STEAM_CLIPPER("steam_clipper", "ship_steam_clipper", 0.8, 1, 110, 0, 2, 9, 6, 2, 3),
    MAN_OF_WAR("man_of_war", "ship_man_of_war", 0.55, 16, 260, 4, 10, 12, 7, 0, 6),
    IRONCLAD("ironclad", "ship_ironclad", 0.7, 30, 420, 28, 40, 10, 5, 0, 14),
    FRIGATE("frigate", "ship_frigate", 0.8, 9, 150, 0, 9, 9, 10, 0, 3),
    MONITOR("monitor", "ship_monitor", 0.4, 20, 210, 26, 36, 4, 4, 0, 8);

    public final String item, model;
    public final double speed, surface, hp, armour, piercing, visibility, detection;
    public final int carries, repairSteel;

    ShipClass(String item, String model, double speed, double surface, double hp, double armour,
              double piercing, double visibility, double detection, int carries, int repairSteel) {
        this.item = item;
        this.model = model;
        this.speed = speed;
        this.surface = surface;
        this.hp = hp;
        this.armour = armour;
        this.piercing = piercing;
        this.visibility = visibility;
        this.detection = detection;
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

    /** coal its bunkers hold (sailing ships: none) */
    public int bunker() {
        return switch (this) {
            case CLIPPER, MAN_OF_WAR -> 0;
            case STEAM_CLIPPER -> 300;
            case IRONCLAD -> 900;
            case FRIGATE -> 250;
            case MONITOR -> 150;
        };
    }

    /** coal burned per 1000 blocks steamed */
    public double burn() {
        return switch (this) {
            case CLIPPER, MAN_OF_WAR -> 0;
            case STEAM_CLIPPER -> 18;
            case IRONCLAD -> 60;
            case FRIGATE -> 14;
            case MONITOR -> 28;
        };
    }

    /** a sailing ship: no bunkers, never dead in the water for want of coal */
    public boolean sail() { return bunker() == 0; }

    /** coal it carries in its holds for the rest of the fleet (coaling at sea): the transports' */
    public int spareCoal() { return this == CLIPPER || this == STEAM_CLIPPER ? 800 : 0; }

    /** built of iron or plated with it; the rest are timber */
    public boolean armoured() { return armour >= 10; }

    /** one line for the item's tooltip and the navy screens: what kind of ship she is */
    public String kind() {
        return switch (this) {
            case CLIPPER, STEAM_CLIPPER -> "Wooden transport, no armour";
            case FRIGATE -> "Light wooden warship, no armour";
            case MAN_OF_WAR -> "Heavy wooden warship";
            case MONITOR -> "Light armoured warship, coastal";
            case IRONCLAD -> "Heavy armoured warship";
        };
    }

    public boolean capital() { return this == IRONCLAD || this == MAN_OF_WAR; }

    /** a ship with masts and sails as well as an engine: when her coal is gone she sails on at {@link #sailSpeed} */
    public boolean rigged() { return sail() || this == FRIGATE; }

    /** her speed under sail alone (a sailing ship: her speed) */
    public double sailSpeed() { return sail() ? speed : this == FRIGATE ? 0.6 : 0; }

    /** a coastal ship (the monitor): far from land she makes {@link #OPEN_SEA_SPEED} speed, burns more and shoots worse */
    public boolean coastal() { return this == MONITOR; }

    /** a coastal ship far out at sea: her speed, coal and gunnery multiplied by these */
    public static double OPEN_SEA_SPEED = 0.5, OPEN_SEA_BURN = 2, OPEN_SEA_FIRE = 0.6;
    /** a coastal ship inshore: her gunnery multiplied by this (a steady platform in calm water) */
    public static double INSHORE_FIRE = 1.2;

    /** how much she counts in a blockade, by her hit points: a fast frigate catches blockade runners, so counts more */
    public double blockadeWeight() { return this == FRIGATE ? 1.4 : 1; }

    /** her guns' weight when shelling the shore: the monitor's heavy smoothbores at close range count half again */
    public double bombardWeight() { return this == MONITOR ? 1.5 : 1; }

    /** her raiding power against merchant ships: the frigate is built to run them down */
    public double raidWeight() { return this == FRIGATE ? 1.6 : 1; }

    /** the display name: "man-of-war", "steam clipper" */
    public String title() { return this == MAN_OF_WAR ? "man-of-war" : item.replace('_', ' '); }
}
