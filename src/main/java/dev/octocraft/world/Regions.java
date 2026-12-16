package dev.octocraft.world;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongPredicate;
import javax.annotation.Nullable;

/**
 * The parts of the world explorers can be sent to ({@link Explorers}): "the British Isles", "Central Europe", or a whole
 * continent ("the Americas"), which is the regions it is made of. A region is an outline in degrees; its areas are the
 * explorers' areas with land in them whose middle is inside. Where outlines overlap the first region listed has it.
 */
public final class Regions {
    /** {@code parts}: the regions a continent is made of (itself for a plain region); {@code group}: its continent */
    public record Region(String id, String name, String group, List<String> parts, double[] outline) {}

    public static final List<String> GROUPS = List.of("Europe", "Africa", "Asia", "Americas", "Oceania");
    private static final Map<String, Region> ALL = new LinkedHashMap<>();

    static {
        add("british_isles", "the British Isles", "Europe", -11, 49.3, -4, 49.7, -1, 50.2, 1, 50.75, 1.6, 51.15, 2.2, 52.5, 0, 61.2, -11, 61.2);
        add("iberia", "Iberia", "Europe", -10, 35.9, -5.6, 35.95, -1.5, 36.3, 4.8, 38.5, 3.4, 42.4, -1.8, 43.35, -1.9, 44, -10, 44);
        add("france", "France and the Low Countries", "Europe", -5.5, 48.9, -1.9, 43.4, 3.3, 42.4, 4, 42.8, 7.6, 43.6, 7, 46, 7.6, 47.6, 8.2, 49,
                6.2, 49.5, 6.2, 51, 7.1, 52.3, 7.1, 53.8, 4.5, 53.3, 2.3, 51.5, 1.5, 50.95, -1.9, 50);
        add("iceland", "Iceland and Greenland", "Americas", -12, 62.5, -25, 62.5, -45, 59, -55, 64, -58, 70, -67, 75.5, -74, 78.3, -60, 82.3, -30, 84,
                -10, 82, -12, 66);
        add("scandinavia", "Scandinavia", "Europe", 7.5, 54.85, 9.5, 54.8, 12.6, 54.45, 15.5, 55.2, 20, 58.5, 22, 59.6, 28, 60.4, 31.5, 62.8,
                30, 67, 31, 70, 28, 71.5, 15, 70, 4, 62, 4, 58);
        add("central_europe", "Central Europe", "Europe", 7, 53.9, 7, 46, 10.5, 46.5, 13.7, 46.5, 16.5, 46.2, 18.5, 45.8, 22.5, 48, 24, 50.5,
                23.5, 54, 19.5, 54.5, 14, 54.75, 9, 54.9);
        add("italy", "Italy", "Europe", 7.6, 43.7, 6.9, 45.9, 10.5, 46.6, 13.7, 46.5, 13.8, 45.5, 13, 44.3, 16.3, 42, 18.7, 40.2, 17, 37.5,
                15.2, 36.4, 12, 37.4, 8, 38.6, 8, 41, 8.4, 43.1);
        add("balkans", "the Balkans and Greece", "Europe", 13.6, 45.6, 16.5, 46.4, 18.5, 45.9, 22.5, 48, 26, 48.2, 28.2, 45.5, 29.7, 45.2,
                28.2, 41.5, 26.3, 40.6, 28.4, 36.2, 26, 34.7, 23, 34.6, 19.2, 39.8, 18.3, 42, 14, 44);
        add("eastern_europe", "Eastern Europe", "Europe", 20.5, 54.4, 23.5, 54, 24, 50.5, 22.5, 48, 28.2, 45.5, 31, 44, 36.5, 44.9, 39, 47,
                48, 46, 52, 51.5, 59, 51, 60, 62, 66, 69, 55, 78, 45, 72, 33, 70, 30, 67, 31.5, 62.8, 28, 60.4, 22, 59.6, 20.5, 57);

        add("anatolia", "Anatolia and the Caucasus", "Asia", 26, 40.6, 26, 36, 36, 35.9, 44.5, 37, 48.8, 38.3, 50.5, 40.5, 48, 46, 39, 47,
                36.5, 44.9, 31, 42.5, 28.2, 41.5);
        add("middle_east", "the Middle East", "Asia", 34.2, 31.2, 34.9, 29.4, 43.2, 12.5, 60.5, 22.5, 61.5, 25, 61, 36.5, 54, 37.4, 48.8, 38.3,
                44.5, 37, 36, 35.9, 32, 35.8, 32, 34.4);
        add("central_asia", "Central Asia", "Asia", 50.5, 40.5, 48, 46, 52, 51.5, 59, 51, 80, 51, 87, 49, 80, 42, 75, 37, 71, 34, 66, 29.5, 61, 29.5,
                61, 36.5, 54, 37.4);
        add("south_asia", "South Asia", "Asia", 61, 25, 61, 29.5, 66, 29.5, 71, 34, 75, 37, 80, 31, 88, 28, 97, 28.5, 94, 22, 92, 20, 82, 5, 72, 7, 66, 24);
        add("siberia", "Siberia", "Asia", 59, 51, 60, 62, 66, 69, 70, 74, 105, 79, 180, 73, 180, 62, 163, 50, 145, 45.8, 140, 45, 130.5, 42.3,
                135, 48.3, 127, 50, 120, 53, 116, 49.7, 98, 50.5, 87, 49, 80, 51);
        add("china", "China and Mongolia", "Asia", 80, 42, 87, 49, 98, 50.5, 116, 49.7, 120, 53, 127, 50, 135, 48.3, 130.5, 42.3, 124, 39.8,
                123, 31, 122.5, 24, 118, 21, 110, 17.8, 107.5, 21.4, 100, 21.4, 97, 28.5, 88, 28, 80, 31, 75, 37);
        add("japan", "Japan and Korea", "Asia", 124, 39.8, 130.5, 42.3, 140, 45.8, 146.5, 45, 146, 42, 142, 34, 128, 23.5, 123.2, 24, 125, 33);
        add("southeast_asia", "Southeast Asia", "Asia", 92, 20, 94, 22, 97, 28.5, 100, 21.4, 107.5, 21.4, 110, 17.8, 118, 21, 122.5, 22, 127, 19,
                127.5, 4, 131, 0, 127.5, -9, 115, -9.5, 105, -9, 94, 2, 92, 12);

        add("north_africa", "North Africa", "Africa", -17.5, 20.8, -9.8, 32, -5.9, 35.93, 11, 37.8, 20, 33.2, 32.5, 31.7, 34.2, 31.2, 34.9, 29.4,
                37.5, 20, 36.9, 18, 24, 19.5, -5, 19);
        add("west_africa", "West Africa", "Africa", -26, 18, -18, 20.8, -5, 19, 14, 19.5, 14, 10, 9, 4, 3, 3.5, -9, 3.5, -18, 12, -26, 14);
        add("central_africa", "Central Africa", "Africa", 14, 19.5, 24, 19.5, 28, 8, 31, 3, 29.5, -5, 31, -8.5, 24, -12, 24, -18, 11.5, -17.3,
                8, 0, 9, 4, 14, 10);
        add("east_africa", "East Africa", "Africa", 24, 19.5, 36.9, 18, 43.2, 12.5, 52, 12.5, 41, -5, 41, -11, 34.5, -11.7, 31, -8.5, 29.5, -5,
                31, 3, 28, 8);
        add("southern_africa", "Southern Africa", "Africa", 11.5, -17.3, 24, -18, 24, -12, 31, -8.5, 34.5, -11.7, 41, -11, 51, -11.5, 51, -26,
                36, -27, 28, -35.5, 15, -35.5);

        add("western_canada", "Alaska and western Canada", "Americas", -168.5, 65.8, -168.5, 52.5, -135, 52, -125.5, 48.3, -123, 49, -102, 49,
                -102, 70, -125, 76, -157, 71.6);
        add("eastern_canada", "Eastern Canada", "Americas", -102, 49, -95, 49, -89, 48, -83, 45.8, -82.5, 42, -79, 43, -75, 45, -71, 45.2, -67, 47,
                -67, 45, -65, 43, -52, 46, -55, 53, -63, 61, -61, 66.5, -78, 76.5, -62, 83, -95, 82, -125, 76, -102, 70);
        add("eastern_states", "Eastern North America", "Americas", -95, 49, -95, 29.2, -89, 28.8, -83, 28, -82.5, 24.3, -79.5, 25, -75, 35,
                -69.5, 41, -66.8, 44.8, -67, 47, -71, 45.2, -75, 45, -79, 43, -82.5, 42, -83, 45.8, -89, 48);
        add("western_states", "Western North America", "Americas", -95, 49, -125, 49, -125, 40, -117.2, 32.5, -111, 31.3, -106.5, 31.7,
                -101, 29.7, -97.2, 25.9, -95, 29.2);
        add("mexico", "Mexico and Central America", "Americas", -117.2, 32.5, -111, 31.3, -106.5, 31.7, -101, 29.7, -97.2, 25.9, -97, 22,
                -86.5, 22, -82.5, 15, -77.3, 8.5, -78, 7, -83, 8, -92, 13.5, -106, 19, -115.5, 27);
        add("caribbean", "the Caribbean", "Americas", -85.2, 21.7, -82.8, 23.6, -79.5, 25, -79, 27.5, -72, 21.8, -59, 19, -59, 12, -61, 11.5, -78, 17);
        add("andes", "Northern South America", "Americas", -78, 7, -77.3, 8.5, -72, 12.8, -60.5, 11.3, -51.5, 4.5, -54, 2.2, -60, 4, -67, 1.5,
                -70, -4.2, -73.5, -8, -69.5, -11, -65, -10.5, -60, -16, -58, -19.8, -62.5, -22, -68, -22.8, -70.4, -18.3, -82, -6, -81.5, 1);
        add("brazil", "Brazil", "Americas", -51.5, 4.5, -34, -4, -34, -10, -39, -20, -48, -29, -53.4, -33.8, -57.7, -30.2, -54, -25.6, -58, -19.8,
                -60, -16, -65, -10.5, -69.5, -11, -73.5, -8, -70, -4.2, -67, 1.5, -60, 4, -54, 2.2);
        add("southern_cone", "the south of South America", "Americas", -70.4, -18.3, -68, -22.8, -62.5, -22, -58, -19.8, -54, -25.6, -57.7, -30.2,
                -53.4, -33.8, -57, -39, -57, -51, -63, -56, -76, -53, -75, -40);

        add("australia", "Australia and New Guinea", "Oceania", 127.5, -9, 130.5, 0, 151, -1.5, 156, -11, 154.5, -30, 149, -44.5, 144, -44.5,
                129, -33, 114, -36, 112, -24, 114, -20);
        add("new_zealand", "New Zealand", "Oceania", 165, -48, 179.9, -48, 179.9, -33, 171, -33);

        for (String g : GROUPS) {                                            // the continents
            List<String> parts = new ArrayList<>();
            for (Region r : ALL.values()) if (r.group.equals(g)) parts.add(r.id);
            String name = switch (g) { case "Americas" -> "the Americas"; default -> "all of " + g; };
            ALL.put("all_" + g.toLowerCase(), new Region("all_" + g.toLowerCase(), name, g, List.copyOf(parts), null));
        }
    }

