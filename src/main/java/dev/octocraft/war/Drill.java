package dev.octocraft.war;

import dev.octocraft.war.Field.Terrain;
import dev.octocraft.war.UnitType.Tag;

import java.util.UUID;

/**
 * Tactical command (the micro of a battle, docs/TACTICS.md): each arm of a division or detachment has a drill
 * formation ({@link Form}: infantry Line, Column, Square or Skirmish; cavalry Line (charge) or Column; guns Limbered or
 * Unlimbered), a facing that decides whether a blow lands on its front, flank or rear, a way of firing ({@link Fire}),
 * a choice of shot for its guns ({@link Ammo}), a pace (walk or run, and the fatigue it costs) and its order (close or
 * loose). Morale is the division's organisation: it wavers and routs long before the last man falls.
 *
 * <p>Every tuning number of the tactical rules lives here. The rules are pure functions of the divisions' state, so a
 * devtest can check them without a battle. The default state (foot in Line, horse in Column, guns Limbered, facing
 * the enemy, walking, close order, firing by rank) multiplies everything by about 1: the old balance is kept and the
 * drill only adds to it.
 */
public final class Drill {
    private Drill() {}

    /** the three arms a formation belongs to */
    public enum Arm { FOOT, HORSE, GUNS }

    /**
     * a drill formation. Multipliers: {@code fire} musketry (or carbines, or the guns) it gives; {@code melee} at the
     * bayonet or sabre; {@code takenFire / takenArty / takenCharge} the casualties it takes from musketry, artillery and
     * a charge; {@code flank} how badly a blow on its flank or rear tells (0: it has none, the square); {@code speed}
     * its march (0: it can't move); {@code turn} degrees a second it wheels; {@code secs} seconds to form it.
     */
    public enum Form {
        LINE(Arm.FOOT, "L", "Line", "Two or three ranks across a wide front: every musket bears. Best fire to the front;"
                + " weak flanks, and cavalry on its flank or rear breaks it.", 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.3, 20, 10),
        COLUMN(Arm.FOOT, "C", "Column", "Narrow and deep: fast on the march and heavy in a bayonet charge, but only the"
                + " front ranks can fire and round shot ploughs through it.", 1.3, 0.45, 1.4, 1.1, 1.6, 0.9, 1.0, 45, 8),
        SQUARE(Arm.FOOT, "Sq", "Square", "A hollow square facing every way: horsemen can't break it and it has no flank."
                + " It can't move, and artillery tears it apart.", 0, 0.55, 0.6, 1.3, 2.2, 0.1, 0, 360, 15),
        SKIRMISH(Arm.FOOT, "Sk", "Skirmish", "Loose order, every man for himself: few casualties from fire, at home in woods"
                + " and broken ground; weak fire and melee, easy meat for cavalry in the open.", 1.0, 0.6, 0.5, 0.5, 0.5, 1.6, 0.6, 60, 8),
        CHARGE(Arm.HORSE, "L", "Line (charge)", "Cavalry formed in line, knee to knee: the charge hits hardest from this."
                + " Can't break a formed square; canister empties its saddles.", 0.85, 0.6, 1.4, 1.0, 1.2, 1.0, 1.2, 30, 6),
        HORSE_COLUMN(Arm.HORSE, "C", "Column (horse)", "Cavalry on the march: fast and handy, a weaker charge, and guns"
                + " find it an easy mark.", 1.0, 0.5, 1.0, 1.1, 1.3, 1.1, 1.0, 45, 5),
        LIMBERED(Arm.GUNS, "Lb", "Limbered", "Guns hooked to their limbers and teams: they move, but can't fire.",
                1.0, 0, 0.3, 1.2, 1.2, 1.5, 1.5, 45, 10),
        UNLIMBERED(Arm.GUNS, "Dp", "Unlimbered", "Guns deployed with their crews: they fire (round shot, shell or canister)"
                + " but can't move, and only into their arc.", 0, 1.0, 0.5, 1.0, 1.0, 1.3, 1.5, 8, 15);

        public final Arm arm;
        public final String code, title, help;
        public final double speed, fire, melee, takenFire, takenArty, takenCharge, flank, turn;
        public final int secs;

        Form(Arm arm, String code, String title, String help, double speed, double fire, double melee, double takenFire,
             double takenArty, double takenCharge, double flank, double turn, int secs) {
            this.arm = arm; this.code = code; this.title = title; this.help = help; this.speed = speed; this.fire = fire;
            this.melee = melee; this.takenFire = takenFire; this.takenArty = takenArty; this.takenCharge = takenCharge;
            this.flank = flank; this.turn = turn; this.secs = secs;
        }

        public static Form parse(String s, Form fallback) { return Doctrine.parse(Form.class, s, fallback); }
    }

    /** how the foot fire */
    public enum Fire {
        BY_RANK("Fire by rank", "Volleys rank after rank: hits a third harder on the enemy's nerve, little smoke"),
        AT_WILL("Fire at will", "Every man as fast as he loads: 15% more lead, but the smoke soon spoils the aim");

        public final String title, help;

        Fire(String title, String help) { this.title = title; this.help = help; }
    }

    /** the guns' shot */
    public enum Ammo {
        AUTO("Best shot", "Canister when the enemy is close, shell at middle range, round shot beyond"),
        ROUND_SHOT("Round shot", "Solid shot to the guns' full reach: bounces through deep columns and squares, wasted on skirmishers"),
        SHELL("Shell", "Bursting shell to " + 400 + " blocks: best against squares, columns and men behind walls"),
        CANISTER("Canister", "A tin of musket balls: a giant shotgun out to " + 40 + " blocks, murderous to anything in the open");

        public final String title, help;

        Ammo(String title, String help) { this.title = title; this.help = help; }
    }

