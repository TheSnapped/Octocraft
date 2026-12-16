package dev.octocraft.town;

/**
 * Citizens use luxuries from the stockpile like they eat food ({@link Food}): tobacco, coffee, tea, sugar, spices,
 * wine, rum, cocoa, silk, opium (the "luxury" building supply: data/octocraft/building_supply/luxury.json).
 * {@link #PER_PERSON_PER_MINUTE} units each (0.1: a town of 100 goes through about 10 units, some 5 pieces, a
 * minute; it was three times that until 0.3.4). Goods the player keeps from them ({@link TownState#keptFromPeople}) they leave. Supplied, the town's satisfaction (0..1) rises over two minutes; without, it fades over four. A satisfied
 * town is happier (up to {@link #HAPPINESS} points, the "luxuries" need of happiness) and works up to
 * {@link #WORK_BONUS} faster (Food.workFactor).
 */
public final class Luxuries {
    public static final String SUPPLY = "luxury";
    public static final double PER_PERSON_PER_MINUTE = 0.1;
    public static final int HAPPINESS = 12;
    /** work speed added by a fully satisfied town */
    public static final double WORK_BONUS = 0.1;
    private static final double RISE = 120, FALL = 240;

    /** one second of use */
    public static void use(TownState st) {
        Defs.Supply lux = Defs.SUPPLIES.server().get(SUPPLY);
        if (lux == null || st.population <= 0) {
            st.luxury = Math.max(0, st.luxury - 1 / FALL);
            return;
        }
        st.luxAcc += st.population * PER_PERSON_PER_MINUTE / 60;
        boolean had;
        if (st.luxAcc >= 1) {
            int due = (int) st.luxAcc;
            int got = st.takeSupply(lux, due, (k, n) -> st.consumed(k, n), st::peopleMayUse);
            st.luxAcc -= got;
            had = got >= due;
            if (!had) st.luxAcc = Math.min(st.luxAcc, 1);
        } else {
            had = st.luxAcc <= 0 || st.peopleSupply(lux) > 0;     // nothing due this second: satisfied while there's some (or credit)
        }
        st.luxury = had ? Math.min(1, st.luxury + 1 / RISE) : Math.max(0, st.luxury - 1 / FALL);
    }

    /** happiness points from luxuries */
    public static int bonus(TownState st) {
        return (int) Math.round(HAPPINESS * st.luxury);
    }

    private Luxuries() {}
}
