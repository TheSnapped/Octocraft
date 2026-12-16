package dev.octocraft.client.worldmap;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import dev.octocraft.Octocraft;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.loading.FMLPaths;

/**
 * The world map's base layer: a Dynmap-style tile pyramid shipped in the mod (assets/octocraft/worldmap, made by the
 * map pipeline's export_worldmap.py and reduced to 256 colours); a copy in config/octocraft/worldmap overrides it. Level z: 1 px = 2^z blocks, 512 px tiles; a level-0 tile is one region.
 * Tiles load in the background and are kept in a small LRU of GPU textures.
 */
public final class MapTiles {
    public static final int TILE = 512;
    private static final int MAX_TEXTURES = 160;

    public static boolean present;
    public static int levels, x0, z0, x1, z1, scale = 1000;
    private static boolean loadedInfo;
    private static Path dir;
    /** reading the tiles bundled in the mod rather than a config folder copy */
    private static boolean bundled;

    private static final Map<Long, ResourceLocation> ready = new LinkedHashMap<>(64, 0.75f, true);
    private static final Set<Long> loading = new HashSet<>();
    private static final Set<Long> missing = new HashSet<>();

    private MapTiles() {}

    public static void init() {
        if (loadedInfo) return;
        loadedInfo = true;
        dir = FMLPaths.CONFIGDIR.get().resolve("octocraft").resolve("worldmap");
        Path info = dir.resolve("worldmap.json");
        String json = null;
        try {
            if (Files.exists(info)) {
                json = Files.readString(info);             // tiles of another map (left by an older pack) are not this world's
                var o = JsonParser.parseString(json).getAsJsonObject();
                if ((o.has("scale") ? o.get("scale").getAsInt() : 1000) != dev.octocraft.world.MapScale.scale()) json = null;
            }
            if (json == null) {
                var res = Minecraft.getInstance().getResourceManager().getResource(Octocraft.id("worldmap/worldmap.json"));
                if (res.isEmpty()) return;
                try (var r = res.get().openAsReader()) { json = com.google.common.io.CharStreams.toString(r); }
                bundled = true;
            }
        } catch (Exception e) {
            Octocraft.LOGGER.warn("World map tiles: can't read worldmap.json: {}", e.toString());
            return;
        }
        try {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            levels = o.get("levels").getAsInt();
            x0 = o.get("x0").getAsInt();
            z0 = o.get("z0").getAsInt();
            x1 = o.get("x1").getAsInt();
            z1 = o.get("z1").getAsInt();
            if (o.has("scale")) scale = o.get("scale").getAsInt();
            present = true;
        } catch (Exception e) {
            Octocraft.LOGGER.warn("World map tiles: can't read {}: {}", info, e.toString());
        }
    }

    private static long key(int level, int x, int z) {
        return ((long) level << 56) ^ (((long) x & 0xFFFFFFFL) << 28) ^ ((long) z & 0xFFFFFFFL);
    }

    /** the tile's texture, or null if it isn't loaded yet (starts loading) or doesn't exist */
    public static ResourceLocation get(int level, int x, int z) {
        long k = key(level, x, z);
        ResourceLocation r = ready.get(k);
        if (r != null || missing.contains(k) || loading.contains(k)) return r;
        java.util.concurrent.Callable<InputStream> open;
        if (bundled) {
            var res = Minecraft.getInstance().getResourceManager().getResource(Octocraft.id("worldmap/z" + level + "/" + x + "_" + z + ".png"));
            if (res.isEmpty()) {
                missing.add(k);
                return null;
            }
            open = res.get()::open;
        } else {
            Path p = dir.resolve("z" + level).resolve(x + "_" + z + ".png");
            if (!Files.exists(p)) {
                missing.add(k);
                return null;
            }
            open = () -> Files.newInputStream(p);
        }
        loading.add(k);
        CompletableFuture.supplyAsync(() -> {
            try (InputStream in = open.call()) {
                return NativeImage.read(in);
            } catch (Exception e) {
                return null;
            }
        }, Util.backgroundExecutor()).thenAcceptAsync(img -> {
            loading.remove(k);
            if (img == null) {
                missing.add(k);
                return;
            }
            ResourceLocation loc = Octocraft.id("worldmap/" + level + "/" + (x < 0 ? "m" + -x : x) + "_" + (z < 0 ? "m" + -z : z));
            Minecraft.getInstance().getTextureManager().register(loc, new DynamicTexture(img));
            ready.put(k, loc);
            while (ready.size() > MAX_TEXTURES) {
                var it = ready.entrySet().iterator();
                Minecraft.getInstance().getTextureManager().release(it.next().getValue());
                it.remove();
            }
        }, Minecraft.getInstance());
        return null;
    }

    /** free every tile texture (on leaving the world) */
    public static void clear() {
        for (ResourceLocation r : ready.values()) Minecraft.getInstance().getTextureManager().release(r);
        ready.clear();
        missing.clear();
    }
}