    /** where a blow lands */
    public enum Side { FRONT, FLANK, REAR }

    // ------------------------------------------------------------------------------------------- the numbers

    /** facing: within FRONT_ARC degrees of the facing is the front, beyond REAR_ARC the rear, between them a flank */
    public static double FRONT_ARC = 60, REAR_ARC = 120;
    /** damage and organisation multipliers for a blow on the flank and on the rear (scaled by the formation's flank) */
    public static double FLANK_DMG = 1.5, REAR_DMG = 2.0, FLANK_ORG = 1.5, REAR_ORG = 2.5;
    /** the share of its fire a formation can bring onto an enemy off its front (line / others), and to its rear */
    public static double LINE_OFF_ARC = 0.3, OTHER_OFF_ARC = 0.6, REAR_FIRE = 0.2;
    /** a unit changing formation: damage it deals, damage it takes, and the charge against it */
    public static double FORMING_DEALT = 0.5, FORMING_TAKEN = 1.3, FORMING_CHARGE = 1.6;

    /** blocks between two units at which they are at bayonet or sabre's length */
    public static double MELEE_RANGE = 12;
    /** musketry: point blank, effective range (blocks); fire multiplier inside each (beyond: 1, as the old battles) */
    public static double POINT_BLANK = 16, EFFECTIVE = 30, POINT_BLANK_FIRE = 1.6, EFFECTIVE_FIRE = 1.25;
    /** melee is bloodier than a firefight: casualties and organisation */
    public static double MELEE_RATE = 1.6;
    /** fire at will: more lead; by rank: more shock. Smoke a second firing (by rank / at will), clearing a second, and its cost in aim */
    public static double AT_WILL_FIRE = 1.15, BY_RANK_ORG = 1.35, SMOKE_BY_RANK = 0.04, SMOKE_AT_WILL = 0.12, SMOKE_CLEAR = 0.08, SMOKE_AIM = 0.35;
    /** seconds between a rank's volleys (fire by rank lands in volleys this far apart, the same weight over time) */
    public static int RELOAD = 3;
    /** out of cartridges: only the bayonet is left */
    public static double NO_AMMO_FIRE = 0.15;

    /** the charge: impact bonus at full momentum (horse, foot), blocks of run-up for full momentum, seconds it fades over */
    public static double CHARGE_IMPACT_HORSE = 2.5, CHARGE_IMPACT_FOOT = 1.6, CHARGE_RUNUP = 25, CHARGE_FADE = 8;
    /** seconds of melee after which horsemen tire and should pull back to charge again, and what they are worth then */
    public static double MELEE_TIRE = 12, TIRED_HORSE = 0.6;
    /** horse against a formed square: what its charge achieves, and what it takes from the square's volleys */
    public static double CHARGE_VS_SQUARE = 0.1, SQUARE_VS_HORSE = 2.5;
    /** blocks short of a formed square at which charging horses refuse */
    public static double SQUARE_BALK = 20;
    /** horse on the flank or rear of foot in line or column (or disordered): extra casualties and organisation shock */
    public static double CAV_FLANK_DMG = 1.6, CAV_FLANK_ORG = 2.0;
    /** heavy cavalry against light in a melee; horsemen cutting down men who run */
    public static double HEAVY_VS_LIGHT = 1.35, PURSUIT = 2.0;
    /** cavalry in woods and on steep ground (hills, mountains): its charge */
    public static double HORSE_WOODS = 0.5, HORSE_SLOPE = 0.6;
    /** skirmishers in woods, towns and broken ground: fire and casualties taken; formed foot fire there */
    public static double SKIRMISH_COVER_FIRE = 1.3, SKIRMISH_COVER_TAKEN = 0.8, FORMED_COVER_FIRE = 0.85;

    /** guns: canister reach and weight, shell reach, arc of fire (degrees each side), and re-laying (degrees a second) */
    public static double CANISTER_RANGE = 40, CANISTER = 2.5, CANISTER_VS_HORSE = 1.3, SHELL_RANGE = 400, GUN_ARC = 45, LAY_RATE = 8;
    /** guns on high ground (hills, mountains): reach and accuracy; on bad ground (woods, marsh, a town): their fire */
    public static double HIGH_RANGE = 1.25, HIGH_FIRE = 1.2, BAD_GROUND_GUNS = 0.6;

    /** loose order: casualties from fire and guns, fire, melee, and the charge against it */
    public static double LOOSE_TAKEN = 0.75, LOOSE_FIRE = 0.85, LOOSE_MELEE = 0.8, LOOSE_CHARGE = 1.25;
    /** running: speed, and fatigue a second (running, marching, in melee, firing; resting takes it off) */
    public static double RUN_SPEED = 1.5, TIRE_RUN = 0.012, TIRE_MARCH = 0.002, TIRE_MELEE = 0.01, TIRE_FIRE = 0.002, REST = 0.01;
    /** fatigue at its worst: fire and melee lost, organisation damage added, speed lost */
    public static double FATIGUE_FIGHT = 0.35, FATIGUE_MORALE = 0.4, FATIGUE_SPEED = 0.3;

