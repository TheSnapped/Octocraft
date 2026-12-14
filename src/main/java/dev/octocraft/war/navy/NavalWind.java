package dev.octocraft.war.navy;

import dev.octocraft.world.MapScale;
import dev.octocraft.world.season.Weather;

/**
 * The wind at sea: where it blows from and how hard, a pure function of the place and the overworld day time (so the
 * server and every client agree without syncing it), like the weather it rides on ({@link Weather}).
 *
 * <p>The prevailing winds of the real globe by latitude (the trades from the north-east and south-east in the
 * tropics, the westerlies in the middle latitudes, easterlies near the poles), swung up to 60 degrees either way by
 * slow weather systems, and blowing harder in rain and hardest in a thunderstorm.
 *
 * <p>Angles are map angles in degrees: 0 blows from the east (+x), 90 from the south (+z), as headings are measured.
 */
public final class NavalWind {
    private NavalWind() {}

    /** where the wind blows from (degrees, map angle) and its strength (0 calm .. 1 a gale) */
    public record Wind(double from, double strength) {
        /** degrees off the wind of a heading: 0 head to wind, 180 dead before it */
        public double offWind(double heading) { return Math.abs(NavalBattle.diff(heading, from)); }

        /** compass name of where it blows from: "NE" */
        public String compass() {
            String[] n = {"E", "SE", "S", "SW", "W", "NW", "N", "NE"};
            double a = ((from % 360) + 360) % 360;
            return n[(int) Math.round(a / 45) % 8];
        }

        /** Beaufort-ish words */
        public String force() {
            return strength < 0.12 ? "calm" : strength < 0.3 ? "light airs" : strength < 0.5 ? "a moderate breeze"
                    : strength < 0.7 ? "a fresh breeze" : strength < 0.85 ? "a strong wind" : "a gale";
        }
    }

    /** devtests: a fixed wind everywhere (null: the real one) */
    public static Wind FIXED;

    public static Wind at(double x, double z, long dayTime) {
        if (FIXED != null) return FIXED;
        double lat;
        try {
            lat = Math.max(-90, Math.min(90, MapScale.lat(z, MapScale.scale())));
        } catch (RuntimeException e) {
            lat = 40;
        }
        double base = prevailing(lat);
        double swing = (Weather.value(x + 77_777, z - 33_333, dayTime) - 0.5) * 120;
        double s = 0.2 + 0.55 * Weather.value(x - 55_555, z + 99_999, dayTime / 2);
        try {
            Weather.Sample w = Weather.at(x, z, dayTime);
            if (w.raining()) s += 0.2 * w.intensity();
            if (w.thunder()) s = Math.max(s, 0.88);
        } catch (RuntimeException ignored) {}
        return new Wind(((base + swing) % 360 + 360) % 360, Math.max(0.05, Math.min(1, s)));
    }

    /** the prevailing wind's direction (from) at a latitude */
    static double prevailing(double lat) {
        double a = Math.abs(lat);
        boolean north = lat >= 0;
        if (a < 28) return north ? -45 : 45;          // trade winds: from the north-east, from the south-east
        if (a < 60) return north ? 135 : -135;        // westerlies: from the south-west, from the north-west
        return 0;                                     // polar easterlies
    }
}
