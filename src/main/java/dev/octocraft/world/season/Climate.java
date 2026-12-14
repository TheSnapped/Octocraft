package dev.octocraft.world.season;

import dev.octocraft.world.MapScale;

/**
 * A Koppen-like climate zone for every point of the Earth map, from its longitude/latitude (a short table of hand-drawn
 * boxes, then rules by latitude) and, for highlands, its height. Each zone has a sea-level temperature curve over the
 * year and a monthly chance of precipitation; see docs/SEASONS.md for the table and the numbers.
 *
 * <p>Pure functions of position and time: the server and the clients get the same answers without syncing anything.
 */
public final class Climate {
    /** the map's sea level (y) */
    public static final int SEA_LEVEL = 63;
    /**
     * metres of real height per block above sea level, for the lapse rate and the highland test (an estimate for the
     * Earth map: its highest peaks reach about y 300)
     */
    public static final double METRES_PER_BLOCK = 30;
    /** degrees C lost per 1000 m of height */
    public static final double LAPSE = 6.5;
    /** inside a highland box, land this high (about 1500 m) is highland */
    public static final int HIGHLAND_Y = SEA_LEVEL + 50;
    /** anywhere, land this high (about 2700 m) is highland */
    public static final int HIGH_Y = SEA_LEVEL + 90;
    /** below this (degrees C) precipitation falls as snow and still water freezes */
    public static final double SNOW_BELOW = 1.0;
    /** above this, in zones with winters, laid snow and ice melt */
    public static final double THAW_ABOVE = 2.0;

    private Climate() {}

    public enum Zone {
        POLAR("Polar", true, "Long hard winters, a short cool summer. Snow most of the year."),
        CONTINENTAL("Continental", true, "Cold, snowy winters and warm summers."),
        OCEANIC("Temperate", true, "Mild and wet all year; snow only in winter cold spells. Autumn colours in the woods."),
        MEDITERRANEAN("Mediterranean", false, "Hot, dry summers that brown the grass; mild, wet winters. No lasting snow."),
        ARID("Desert", false, "Dry all year: rain is rare. Never snows."),
        SAVANNA("Tropical wet-dry", false, "A wet season in the summer months and a long dry season. No winter, never snows."),
        RAINFOREST("Tropical rainforest", false, "Hot and wet all year. No seasons to speak of, never snows."),
        MONSOON("Monsoon", false, "Dry most of the year; the monsoon brings heavy rain from June to September. Never snows."),
        HIGHLAND("Highland", true, "Cold for its latitude: the higher, the colder. Snow on the heights.");

        public final String title;
        /** has winters with snow and frozen water (where it gets cold enough) */
        public final boolean winters;
        public final String description;

        Zone(String title, boolean winters, String description) {
            this.title = title;
            this.winters = winters;
            this.description = description;
        }
    }

    /** a lon/lat box, first match wins */
    private record Box(double latMin, double latMax, double lonMin, double lonMax, Zone zone) {
        boolean has(double lon, double lat) { return lat >= latMin && lat <= latMax && lon >= lonMin && lon <= lonMax; }
    }

    /** mountain ranges and plateaus: highland where the land is at least {@link #HIGHLAND_Y} high */
    private static final Box[] HIGHLANDS = {
            new Box(43.8, 48.0, 5.0, 16.5, Zone.HIGHLAND),        // Alps
            new Box(42.0, 43.5, -2.0, 3.5, Zone.HIGHLAND),        // Pyrenees
            new Box(40.0, 44.5, 38.0, 50.0, Zone.HIGHLAND),       // Caucasus
            new Box(26.0, 40.0, 68.0, 105.0, Zone.HIGHLAND),      // Himalaya, Tibet, Pamir
            new Box(-56.0, 11.0, -80.0, -63.0, Zone.HIGHLAND),    // Andes
            new Box(4.0, 16.0, 34.0, 43.0, Zone.HIGHLAND),        // Ethiopian highlands
            new Box(-10.0, 4.0, 28.0, 40.0, Zone.HIGHLAND),       // East African highlands, Kilimanjaro
            new Box(30.0, 60.0, -125.0, -103.0, Zone.HIGHLAND),   // Rockies
            new Box(15.0, 30.0, -110.0, -95.0, Zone.HIGHLAND),    // Mexican plateau
            new Box(29.0, 36.0, -10.0, 5.0, Zone.HIGHLAND),       // Atlas
    };

