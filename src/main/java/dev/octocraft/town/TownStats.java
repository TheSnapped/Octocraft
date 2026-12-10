package dev.octocraft.town;

import net.minecraft.nbt.CompoundTag;

/**
 * The town's derived numbers, recomputed every second from its completed buildings. All the formulas
 * live here so they are easy to find and tune.
 *
 * <p>Known building effect keys (in building JSON {@code "effects"}):
 * <ul>
 *   <li>{@code housing}: citizens the building houses</li>
 *   <li>{@code jobs}: extra non-production jobs (production jobs come from {@code production.workers})</li>
 *   <li>{@code storage}: stockpile capacity in items</li>
 *   <li>{@code quality_of_life}: citizens a service building serves (canteen, clinic...)</li>
 *   <li>{@code happiness}: flat happiness bonus (negative for a penalty, e.g. heavy industry)</li>
 *   <li>{@code power}: megawatts supplied (a plant with a production line only while it is fuelled)</li>
 * </ul>
 * Unknown keys are kept and summed too, so new systems can add their own without touching this list.
 */
public final class TownStats {
    public static final String HOUSING = "housing", JOBS = "jobs", STORAGE = "storage",
            QUALITY_OF_LIFE = "quality_of_life", HAPPINESS = "happiness",
            SOLDIERS = "soldiers";

    public int population, housing, jobs, employed, storage, stored;
    /** bonded workers (slavery) */
    public int enslaved;
    /** 0..100: share of citizens covered by services. */
    public int qualityOfLife;
    /** 0..100. Above 50 the town grows, below 30 people leave. */
    public int happiness;
    public int sites;
    /** Megawatts: available from power plants, and drawn by production lines. */
    public int power, powerUsed;
    /** Food units in the stockpile, eaten per minute; hunger 0..100 %. */
    public int food, foodPerMinute, hunger;
    /** Haulers under way, and about how many the town's flows need. */
    public int haulBusy, haulNeeded;
    /** soldiers the town's barracks house (building effect {@code soldiers}) */
    public int barracks;

    /** Happiness from its parts. Tuning constants are inline on purpose: change them here. */
    public static int happiness(int population, int housing, int employed, int jobsWanted, int qol, double bonus) {
        if (population == 0) return 60;
        double h = 30                                     // baseline
                + qol * 0.5                               // services: up to +50
                + bonus;                                  // building effects
        double unemployed = Math.max(0, population - employed) / (double) population;
        h -= unemployed * 30;                             // no work: up to -30
        if (population > housing) h -= 30;               // overcrowding
        // hunger is applied by the caller (TownService.recompute): -30 at worst
        return (int) Math.max(0, Math.min(100, Math.round(h)));
    }

    /** Quality of life: services coverage, 0..100. */
    public static int qualityOfLife(int population, double served) {
        if (population == 0) return 50;
        return (int) Math.min(100, Math.round(served * 100.0 / population));
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("pop", population);
        t.putInt("bonded", enslaved);
        t.putInt("housing", housing);
        t.putInt("jobs", jobs);
        t.putInt("employed", employed);
        t.putInt("storage", storage);
        t.putInt("stored", stored);
        t.putInt("qol", qualityOfLife);
        t.putInt("happy", happiness);
        t.putInt("sites", sites);
        t.putInt("power", power);
        t.putInt("powerUsed", powerUsed);
        t.putInt("food", food);
        t.putInt("foodMin", foodPerMinute);
        t.putInt("hunger", hunger);
        t.putInt("haulBusy", haulBusy);
        t.putInt("haulNeeded", haulNeeded);
        t.putInt("barracks", barracks);
        return t;
    }

    public static TownStats load(CompoundTag t) {
        TownStats s = new TownStats();
        s.population = t.getInt("pop");
        s.enslaved = t.getInt("bonded");
        s.housing = t.getInt("housing");
        s.jobs = t.getInt("jobs");
        s.employed = t.getInt("employed");
        s.storage = t.getInt("storage");
        s.stored = t.getInt("stored");
        s.qualityOfLife = t.getInt("qol");
        s.happiness = t.getInt("happy");
        s.sites = t.getInt("sites");
        s.power = t.getInt("power");
        s.powerUsed = t.getInt("powerUsed");
        s.food = t.getInt("food");
        s.foodPerMinute = t.getInt("foodMin");
        s.hunger = t.getInt("hunger");
        s.haulBusy = t.getInt("haulBusy");
        s.haulNeeded = t.getInt("haulNeeded");
        s.barracks = t.getInt("barracks");
        return s;
    }
}
