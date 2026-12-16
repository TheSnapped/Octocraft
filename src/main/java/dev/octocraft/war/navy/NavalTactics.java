package dev.octocraft.war.navy;

/**
 * Every number of the tactical sea battle in one place ({@link NavalBattle}): how fast ships sail in battle and on
 * which points of sail, where their guns bear and how quickly they reload, what each kind of shot does, how fire,
 * leaks, morale and boarding run. Distances are blocks, times seconds, shares 0..1.
 *
 * <p>The balance it aims at: a well-handled smaller squadron (in line, raking) beats a bigger one fought
 * ship by ship; iron beats oak (round shot and shell mostly glance off armour, and armour shelters the crew); a monitor
 * is a hard nut in calm inshore water, a poor gun platform at sea.
 */
public final class NavalTactics {
    private NavalTactics() {}

    // ------------------------------------------------------------------------------------------- time and space

    /** a class's speed (blocks a tick on the strategic map) times this: blocks a second in battle */
    public static double PACE = 6;
    /** server ticks between two steps of a battle (a step is STEP_TICKS / 20 seconds) */
    public static int STEP_TICKS = 4;
    /** blocks between ships in a line */
    public static double SPACING = 12;
    /** a ship this far from every enemy still fighting is out of the battle (escaped, or left behind) */
    public static double DISENGAGE = 170;
    /** seconds with no shot fired and nobody within long range before a battle is over */
    public static double QUIET = 30;
    /** a ship's speed changes by at most this a second (blocks a second, a second) */
    public static double ACCEL = 0.6;
    /** sail ships hove to (or ordered to hold) keep steerage way: this share of their speed */
    public static double HOVE_TO = 0.12;

    /** degrees a second a ship turns at best (a full crew, full sails), by class */
    public static double turnRate(ShipClass c) {
        return switch (c) {
            case CLIPPER, STEAM_CLIPPER -> 10;
            case FRIGATE -> 12;
            case MAN_OF_WAR -> 8;
            case IRONCLAD -> 7;
            case MONITOR -> 6;
            case STEAM_CORVETTE, STEEL_STEAMER -> 12;
            case TORPEDO_CRUISER -> 13;
            case DESTROYER -> 18;
            case SUBMARINE -> 9;
            case BATTLESHIP, TROOPSHIP -> 7;
            case DREADNOUGHT -> 8;
        };
    }

    /** a steamer's speed at half ahead, and the coal she burns at full ahead (per block, against cruising) */
    public static double HALF_AHEAD = 0.6, FULL_BURN = 1.6;

    /** she carries masts and sails (the steam clipper and the frigate besides the sailing ships) */
    public static boolean sails(ShipClass c) { return c.rigged() || c == ShipClass.STEAM_CLIPPER; }

    /** she has an engine (and bunkers) */
    public static boolean engine(ShipClass c) { return c.bunker() > 0; }

    // ------------------------------------------------------------------------------------------- guns

    /** where guns bear: the two broadsides, the bow and stern chasers, and the revolving turrets */
    public enum Slot { PORT, STARBOARD, BOW, STERN, TURRET, TORPEDO }

    /**
     * a class's guns: the weight of each broadside (one side), of the turrets (fire either side), of a chaser battery
     * (bow or stern), and the reload seconds of each
     */
    public record Battery(double broadside, double turret, double chase, double reloadSide, double reloadTurret, double reloadChase, double torpedo) {
        Battery(double broadside, double turret, double chase, double reloadSide, double reloadTurret, double reloadChase) {
            this(broadside, turret, chase, reloadSide, reloadTurret, reloadChase, 0);
        }

        public double weight(Slot s) {
            return switch (s) {
                case PORT, STARBOARD -> broadside;
                case TURRET -> turret;
                case BOW, STERN -> chase;
                case TORPEDO -> torpedo;
            };
        }

        public double reload(Slot s) {
            return switch (s) {
                case PORT, STARBOARD -> reloadSide;
                case TURRET -> reloadTurret;
                case BOW, STERN -> reloadChase;
                case TORPEDO -> TORPEDO_RELOAD;
            };
        }
    }

