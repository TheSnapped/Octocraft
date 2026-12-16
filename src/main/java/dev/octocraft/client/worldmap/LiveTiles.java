package dev.octocraft.client.worldmap;

import com.mojang.blaze3d.platform.NativeImage;
import dev.octocraft.Octocraft;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Dynmap's live layer: chunks the player has had loaded are drawn from their real blocks (top block colour,
 * shaded by height like a vanilla map) into region-sized tiles, which cover the base map wherever the world has
 * been seen. Kept per world on the client (octocraft/livemap/...), so explored land stays drawn. Nearby chunks are
 * redrawn every so often, so new buildings, rail lines and craters appear.
 */
public final class LiveTiles {
    private static final int SIZE = 512, CHUNKS_PER_TICK = 24, RESCAN_TICKS = 200, SAVE_TICKS = 1200, RADIUS = 10, MOST = 160;

    private static final class Tile {
        NativeImage img;
        DynamicTexture tex;
        ResourceLocation loc;
        boolean dirty, unsaved;
        int used;                                                // the tick it was last drawn on or shown
    }

    private static final Map<Long, Tile> tiles = new HashMap<>();
    private static final Set<Long> absent = new HashSet<>();     // regions with no saved tile
    private static final ArrayDeque<Long> queue = new ArrayDeque<>();
    private static final Set<Long> queued = new HashSet<>();
    private static Path dir;
    private static int ticks;

    private LiveTiles() {}

    // ---- lifecycle ----------------------------------------------------------------------------------
    /** the folder for this world: per single-player save, or per server address */
    static Path folder() {
        if (dir != null) return dir;
        Minecraft mc = Minecraft.getInstance();
        String id;
        if (mc.getSingleplayerServer() != null) {
            id = "sp_" + mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName();
        } else {
            ServerData sd = mc.getCurrentServer();
            id = "mp_" + (sd == null ? "unknown" : sd.ip) + "_" + dev.octocraft.world.MapScale.scale();   // another scale is another world
        }
        dir = mc.gameDirectory.toPath().resolve("octocraft").resolve("livemap").resolve(id.replaceAll("[^A-Za-z0-9._-]", "_"));
        return dir;
    }

    public static void clear() {
        saveAll();
        ExploredMap.clear();
        for (Tile t : tiles.values()) if (t.loc != null) Minecraft.getInstance().getTextureManager().release(t.loc);
        tiles.clear();
        absent.clear();
        queue.clear();
        queued.clear();
        dir = null;
    }

    public static void chunkLoaded(LevelChunk c) {
        if (c.getLevel() instanceof ClientLevel l && l.dimension() == Level.OVERWORLD) enqueue(c.getPos().toLong());
    }

    private static void enqueue(long chunk) {
        if (queued.add(chunk)) queue.add(chunk);
    }

