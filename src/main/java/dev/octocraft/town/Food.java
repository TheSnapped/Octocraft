package dev.octocraft.town;

/**
 * Citizens eat from the stockpile: {@link #PER_PERSON_PER_MINUTE} food units each, times the foodConsumption
 * config (default 0.5, so 0.1 a minute) (the "food" building supply:
 * bread, meat, fish, foraged berries...). When the stockpile can't feed everyone the town goes hungry: hunger
 * (0..1) rises over two minutes and falls again over one once food is back. Hungry towns don't grow, are
 * unhappier and everyone works slower ({@link #workFactor}); nobody starves to death.
 */
public final class Food {
    public static final String SUPPLY = "food";
    public static final double PER_PERSON_PER_MINUTE = 0.2;
    /** seconds of shortage until full hunger, and of eating until it is gone */
    private static final double RISE = 120, FALL = 60;

    /** one second of eating */
    public static void eat(TownState st) {
        Defs.Supply food = Defs.SUPPLIES.server().get(SUPPLY);
        if (food == null || st.population + st.enslaved <= 0) {
            st.hunger = 0;
            return;
        }
        st.foodAcc += perMinute(st.population + st.enslaved) / 60;
        boolean shortage = false;
        if (st.foodAcc >= 1) {
            int due = (int) st.foodAcc;
            int got = st.takeSupply(food, due);        // a loaf can cover more than is due: the rest is credit
            st.foodAcc -= got;
            if (got < due) {
                shortage = true;
                st.foodAcc = Math.min(st.foodAcc, 1);    // hunger isn't owed: meals missed are missed
            }
        }
        st.hunger = shortage ? Math.min(1, st.hunger + 1 / RISE) : Math.max(0, st.hunger - 1 / FALL);
    }

    /** speed of all work (building, gathering, production, hauling): 1 fed, 0.5 starving */
    public static double workFactor(TownState st) {
        // hungry people work slower; public services (schools, clinics) make them more skilled
        return (1 - 0.5 * st.hunger) * Math.max(0.5, 1 + st.law(dev.octocraft.world.law.Mod.WORKER_SKILL));
    }

    /** food units eaten per minute */
    public static double perMinute(int population) {
        return population * rate();
    }

    /** food units one person eats a minute: the old rate scaled by the foodConsumption config */
    public static double rate() {
        return PER_PERSON_PER_MINUTE * dev.octocraft.OctoConfig.FOOD_CONSUMPTION.get();
    }

    private Food() {}
}
