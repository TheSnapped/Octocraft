package dev.octocraft.world;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.octocraft.Octocraft;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.BitSet;
import javax.imageio.ImageIO;
import net.neoforged.fml.loading.FMLPaths;

/**
 * Open sea for chunks that aren't loaded, from config/octocraft/seamask.png (one pixel per chunk, white = open
 * sea; made by the map pipeline from the Earth map) and seamask.json ({"cx0": first chunk x, "cz0": first chunk z}).
 * Needed because an unloaded chunk's biome comes from the world generator, not from the pre-made map.
 * Lakes and inland seas below the pipeline's size limit stay land.
 */
public final class SeaMask {
    private static boolean loaded, present;
    private static int cx0, cz0, w, h;
    private static BitSet sea;

    private SeaMask() {}

    /** null if there's no mask; otherwise whether the chunk is open sea (outside the mask = sea) */
    public static synchronized Boolean isSea(int cx, int cz) {
        if (!loaded) load();
        if (!present) return null;
        int x = cx - cx0, z = cz - cz0;
        if (x < 0 || z < 0 || x >= w || z >= h) return Boolean.TRUE;
        return sea.get(z * w + x);
    }

    /** first chunk x and z, width and height of the mask, or null without one */
    static synchronized int[] bounds() {
        if (!loaded) load();
        return present ? new int[] {cx0, cz0, w, h} : null;
    }

    private static void load() {
        loaded = true;
        Path dir = FMLPaths.CONFIGDIR.get().resolve("octocraft");
        Path png = dir.resolve("seamask.png"), json = dir.resolve("seamask.json");
        boolean files = Files.exists(png) && Files.exists(json);
        if (!files && MapScale.scale() != 500) return;              // the mod carries the 1:500 map's mask
        try (var j = files ? Files.newInputStream(json) : SeaMask.class.getResourceAsStream("/assets/octocraft/worldmap/seamask.json");
             var i = files ? Files.newInputStream(png) : SeaMask.class.getResourceAsStream("/assets/octocraft/worldmap/seamask.png")) {
            if (j == null || i == null) return;
            JsonObject o = JsonParser.parseString(new String(j.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            cx0 = o.get("cx0").getAsInt();
            cz0 = o.get("cz0").getAsInt();
            BufferedImage img = ImageIO.read(i);
            w = img.getWidth();
            h = img.getHeight();
            sea = new BitSet(w * h);
            for (int z = 0; z < h; z++)
                for (int x = 0; x < w; x++)
                    if ((img.getRGB(x, z) & 0xFF) > 127) sea.set(z * w + x);
            present = true;
            Octocraft.LOGGER.info("Sea mask: {}x{} chunks from {}", w, h, files ? png : "the mod");
        } catch (Exception e) {
            Octocraft.LOGGER.warn("Sea mask {} unreadable: {}", png, e.toString());
        }
    }
}
