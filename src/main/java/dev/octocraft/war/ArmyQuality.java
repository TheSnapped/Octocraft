package dev.octocraft.war;

/**
 * How well an army design is drilled, armed and filled: the three dials that make the same roster a cheap horde or an
 * expensive elite. Every number of the trade-off lives here (the designer shows them, {@link DivisionStats} applies
 * them, the treasury charges them).
 *
 * <ul>
 *   <li><b>Training</b>: raw recruits are quick and cheap but brittle and slow to load; veterans take twice as long
 *   and cost much more, but hold and shoot far better.</li>
 *   <li><b>Arms</b>: old smoothbore muskets (rifles swapped for muskets in the bill) are cheap and easy to find, but
 *   short-ranged and slow; picked arms and good remounts cost more coins and spare gun parts.</li>
 *   <li><b>Strength</b>: understrength companies (6 of 8 men) are cheap and small; war-strength companies (10 of 8) are
 *   big. Men, kit, firepower and staying power scale with it; morale doesn't.</li>
 * </ul>
 * Supply (ammunition, food, fodder, war.Logistics) scales with men raised, horses and guns, never with the number of
 * units, so a large army of small companies costs no more to feed than the same men in fewer.
 */
public record ArmyQuality(Training training, Arms arms, Strength strength) {
    public static final ArmyQuality STANDARD = new ArmyQuality(Training.DRILLED, Arms.STANDARD, Strength.FULL);

    public enum Training {
        RAW("Raw recruits", 0.5, 0.6, 0.8, 0.70, 0.85, 0.90, 1.30, 0.8, 0,
                "Half the training time, 60% of the cost; -30% morale, -15% attack, slow and wild fire"),
        DRILLED("Drilled", 1, 1, 1, 1, 1, 1, 1, 1, 0, "Regulars: the standard"),
        VETERAN("Veteran cadre", 2.0, 1.8, 1.3, 1.25, 1.15, 1.10, 0.85, 1.2, 0.25,
                "Twice the training time, 180% of the cost and 130% of the pay; +25% morale, +15% attack, +10% defence, quicker and truer fire");

        public final String title, tip;
        public final double time, cost, upkeep, morale, attack, defence, reload, accuracy, xp;

        Training(String title, double time, double cost, double upkeep, double morale, double attack, double defence, double reload,
                 double accuracy, double xp, String tip) {
            this.title = title; this.time = time; this.cost = cost; this.upkeep = upkeep; this.morale = morale;
            this.attack = attack; this.defence = defence; this.reload = reload; this.accuracy = accuracy; this.xp = xp; this.tip = tip;
        }
    }

    public enum Arms {
        OLD("Old smoothbores", 0.6, 0.75, 0.6, 2.2, 0.95,
                "Muskets instead of rifles, old guns and nags: 60% of the cost, easy to find; -25% attack, 60% of the range, slow loading, -5% speed"),
        STANDARD("Standard issue", 1, 1, 1, 1, 1, "The nation's issue rifles, guns and remounts"),
        FINE("Picked arms", 1.5, 1.15, 1.15, 0.9, 1.05,
                "Picked rifles, rifled guns and good remounts: 150% of the cost and spare gun parts; +15% attack and range, +5% speed");

        public final String title, tip;
        public final double cost, attack, range, reload, speed;

        Arms(String title, double cost, double attack, double range, double reload, double speed, String tip) {
            this.title = title; this.cost = cost; this.attack = attack; this.range = range; this.reload = reload; this.speed = speed; this.tip = tip;
        }
    }

    public enum Strength {
        UNDER("Understrength", 0.75, "6 men in 8: cheaper and smaller; firepower and staying power fall with the men"),
        FULL("Full strength", 1.0, "The establishment strength"),
        WAR("War strength", 1.25, "10 men in 8: bigger companies, more of everything, and more mouths to feed");

        public final String title, tip;
        public final double men;

        Strength(String title, double men, String tip) { this.title = title; this.men = men; this.tip = tip; }
    }

    /** spare gun parts the picked arms need, per this many rifles */
    public static final int FINE_RIFLES_PER_PART = 4;

    public boolean standard() { return equals(STANDARD); }

    /** men in a company of {@code base} at this strength */
    public int men(int base) { return Math.max(1, (int) Math.round(base * strength.men)); }

    /** the wire and save form, "TRAINING|ARMS|STRENGTH" ("" = standard) */
    public String encode() { return standard() ? "" : training.name() + "|" + arms.name() + "|" + strength.name(); }

    public static ArmyQuality parse(String s) {
        if (s == null || s.isEmpty()) return STANDARD;
        String[] p = s.split("\\|");
        return new ArmyQuality(p.length > 0 ? Doctrine.parse(Training.class, p[0], Training.DRILLED) : Training.DRILLED,
                p.length > 1 ? Doctrine.parse(Arms.class, p[1], Arms.STANDARD) : Arms.STANDARD,
                p.length > 2 ? Doctrine.parse(Strength.class, p[2], Strength.FULL) : Strength.FULL);
    }

    public String label() { return training.title + ", " + arms.title.toLowerCase() + ", " + strength.title.toLowerCase(); }
}