    /** soldiers in the world: share of its morale a unit loses as its men fall (2.5: gone when 40% are down) */
    public static double LOSS_MORALE = 2.5;
    /** morale (organisation): below ROUT_AT in battle a unit routs; routed, it rallies at RALLY_AT with no enemy within RALLY_CLEAR */
    public static double ROUT_AT = 0.12, RALLY_AT = 0.35, RALLY_CLEAR = 120;
    /** shattered: after SHATTER_ROUTS routs, or routing with fewer than SHATTER_MEN of its men, it leaves the field for home */
    public static int SHATTER_ROUTS = 3;
    public static double SHATTER_MEN = 0.25;
    /** a friend routing within ROUT_SPREAD blocks costs ROUT_SHOCK of organisation a second (two at most) */
    public static double ROUT_SPREAD = 60, ROUT_SHOCK = 0.012;
    /** steadiness (organisation damage taken): a general within GENERAL_AURA blocks, a friend within FRIEND_NEAR, high ground */
    public static double GENERAL_AURA = 120, GENERAL_STEADY = 0.85, FRIEND_NEAR = 50, FRIEND_STEADY = 0.9, HIGH_STEADY = 0.9;
    /** a melee won (the enemy routs): organisation back */
    public static double MELEE_WIN = 0.1;

    /** detachments: most per division, and how near (blocks) a detachment must be to rejoin or draw ammunition */
    public static int MAX_DETACHMENTS = 4;
    public static double REJOIN_RANGE = 64, AMMO_SHARE = 0.01;

    // ---- the army designer's unit figures (war.UnitProfile, quality-adjusted by ArmyQuality) in the drill. Each is
    // measured against its arm's standard (line infantry, hussars, a field battery), so a standard division fights as
    // before and only better or worse units and designs differ. Weights: how strongly a ratio tells (ratio ^ weight).
    /** the standards by arm (foot, horse, guns): reload (s), accuracy, reach (blocks), charge bonus, shock */
    public static final double[] REF_RELOAD = {1.5, 3.0, 6.0}, REF_ACCURACY = {0.5, 0.35, 0.4}, REF_RANGE = {150, 60, 600},
            REF_CHARGE = {0, 0.8, 0}, REF_SHOCK = {1.0, 1.0, 1.2};
    /** fire weight = (ref reload / reload)^RELOAD_WEIGHT x (accuracy / ref)^ACCURACY_WEIGHT, quality included */
    public static double RELOAD_WEIGHT = 0.35, ACCURACY_WEIGHT = 0.35;
    /** beyond EFFECTIVE range the longer-reaching arms tell more: (reach / ref)^RANGE_WEIGHT */
    public static double RANGE_WEIGHT = 0.35;
    /** every one of these factors is held between these */
    public static double PROFILE_MIN = 0.6, PROFILE_MAX = 1.5;
    /** the charge's impact bonus: x (1 + CHARGE_PROFILE x (charge bonus - the arm's standard)) */
    public static double CHARGE_PROFILE = 0.25;
    /** organisation damage its blows do: x (shock / ref)^SHOCK_WEIGHT */
    public static double SHOCK_WEIGHT = 0.5;
    /** organisation damage taken: x (organisation / profile morale)^MORALE_WEIGHT (culture units with a nerve of their own) */
    public static double MORALE_WEIGHT = 0.5;
    /** horse without the pursuit trait (cuirassiers) rides down running men at this instead of PURSUIT */
    public static double PURSUIT_NONE = 1.2;
    /** the foot may form square if at least this share of its companies can; skirmish if at least this share are skirmishers */
    public static double SQUARE_SHARE = 0.5, SKIRMISH_SHARE = 0.25;

    /**
     * a division's unit figures by arm (FOOT, HORSE, GUNS): fire weight (reload and accuracy, quality-adjusted), long-range
     * weight, charge and shock multipliers; the horse's pursuit share; its steadiness; the shares of its foot that can
     * form square and skirmish. Cached like the mix (Division.restat clears it).
     */
    public record Traits(double[] fire, double[] reach, double[] charge, double[] shock, double pursuit, double nerve,
                         double square, double skirmish) {
        public double fire(Arm a) { return fire[a.ordinal()]; }
        public double reach(Arm a) { return reach[a.ordinal()]; }
        public double charge(Arm a) { return charge[a.ordinal()]; }
        public double shock(Arm a) { return shock[a.ordinal()]; }
    }

    public static Traits traits(Division d) {
        if (d.traits == null) d.traits = traitsOf(d);
        return d.traits;
    }

    private static double clampP(double v) { return Math.max(PROFILE_MIN, Math.min(PROFILE_MAX, v)); }

    private static Traits traitsOf(Division d) {
        ArmyQuality q = d.stats().quality;
        double[] rel = new double[3], acc = new double[3], rng = new double[3], chg = new double[3], shk = new double[3];
        int[] n = new int[3], firing = new int[3];
        int horse = 0, pursuers = 0, foot = 0, squares = 0, skirmishers = 0;
        double org = 0, morale = 0;
        for (String s : d.slots) {
            UnitType u = UnitType.get(s);
            if (u == null || !fighting(u)) continue;
            UnitProfile p = u.profile();
            int a = arm(u).ordinal();
            n[a]++;
            boolean sup = UnitProfile.SUPPORT.equals(p.arm());              // horse artillery, scouts: their arm's standard
            chg[a] += sup ? REF_CHARGE[a] : p.chargeBonus();
            shk[a] += sup ? REF_SHOCK[a] : p.shock();
            if (p.fireRange() > 0 && p.reload() > 0) { rel[a] += p.reload(); acc[a] += p.accuracy(); rng[a] += p.fireRange(); firing[a]++; }
            if (a == Arm.HORSE.ordinal()) { horse++; if (p.pursuit() || sup) pursuers++; }
            if (a == Arm.FOOT.ordinal()) { foot++; if (p.square()) squares++; if (p.skirmish()) skirmishers++; }
            org += u.stats().org();
            morale += p.morale();
        }
        double[] fire = new double[3], reach = new double[3], charge = new double[3], shock = new double[3];
        for (int a = 0; a < 3; a++) {
            fire[a] = 1; reach[a] = 1; charge[a] = 1; shock[a] = 1;
            if (firing[a] > 0) {
                double r = rel[a] / firing[a] * q.training().reload * q.arms().reload;
                double ac = Math.min(1, acc[a] / firing[a] * q.training().accuracy);
                double rg = rng[a] / firing[a] * q.arms().range;
                fire[a] = clampP(Math.pow(REF_RELOAD[a] / Math.max(0.1, r), RELOAD_WEIGHT) * Math.pow(Math.max(0.01, ac) / REF_ACCURACY[a], ACCURACY_WEIGHT));
                reach[a] = clampP(Math.pow(rg / REF_RANGE[a], RANGE_WEIGHT));
            }
            if (n[a] > 0) {
                charge[a] = Math.max(0.5, 1 + CHARGE_PROFILE * (chg[a] / n[a] - REF_CHARGE[a]));
                shock[a] = clampP(Math.pow(shk[a] / n[a] / REF_SHOCK[a], SHOCK_WEIGHT));
            }
        }
        double nerve = morale <= 0 || org <= 0 ? 1 : clampP(Math.pow(org / morale, MORALE_WEIGHT));
        return new Traits(fire, reach, charge, shock, horse == 0 ? 1 : pursuers / (double) horse, nerve,
                foot == 0 ? 1 : squares / (double) foot, foot == 0 ? 1 : skirmishers / (double) foot);
    }

