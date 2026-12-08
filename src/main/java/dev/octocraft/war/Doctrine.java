package dev.octocraft.war;

/**
 * The choices a commander makes about how a division fights, beside where it goes: its formation on the move,
 * its stance (how hard it presses and when it gives up), the battle tactic it uses attacking or defending, and
 * its rules of engagement. Every one is a trade: what it gains it pays for somewhere else.
 */
public final class Doctrine {
    private Doctrine() {}

    /** how the division is laid out on the ground */
    public enum Formation {
        COLUMN("Column", "Strung out along the road: +30% speed, but -30% defence and caught in the flank", 1.3, 0.7, 0.9, 1.1),
        LINE("Line", "Spread across a wide front: +15% defence, -20% speed", 0.8, 1.15, 0.95, 1.0),
        WEDGE("Wedge", "Armour at the point: +15% breakthrough, -5% defence", 0.95, 0.95, 1.15, 1.0),
        ECHELON("Echelon", "Staggered back to one side: flanking attacks against it lose their bonus, -10% speed", 0.9, 1.05, 1.0, 1.0),
        DISPERSED("Dispersed", "Spread thin: artillery and air attacks do half damage, -15% attack, -10% speed", 0.9, 0.95, 0.85, 0.5),
        HEDGEHOG("All-round", "A ring facing every way: encirclement doesn't break it, +20% defence, -50% speed", 0.5, 1.2, 0.8, 1.0);

        public final String title, effect;
        public final double speed, defence, attack, bombardment;

        Formation(String title, String effect, double speed, double defence, double attack, double bombardment) {
            this.title = title; this.effect = effect; this.speed = speed; this.defence = defence; this.attack = attack; this.bombardment = bombardment;
        }
    }

    /** how hard it pushes, and at what organisation it pulls back */
    public enum Stance {
        AGGRESSIVE("Aggressive", "Engages any enemy in reach, presses home: +10% attack, falls back only at 10% organisation", 1.1, 0.10),
        BALANCED("Balanced", "Fights what comes at it and what it is sent against; falls back at 25% organisation", 1.0, 0.25),
        CAUTIOUS("Cautious", "Spares its men: -15% attack, -25% casualties, falls back at 50% organisation", 0.85, 0.50);

        public final String title, effect;
        public final double attack, retreatAt;

        Stance(String title, String effect, double attack, double retreatAt) {
            this.title = title; this.effect = effect; this.attack = attack; this.retreatAt = retreatAt;
        }
    }

    /** the battle plan it uses; attack tactics apply while attacking, defence ones while being attacked */
    public enum Tactic {
        // attack
        STANDARD_ATTACK(true, "Standard attack", "Fire and movement by the book: no bonuses, no penalties"),
        ASSAULT(true, "Assault", "Straight at them: +20% attack, +30% casualties on both sides"),
        INFILTRATION(true, "Infiltration", "Small groups through the gaps: ignores half the enemy's dug-in bonus; infantry only, -20% speed"),
        SHOCK(true, "Armoured shock", "Tanks punch through: +30% breakthrough and +20% attack if half the line is armour, else -10%"),
        ENVELOPMENT(true, "Envelopment", "Pin the front, hook round the flank: doubles the flanking bonus, -10% attack from the front"),
        SUPPRESSION(true, "Suppressive fire", "Guns and machine guns keep their heads down: +40% organisation damage, -40% casualties dealt and taken"),
        RECON_IN_FORCE(true, "Recon in force", "Probe and pull back: -30% attack, -50% losses, reveals the enemy's strength"),
        // defence
        STANDARD_DEFENCE(false, "Standard defence", "Holds while it can, falls back when its stance says so"),
        HOLD(false, "Hold at all costs", "No step back: never falls back until broken, +10% defence, +30% casualties"),
        ELASTIC(false, "Elastic defence", "Give ground and hit back: falls back at 50% organisation, attackers lose 20% more organisation"),
        COUNTERATTACK(false, "Counterattack", "Strike the attacker when he is spent: +30% attack once the attacker is under 40% organisation"),
        AMBUSH(false, "Ambush", "Hidden in cover holding its fire: the first minute of a battle does double damage (woods and towns only)"),
        DELAY(false, "Delaying action", "Trade ground for time: -40% casualties taken, -30% attack, falls back at 60% organisation");

        public final boolean attack;
        public final String title, effect;

        Tactic(boolean attack, String title, String effect) {
            this.attack = attack; this.title = title; this.effect = effect;
        }
    }

    /** when it opens fire */
    public enum Roe {
        FIRE_AT_WILL("Fire at will", "Engages anything hostile in range"),
        RETURN_FIRE("Return fire", "Fires only when fired on"),
        HOLD_FIRE("Hold fire", "Keeps hidden and silent; an ambush needs it");

        public final String title, effect;

        Roe(String title, String effect) { this.title = title; this.effect = effect; }
    }

    public static <E extends Enum<E>> E parse(Class<E> c, String s, E fallback) {
        try { return Enum.valueOf(c, s); } catch (Exception e) { return fallback; }
    }
}