    public static Battery battery(ShipClass c) {
        return switch (c) {
            case CLIPPER -> new Battery(0.5, 0, 0.3, 10, 0, 6);
            case STEAM_CLIPPER -> new Battery(1, 0, 0.3, 10, 0, 6);
            case MAN_OF_WAR -> new Battery(16, 0, 2, 10, 0, 6);      // a two-decker's broadside of 37 smoothbores
            case FRIGATE -> new Battery(9, 0, 1.5, 9, 0, 6);         // one covered deck, handier and quicker
            case IRONCLAD -> new Battery(6, 26, 3, 10, 16, 8);       // two turrets of heavy rifles, a light battery
            case MONITOR -> new Battery(0, 20, 0, 0, 16, 0);         // one turret, two great smoothbores
            case STEAM_CORVETTE -> new Battery(10, 0, 4, 7, 0, 7);    // shell guns on pivots
            case STEEL_STEAMER, TROOPSHIP -> new Battery(1, 0, 0.5, 8, 0, 6);
            case TORPEDO_CRUISER -> new Battery(6, 0, 4, 4, 0, 4, 1);  // quick-firing guns, and her tubes
            case DESTROYER -> new Battery(5, 0, 3, 3, 0, 3, 1);
            case SUBMARINE -> new Battery(0, 0, 1, 0, 0, 6, 1);
            case BATTLESHIP -> new Battery(14, 40, 4, 5, 13, 6);       // four 12-inch, and a quick-firing battery
            case DREADNOUGHT -> new Battery(6, 84, 3, 4, 10, 5);       // ten 12-inch
        };
    }

    /**
     * the bearings (degrees off the bow, 0 dead ahead, 180 dead astern, either side) a slot can fire on: a broadside
     * abeam, a chaser near the bow or stern; an ironclad's turrets all but fore and aft (the masts, funnel and
     * superstructure), a monitor's turret all round but a narrow cone dead ahead (her pilot house)
     */
    public static boolean inArc(ShipClass c, Slot s, double offBow) {
        double a = Math.abs(offBow);
        return switch (s) {
            case PORT, STARBOARD -> a >= 45 && a <= 135;
            case BOW -> a <= 30;
            case STERN -> a >= 150;
            case TORPEDO -> c == ShipClass.SUBMARINE ? a <= 35 : a >= 30 && a <= 150;
            case TURRET -> c == ShipClass.MONITOR ? a >= 12 : c == ShipClass.DREADNOUGHT || a >= 25 && a <= 160;
        };
    }

    /** a class's guns reach this many times {@link #LONG_RANGE}: the later ships' rifles outrange the old ones' */
    public static double reach(ShipClass c) {
        return switch (c) {
            case STEAM_CORVETTE -> 1.05;
            case TORPEDO_CRUISER, DESTROYER -> 1.15;
            case BATTLESHIP -> 1.4;
            case DREADNOUGHT -> 1.75;
            default -> 1;
        };
    }

    public static double reach(ShipClass c, Ammo a) { return a.reach() * reach(c); }

    /** torpedoes: how far they run (blocks), the seconds between two, the hull points and the leaks a hit costs, the odds */
    /** the great steel ships' quick-firing guns riddle the small craft that come in with torpedoes */
    public static double QUICK_FIRERS = 3.2;

    static double quickFirers(ShipClass gun, ShipClass at) { return (gun == ShipClass.BATTLESHIP || gun == ShipClass.DREADNOUGHT) && at.torpedoes() > 0 ? QUICK_FIRERS : 1; }

    public static double TORPEDO_RANGE = 46, TORPEDO_RELOAD = 14, TORPEDO_HULL = 150, TORPEDO_LEAK = 0.4, TORPEDO_HIT = 0.36;
    /** a submarine is below: she can be fired on only this near, and this near by a ship that hunts her */
    public static double SUBMERGED = 8, HUNTED = 34;

    /** blocks: a friendly ship this near the line of fire masks it (the guns hold fire rather than hit her) */
    public static double MASK = 4;
    /** blocks: the guns' long range with round shot (other shot: {@link Ammo#range} of it) */
    public static double LONG_RANGE = 75;
    /** the share of shot that hits at point blank; at the shot's full range RANGE_FALLOFF less */
    public static double ACCURACY = 0.6, RANGE_FALLOFF = 0.7;
    /** hull points knocked off per unit of gun weight that hits (round shot on oak) */
    public static double HULL_DAMAGE = 1.6;
    /** crew lost (a share of the crew) per unit of gun weight that hits, for a 260-hull ship (bigger: fewer per hit) */
    public static double CREW_DAMAGE = 0.0045;
    /** sails and rigging shot away per unit of gun weight that hits */
    public static double SAIL_DAMAGE = 0.008;
    /** guns dismounted (a share of the battery on the side hit) per unit of gun weight that hits */
    public static double GUN_DAMAGE = 0.004;
    /** a reload with a short-handed crew: the time over (FLOOR + (1 - FLOOR) x crew) */
    public static double CREW_RELOAD_FLOOR = 0.35;