    /** can d take up formation f? A square needs companies drilled for it, skirmish order light troops (UnitProfile) */
    public static boolean allowed(Division d, Form f) {
        if (f == Form.SQUARE) return traits(d).square() >= SQUARE_SHARE;
        if (f == Form.SKIRMISH) return traits(d).skirmish() >= Math.max(SKIRMISH_SHARE, Manual.of(d).skirmish);
        return true;
    }

    /** why d can't take up formation f, or null */
    public static String refusal(Division d, Form f) {
        if (allowed(d, f)) return null;
        return f == Form.SQUARE ? d.name + " can't form square: too few of its companies are drilled for it (militia, mounted rifles and machine guns aren't)."
                : traits(d).skirmish() >= SKIRMISH_SHARE ? d.name + " still fights in " + Manual.of(d).title.toLowerCase(java.util.Locale.ROOT)
                        + ": it must learn " + Manual.SCREENS.title + " first (Sharpshooters), " + String.format("%.0f", Math.ceil(Manual.left(d))) + " days of drill in barracks or idle on your own land."
                : d.name + " can't skirmish: light troops (rifles, light companies, jäger, zouaves) must be at least a quarter of its foot.";
    }

    // ------------------------------------------------------------------------------------------- composition

    /** a division's arms: what share of its punch (soft attack) and its bulk (hp) each arm is */
    public record Mix(double[] punch, double[] bulk, boolean[] has) {
        public double punch(Arm a) { return punch[a.ordinal()]; }
        public double bulk(Arm a) { return bulk[a.ordinal()]; }
        public boolean has(Arm a) { return has[a.ordinal()]; }
    }

    /** the arm a unit fights in: guns, horse (cavalry that fights mounted) or foot (everyone else) */
    public static Arm arm(UnitType u) {
        if (u.has(Tag.ARTILLERY)) return Arm.GUNS;
        if (u.has(Tag.CAVALRY)) return Arm.HORSE;
        return Arm.FOOT;
    }

    /** the unit fights in the line of battle (staff and trains don't; horse artillery and cavalry scouts do) */
    public static boolean fighting(UnitType u) {
        return !u.support() || u.has(Tag.ARTILLERY) || u.has(Tag.CAVALRY);
    }

    public static Mix mix(Division d) {
        if (d.mix == null) d.mix = mixOf(d);
        return d.mix;
    }

    private static Mix mixOf(Division d) {
        double[] punch = new double[3], bulk = new double[3];
        boolean[] has = new boolean[3];
        double sp = 0, sb = 0;
        for (String s : d.slots) {
            UnitType u = UnitType.get(s);
            if (u == null || !fighting(u)) continue;
            int a = arm(u).ordinal();
            has[a] = true;
            punch[a] += u.stats().soft();
            bulk[a] += Math.max(1, u.stats().hp());
            sp += u.stats().soft();
            sb += Math.max(1, u.stats().hp());
        }
        for (int i = 0; i < 3; i++) {
            punch[i] = sp <= 0 ? (has[i] ? 1.0 / count(has) : 0) : punch[i] / sp;
            bulk[i] = sb <= 0 ? 0 : bulk[i] / sb;
        }
        if (sb <= 0) bulk[0] = 1;
        return new Mix(punch, bulk, has);
    }

    private static int count(boolean[] b) {
        int n = 0;
        for (boolean x : b) if (x) n++;
        return Math.max(1, n);
    }

    /** the formation arm {@code a} of the division stands in */
    public static Form form(Division d, Arm a) {
        return switch (a) { case FOOT -> d.foot; case HORSE -> d.horse; case GUNS -> d.guns; };
    }

    /** is arm {@code a} still changing formation at game time {@code now}? */
    public static boolean forming(Division d, Arm a, long now) { return d.forming[a.ordinal()] > now; }

    /** seconds left of arm {@code a}'s change of formation */
    public static double formingLeft(Division d, Arm a, long now) { return Math.max(0, (d.forming[a.ordinal()] - now) / 20.0); }

    /** the foot's square counts only once it is formed */
    public static boolean formedSquare(Division d, long now) {
        return d.foot == Form.SQUARE && !forming(d, Arm.FOOT, now) && mix(d).bulk(Arm.FOOT) >= 0.5;
    }

