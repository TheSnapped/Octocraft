package dev.octocraft.world;

import dev.octocraft.Octocraft;
import java.awt.image.BufferedImage;
import java.awt.image.Raster;
import javax.imageio.ImageIO;

/**
 * The {@link SeaChart} ships find their way on. The mod carries the 1:500 map's (worldmap/navmask.png, grey / 85 = level):
 * the {@link SeaMask}, which says what land can be claimed, calls any chunk with a speck of land in it land, and so
 * closes the Channel, the North Sea, the Baltic and the Mediterranean. Another map's chart is made from its sea mask.
 */
public final class NavMask {
    private static boolean loaded;
    private static SeaChart chart;

    private NavMask() {}

    /** the chart, or null without a map */
    public static synchronized SeaChart chart() {
        if (loaded) return chart;
        loaded = true;
        int[] b = SeaMask.bounds();
        if (b == null) return null;
        byte[] lvl = null;
        try (var in = NavMask.class.getResourceAsStream("/assets/octocraft/worldmap/navmask.png")) {
            BufferedImage img = in == null || b[0] != -2336 || b[1] != -1184 ? null : ImageIO.read(in);
            if (img != null && img.getWidth() == b[2] && img.getHeight() == b[3]) {
                lvl = new byte[b[2] * b[3]];
                Raster r = img.getRaster();
                int[] row = new int[b[2]];
                for (int z = 0; z < b[3]; z++) {
                    r.getSamples(0, z, b[2], 1, 0, row);
                    for (int x = 0; x < b[2]; x++) lvl[z * b[2] + x] = (byte) (row[x] / 85);
                }
            }
        } catch (Exception e) {
            Octocraft.LOGGER.warn("Sea chart unreadable: {}", e.toString());
            lvl = null;
        }
        boolean own = lvl != null;
        if (!own) {
            lvl = new byte[b[2] * b[3]];
            for (int z = 0; z < b[3]; z++)
                for (int x = 0; x < b[2]; x++) if (SeaMask.isSea(b[0] + x, b[1] + z)) lvl[z * b[2] + x] = 3;
        }
        chart = new SeaChart(b[0], b[1], b[2], b[3], lvl);
        Octocraft.LOGGER.info("Sea chart: {}x{} chunks from {}", b[2], b[3], own ? "the mod" : "the sea mask");
        return chart;
    }

    /** the chart if it covers the block position, else null */
    public static SeaChart at(double x, double z) {
        SeaChart c = chart();
        return c != null && c.on((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4) ? c : null;
    }

    /** ships can sail here: null without a map, true off its edge (as {@link SeaMask#isSea}) */
    public static Boolean isSea(int cx, int cz) {
        SeaChart c = chart();
        if (c == null || !c.on(cx, cz)) return SeaMask.isSea(cx, cz);
        return c.basin(cx, cz) > 0 && c.level(cx, cz) >= 2;
    }
}
