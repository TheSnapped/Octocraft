package dev.octocraft.world.season;

import dev.octocraft.OctoConfig;

/**
 * The game's calendar, derived from the overworld's day time (nothing is stored): day 0 is 1 March 1836 and a year
 * lasts {@code seasons.year_days} Minecraft days (24 by default: two days a month, six a season). The year starts on 1
 * January like the real one; the first year begins in spring because the game starts on 1 March.
 *
 * <p>Meteorological seasons: spring March to May, summer June to August, autumn September to November, winter
 * December to February (in the northern hemisphere; reversed south of the equator, see {@link Date#seasonAt}).
 */
public final class Calendar {
    public static final int START_YEAR = 1836;
    /** month 0 = January; the calendar starts on the 1st of this month */
    public static final int START_MONTH = 2;
    public static final int DEFAULT_YEAR_DAYS = 26;
    public static final String[] MONTHS = {"January", "February", "March", "April", "May", "June", "July", "August",
            "September", "October", "November", "December"};
    private static final int[] MONTH_DAYS = {31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31};

    private Calendar() {}

    public enum Season {
        WINTER("Winter"), SPRING("Spring"), SUMMER("Summer"), AUTUMN("Autumn");
        public final String title;

        Season(String title) { this.title = title; }

        /** the season of month 0..11 in the northern hemisphere */
        public static Season ofMonth(int month) {
            return switch (month) {
                case 11, 0, 1 -> WINTER;
                case 2, 3, 4 -> SPRING;
                case 5, 6, 7 -> SUMMER;
                default -> AUTUMN;
            };
        }

        public Season opposite() { return values()[(ordinal() + 2) % 4]; }
    }

    /**
     * a date: {@code month} 0..11, {@code day} 1..31, {@code yearFraction} 0..1 from 1 January (smooth: it moves during
     * the day), {@code monthIndex} months since January 1836 (changes once a month: the tint step)
     */
    public record Date(int year, int month, int day, double yearFraction, long monthIndex) {
        /** the northern-hemisphere season */
        public Season season() { return Season.ofMonth(month); }

        /** the season at latitude {@code lat}: reversed in the southern hemisphere */
        public Season seasonAt(double lat) { return lat < 0 ? season().opposite() : season(); }

        /** "12 April 1836" */
        public String text() { return day + " " + MONTHS[month] + " " + year; }

        /** "Apr 1836" */
        public String shortText() { return MONTHS[month].substring(0, 3) + " " + year; }
    }

    /** the open world's own year, kept with it ({@link #open}), and months its date is moved by; 0: the config's */
    private static volatile int worldDays;
    private static volatile double shift;

    /** days in a year: the open world's, else the config's */
    public static int yearDays() { return worldDays > 0 ? worldDays : configDays(); }

    /**
     * A server opens its world: the year is the config's, and when that has been changed since the world last ran the date
     * goes on from where it was, so no year is lost or lived twice. True when there is something new to save.
     */
    public static boolean open(dev.octocraft.world.WorldSnapshot s, long dayTime) {
        int days = Math.max(1, configDays());
        boolean news = s.yearDays != days;
        if (news && s.yearDays > 0) s.yearShift += Math.max(0, dayTime) / 24000.0 * 12.0 * (1.0 / s.yearDays - 1.0 / days);
        s.yearDays = days;
        use(s);
        return news;
    }

    /** the calendar of this world (a client: the server's, whatever its own config says) */
    public static void use(dev.octocraft.world.WorldSnapshot s) { shift = s.yearShift; worldDays = s.yearDays; }

    /** the world is closed */
    public static void close() { worldDays = 0; shift = 0; }

    private static int configDays() {
        try {
            return OctoConfig.SEASONS_YEAR_DAYS.get();
        } catch (IllegalStateException e) {
            return DEFAULT_YEAR_DAYS;
        }
    }

    public static Date of(long dayTime) { return of(dayTime, yearDays(), shift); }

    /** the fraction of the year gone since 1 January (0..1) at day time {@code dayTime} */
    public static double yearFraction(long dayTime) {
        double months = Math.max(0, dayTime) / 24000.0 * 12.0 / Math.max(1, yearDays()) + START_MONTH + shift;
        return months / 12.0 - Math.floor(months / 12.0);
    }

    /** the date at overworld day time {@code dayTime} (ticks; 24000 a day) in a calendar of {@code yearDays} days a year */
    public static Date of(long dayTime, int yearDays) { return of(dayTime, yearDays, 0); }

    private static Date of(long dayTime, int yearDays, double shift) {
        double days = Math.max(0, dayTime) / 24000.0;
        double months = days * 12.0 / Math.max(1, yearDays) + START_MONTH + shift;     // months since 1 January 1836
        long m = (long) Math.floor(months);
        int year = START_YEAR + (int) Math.floorDiv(m, 12);
        int month = (int) Math.floorMod(m, 12);
        int day = 1 + Math.min(MONTH_DAYS[month] - 1, (int) ((months - m) * MONTH_DAYS[month]));
        double yearFraction = months / 12.0 - Math.floor(months / 12.0);
        return new Date(year, month, day, yearFraction, m);
    }
}