    /**
     * orders arm {@code f.arm} into formation {@code f}: it takes {@code f.secs} seconds (on bad ground guns take twice
     * as long to unlimber), during which the arm is disordered. False if it is in that formation already.
     */
    public static boolean set(Division d, Form f, long now) {
        int a = f.arm.ordinal();
        if (form(d, f.arm) == f || !allowed(d, f)) return false;
        switch (f.arm) {
            case FOOT -> d.foot = f;
            case HORSE -> d.horse = f;
            case GUNS -> d.guns = f;
        }
        d.forming[a] = now + f.secs * 20L;
        return true;
    }

    /** the guns and the squares can't move; a change of formation halves the pace (guns: stops it) */
    public static double speedMul(Division d, long now) {
        Mix m = mix(d);
        double v = 1;
        // (men who run leave the guns behind them and break a square: a rout is never held up by the drill)
        if (m.has(Arm.GUNS) && (d.guns == Form.UNLIMBERED || forming(d, Arm.GUNS, now)) && !d.routing) return 0;
        if (m.has(Arm.FOOT) && m.bulk(Arm.FOOT) > 0) {
            if (d.foot.speed <= 0 && !d.routing) return 0;
            v = Math.min(v, d.routing ? 1.0 : d.foot.speed);
            if (forming(d, Arm.FOOT, now)) v *= 0.5;
        }
        if (m.has(Arm.HORSE)) {
            double h = d.horse.speed * (forming(d, Arm.HORSE, now) ? 0.5 : 1);
            v = m.has(Arm.FOOT) ? Math.min(v, Math.max(h, 1.0)) : h;      // with foot beside them, the horse is never what holds it back
            if (!m.has(Arm.FOOT)) v = h;
        }
        if (d.order.run) v *= RUN_SPEED * (1 - 0.5 * d.fatigue);
        return v * (1 - FATIGUE_SPEED * d.fatigue);
    }

    // ------------------------------------------------------------------------------------------- facing

    /** degrees between 0 and 180: how far off division {@code d}'s facing the point (x, z) lies */
    public static double offFacing(Division d, double x, double z) {
        float bearing = Field.yaw(x - d.x, z - d.z);
        double diff = Math.abs(((bearing - d.facing) % 360 + 540) % 360 - 180);
        return diff;
    }

    /** where a blow from {@code from} lands on {@code d}: a square (formed) and an all-round defence have only a front */
    public static Side side(Division d, Division from, long now) {
        if (formedSquare(d, now) || d.formation == Doctrine.Formation.HEDGEHOG) return Side.FRONT;
        double off = offFacing(d, from.x, from.z);
        return off <= FRONT_ARC ? Side.FRONT : off <= REAR_ARC ? Side.FLANK : Side.REAR;
    }

    /** the weighted flank weakness of d's arms (how much a flank or rear blow tells) */
    static double flankWeakness(Division d, long now) {
        Mix m = mix(d);
        double s = 0;
        for (Arm a : Arm.values()) if (m.has(a)) s += m.bulk(a) * (forming(d, a, now) ? Math.max(1.3, form(d, a).flank) : form(d, a).flank);
        if (d.formation == Doctrine.Formation.ECHELON) s *= 0.5;       // the old doctrine's echelon still guards a flank
        return s;
    }

    /** damage and organisation multipliers for a blow landing on {@code side} of d (envelopment: the flank bonus doubled) */
    public static double[] sideMul(Division d, Side side, boolean envelopment, long now) {
        if (side == Side.FRONT) return new double[] {1, 1};
        double w = flankWeakness(d, now) * (envelopment ? 2 : 1);
        double dmg = side == Side.FLANK ? FLANK_DMG : REAR_DMG, org = side == Side.FLANK ? FLANK_ORG : REAR_ORG;
        return new double[] {1 + (dmg - 1) * w, 1 + (org - 1) * w};
    }

    /** turn d's facing toward the bearing {@code target} at its slowest arm's rate; returns the facing */
    public static float turnToward(Division d, float target, boolean snap) {
        if (snap) return d.facing = target;
        double rate = 360;
        Mix m = mix(d);
        for (Arm a : Arm.values()) if (m.has(a)) rate = Math.min(rate, form(d, a).turn);
        double diff = ((target - d.facing) % 360 + 540) % 360 - 180;
        if (Math.abs(diff) <= rate) d.facing = target;
        else d.facing = (float) (d.facing + Math.signum(diff) * rate);
        d.facing = (float) (((d.facing + 180) % 360 + 360) % 360 - 180);
        return d.facing;
    }

    // ------------------------------------------------------------------------------------------- the blow

    /** the ground's effect on a unit (forest, a town, marsh, hills) for its arms */
    static boolean cover(Terrain t) { return t == Terrain.FOREST || t == Terrain.URBAN || t == Terrain.MARSH; }

    static boolean slope(Terrain t) { return t == Terrain.HILLS || t == Terrain.MOUNTAINS; }

    /** the shot the guns use at {@code dist} blocks */
    public static Ammo shot(Division d, double dist) {
        if (d.ammo != Ammo.AUTO) return d.ammo;
        return dist <= CANISTER_RANGE ? Ammo.CANISTER : dist <= SHELL_RANGE ? Ammo.SHELL : Ammo.ROUND_SHOT;
    }

    /** how far d's guns reach (high ground further), blocks; the shot limits it too */
    public static double gunReach(Division d, Terrain ground) {
        double r = Field.GUN_RANGE * (slope(ground) ? HIGH_RANGE : 1);
        return switch (d.ammo) {
            case CANISTER -> CANISTER_RANGE;
            case SHELL -> Math.min(r, SHELL_RANGE * (slope(ground) ? HIGH_RANGE : 1));
            default -> r;
        };
    }