    private static void add(String id, String name, String group, double... outline) {
        ALL.put(id, new Region(id, name, group, List.of(id), outline));
    }

    private Regions() {}

    @Nullable
    public static Region get(String id) { return ALL.get(id); }

    public static String name(String id) {
        Region r = ALL.get(id);
        return r == null ? id : r.name;
    }

    /** a continent's regions, the whole continent first */
    public static List<Region> of(String group) {
        List<Region> out = new ArrayList<>();
        out.add(ALL.get("all_" + group.toLowerCase()));
        for (Region r : ALL.values()) if (r.group.equals(group) && r.outline != null) out.add(r);
        return out;
    }

    /** the region a spot is in, or null (far islands, the open sea) */
    @Nullable
    public static Region at(double x, double z) {
        double lon = MapScale.lon(x, MapScale.scale()), lat = MapScale.lat(z, MapScale.scale());
        for (Region r : ALL.values()) if (r.outline != null && inside(r.outline, lon, lat)) return r;
        return null;
    }

    private static boolean inside(double[] p, double x, double y) {
        boolean in = false;
        for (int i = 0, j = p.length - 2; i < p.length; j = i, i += 2)
            if (p[i + 1] > y != p[j + 1] > y && x < (p[j] - p[i]) * (y - p[i + 1]) / (p[j + 1] - p[i + 1]) + p[i]) in = !in;
        return in;
    }