    /** the kinds of shot, and what each does (against oak; armour: {@link #penetration}) */
    public enum Ammo {
        ROUND("Round shot", 'R', 1.0, 1.0, 0.25, 0.5, 1.0, 0.02, 1.0, "Solid shot: smashes hulls and dismounts guns. The only shot that pierces armour."),
        CHAIN("Chain shot", 'C', 0.55, 0.15, 1.6, 0.3, 0.2, 0, 0.2, "Shreds sails and rigging: slows a sailing ship. Short range."),
        GRAPE("Grape", 'G', 0.3, 0.08, 0.3, 2.2, 0.3, 0, 0.1, "Canister and grape: cuts down the crew at close range. Ready the boarders."),
        SHELL("Shell", 'S', 0.9, 1.1, 0.4, 0.8, 0.8, 0.3, 0.35, "Explosive shell: wrecks and fires wooden ships; bursts harmlessly on iron.");

        public final String title, help;
        public final char key;
        public final double range, hull, sails, crew, guns, fire, pierce;

        Ammo(String title, char key, double range, double hull, double sails, double crew, double guns, double fire, double pierce, String help) {
            this.title = title;
            this.key = key;
            this.range = range;
            this.hull = hull;
            this.sails = sails;
            this.crew = crew;
            this.guns = guns;
            this.fire = fire;
            this.pierce = pierce;
            this.help = help;
        }

        public double reach() { return LONG_RANGE * range; }
    }

    /**
     * the share of a hit's force that goes through armour: all of it on oak, else by how the gun's piercing (with
     * this shot) measures up to the armour, falling off steeply
     */
    public static double penetration(ShipClass gun, ShipClass target, Ammo a) {
        if (target.armour <= 0) return 1;
        double r = gun.piercing * a.pierce / target.armour;
        return r >= 1 ? 1 : 0.1 + 0.9 * Math.pow(r, 1.5);
    }

    /** armoured: an iron hull (wooden ships burn, iron ones hardly) */
    public static boolean armoured(ShipClass c) { return c.armoured(); }

    /** a target's size to the gunners: bigger ships are easier to hit */
    public static double size(ShipClass c) { return 0.55 + 0.05 * c.visibility; }

    // ------------------------------------------------------------------------------------------- raking

    /** degrees either side of the bow or stern: a shot from there rakes her (runs the length of her decks) */
    public static double RAKE_CONE = 25;
    /** raking fire: hull, crew and guns multiplied; through the stern windows worse still */
    public static double RAKE_HULL = 1.5, RAKE_CREW = 2.5, RAKE_GUNS = 2.0, RAKE_STERN = 1.25;
    /** morale lost by a ship raked */
    public static double RAKE_MORALE = 0.05;

    // ------------------------------------------------------------------------------------------- fire and water

    /** fire started per unit of gun weight hitting, times the shot's fire chance (iron hulls a fifth) */
    public static double FIRE_START = 0.05;
    /** a second: fire grows by GROW x fire, the crew beat it down by FIGHT x crew share */
    public static double FIRE_GROW = 0.04, FIRE_FIGHT = 0.035;
    /** a second, times the fire: hull points (share of the hull), crew, morale */
    public static double FIRE_HULL = 0.004, FIRE_CREW = 0.002, FIRE_MORALE = 0.012;
    /** a second over MAGAZINE_AT fire: the chance the flames reach the magazine, times the fire */
    public static double MAGAZINE_AT = 0.6, MAGAZINE = 0.012;
    /** the blast: ships this near take BLAST of their hull and catch fire */
    public static double BLAST_RANGE = 16, BLAST = 0.25;
    /** fire spreads to a wooden ship this near (a chance a second, times the fire) */
    public static double SPREAD_RANGE = 8, SPREAD = 0.03;
    /** leaks: shot between wind and water opens them (LEAK x the share of hull lost); they sink her at LEAK_RATE of her
     * hull a second, times the leaks, and the pumps beat them down at PUMP x crew a second */
    public static double LEAK = 0.6, LEAK_RATE = 0.004, PUMP = 0.004;

    // ------------------------------------------------------------------------------------------- crews, morale, boarding

