package dev.octocraft.client.worldmap;

import com.mojang.blaze3d.platform.NativeImage;
import dev.octocraft.Octocraft;
import dev.octocraft.client.ClientState;
import dev.octocraft.client.MapOverlayRenderer;
import dev.octocraft.client.MapMode;
import dev.octocraft.world.Nation;
import dev.octocraft.world.WorldSnapshot;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;

/**
 * Nation territory for the whole map as one texture, one pixel per chunk: a light fill in the nation's colour
 * (or relation colour) and a strong edge where territory meets someone else's or nobody's. Rebuilt when the
 * synced state or the map mode changes. Also works out where each nation's name goes.
 */
public final class ClaimLayer {
    public static final ResourceLocation TEXTURE = Octocraft.id("worldmap/claims");

    /** nation -> {centre x, centre z (blocks), chunk count, min x, max x} */
    public static final Map<UUID, double[]> labels = new HashMap<>();
    public static int cx0, cz0, w, h;                       // chunk grid covered by the texture

    private static DynamicTexture tex;
    private static int builtVersion = -1;
    private static MapMode builtMode;

    private ClaimLayer() {}

    public static void update(MapMode mode) {
        if (!MapTiles.present) return;
        if (tex != null && builtVersion == ClientState.version && builtMode == mode) return;
        builtVersion = ClientState.version;
        builtMode = mode;
        cx0 = MapTiles.x0 >> 4;
        cz0 = MapTiles.z0 >> 4;
        w = (MapTiles.x1 - MapTiles.x0) >> 4;
        h = (MapTiles.z1 - MapTiles.z0) >> 4;
        if (tex == null) {
            tex = new DynamicTexture(w, h, true);
            Minecraft.getInstance().getTextureManager().register(TEXTURE, tex);
        }
        NativeImage img = tex.getPixels();
        img.fillRect(0, 0, w, h, 0);
        labels.clear();
        WorldSnapshot s = ClientState.snapshot;
        Nation mine = ClientState.myNation();
        Map<UUID, Integer> colour = new HashMap<>();
        for (Nation n : s.nations.values()) {
            int c = mode == MapMode.DIPLOMACY ? MapOverlayRenderer.relationColour(s, mine, n) : n.colour;
            colour.put(n.id, c);
        }
        // the nations' claims, then the native peoples' homelands where nobody has claimed (drawn fainter)
        var natives = s.nativeLand();
        java.util.List<Long2ObjectMap.Entry<UUID>> cells = new java.util.ArrayList<>(s.claims.long2ObjectEntrySet());
        for (Long2ObjectMap.Entry<UUID> e : natives.long2ObjectEntrySet()) if (!s.claims.containsKey(e.getLongKey())) cells.add(e);
        for (Long2ObjectMap.Entry<UUID> e : cells) {
            long k = e.getLongKey();
            int cx = ChunkPos.getX(k), cz = ChunkPos.getZ(k);
            int px = cx - cx0, pz = cz - cz0;
            if (px < 0 || pz < 0 || px >= w || pz >= h) continue;
            UUID owner = e.getValue();
            Integer c = colour.get(owner);
            if (c == null) continue;
            boolean edge = !owner.equals(s.ownerId(ChunkPos.asLong(cx + 1, cz))) || !owner.equals(s.ownerId(ChunkPos.asLong(cx - 1, cz)))
                    || !owner.equals(s.ownerId(ChunkPos.asLong(cx, cz + 1))) || !owner.equals(s.ownerId(ChunkPos.asLong(cx, cz - 1)));
            boolean homeland = !s.claims.containsKey(k);
            int rgb = edge ? darker(c) : c;
            int a = edge ? (homeland ? 170 : 230) : (homeland ? 70 : 110);
            img.setPixelRGBA(px, pz, abgr(a, rgb));
            double[] l = labels.computeIfAbsent(owner, u -> new double[] {0, 0, 0, Double.MAX_VALUE, -Double.MAX_VALUE});
            l[0] += cx * 16 + 8;
            l[1] += cz * 16 + 8;
            l[2]++;
            l[3] = Math.min(l[3], cx * 16);
            l[4] = Math.max(l[4], cx * 16 + 16);
        }
        for (double[] l : labels.values()) {
            l[0] /= l[2];
            l[1] /= l[2];
        }
        tex.upload();
    }

    private static int abgr(int a, int rgb) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        return a << 24 | b << 16 | g << 8 | r;
    }

    private static int darker(int rgb) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        return (r * 3 / 5) << 16 | (g * 3 / 5) << 8 | (b * 3 / 5);
    }

    public static void clear() {
        if (tex != null) Minecraft.getInstance().getTextureManager().release(TEXTURE);
        tex = null;
        builtVersion = -1;
        labels.clear();
    }
}