    // ---- their areas (worked out once; the same on the server and the client) ------------------------------
    private static final Map<String, LongArrayList> CELLS = new HashMap<>();
    private static int scale;

    /** the explorers' areas of a region, those with land in them */
    public static synchronized LongArrayList cells(String id) {
        if (scale != MapScale.scale()) {
            CELLS.clear();
            scale = MapScale.scale();
            int b = Explorers.BLOCKS, w = (int) Math.ceil(MapScale.halfWidth() / b), h = (int) Math.ceil(MapScale.z(-84) / b);
            for (int cz = -h; cz < h; cz++) {
                for (int cx = -w; cx < w; cx++) {
                    long c = net.minecraft.world.level.ChunkPos.asLong(cx, cz);
                    if (!Explorers.land(c)) continue;
                    Region r = at((cx + 0.5) * b, (cz + 0.5) * b);
                    if (r != null) CELLS.computeIfAbsent(r.id, k -> new LongArrayList()).add(c);
                }
            }
            for (Region r : ALL.values()) {
                if (r.outline != null) continue;
                LongArrayList all = new LongArrayList();
                for (String p : r.parts) all.addAll(CELLS.getOrDefault(p, new LongArrayList()));
                CELLS.put(r.id, all);
            }
        }
        return CELLS.computeIfAbsent(id, k -> new LongArrayList());
    }

    /** how much of a region is known, 0 to 1 */
    public static double known(String id, LongPredicate seen) {
        LongArrayList all = cells(id);
        if (all.isEmpty()) return 0;
        int n = 0;
        for (int i = 0; i < all.size(); i++) if (seen.test(all.getLong(i))) n++;
        return n / (double) all.size();
    }
}
