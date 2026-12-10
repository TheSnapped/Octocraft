package dev.octocraft.town;

/**
 * Citizens use luxuries from the stockpile like they eat food ({@link Food}): tobacco, coffee, tea, sugar, spices,
 * wine, rum, cocoa, silk, opium (the "luxury" building supply: data/octocraft/building_supply/luxury.json).
 * {@link #PER_PERSON_PER_MINUTE} units each. Supplied, the town's satisfaction (0..1) rises over two minutes; without,
 * it fades over four. A satisfied town is happier (up to {@link #HAPPINESS} points); going without costs nothing
 * beyond the bonus.
 */
public final class Luxuries {
    public static final String SUPPLY = "luxury";
    public static final double PER_PERSON_PER_MINUTE = 0.05;
    public static final int HAPPINESS = 12;
    private static final double RISE = 120, FALL = 240;

    /** one second of use */
    public static void use(TownState st) {
        Defs.Supply lux = Defs.SUPPLIES.server().get(SUPPLY);
        if (lux == null || st.population <= 0) {
            st.luxury = Math.max(0, st.luxury - 1 / FALL);
            return;
        }
        st.luxAcc += st.population * PER_PERSON_PER_MINUTE / 60;
        boolean had = true;
        if (st.luxAcc >= 1) {
            int due = (int) st.luxAcc;
            int got = st.takeSupply(lux, due);
            st.luxAcc -= got;
            if (got < due) {
                had = false;
                st.luxAcc = Math.min(st.luxAcc, 1);
            }
        }
        st.luxury = had ? Math.min(1, st.luxury + 1 / RISE) : Math.max(0, st.luxury - 1 / FALL);
    }

    /** happiness points from luxuries */
    public static int bonus(TownState st) {
        return (int) Math.round(HAPPINESS * st.luxury);
    }

    private Luxuries() {}
}
