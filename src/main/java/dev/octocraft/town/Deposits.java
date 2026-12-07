package dev.octocraft.town;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.octocraft.OctoConfig;
import java.util.List;

/**
 * Real 1939 deposits of the strategic resources (coal, oil, bauxite, natural rubber), from
 * {@code data/<ns>/resource_deposit/<resource>.json}, placed on the Earth map by longitude/latitude. Extraction
 * buildings (town_building "deposit") can only be built on one, and produce at its richness.
 *
 * <pre>
 * {
 *   "name": "Oil",                         shown on the Resources map
 *   "color": "#3A2A4A",                    map colour
 *   "deposits": [
 *     { "name": "Ploiesti", "lon": 26.0, "lat": 44.95, "radius_km": 30, "richness": 1.5 },
 *     { "name": "Ghawar", ..., "discovered": 1948 },   real geology found after 1939: still there to be worked
 *     ...
 *   ]
 * }
 * </pre>
 * The projection matches the Earth map pipeline (tools/map/rasterize.py): x = lon * K, z = -lat * K * 1.005, with
 * K = 43008 * (1000 / scale) / 360 blocks per degree; distances scale with 1000 / scale blocks per km.
 */
public final class Deposits {
    public record Deposit(String name, double lon, double lat, double radiusKm, double richness, int discovered) {
        public static final Codec<Deposit> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(Deposit::name),
                Codec.DOUBLE.fieldOf("lon").forGetter(Deposit::lon),
                Codec.DOUBLE.fieldOf("lat").forGetter(Deposit::lat),
                Codec.DOUBLE.optionalFieldOf("radius_km", 30.0).forGetter(Deposit::radiusKm),
                Codec.DOUBLE.optionalFieldOf("richness", 1.0).forGetter(Deposit::richness),
                Codec.INT.optionalFieldOf("discovered", 0).forGetter(Deposit::discovered)
        ).apply(i, Deposit::new));

        public double x() { return lon * k(); }

        public double z() { return -lat * k() * LAT_SCALE; }

        public double radius() { return Math.max(8, radiusKm * 1000.0 / scale() * OctoConfig.DEPOSIT_SIZE.get()); }
    }

    public record Set(String name, String color, List<Deposit> deposits) {
        public static final Codec<Set> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(Set::name),
                Codec.STRING.optionalFieldOf("color", "#808080").forGetter(Set::color),
                Deposit.CODEC.listOf().fieldOf("deposits").forGetter(Set::deposits)
        ).apply(i, Set::new));

        public int rgb() {
            try {
                return Integer.parseInt(color.replace("#", ""), 16);
            } catch (NumberFormatException e) {
                return 0x808080;
            }
        }
    }

    public static final JsonDefs<Set> DEFS = new JsonDefs<>("resource_deposit", Set.CODEC);
    private static final double LAT_SCALE = 1.005;

    private static int scale() { return OctoConfig.MAP_SCALE.get(); }

    private static double k() { return 43008.0 * (1000.0 / scale()) / 360.0; }

    /**
     * Richness of {@code resource} at a block column: the best deposit covering it (full richness in its inner 70%,
     * fading to nothing at its edge), 0 if none.
     */
    public static double richness(String resource, double x, double z, boolean clientSide) {
        Set set = DEFS.side(clientSide).get(resource);
        if (set == null) return 0;
        double best = 0;
        for (Deposit d : set.deposits()) {
            double r = d.radius(), dist = Math.hypot(x - d.x(), z - d.z());
            if (dist >= r) continue;
            double f = dist <= r * 0.7 ? 1 : (r - dist) / (r * 0.3);
            best = Math.max(best, d.richness() * f);
        }
        return best;
    }

    /** the deposit covering a column, or null (for messages) */
    public static Deposit at(String resource, double x, double z, boolean clientSide) {
        Set set = DEFS.side(clientSide).get(resource);
        if (set == null) return null;
        for (Deposit d : set.deposits())
            if (Math.hypot(x - d.x(), z - d.z()) < d.radius()) return d;
        return null;
    }

    private Deposits() {}
}
