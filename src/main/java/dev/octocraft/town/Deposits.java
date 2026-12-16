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
 * Placed through world.MapScale (the Earth map projection and scale, one place for all of it): x = lon * K, z = -lat * K * 1.005, with
 * K = MapScale.width / 360 blocks per degree; distances scale with MapScale.blocksPerKm (1 at 1:1000, 1.714 at 1:500).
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

        public double x() { return dev.octocraft.world.MapScale.x(lon); }

        public double z() { return dev.octocraft.world.MapScale.z(lat); }

        public double radius() { return Math.max(8, dev.octocraft.world.MapScale.blocks(radiusKm) * OctoConfig.DEPOSIT_SIZE.get()); }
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

    /** the world's year (kept by TechService and the client's snapshot): fields of the resources a technology reveals are there from the year they were found */
    public static volatile int year = Integer.MAX_VALUE;

    /** has this field been found yet? Only asked of resources that a technology reveals: the others were never dated. */
    public static boolean found(String resource, Deposit d) {
        return d.discovered() <= year || dev.octocraft.world.tech.TechTree.givers("resource:" + resource).isEmpty();
    }



    /**
     * Richness of {@code resource} at a block column: the best deposit covering it, 0 if none. A deposit is richest
     * at its centre and thins out smoothly to nothing at its edge ({@link #falloff}): 88 % of its richness half way
     * out, 66 % at 70 %, 27 % at 90 %.
     */
    public static double richness(String resource, double x, double z, boolean clientSide) {
        Set set = DEFS.side(clientSide).get(resource);
        if (set == null) return 0;
        double best = 0;
        for (Deposit d : set.deposits()) {
            double r = d.radius(), dist = Math.hypot(x - d.x(), z - d.z());
            if (dist >= r || !found(resource, d)) continue;
            best = Math.max(best, d.richness() * falloff(dist / r));
        }
        return best;
    }

    /** share of a deposit's richness at {@code t} of its radius out (1 at the centre, 0 at the edge; 0.3, was flat to 70 %) */
    public static double falloff(double t) {
        if (t >= 1) return 0;
        return 1 - t * t * t;
    }

    /** the deposit covering a column, or null (for messages) */
    public static Deposit at(String resource, double x, double z, boolean clientSide) {
        Set set = DEFS.side(clientSide).get(resource);
        if (set == null) return null;
        for (Deposit d : set.deposits())
            if (Math.hypot(x - d.x(), z - d.z()) < d.radius() && found(resource, d)) return d;
        return null;
    }

    private Deposits() {}
}