    /** the climate boxes, in order: deserts, Mediterranean coasts, monsoon lands, rainforests, then the continental interiors */
    private static final Box[] BOXES = {
            new Box(60.0, 84.0, -73.0, -12.0, Zone.POLAR),        // Greenland
            // deserts
            new Box(15.0, 32.0, -17.0, 11.0, Zone.ARID),          // western Sahara
            new Box(15.0, 33.0, 11.0, 35.0, Zone.ARID),           // eastern Sahara, Libya, Egypt
            new Box(-2.0, 12.0, 40.0, 52.0, Zone.ARID),           // Horn of Africa
            new Box(12.0, 31.0, 34.0, 60.0, Zone.ARID),           // Arabia
            new Box(29.0, 36.0, 38.0, 48.0, Zone.ARID),           // Syrian desert, Iraq
            new Box(25.0, 37.0, 48.0, 62.0, Zone.ARID),           // Iran
            new Box(24.0, 36.0, 62.0, 71.0, Zone.ARID),           // Afghanistan, Baluchistan, Indus
            new Box(24.0, 30.0, 69.0, 75.0, Zone.ARID),           // Thar
            new Box(37.0, 44.0, 50.0, 75.0, Zone.ARID),           // Karakum, Kyzylkum
            new Box(36.0, 44.0, 75.0, 105.0, Zone.ARID),          // Taklamakan, Gobi
            new Box(-29.0, -17.0, 11.0, 24.0, Zone.ARID),         // Namib, Kalahari
            new Box(-36.0, -30.0, 114.0, 124.0, Zone.MEDITERRANEAN), // south-west Australia (before the outback)
            new Box(-39.0, -33.0, 134.0, 141.0, Zone.MEDITERRANEAN), // Adelaide
            new Box(-32.0, -19.0, 115.0, 145.0, Zone.ARID),       // Australian outback
            new Box(24.0, 37.0, -118.0, -103.0, Zone.ARID),       // Mojave, Sonora, Chihuahua
            new Box(37.0, 43.0, -120.0, -111.0, Zone.ARID),       // Great Basin
            new Box(-30.0, -3.0, -82.0, -70.0, Zone.ARID),        // Atacama, Peruvian coast
            new Box(-50.0, -38.0, -70.0, -63.0, Zone.ARID),       // Patagonia
            // Mediterranean
            new Box(30.0, 44.5, -10.0, 28.0, Zone.MEDITERRANEAN), // the Mediterranean basin, west and centre
            new Box(30.0, 42.0, 28.0, 37.0, Zone.MEDITERRANEAN),  // Aegean Turkey, Levant
            new Box(30.0, 42.0, -125.0, -117.0, Zone.MEDITERRANEAN), // California
            new Box(-38.0, -30.0, -75.0, -69.0, Zone.MEDITERRANEAN), // central Chile
            new Box(-35.0, -32.0, 17.0, 21.0, Zone.MEDITERRANEAN), // the Cape
            // monsoon
            new Box(6.0, 32.0, 72.0, 92.0, Zone.MONSOON),         // India, Bengal
            new Box(6.0, 24.0, 68.0, 72.0, Zone.MONSOON),         // Gujarat coast
            new Box(8.0, 26.0, 92.0, 110.0, Zone.MONSOON),        // Burma, Siam, Indochina
            new Box(18.0, 30.0, 104.0, 122.0, Zone.MONSOON),      // southern China
            new Box(5.0, 19.0, 117.0, 127.0, Zone.MONSOON),       // Philippines
            // rainforest
            new Box(-10.0, 5.0, -78.0, -45.0, Zone.RAINFOREST),   // Amazon
            new Box(-5.0, 5.0, 8.0, 30.0, Zone.RAINFOREST),       // Congo
            new Box(4.0, 7.5, -12.0, 10.0, Zone.RAINFOREST),      // Gulf of Guinea coast
            new Box(-8.0, 7.0, 95.0, 155.0, Zone.RAINFOREST),     // Malaya, the East Indies, New Guinea
            // southern Africa: a summer wet season, no snow
            new Box(-35.0, -17.0, 11.0, 41.0, Zone.SAVANNA),
            // temperate coasts inside the continental belt
            new Box(40.0, 60.0, -135.0, -121.0, Zone.OCEANIC),    // Pacific north-west
            new Box(33.0, 46.0, 129.0, 146.0, Zone.OCEANIC),      // Japan
            new Box(58.0, 66.0, 4.0, 10.0, Zone.OCEANIC),         // western Norway
            // continental interiors
            new Box(45.0, 66.0, 16.0, 60.0, Zone.CONTINENTAL),    // eastern Europe, Russia
            new Box(58.0, 66.0, 10.0, 16.0, Zone.CONTINENTAL),    // Sweden, eastern Norway
            new Box(37.0, 45.0, 37.0, 50.0, Zone.CONTINENTAL),    // Anatolian east, Caucasus foothills
            new Box(40.0, 66.0, 40.0, 180.0, Zone.CONTINENTAL),   // Kazakh steppe, Siberia
            new Box(33.0, 40.0, 105.0, 129.0, Zone.CONTINENTAL),  // northern China, Korea
            new Box(37.0, 66.0, -170.0, -52.0, Zone.CONTINENTAL), // Canada, the northern United States
    };

