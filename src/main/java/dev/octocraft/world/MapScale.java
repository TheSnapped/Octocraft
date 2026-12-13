package dev.octocraft.world;

import dev.octocraft.OctoConfig;

/**
 * The one place that knows how big the Earth map is. The world is made from the Earth map at 1:N (config
 * {@code map.scale}: 1000 = earth_1-1000, 1 block = 1 km; 500 = 1 block = 0.5 km); every real place (deposits, native
 * villages) and every geographic distance (homeland radii, the natives' grievance distance) goes through here, so a
 * switch of map scale moves and sizes them all together.
 *
 * <p>The projection matches the Earth map pipeline (tools/map/rasterize.py): x = lon * K, z = -lat * K * 1.005, with
 * K = 43008 * (1000 / scale) / 360 blocks per degree.
 */
public final class MapScale {
    /** blocks across the whole map (360 degrees of longitude) at 1:1000 */
    public static final double WIDTH_AT_1000 = 43008;
    private static final double LAT_SCALE = 1.005;

    private MapScale() {}

    /** the map's scale, 1:N */
    public static int scale() {
        try {
            return OctoConfig.MAP_SCALE.get();
        } catch (IllegalStateException e) {                 // config not loaded yet (early or in a unit test)
            return 1000;
        }
    }

    /** blocks per kilometre (1 at 1:1000, 2 at 1:500) */
    public static double blocksPerKm() { return 1000.0 / scale(); }

    /** blocks for a distance on the ground in km */
    public static double blocks(double km) { return km * blocksPerKm(); }

    /** whole chunks for a distance on the ground in km (at least 1) */
    public static int chunks(double km) { return Math.max(1, (int) Math.round(blocks(km) / 16.0)); }

    /** blocks per degree of longitude */
    public static double blocksPerDegree() { return blocksPerDegree(scale()); }

    /** blocks per degree of longitude on a map of scale 1:{@code scale} (the client map passes worldmap.json's scale) */
    public static double blocksPerDegree(int scale) { return WIDTH_AT_1000 * (1000.0 / scale) / 360.0; }

    public static double x(double lon) { return lon * blocksPerDegree(); }

    public static double z(double lat) { return -lat * blocksPerDegree() * LAT_SCALE; }

    /** longitude of block x on a map of scale 1:{@code scale} (the inverse of {@link #x}) */
    public static double lon(double x, int scale) { return x / blocksPerDegree(scale); }

    /** latitude of block z on a map of scale 1:{@code scale} (the inverse of {@link #z}) */
    public static double lat(double z, int scale) { return -z / (blocksPerDegree(scale) * LAT_SCALE); }

    /** half the map's width and height in blocks (the map spans -halfWidth..halfWidth, -halfHeight..halfHeight) */
    public static double halfWidth() { return WIDTH_AT_1000 / 2 * blocksPerKm(); }

    public static double halfHeight() { return WIDTH_AT_1000 / 4 * blocksPerKm(); }
}