    /** a shot's weight against a formation */
    public static double shotVs(Ammo a, Form target) {
        return switch (a) {
            case ROUND_SHOT -> switch (target) { case COLUMN, HORSE_COLUMN -> 1.2; case SQUARE -> 1.1; case SKIRMISH -> 0.7; case LINE, CHARGE -> 0.9; default -> 1.0; };
            case SHELL -> switch (target) { case SQUARE -> 1.3; case COLUMN -> 1.1; case SKIRMISH -> 0.8; default -> 1.0; };
            case CANISTER -> CANISTER * (target.arm == Arm.HORSE ? CANISTER_VS_HORSE : 1) * (target == Form.SKIRMISH ? 0.6 : 1);
            default -> 1.0;
        };
    }

    /** the momentum of d's charge now (0..1 of the impact bonus left) */
    public static double momentum(Division d, long now) {
        if (d.chargeAt <= 0) return 0;
        double since = (now - d.chargeAt) / 20.0;
        if (since < 0 || since > CHARGE_FADE) return 0;
        return Math.min(1, d.chargeRun / CHARGE_RUNUP) * (1 - since / CHARGE_FADE);
    }

    /** heavy cavalry's share of d's horse, and light's */
    static double[] heavyLight(Division d) {
        double h = 0, l = 0;
        for (String s : d.slots) {
            UnitType u = UnitType.get(s);
            if (u == null || arm(u) != Arm.HORSE) continue;
            if (u.id().equals("heavy_cavalry") || u.id().equals("bashi_bazouks")) h++; else l++;
        }
        double t = h + l;
        return t <= 0 ? new double[] {0, 0} : new double[] {h / t, l / t};
    }

    /** what one exchange does: a's output (times its attack), and the multipliers on b's casualties and organisation loss */
    public record Blow(double out, double casualties, double org, boolean melee, Side side) {}

    /**
     * the tactical part of a's blow on b for one second: formation, facing, melee or fire, range, charge, the guns'
     * shot, ground, fatigue, smoke, ammunition and order. {@code ta}, {@code tb}: the ground under a and under b;
     * {@code envelopment}: a's attack tactic doubles the flank bonus.
     */
    public static Blow blow(Division a, Division b, Terrain ta, Terrain tb, boolean envelopment, long now) {
        double dist = Field.dist(a, b);
        boolean melee = dist <= MELEE_RANGE;
        Side side = side(b, a, now);
        Mix ma = mix(a), mb = mix(b);
        boolean squareB = formedSquare(b, now);
        boolean bRouting = b.routing || b.status == Division.Status.ROUTED;
        double out = 0, cas = 0, org = 0;
        for (Arm aa : Arm.values()) {
            double share = ma.punch(aa);
            if (share <= 0) continue;
            Form fa = form(a, aa);
            boolean formingA = forming(a, aa, now);
            double o;
            // a's arm's output
            if (aa == Arm.GUNS) {
                if (fa != Form.UNLIMBERED || formingA) o = melee ? fa.melee : 0;        // limbered or deploying: no fire
                else if (offFacing(a, b.x, b.z) > GUN_ARC) o = 0;                     // out of the arc: re-laying
                else {
                    Ammo shot = shot(a, dist);
                    if (shot == Ammo.CANISTER && dist > CANISTER_RANGE) o = 0.2;          // canister ordered, out of its reach
                    else {
                        double vs = 0;
                        for (Arm ab : Arm.values()) vs += mb.bulk(ab) * shotVs(shot, form(b, ab));
                        o = vs * (slope(ta) ? HIGH_FIRE : 1) * (cover(ta) ? BAD_GROUND_GUNS : 1) * traits(a).fire(aa);
                    }
                }
            } else if (melee) {
                o = fa.melee;
                double imp = momentum(a, now);
                if (imp > 0) o *= 1 + ((aa == Arm.HORSE ? CHARGE_IMPACT_HORSE : CHARGE_IMPACT_FOOT) * traits(a).charge(aa) - 1) * imp;
                if (aa == Arm.HORSE) {
                    if (squareB) o *= CHARGE_VS_SQUARE;
                    if (a.meleeSince > 0 && (now - a.meleeSince) / 20.0 > MELEE_TIRE) o *= TIRED_HORSE;
                    if (cover(tb) || cover(ta)) o *= HORSE_WOODS;
                    else if (slope(tb)) o *= HORSE_SLOPE;
                    if (mb.has(Arm.HORSE)) {
                        double[] hla = heavyLight(a), hlb = heavyLight(b);
                        o *= 1 + (HEAVY_VS_LIGHT - 1) * (hla[0] * hlb[1] - hla[1] * hlb[0]) * mb.bulk(Arm.HORSE);
                    }
                    if (bRouting) { double pu = traits(a).pursuit(); o *= pu * PURSUIT + (1 - pu) * PURSUIT_NONE; }
                }
                if (a.loose) o *= LOOSE_MELEE;
            } else {
                o = fa.fire * traits(a).fire(aa);
                if (dist > EFFECTIVE) o *= traits(a).reach(aa);
                if (aa == Arm.FOOT) {
                    o *= dist <= POINT_BLANK ? POINT_BLANK_FIRE : dist <= EFFECTIVE ? EFFECTIVE_FIRE : 1;
                    if (a.fire == Fire.AT_WILL) o *= AT_WILL_FIRE;
                    else if (RELOAD > 1) o *= volleyBeat(a, now);
                    o *= 1 - SMOKE_AIM * a.smoke;
                    if (fa == Form.SKIRMISH && cover(ta)) o *= SKIRMISH_COVER_FIRE;
                    else if (cover(ta) && fa != Form.SKIRMISH) o *= FORMED_COVER_FIRE;
                    if (a.supply <= 0.02) o *= NO_AMMO_FIRE;
                }
                if (a.loose) o *= LOOSE_FIRE;
                // off its front only part of the formation bears (a square bears every way)
                double off = offFacing(a, b.x, b.z);
                if (fa != Form.SQUARE && off > FRONT_ARC)
                    o *= off > REAR_ARC ? REAR_FIRE : fa == Form.LINE ? LINE_OFF_ARC : OTHER_OFF_ARC;
            }
            if (formingA) o *= FORMING_DEALT;
            o *= 1 - FATIGUE_FIGHT * a.fatigue;
            out += share * o;
            // b's casualties and organisation, by what a hits it with and how b's arms stand
            double c = 0, g = 0;
            for (Arm ab : Arm.values()) {
                double bulk = mb.bulk(ab);
                if (bulk <= 0) continue;
                Form fb = form(b, ab);
                boolean formingB = forming(b, ab, now);
                double t;
                boolean charge = melee && aa == Arm.HORSE;
                if (aa == Arm.GUNS) t = fb.takenArty * (b.loose ? LOOSE_TAKEN : 1);
                else if (charge) {
                    t = formingB ? Math.max(FORMING_CHARGE, fb.takenCharge) : fb.takenCharge;
                    if (b.loose) t *= LOOSE_CHARGE;
                } else {
                    t = fb.takenFire * (b.loose ? LOOSE_TAKEN : 1);
                    if (fb == Form.SKIRMISH && cover(tb)) t *= SKIRMISH_COVER_TAKEN;
                }
                if (formingB) t *= FORMING_TAKEN;
                double og = 1;
                // horse on the flank or rear of formed foot not in square, or on foot caught changing formation: it breaks
                if (charge && ab == Arm.FOOT && fb != Form.SQUARE && (side != Side.FRONT || formingB)) {
                    t *= CAV_FLANK_DMG;
                    og *= CAV_FLANK_ORG;
                }
                c += bulk * t;
                g += bulk * t * og;
            }
            cas += share * c;
            org += share * g * traits(a).shock(aa);
        }
        // a's own fire control: volleys shake the enemy's nerve
        if (!melee && ma.has(Arm.FOOT) && a.fire == Fire.BY_RANK) org *= 1 + (BY_RANK_ORG - 1) * ma.punch(Arm.FOOT);
        double[] sm = sideMul(b, side, envelopment, now);
        cas *= sm[0];
        org *= sm[1];
        if (melee) { cas *= MELEE_RATE; org *= MELEE_RATE; }
        // the square's volleys empty the saddles of horse that charges it
        return new Blow(out, cas, org, melee, side);
    }

