package dev.octocraft.world;

import dev.octocraft.OctoConfig;

/**
 * The one place that knows how big the Earth map is. The world is made from the Earth map at 1:N (config
 * {@code map.scale}: 1000 = earth_1-1000; 500 = earth_1-500); every real place (deposits, native villages) and every
 * geographic distance (homeland radii, the natives' grievance distance) goes through here, so a switch of map scale
 * moves and sizes them all together.
 *
 * <p>The projection matches the Earth map pipeline (tools/map/rasterize.py): x = lon * K, z = -lat * K * stretch, with
 * K = width / 360 blocks per degree (width: 43008 at 1:1000, 73728 at 1:500, measured; see {@link #width}); the
 * latitude stretch is 1.005 at 1:1000 and 1.0006 at 1:500.
 */
public final class MapScale {
    /** blocks across the whole map (360 degrees of longitude) at 1:1000 */
    public static final double WIDTH_AT_1000 = 43008;
    /**
     * blocks round the equator on the 1:500 map (earth_1-500_mod-compatible_with-features_1-19-4): 144 regions, centred
     * on block 0, 0. Measured 2026-12-13 from the centres of 19 isolated islands round the world (Tongatapu to Viti
     * Levu, Iceland to Kerguelen): longitude fits within 9 blocks rms (tools/map/calibrate_islands.py)
     */
    public static final double WIDTH_AT_500 = 73728;
    /** the 1:1000 map's north-south stretch over a pure equirectangular map (checked on European coast tips) */
    private static final double LAT_SCALE = 1.005;
    /** the 1:500 map's: blocks per degree of latitude are 204.92 (the same islands), 1.0006 x its 204.8 per degree of longitude */
    private static final double LAT_SCALE_500 = 1.000576;

    private MapScale() {}

    /** the map's scale, 1:N */
    public static int scale() {
        try {
            return OctoConfig.MAP_SCALE.get();
        } catch (IllegalStateException e) {                 // config not loaded yet (early or in a unit test)
            return 1000;
        }
    }

    /** blocks round the equator (360 degrees of longitude) on the map of scale 1:{@code scale} */
    public static double width(int scale) {
        return switch (scale) {
            case 1000 -> WIDTH_AT_1000;
            case 500 -> WIDTH_AT_500;
            default -> WIDTH_AT_1000 * 1000.0 / scale;          // an uncalibrated map: assume it is proportional
        };
    }

    /**
     * blocks per kilometre on the ground, counting the 1:1000 map as 1 (the convention every km figure in the data was
     * tuned on); 1.714 on the 1:500 map
     */
    public static double blocksPerKm() { return width(scale()) / WIDTH_AT_1000; }

    /** blocks for a distance on the ground in km */
    public static double blocks(double km) { return km * blocksPerKm(); }

    /** whole chunks for a distance on the ground in km (at least 1) */
    public static int chunks(double km) { return Math.max(1, (int) Math.round(blocks(km) / 16.0)); }

    /** blocks per degree of longitude */
    public static double blocksPerDegree() { return blocksPerDegree(scale()); }

    /** blocks per degree of longitude on a map of scale 1:{@code scale} (the client map passes worldmap.json's scale) */
    public static double blocksPerDegree(int scale) { return width(scale) / 360.0; }

    public static double x(double lon) { return lon * blocksPerDegree(); }

    public static double z(double lat) { return -lat * blocksPerDegree() * latScale(scale()); }

    private static double latScale(int scale) { return scale == 500 ? LAT_SCALE_500 : LAT_SCALE; }

    /** longitude of block x on a map of scale 1:{@code scale} (the inverse of {@link #x}) */
    public static double lon(double x, int scale) { return x / blocksPerDegree(scale); }

    /** latitude of block z on a map of scale 1:{@code scale} (the inverse of {@link #z}) */
    public static double lat(double z, int scale) { return -z / (blocksPerDegree(scale) * latScale(scale)); }

    /** half the map's width and height in blocks (the map spans -halfWidth..halfWidth, -halfHeight..halfHeight) */
    public static double halfWidth() { return scale() == 500 ? 37376 : width(scale()) / 2; }

    public static double halfHeight() { return scale() == 500 ? 18944 : width(scale()) / 4; }
}
