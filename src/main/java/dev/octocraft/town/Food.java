package dev.octocraft.town;

import java.util.ArrayList;
import java.util.List;

/**
 * Citizens eat from the stockpile: {@link #PER_PERSON_PER_MINUTE} food units each, times the foodConsumption
 * config (default 0.5, so 0.1 a minute) (the "food" building supply: bread, meat, fish, foraged berries...). Meals
 * go round the foods in the stockpile one item at a time, so a town with bread, fish and cheese eats all three; what
 * was eaten lately is remembered ({@link TownState#eaten}) for the food-variety need of happiness ({@link #variety}).
 * Bonded workers eat {@link #BONDED_RATION} rations each: theirs and their guards' share.
 * <p>
 * When the stockpile can't feed everyone the town goes hungry: hunger (0..1) rises over two minutes and falls again
 * over one once food is back. Hungry towns don't grow, are unhappier and everyone works slower ({@link #workFactor});
 * nobody starves to death.
 */
public final class Food {
    public static final String SUPPLY = "food";
    public static final double PER_PERSON_PER_MINUTE = 0.2;
    /** rations a bonded worker costs: their own and a share of the guards over them */
    public static final double BONDED_RATION = 1.5;
    /** seconds of shortage until full hunger, and of eating until it is gone */
    private static final double RISE = 120, FALL = 60;
    /** what was eaten fades from memory: about this many seconds */
    private static final double MEMORY = 600;

    /** one second of eating */
    public static void eat(TownState st) {
        Defs.Supply food = Defs.SUPPLIES.server().get(SUPPLY);
        double fade = Math.exp(-1 / MEMORY);
        st.eaten.replaceAll((k, v) -> v * fade);
        st.eaten.values().removeIf(v -> v < 0.05);
        if (food == null || st.population + st.enslaved <= 0) {
            st.hunger = 0;
            return;
        }
        st.foodAcc += perMinute(st) / 60;
        boolean shortage = false;
        if (st.foodAcc >= 1) {
            int due = (int) st.foodAcc;
            int got = serve(st, food, due);            // a loaf can cover more than is due: the rest is credit
            st.foodAcc -= got;
            if (got < due) {
                shortage = true;
                st.foodAcc = Math.min(st.foodAcc, 1);    // hunger isn't owed: meals missed are missed
            }
        }
        st.hunger = shortage ? Math.min(1, st.hunger + 1 / RISE) : Math.max(0, st.hunger - 1 / FALL);
    }

    /** takes food worth {@code due} units, one item at a time round the foods in stock; returns the units taken */
    static int serve(TownState st, Defs.Supply food, int due) {
        List<String> foods = new ArrayList<>();
        for (var e : st.stockpile.entrySet())
            if (st.spare(e.getKey()) > 0 && !st.keptFromPeople.contains(e.getKey()) && food.value(TownState.item(e.getKey())) > 0) foods.add(e.getKey());
        int got = 0;
        while (got < due && !foods.isEmpty()) {
            String k = foods.get(Math.floorMod(st.foodTurn++, foods.size()));
            int v = food.value(TownState.item(k));
            if (st.take(TownState.item(k), 1) <= 0) {
                foods.remove(k);
                continue;
            }
            got += v;
            st.eaten.merge(k, (double) v, Double::sum);
            st.consumed(k, 1);
            if (st.spare(k) <= 0) foods.remove(k);
        }
        return got;
    }

    /** distinct foods eaten lately: those with at least a twentieth of what was eaten */
    public static int variety(TownState st) {
        double total = 0;
        for (double v : st.eaten.values()) total += v;
        if (total <= 0) return 0;
        int n = 0;
        for (double v : st.eaten.values()) if (v >= Math.max(0.5, total / 20)) n++;
        return n;
    }

    /** speed of all work (building, gathering, production, carrying): 1 fed, 0.5 starving; luxuries add up to 10 % */
    public static double workFactor(TownState st) {
        // hungry people work slower; public services (schools, clinics) make them more skilled; a town with its
        // tobacco, coffee and tea works with a will
        return (1 - 0.5 * st.hunger) * Math.max(0.5, 1 + st.law(dev.octocraft.world.law.Mod.WORKER_SKILL))
                * (1 + Luxuries.WORK_BONUS * st.luxury);
    }

    /** food units the town eats a minute: its people and its bonded workers (with their guards' share) */
    public static double perMinute(TownState st) {
        return (st.population + st.enslaved * BONDED_RATION) * rate();
    }

    /** food units eaten per minute by {@code population} free people */
    public static double perMinute(int population) {
        return population * rate();
    }

    /** food units one person eats a minute: the old rate scaled by the foodConsumption config */
    public static double rate() {
        return PER_PERSON_PER_MINUTE * dev.octocraft.OctoConfig.FOOD_CONSUMPTION.get();
    }

    private Food() {}
}