    /** extra casualties horse takes charging a formed square (applied to the charger) */
    public static double squareRepulse(Division charger, Division square, long now) {
        if (!formedSquare(square, now) || mix(charger).bulk(Arm.HORSE) <= 0) return 1;
        if (charger.order.type != Order.Type.CHARGE && Field.dist(charger, square) > SQUARE_BALK + 4) return 1;
        return 1 + (SQUARE_VS_HORSE - 1) * mix(charger).bulk(Arm.HORSE);
    }

    /** fire by rank: the rank fires every RELOAD seconds; the volley carries RELOAD seconds' weight (same over time) */
    static double volleyBeat(Division a, long now) {
        long sec = now / 20;
        long phase = Math.floorMod(a.id.getLeastSignificantBits(), RELOAD);
        return (sec + phase) % RELOAD == 0 ? RELOAD : 0;
    }

    // ------------------------------------------------------------------------------------------- morale and fatigue

    /** "Steady", "Wavering", "Routing" or "Shattered" */
    public static String morale(Division d) {
        if (d.shattered) return "Shattered";
        if (d.routing || d.status == Division.Status.ROUTED) return "Routing";
        return d.orgShare() < 0.5 ? "Wavering" : "Steady";
    }

    /** "Fresh", "Winded", "Tired" or "Exhausted" */
    public static String fatigue(double f) {
        return f < 0.25 ? "Fresh" : f < 0.5 ? "Winded" : f < 0.75 ? "Tired" : "Exhausted";
    }

    /** the multiplier on organisation damage d takes: a general near, a friend close, high ground; fatigue against it */
    public static double steadiness(Division d, Iterable<Division> field, Terrain ground) {
        boolean general = false, friend = false;
        for (Division f : field) {
            if (!f.nation.equals(d.nation)) continue;
            double r = Field.dist(f, d);
            if (f.general != null && (f.general.placed ? Math.hypot(f.general.x - d.x, f.general.z - d.z) : r) <= GENERAL_AURA) general = true;
            if (f != d && r <= FRIEND_NEAR && !f.routing) friend = true;
        }
        double s = (general ? GENERAL_STEADY : 1) * (friend ? FRIEND_STEADY : 1) * (slope(ground) ? HIGH_STEADY : 1) * traits(d).nerve();
        return s * (1 + FATIGUE_MORALE * d.fatigue);
    }

    /** one second of fatigue: running, marching, melee, firing or resting */
    public static void tire(Division d, boolean marching, boolean fighting, boolean melee) {
        double f = d.fatigue;
        if (marching) f += d.order.run ? TIRE_RUN : TIRE_MARCH * (d.foot == Form.COLUMN ? 0.5 : 1);
        if (melee) f += TIRE_MELEE;
        else if (fighting) f += TIRE_FIRE;
        if (!marching && !fighting) f -= REST;
        d.fatigue = Math.max(0, Math.min(1, f));
        if (d.fatigue >= 0.95 && d.order.run) d.order.run = false;      // exhausted men can't run
    }

    /** one second of smoke over a firing unit */
    public static void smoke(Division d, boolean firing) {
        double s = d.smoke - SMOKE_CLEAR;
        if (firing) s += d.fire == Fire.AT_WILL ? SMOKE_AT_WILL : SMOKE_BY_RANK;
        d.smoke = Math.max(0, Math.min(1, s));
    }

    /** the detachment's parent division's id, for a detachment; null for a division */
    public static UUID parentOf(Division d) { return d.parent; }