    /** client tick: draw queued chunks, rescan around the player, save now and then */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || level.dimension() != Level.OVERWORLD) return;
        ticks++;
        if (ticks % RESCAN_TICKS == 0) {
            ChunkPos p = mc.player.chunkPosition();
            for (int dx = -RADIUS; dx <= RADIUS; dx++)
                for (int dz = -RADIUS; dz <= RADIUS; dz++) enqueue(ChunkPos.asLong(p.x + dx, p.z + dz));
        }
        for (int i = 0; i < CHUNKS_PER_TICK && !queue.isEmpty(); i++) {
            long k = queue.poll();
            queued.remove(k);
            ChunkPos c = new ChunkPos(k);
            LevelChunk chunk = level.getChunkSource().getChunk(c.x, c.z, false);
            if (chunk != null && !chunk.isEmpty()) draw(level, chunk);
        }
        if (ticks % 20 == 0) for (Tile t : tiles.values()) if (t.dirty && t.tex != null) { t.tex.upload(); t.dirty = false; }
        if (ticks % SAVE_TICKS == 0) saveAll();
        if (ticks % 100 == 0 && tiles.size() > MOST) letGo();
        ExploredMap.tick();
    }

    /** explorers chart far more land than one player sees: tiles not looked at for a while go back to the disk */
    private static void letGo() {
        saveAll();
        for (var it = tiles.values().iterator(); it.hasNext(); ) {
            Tile t = it.next();
            if (t.unsaved || ticks - t.used < 200) continue;
            Minecraft.getInstance().getTextureManager().release(t.loc);
            it.remove();
        }
    }

    /** land an explorer surveyed (world.Explorers): drawn where the player hasn't been */
    static void surveyed(long cell, byte[] colours) {
        int n = dev.octocraft.world.Explorers.BLOCKS;
        int x0 = ChunkPos.getX(cell) * n, z0 = ChunkPos.getZ(cell) * n;
        Tile t = tile(x0 >> 9, z0 >> 9, true);
        int ox = x0 & 511, oz = z0 & 511;
        for (int z = 0; z < n; z++)
            for (int x = 0; x < n; x++) {
                byte c = colours[z * n + x];
                if (c != 0 && t.img.getPixelRGBA(ox + x, oz + z) == 0) t.img.setPixelRGBA(ox + x, oz + z, MapColor.getColorFromPackedId(c));
            }
        t.dirty = true;
        t.unsaved = true;
    }

    // ---- drawing ------------------------------------------------------------------------------------
    private static void draw(ClientLevel level, LevelChunk chunk) {
        ChunkPos c = chunk.getPos();
        int rx = c.x >> 5, rz = c.z >> 5;
        Tile t = tile(rx, rz, true);
        int ox = (c.x & 31) * 16, oz = (c.z & 31) * 16;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int wx = c.getMinBlockX() + x, wz = c.getMinBlockZ() + z;
                int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                pos.set(wx, y, wz);
                BlockState st = chunk.getBlockState(pos);
                MapColor mc = st.getMapColor(level, pos);
                if (mc == MapColor.NONE && y > level.getMinBuildHeight()) {   // glass, plants: look one lower
                    pos.setY(y - 1);
                    st = chunk.getBlockState(pos);
                    mc = st.getMapColor(level, pos);
                }
                // shade like a vanilla map: lit if higher than the block to the north, dark if lower
                int north = level.getHeight(Heightmap.Types.WORLD_SURFACE, wx, wz - 1);
                MapColor.Brightness b = mc == MapColor.WATER ? MapColor.Brightness.NORMAL
                        : y > north ? MapColor.Brightness.HIGH : y < north ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
                int abgr = mc == MapColor.NONE ? 0 : mc.calculateRGBColor(b) | 0xFF000000;
                t.img.setPixelRGBA(ox + x, oz + z, abgr);
            }
        }
        t.dirty = true;
        t.unsaved = true;
    }

    /** the region's tile; loads it from disk, or makes an empty one if `create` */
    private static Tile tile(int rx, int rz, boolean create) {
        long k = ChunkPos.asLong(rx, rz);
        Tile t = tiles.get(k);
        if (t != null) {
            t.used = ticks;
            return t;
        }
        if (!create && absent.contains(k)) return null;
        Path p = folder().resolve(rx + "_" + rz + ".png");
        NativeImage img = null;
        if (Files.exists(p)) {
            try (var in = Files.newInputStream(p)) {
                img = NativeImage.read(in);
            } catch (Exception e) {
                Octocraft.LOGGER.warn("live map tile {} unreadable: {}", p, e.toString());
            }
        }
        if (img == null) {
            if (!create) {
                absent.add(k);
                return null;
            }
            img = new NativeImage(SIZE, SIZE, true);
        }
        absent.remove(k);
        t = new Tile();
        t.img = img;
        t.used = ticks;
        t.tex = new DynamicTexture(img);
        t.loc = Octocraft.id("livemap/" + (rx < 0 ? "m" + -rx : rx) + "_" + (rz < 0 ? "m" + -rz : rz));
        Minecraft.getInstance().getTextureManager().register(t.loc, t.tex);
        tiles.put(k, t);
        return t;
    }

    /** texture of a region's live tile for the map, or null if nothing of it has been seen */
    public static ResourceLocation texture(int rx, int rz) {
        Tile t = tile(rx, rz, false);
        return t == null ? null : t.loc;
    }

    private static void saveAll() {
        if (tiles.isEmpty()) return;
        try {
            Files.createDirectories(folder());
            for (var e : tiles.entrySet()) {
                Tile t = e.getValue();
                if (!t.unsaved) continue;
                ChunkPos r = new ChunkPos(e.getKey());
                t.img.writeToFile(folder().resolve(r.x + "_" + r.z + ".png"));
                t.unsaved = false;
            }
            ExploredMap.save();
        } catch (Exception ex) {
            Octocraft.LOGGER.warn("live map: saving failed: {}", ex.toString());
        }
    }
}