    /** the zone at block x/z of the world map (ignoring height) */
    public static Zone baseAt(double x, double z) {
        int s = MapScale.scale();
        return base(MapScale.lon(x, s), MapScale.lat(z, s));
    }

    /** the zone at block x/y/z: highland on high ground */
    public static Zone zoneAt(double x, int y, double z) {
        int s = MapScale.scale();
        return zone(MapScale.lon(x, s), MapScale.lat(z, s), y);
    }

    /** the zone at lon/lat for land at height y */
    public static Zone zone(double lon, double lat, int y) {
        if (isHighland(lon, lat, y)) return Zone.HIGHLAND;
        return base(lon, lat);
    }

    public static boolean isHighland(double lon, double lat, int y) {
        if (Math.abs(lat) >= 66) return false;                     // polar is colder still
        if (y >= HIGH_Y) return true;
        if (y < HIGHLAND_Y) return false;
        for (Box b : HIGHLANDS) if (b.has(lon, lat)) return true;
        return false;
    }

    /** the lowland zone at lon/lat (its weather and its colours) */
    public static Zone base(double lon, double lat) {
        double a = Math.abs(lat);
        if (a >= 66 || lat <= -60) return Zone.POLAR;
        for (Box b : BOXES) if (b.has(lon, lat)) return b.zone();
        if (a < 6) return Zone.RAINFOREST;
        if (a < 23.5) return Zone.SAVANNA;
        if (lat < 0) return Zone.OCEANIC;                          // no continental winters south of the equator
        if (lat < 37) return Zone.OCEANIC;                         // humid subtropics: mild, the odd snow in a cold snap
        if (lon >= -30 && lon < 16) return Zone.OCEANIC;           // western Europe
        return Zone.CONTINENTAL;
    }

    /** the lowland zone used for temperature and rain: a highland keeps its region's */
    public static Zone weatherZone(double lon, double lat) { return base(lon, lat); }

    // ---- temperature ----------------------------------------------------------------------------------------------

    /** sea-level annual mean temperature, degrees C */
    static double annualMean(Zone z, double lat) {
        double a = Math.abs(lat);
        return switch (z) {
            case POLAR -> -8 - 0.5 * Math.max(0, a - 66);
            case CONTINENTAL -> 30 - 0.45 * a;
            case OCEANIC, HIGHLAND -> 28 - 0.33 * a;
            case MEDITERRANEAN -> 31 - 0.38 * a;
            case ARID -> 27 - 0.15 * a;
            case SAVANNA -> 26;
            case RAINFOREST -> 27;
            case MONSOON -> 27;
        };
    }

    /** half the difference between the warmest and the coldest month, degrees C */
    static double amplitude(Zone z, double lat) {
        double a = Math.abs(lat);
        return switch (z) {
            case POLAR -> 14;
            case CONTINENTAL -> Math.max(8, Math.min(22, 0.35 * a - 4));
            case OCEANIC, HIGHLAND -> 7;
            case MEDITERRANEAN -> 8;
            case ARID -> 0.35 * a;
            case SAVANNA -> 1 + 0.2 * a;
            case RAINFOREST -> 1;
            case MONSOON -> 1 + 0.25 * a;
        };
    }