    // ------------------------------------------------------------------------------------------- in the world

    /** the formation its soldiers show in the world: the foot's, or the horse's for a mounted force (guns: their crews) */
    public static Form shown(Division d) {
        Mix m = mix(d);
        if (m.has(Arm.FOOT) && m.bulk(Arm.FOOT) >= m.bulk(Arm.HORSE)) return d.foot;
        if (m.has(Arm.HORSE)) return d.horse;
        return d.foot;
    }

    /** do its soldiers stand in a drill formation (line, column, square, horse) rather than skirmish by squads? */
    public static boolean formed(Division d) {
        Form f = shown(d);
        return f != Form.SKIRMISH && !d.routing && d.status != Division.Status.ROUTED;
    }

    /**
     * soldier i of n's place in the formation round the division's position, facing its way: {x, z, facing}. A line
     * is two or three ranks across its frontage ({@code Order.width} when it was given one), a column narrow and deep,
     * a square hollow with every face outward, skirmishers scattered loose; horse in line two ranks knee to knee.
     */
    public static double[] place(Division d, int i, int n) { return place(d, shown(d), i, n, 0); }

    /**
     * the same for one arm of a mixed force, its formation {@code off} blocks right of the division's position: the
     * foot in the centre, the horse on the left wing, the guns on the right (DivisionVehicles)
     */
    static double[] place(Division d, Arm arm, int i, int n, int foot) {
        if (arm == Arm.FOOT) { double[] in = Trenches.post(d, i, n); if (in != null) return in; }
        Form f = arm == Arm.GUNS ? Form.LINE : form(d, arm);
        double off = foot <= 0 || arm == Arm.FOOT ? 0 : (halfWidth(d, Arm.FOOT, foot) + WING + halfWidth(d, arm, n)) * (arm == Arm.HORSE ? -1 : 1);
        return place(d, f, i, n, off);
    }

    /** blocks between the foot and the horse or the guns beside them */
    public static double WING = 7;

    /** half the frontage n soldiers of an arm take up in its formation, blocks */
    static double halfWidth(Division d, Arm arm, int n) {
        if (n <= 0) return 0;
        double gap = d.loose ? 1.6 : 1, width = d.order.width;
        return switch (form(d, arm)) {
            case COLUMN -> 2.8 * gap;
            case HORSE_COLUMN -> 1.8 * gap;
            case SQUARE -> Math.max(2.5, Math.ceil(n / 4.0) * 0.7);
            case SKIRMISH -> width > 0 ? width / 2 : Math.ceil(n / 2.0) * 2.5 * gap;
            case CHARGE -> Math.ceil(n / 2.0) * (width > 0 ? Math.max(1.5, width / Math.ceil(n / 2.0)) : 2.5 * gap) / 2;
            default -> {
                double per = Math.max(1, Math.ceil(n / (n >= 12 ? 3.0 : 2.0)));
                yield per * (width > 0 ? Math.max(1.0, width / per) : 1.6 * gap) / 2;
            }
        };
    }

    private static double[] place(Division d, Form f, int i, int n, double off) {
        double yaw = Math.toRadians(d.facing);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw), rx = -fz, rz = fx;
        double across, back;
        float face = d.facing;
        double width = d.order.width > 0 ? d.order.width : 0;
        double gap = d.loose ? 1.6 : 1;
        switch (f) {
            case COLUMN, HORSE_COLUMN -> {
                int files = f == Form.COLUMN ? 4 : 2;
                double file = f == Form.COLUMN ? 1.4 : 1.8, deep = f == Form.COLUMN ? 1.7 : 3.2;     // a horse is long
                across = (i % files - (files - 1) / 2.0) * file * gap;
                back = (i / files) * deep * gap - (n / (double) files) * deep / 2 * gap;
            }
            case SQUARE -> {
                int side = Math.max(1, (int) Math.ceil(n / 4.0));
                double half = Math.max(2.5, side * 1.4 / 2);
                int s = i % 4, k = i / 4;
                double t = side <= 1 ? 0 : (k / (double) (side - 1) - 0.5) * 2 * half;
                double[][] sides = {{t, -half}, {half, t}, {-t, half}, {-half, -t}};   // front, right, back, left
                across = sides[s][0];
                back = sides[s][1];
                face = (float) (d.facing + new double[] {0, -90, 180, 90}[s]);    // every face looks outward
            }
            case SKIRMISH -> {
                int per = Math.max(1, (int) Math.ceil(n / 2.0));
                double sp = width > 0 ? width / per : 5 * gap;
                long h = d.id.getLeastSignificantBits() * 31 + i * 0x9E3779B97F4A7C15L;
                across = (i % per - (per - 1) / 2.0) * sp + ((h & 0xff) / 255.0 - 0.5) * 3;
                back = (i / per) * 6 + (((h >> 8) & 0xff) / 255.0 - 0.5) * 3 - 3;
            }
            case CHARGE -> {
                int per = Math.max(1, (int) Math.ceil(n / 2.0));
                double sp = width > 0 ? Math.max(1.5, width / per) : 2.5 * gap;
                across = (i % per - (per - 1) / 2.0) * sp;
                back = (i / per) * 3.4;
            }
            default -> {                                               // the line: two or three ranks
                int ranks = n >= 12 ? 3 : 2;
                int per = Math.max(1, (int) Math.ceil(n / (double) ranks));
                double sp = width > 0 ? Math.max(1.0, width / per) : 1.6 * gap;
                across = (i % per - (per - 1) / 2.0) * sp;
                back = (i / per) * 1.5 * gap;
            }
        }
        across += off;
        return new double[] {d.x + rx * across - fx * back, d.z + rz * across - fz * back, face};
    }
}
