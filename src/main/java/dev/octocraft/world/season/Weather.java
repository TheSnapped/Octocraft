package dev.octocraft.world.season;

import dev.octocraft.world.MapScale;
import java.util.Arrays;

/**
 * The regional weather field: where it rains, snows or storms, as a pure function of block x/z and the overworld day
 * time (server and clients agree without syncing anything).
 *
 * <p>A smooth value noise in space and time (weather systems about {@link #CELL} blocks across, changing over
 * {@link #PERIOD} ticks, drifting east at {@link #DRIFT} blocks a tick) is turned into an even 0..1 value through its
 * own measured distribution; it rains where that value is above 1 - the climate's rain chance for the place and the
 * time of year ({@link Climate#rainChance}). So a zone with a 30 % chance has rain over about 30 % of its area at any
 * time, in patches that come and go; the monsoon's 75 % is most of India in July, the savanna's 0 % is none in its dry
 * season. A second, slower noise gives cold and warm spells ({@link #spell}).
 */
public final class Weather {
    /** blocks: the size of a rain area */
    public static final double CELL = 640;
    /** ticks: how fast rain areas form and break up */
    public static final double PERIOD = 9600;
    /** blocks a tick: the weather drifts east */
    public static final double DRIFT = 0.015;
    /** spells (cold snaps, warm days): bigger and slower */
    public static final double SPELL_CELL = 1500, SPELL_PERIOD = 48000;
    private static final long SEED = 0x0C7C_5EA5_0A5L, SPELL_SEED = 0x5BE1_1C01_DL;
    /** the noise's measured distribution, to make its value even 0..1 */
    private static final double[] CDF = new double[4096];

    static {
        long h = 12345;
        for (int i = 0; i < CDF.length; i++) {
            h = mix(h + 0x9E3779B97F4A7C15L);
            double x = (h & 0xFFFFF) * 3.7, z = ((h >>> 20) & 0xFFFFF) * 3.7, t = ((h >>> 40) & 0xFFFFF) * 11.3;
            CDF[i] = raw(x / CELL, z / CELL, t / PERIOD, SEED);
        }
        Arrays.sort(CDF);
    }

    private Weather() {}

    /**
     * the weather at a place: {@code chance} the climate's rain chance there now, {@code raining}, {@code intensity} 0..1
     * (light at the edge of a rain area, heavy at its heart), {@code thunder} (a storm at the heart of a heavy one)
     */
    public record Sample(double chance, double value, boolean raining, double intensity, boolean thunder) {}

    public static Sample at(double x, double z, long dayTime) {
        int s = MapScale.scale();
        double lon = MapScale.lon(x, s), lat = MapScale.lat(z, s);
        return at(x, z, lon, lat, dayTime);
    }

    public static Sample at(double x, double z, double lon, double lat, long dayTime) {
        Climate.Zone w = Climate.base(lon, lat);
        double yf = Calendar.yearFraction(dayTime);
        double p = Climate.rainChance(w, lat, yf);
        double u = value(x, z, dayTime);
        boolean rain = p > 0.001 && u > 1 - p;
        if (!rain) return new Sample(p, u, false, 0, false);
        double f = (u - (1 - p)) / p;                             // 0 at the edge .. 1 at the heart
        double intensity = Math.min(1, 0.25 + f);
        boolean thunder = f > 1 - thunderShare(w, Climate.localMonth(Calendar.of(dayTime).month(), lat));
        return new Sample(p, u, true, intensity, thunder);
    }

    /** the share of the rain that comes as thunderstorms */
    static double thunderShare(Climate.Zone w, int northMonth) {
        boolean summer = northMonth >= 5 && northMonth <= 7;
        return switch (w) {
            case RAINFOREST, SAVANNA, MONSOON -> 0.35;
            case CONTINENTAL -> summer ? 0.25 : 0.0;
            case OCEANIC, HIGHLAND -> summer ? 0.12 : 0.03;
            case MEDITERRANEAN -> northMonth >= 8 && northMonth <= 10 ? 0.2 : 0.05;
            case ARID -> 0.2;
            case POLAR -> 0.0;
        };
    }

    /** the rain field's even 0..1 value at x/z, day time t */
    public static double value(double x, double z, long t) {
        return even(raw((x - DRIFT * t) / CELL, z / CELL, t / PERIOD, SEED));
    }

    /** the spell field (0..1, 0.5 = an ordinary day; low = a cold snap) at x/z, day time t */
    public static double spell(double x, double z, long t) {
        return even(raw(x / SPELL_CELL, z / SPELL_CELL, t / SPELL_PERIOD, SPELL_SEED));
    }

    private static double even(double n) {
        int i = Arrays.binarySearch(CDF, n);
        if (i < 0) i = -i - 1;
        return i / (double) CDF.length;
    }

    /** two octaves of value noise, roughly 0..1 (not evenly spread: see {@link #even}) */
    private static double raw(double x, double z, double t, long seed) {
        return (noise(x, z, t, seed) * 2 + noise(x * 2.1 + 17.3, z * 2.1 - 5.1, t * 1.7 + 3.3, seed + 1)) / 3;
    }

    private static double noise(double x, double z, double t, long seed) {
        long xi = (long) Math.floor(x), zi = (long) Math.floor(z), ti = (long) Math.floor(t);
        double fx = smooth(x - xi), fz = smooth(z - zi), ft = smooth(t - ti);
        double c000 = h(xi, zi, ti, seed), c100 = h(xi + 1, zi, ti, seed), c010 = h(xi, zi + 1, ti, seed), c110 = h(xi + 1, zi + 1, ti, seed);
        double c001 = h(xi, zi, ti + 1, seed), c101 = h(xi + 1, zi, ti + 1, seed), c011 = h(xi, zi + 1, ti + 1, seed), c111 = h(xi + 1, zi + 1, ti + 1, seed);
        double a = lerp(fz, lerp(fx, c000, c100), lerp(fx, c010, c110));
        double b = lerp(fz, lerp(fx, c001, c101), lerp(fx, c011, c111));
        return lerp(ft, a, b);
    }

    private static double smooth(double f) { return f * f * (3 - 2 * f); }

    private static double lerp(double t, double a, double b) { return a + (b - a) * t; }

    private static double h(long x, long z, long t, long seed) {
        long v = mix(seed ^ x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL ^ t * 0x165667B19E3779F9L);
        return (v >>> 11) * 0x1.0p-53;
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