    /** how far a cold or warm spell moves the temperature, degrees C */
    static double spell(Zone z) {
        return switch (z) {
            case CONTINENTAL, POLAR -> 6;
            case OCEANIC, HIGHLAND -> 5;
            default -> 3;
        };
    }

    /** the year fraction (from 1 January) of the coldest day in the north (mid-January) */
    private static final double COLDEST = 0.05;

    /** sea-level mean temperature on this day of the year (degrees C): seasons reversed in the south */
    public static double seasonalMean(Zone z, double lat, double yearFraction) {
        double phase = yearFraction - COLDEST + (lat < 0 ? 0.5 : 0);
        return annualMean(z, lat) - amplitude(z, lat) * Math.cos(2 * Math.PI * phase);
    }

    /** the temperature at lon/lat, height y, on this day, with the weather's spell ({@code spell01}: 0..1, 0.5 = none) */
    public static double temperature(double lon, double lat, int y, double yearFraction, double spell01) {
        Zone w = base(lon, lat);
        double t = seasonalMean(w, lat, yearFraction);
        t -= LAPSE * Math.max(0, y - SEA_LEVEL) * METRES_PER_BLOCK / 1000.0;
        t += (spell01 * 2 - 1) * spell(w);
        return t;
    }

    /** can it ever snow at this place (its zone has winters)? Deserts, the tropics and the Mediterranean never snow */
    public static boolean snowZone(double lon, double lat, int y) { return zone(lon, lat, y).winters; }

    // ---- precipitation --------------------------------------------------------------------------------------------

    /** the share of the time it rains or snows, by month (January first) in the northern hemisphere */
    private static final double[][] RAIN = new double[Zone.values().length][];

    static {
        RAIN[Zone.POLAR.ordinal()] = new double[] {.15, .15, .15, .15, .15, .20, .25, .25, .25, .20, .15, .15};
        RAIN[Zone.CONTINENTAL.ordinal()] = new double[] {.30, .25, .25, .25, .30, .35, .35, .35, .30, .30, .30, .30};
        RAIN[Zone.OCEANIC.ordinal()] = new double[] {.40, .35, .35, .30, .30, .28, .28, .30, .32, .38, .40, .42};
        RAIN[Zone.MEDITERRANEAN.ordinal()] = new double[] {.35, .32, .28, .22, .15, .06, .02, .03, .10, .22, .32, .36};
        RAIN[Zone.ARID.ordinal()] = new double[] {.02, .02, .02, .02, .01, .01, .01, .01, .01, .02, .02, .02};
        RAIN[Zone.SAVANNA.ordinal()] = new double[] {.0, .0, .03, .12, .28, .45, .55, .55, .45, .22, .04, .0};
        RAIN[Zone.RAINFOREST.ordinal()] = new double[] {.50, .50, .55, .55, .50, .45, .45, .45, .50, .55, .55, .50};
        RAIN[Zone.MONSOON.ordinal()] = new double[] {.0, .0, .0, .03, .08, .55, .75, .72, .50, .12, .02, .0};
        RAIN[Zone.HIGHLAND.ordinal()] = RAIN[Zone.OCEANIC.ordinal()];
    }

    /** the chance it is raining (or snowing) at lon/lat at this time of year: 0..1, smoothly between months */
    public static double rainChance(double lon, double lat, double yearFraction) {
        return rainChance(base(lon, lat), lat, yearFraction);
    }

    public static double rainChance(Zone z, double lat, double yearFraction) {
        double f = yearFraction + (lat < 0 ? 0.5 : 0);           // the south's January is the north's July
        double m = f * 12 - 0.5;                                  // month centres
        int i = (int) Math.floor(m);
        double t = m - i;
        double[] row = RAIN[z.ordinal()];
        return row[Math.floorMod(i, 12)] * (1 - t) + row[Math.floorMod(i + 1, 12)] * t;
    }

    /** the north-equivalent month 0..11 at this latitude (July in the south reads as January) */
    public static int localMonth(int month, double lat) { return lat < 0 ? (month + 6) % 12 : month; }

    /** the rain chance of a whole month (0..11, the calendar's) at lon/lat */
    public static double monthRain(Zone z, double lat, int month) { return RAIN[z.ordinal()][localMonth(month, lat)]; }
}
