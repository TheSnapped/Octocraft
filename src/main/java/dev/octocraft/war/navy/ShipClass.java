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
    MONITOR("monitor", "ship_monitor", 0.4, 20, 210, 26, 36, 4, 4, 0, 8),
    // the tech tree's later ships (docs/TECH_TREE.md): a transport, a light and a heavy ship to each tier, and the submarine
    STEAM_CORVETTE("steam_corvette", "ship_steam_corvette", 0.9, 12, 170, 0, 14, 8, 10, 0, 3),
    STEEL_STEAMER("steel_steamer", "ship_steel_steamer", 0.95, 1.5, 200, 4, 4, 10, 8, 4, 5),
    TORPEDO_CRUISER("torpedo_cruiser", "ship_torpedo_cruiser", 1.15, 10, 190, 6, 18, 7, 12, 0, 6),
    BATTLESHIP("battleship", "ship_battleship", 0.95, 48, 640, 48, 75, 12, 10, 0, 20),
    SUBMARINE("submarine", "ship_submarine", 0.7, 2, 60, 0, 8, 1, 6, 0, 3),
    DREADNOUGHT("dreadnought", "ship_dreadnought", 1.2, 90, 900, 66, 110, 14, 12, 0, 30),
    DESTROYER("destroyer", "ship_destroyer", 1.6, 8, 150, 2, 14, 5, 12, 0, 5),
    TROOPSHIP("troopship", "ship_troopship", 1.1, 2, 340, 3, 4, 14, 10, 6, 8);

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
            case "CRUISER" -> IRONCLAD;
            case "CARRIER" -> MAN_OF_WAR;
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
            case FRIGATE, STEAM_CORVETTE -> 250;
            case MONITOR -> 150;
            case STEEL_STEAMER -> 600;
            case TORPEDO_CRUISER -> 400;
            case BATTLESHIP -> 1100;
            case SUBMARINE -> 120;
            case DREADNOUGHT -> 1800;
            case DESTROYER -> 420;
            case TROOPSHIP -> 1500;
        };
    }

    /** coal burned per 1000 blocks steamed */
    public double burn() {
        return switch (this) {
            case CLIPPER, MAN_OF_WAR -> 0;
            case STEAM_CLIPPER -> 18;
            case IRONCLAD -> 60;
            case FRIGATE, STEAM_CORVETTE -> 14;
            case MONITOR -> 28;
            case STEEL_STEAMER -> 22;
            case TORPEDO_CRUISER -> 30;
            case BATTLESHIP -> 70;
            case SUBMARINE -> 8;
            case DREADNOUGHT -> 85;
            case DESTROYER -> 34;
            case TROOPSHIP -> 45;
        };
    }

    /** the type a dockyard can rebuild her as: the next of her own kind (null: none) */
    public ShipClass next() {
        return switch (this) {
            case CLIPPER -> STEAM_CLIPPER;
            case STEAM_CLIPPER -> STEEL_STEAMER;
            case STEEL_STEAMER -> TROOPSHIP;
            case FRIGATE -> STEAM_CORVETTE;
            case STEAM_CORVETTE -> TORPEDO_CRUISER;
            case TORPEDO_CRUISER -> DESTROYER;
            case MAN_OF_WAR -> IRONCLAD;
            case IRONCLAD -> BATTLESHIP;
            case BATTLESHIP -> DREADNOUGHT;
            default -> null;
        };
    }

    /** the share of the new ship's cost her old hull saves: less each time */
    public double refitSaves() {
        return switch (this) {
            case CLIPPER, FRIGATE, MAN_OF_WAR -> 0.5;
            case STEAM_CLIPPER, STEAM_CORVETTE, IRONCLAD -> 0.35;
            default -> 0.25;
        };
    }

    /** a sailing ship: no bunkers, never dead in the water for want of coal */
    public boolean sail() { return bunker() == 0; }

    /** coal it carries in its holds for the rest of the fleet (coaling at sea): the transports' */
    public int spareCoal() { return this == CLIPPER || this == STEAM_CLIPPER ? 800 : transport() ? 1500 : 0; }

    /** carries cargo, troops and spare coal: not a fighting ship */
    public boolean transport() { return carries > 0; }

    /** built of steel, plated or not: she hardly burns, and is mended with steel */
    public boolean steel() { return armoured() || ordinal() > STEAM_CORVETTE.ordinal(); }

    /** the torpedoes she takes to sea (a fresh set in every battle) */
    public int torpedoes() { return this == TORPEDO_CRUISER ? 3 : this == DESTROYER ? 4 : this == SUBMARINE ? 6 : 0; }

    /** she hunts submarines: lookouts, speed and a ram */
    public boolean hunter() { return this == DESTROYER || this == TORPEDO_CRUISER; }

    /** how much better she guards merchant ships than her guns alone would say */
    public double escortWeight() { return this == DESTROYER ? 5 : this == TORPEDO_CRUISER ? 2.5 : this == FRIGATE || this == STEAM_CORVETTE ? 2 : 1; }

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
            case STEAM_CORVETTE -> "Light wooden warship, steam and sail; sweeps mines";
            case STEEL_STEAMER -> "Steel transport: four regiments";
            case TORPEDO_CRUISER -> "Light steel warship with torpedoes; sweeps mines";
            case BATTLESHIP -> "Heavy armoured warship, guns that outrange an ironclad's";
            case SUBMARINE -> "Dives: unseen until close. Six torpedoes, deadly to merchant ships";
            case DREADNOUGHT -> "All big guns: outranges and outruns every older ship";
            case DESTROYER -> "Very fast light warship: torpedoes, hunts submarines, sweeps mines";
            case TROOPSHIP -> "Great steel liner: six regiments";
        };
    }

    public boolean capital() { return this == IRONCLAD || this == MAN_OF_WAR || this == BATTLESHIP || this == DREADNOUGHT; }

    /** a ship with masts and sails as well as an engine: when her coal is gone she sails on at {@link #sailSpeed} */
    public boolean rigged() { return sail() || this == FRIGATE || this == STEAM_CORVETTE; }

    /** her speed under sail alone (a sailing ship: her speed) */
    public double sailSpeed() { return sail() ? speed : rigged() ? 0.6 : 0; }

    /** a coastal ship (the monitor): far from land she makes {@link #OPEN_SEA_SPEED} speed, burns more and shoots worse */
    public boolean coastal() { return this == MONITOR; }

    /** a coastal ship far out at sea: her speed, coal and gunnery multiplied by these */
    public static double OPEN_SEA_SPEED = 0.5, OPEN_SEA_BURN = 2, OPEN_SEA_FIRE = 0.6;
    /** a coastal ship inshore: her gunnery multiplied by this (a steady platform in calm water) */
    public static double INSHORE_FIRE = 1.2;

    /** how much she counts in a blockade, by her hit points: a fast frigate catches blockade runners, so counts more */
    public double blockadeWeight() {
        return this == FRIGATE ? 1.4 : this == STEAM_CORVETTE ? 1.5 : this == TORPEDO_CRUISER || this == DESTROYER ? 1.8 : this == SUBMARINE ? 0.6 : 1;
    }

    /** her guns' weight when shelling the shore: the monitor's heavy smoothbores at close range count half again */
    public double bombardWeight() { return this == MONITOR ? 1.5 : 1; }

    /** her raiding power against merchant ships: the frigate is built to run them down */
    public double raidWeight() { return this == FRIGATE || this == STEAM_CORVETTE ? 1.6 : this == TORPEDO_CRUISER ? 2 : this == SUBMARINE ? 11 : 1; }

    /** the display name: "man-of-war", "steam clipper" */
    public String title() { return this == MAN_OF_WAR ? "man-of-war" : item.replace('_', ' '); }
}