    /** a full crew, by class */
    public static int crew(ShipClass c) {
        return switch (c) {
            case CLIPPER -> 40;
            case STEAM_CLIPPER -> 50;
            case MAN_OF_WAR -> 650;
            case IRONCLAD -> 450;
            case FRIGATE -> 350;
            case MONITOR -> 60;
            case STEAM_CORVETTE -> 200;
            case STEEL_STEAMER -> 80;
            case TORPEDO_CRUISER -> 170;
            case BATTLESHIP -> 670;
            case SUBMARINE -> 28;
            case DREADNOUGHT -> 770;
            case DESTROYER -> 75;
            case TROOPSHIP -> 300;
        };
    }

    /** the share of the crew who are marines (they count MARINE_WEIGHT times in a boarding fight) */
    public static double marines(ShipClass c) {
        return switch (c) {
            case MAN_OF_WAR -> 0.15;
            case FRIGATE -> 0.12;
            case IRONCLAD -> 0.1;
            default -> 0;
        };
    }

    public static double MARINE_WEIGHT = 3;

    /** how hard she is to carry by boarding: an ironclad's high iron sides, a monitor battened down under her turret */
    public static double boardDefence(ShipClass c) {
        return switch (c) {
            case IRONCLAD -> 1.5;
            case MONITOR, SUBMARINE -> 4;
            case BATTLESHIP -> 2.5;
            case DREADNOUGHT -> 3.5;
            default -> 1;
        };
    }

    /** a crew's morale to start with (an admiral adds his), where they strike, and below which AI captains run */
    public static double MORALE = 0.75, STRIKE = 0.12, WAVER = 0.25;
    /** morale lost per share of the crew lost */
    public static double CASUALTY_MORALE = 1.2;
    /** a friend sunk or striking near (FRIEND_RANGE): lost by those near; an enemy: gained */
    public static double FRIEND_LOST = 0.08, ENEMY_LOST = 0.05, FRIEND_RANGE = 80;
    /** a second: lost with the hull below a third; won back near the flagship, and when not under fire */
    public static double HULL_MORALE = 0.01, FLAG_MORALE = 0.004, RALLY = 0.003, FLAG_RANGE = 60;
    /** an admiral's morale bonus: base, and an Inspiring one's */
    public static double ADMIRAL_MORALE = 0.05, INSPIRING_MORALE = 0.12;

    /** blocks: alongside (boarding), and near enough a struck ship to take possession of her (TAKE seconds) */
    public static double BOARD_RANGE = 7, POSSESSION_RANGE = 14, TAKE = 4;
    /** a second of boarding: the share of each side's crew lost, scaled by the other side's share of the strength */
    public static double BOARD_LOSS = 0.06;
    /** a second of boarding: morale lost by the attackers (the defenders twice it), scaled like the losses */
    public static double BOARD_MORALE = 0.03;
    /** carried: the defenders below this share of the attackers' strength, or of their own crew */
    public static double BOARD_WIN = 0.25, BOARD_LAST = 0.1;
    /** the prize crew put aboard a captured ship: this share of the captor's crew (at most her full crew) */
    public static double PRIZE_CREW = 0.2;

    /** a prize's crew share and morale when she joins the captor */
    public static double PRIZE_MORALE = 0.45;

    // ------------------------------------------------------------------------------------------- the admiral's handling

    /** blocks the AI wants to fight at: normally, Cautious, Aggressive, an ironclad against wooden ships */
    public static double RANGE_NORMAL = 30, RANGE_CAUTIOUS = 45, RANGE_AGGRESSIVE = 20, RANGE_IRON = 25;
    /**
     * degrees off the line abeam a ship turns toward a far-off enemy: a squadron in hand comes down obliquely
     * (APPROACH), a captain left to himself steers nearly straight at her (CAPTAIN_APPROACH) and is raked coming in
     */
    public static double APPROACH = 45, CAPTAIN_APPROACH = 75;
    /** an admiral's ships keep the line until within this many times his range of the target, then each fights her */
    public static double MELEE = 1.6;
    /** seconds between the admiral's (and the captains') decisions */
    public static double THINK = 2;
    /** a ship's crew share and morale below which the AI breaks her off, and the hull share */
    public static double FLEE_HULL = 0.22;
    /** the AI boards when its crew strength is this many times the target's (and the target's crew below BOARD_CREW) */
    public static double BOARD_ODDS = 2.5, BOARD_CREW = 0.4;
}
