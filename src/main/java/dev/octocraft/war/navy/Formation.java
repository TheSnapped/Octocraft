package dev.octocraft.war.navy;

/** How a fleet's ships sail together: each ship's place from the leading one, in ship's lengths (with a gap) astern and to starboard. */
public enum Formation {
    WEDGE("Wedge", "The flagship at the point, the others spread back on both sides"),
    COLUMN("Column", "One behind the other: best for rivers and narrow straits"),
    DOUBLE("Double column", "Two lines side by side"),
    ABREAST("Line abreast", "Side by side: the widest lookout"),
    ECHELON("Echelon", "A slanting line, each ship behind and to the right of the next"),
    DIAMOND("Diamond", "Groups of four: one ahead, one on each side, one astern");

    public final String title, tip;

    Formation(String title, String tip) {
        this.title = title;
        this.tip = tip;
    }

    /** across a slanting line two ships this far astern and abeam of each other are a whole length apart */
    private static final double SLANT = 0.72;

    /** {astern, to starboard} of the i-th ship (0 leads) */
    public double[] place(int i) {
        if (i == 0) return new double[] {0, 0};
        int k = (i + 1) / 2, side = i % 2 == 1 ? 1 : -1;
        return switch (this) {
            case WEDGE -> new double[] {k * SLANT, side * k * SLANT};
            case COLUMN -> new double[] {i, 0};
            case DOUBLE -> new double[] {i / 2, i % 2};
            case ABREAST -> new double[] {0, side * k};
            case ECHELON -> new double[] {i * SLANT, i * SLANT};
            case DIAMOND -> {
                double back = i / 4 * 2.5;
                yield switch (i % 4) {
                    case 0 -> new double[] {back, 0};
                    case 1 -> new double[] {back + SLANT, SLANT};
                    case 2 -> new double[] {back + SLANT, -SLANT};
                    default -> new double[] {back + 2 * SLANT, 0};
                };
            }
        };
    }

    public static Formation of(String name) {
        for (Formation f : values()) if (f.name().equals(name)) return f;
        return WEDGE;
    }
}
