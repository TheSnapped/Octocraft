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
 *   <li>{@code serves}: people a service building covers for its happiness need ({@link #NEEDS}: clinic = healthcare...)</li>
 *   <li>{@code happiness}: flat happiness points (negative for a nuisance, e.g. heavy industry)</li>
 *   <li>{@code power}: megawatts supplied (a plant with a production line only while it is fuelled)</li>
 * </ul>
 * Unknown keys are kept and summed too, so new systems can add their own without touching this list.
 *
 * <p>Happiness (0..100) is one score made of named needs ({@link #NEEDS}). Each need is covered 0..1 and is worth up
 * to its bonus when covered; while it isn't, it costs up to its malus. The service needs (healthcare, order,
 * education, faith and leisure, food variety) are expected only of a grown town: their malus scales from nothing at
 * {@link #EXPECT_FROM} people to full at {@link #EXPECT_FULL}. On top: unemployment up to -30, overcrowding -30, the
 * nation's laws, an unpaid treasury -10 and the buildings' flat {@code happiness} effects. Above 50 the town grows,
 * below 30 people leave.
 */
public final class TownStats {
    public static final String HOUSING = "housing", JOBS = "jobs", STORAGE = "storage",
            SERVES = "serves", HAPPINESS = "happiness",
            SOLDIERS = "soldiers";

    /** happiness with every need at nothing (a fed town of a few families sits just over the growth line) */
    public static final double BASE = 45;
    /** people from which the service needs are expected, and at which they count in full */
    public static final int EXPECT_FROM = 12, EXPECT_FULL = 60;

    /**
     * A happiness need. {@code types}: building ids (paths) that cover it, each for its {@code serves} people;
     * empty for the needs worked out otherwise (food, variety, luxuries). {@code expected}: its malus scales with the
     * town's size.
     */
    public record Need(String key, String label, double bonus, double malus, boolean expected, java.util.Set<String> types) {}

    public static final java.util.List<Need> NEEDS = java.util.List.of(
            new Need("food", "Enough food", 10, 30, false, java.util.Set.of()),
            new Need("variety", "Food variety", 8, 4, true, java.util.Set.of()),
            new Need("health", "Healthcare", 8, 5, true, java.util.Set.of("clinic")),
            new Need("order", "Order", 6, 4, true, java.util.Set.of("police_station")),
            new Need("education", "Education", 6, 3, true, java.util.Set.of("school")),
            new Need("leisure", "Faith and leisure", 10, 5, true, java.util.Set.of("church", "pub", "park", "workers_canteen", "market")),
            new Need("luxuries", "Luxuries", Luxuries.HAPPINESS, 0, false, java.util.Set.of()));

    /** distinct foods eaten lately for the variety need in full */
    public static final int VARIETY_FULL = 4;

    public int population, housing, jobs, employed, storage, stored;
    /** bonded workers (slavery), and how many of them have a place on a plantation or in a mine */
    public int enslaved, bondedWorking;
    /** 0..100. Above 50 the town grows, below 30 people leave. */
    public int happiness;
    /** per need ({@link #NEEDS} order): coverage 0..100 and the happiness points it gives (negative: a malus) */
    public int[] needCover = new int[NEEDS.size()], needPoints = new int[NEEDS.size()];
    /** the other parts of happiness, in points: unemployment, overcrowding, laws and treasury, building effects */
    public int jobless, crowding, laws, buildings;
    /** distinct foods eaten lately */
    public int variety;
    public int sites;
    /** Megawatts: available from power plants, and drawn by production lines. */
    public int power, powerUsed;
    /** Food units in the stockpile, eaten per minute; hunger 0..100 %. */
    public int food, foodPerMinute, hunger;
    /** soldiers the town's barracks house (building effect {@code soldiers}) */
    public int barracks;

    /** how much a need's malus counts at this population (0 small .. 1 grown) */
    public static double expectation(int population) {
        return Math.max(0, Math.min(1, (population - EXPECT_FROM) / (double) (EXPECT_FULL - EXPECT_FROM)));
    }

    /** a need's points at a coverage (0..1) */
    public static double points(Need n, double cover, int population) {
        double miss = n.malus() * (1 - cover) * (n.expected() ? expectation(population) : 1);
        return n.bonus() * cover - miss;
    }

    /**
     * Happiness from its parts: {@code cover} per need (NEEDS order), {@code flat} the laws, treasury and building
     * effects. Fills the need breakdown and returns the score. Tuning constants are inline on purpose: change them here.
     */
    public int happiness(double[] cover, double flat) {
        return happiness(cover, flat, 1);
    }

    /** {@code expectScale}: the services are expected only of a town this many times larger (a landmark: 1.25) */
    public int happiness(double[] cover, double flat, double expectScale) {
        if (population == 0) return happiness = 60;
        double h = BASE + flat;
        int expectPop = (int) Math.round(population / Math.max(0.1, expectScale));
        for (int i = 0; i < NEEDS.size(); i++) {
            double c = Math.max(0, Math.min(1, cover[i]));
            double p = points(NEEDS.get(i), c, expectPop);
            needCover[i] = (int) Math.round(c * 100);
            needPoints[i] = (int) Math.round(p);
            h += p;
        }
        double unemployed = Math.max(0, population - (employed - bondedWorking)) / (double) population;
        jobless = (int) Math.round(-unemployed * 30);                 // no work: up to -30
        crowding = population > housing ? -30 : 0;                     // overcrowding
        h += jobless + crowding;
        return happiness = (int) Math.max(0, Math.min(100, Math.round(h)));
    }

    /** the needs not fully met, for chat ("lacking Healthcare 40%, Order 0%"), or "every need met" */
    public String needsText() {
        java.util.List<String> lack = new java.util.ArrayList<>();
        for (int i = 0; i < NEEDS.size(); i++)
            if (needCover[i] < 100) lack.add(NEEDS.get(i).label() + " " + needCover[i] + "%");
        return lack.isEmpty() ? "every need met" : "lacking " + String.join(", ", lack);
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("pop", population);
        t.putInt("bonded", enslaved);
        t.putInt("bondedWork", bondedWorking);
        t.putInt("housing", housing);
        t.putInt("jobs", jobs);
        t.putInt("employed", employed);
        t.putInt("storage", storage);
        t.putInt("stored", stored);
        t.putInt("happy", happiness);
        t.putIntArray("needCover", needCover);
        t.putIntArray("needPoints", needPoints);
        t.putIntArray("parts", new int[]{jobless, crowding, laws, buildings, variety});
        t.putInt("sites", sites);
        t.putInt("power", power);
        t.putInt("powerUsed", powerUsed);
        t.putInt("food", food);
        t.putInt("foodMin", foodPerMinute);
        t.putInt("hunger", hunger);
        t.putInt("barracks", barracks);
        return t;
    }

    public static TownStats load(CompoundTag t) {
        TownStats s = new TownStats();
        s.population = t.getInt("pop");
        s.enslaved = t.getInt("bonded");
        s.bondedWorking = t.getInt("bondedWork");
        s.housing = t.getInt("housing");
        s.jobs = t.getInt("jobs");
        s.employed = t.getInt("employed");
        s.storage = t.getInt("storage");
        s.stored = t.getInt("stored");
        s.happiness = t.getInt("happy");
        int[] c = t.getIntArray("needCover"), p = t.getIntArray("needPoints");
        if (c.length == NEEDS.size()) s.needCover = c;
        if (p.length == NEEDS.size()) s.needPoints = p;
        int[] parts = t.getIntArray("parts");
        if (parts.length == 5) {
            s.jobless = parts[0];
            s.crowding = parts[1];
            s.laws = parts[2];
            s.buildings = parts[3];
            s.variety = parts[4];
        }
        s.sites = t.getInt("sites");
        s.power = t.getInt("power");
        s.powerUsed = t.getInt("powerUsed");
        s.food = t.getInt("food");
        s.foodPerMinute = t.getInt("foodMin");
        s.hunger = t.getInt("hunger");
        s.barracks = t.getInt("barracks");
        return s;
    }
}
