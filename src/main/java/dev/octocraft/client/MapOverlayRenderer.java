package dev.octocraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.octocraft.world.Nation;
import dev.octocraft.world.Relation;
import dev.octocraft.world.WorldSnapshot;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Draws the active map mode onto the terrain: chunk tints draped over the ground, borders, labels, brush. */
public final class MapOverlayRenderer {
    public static final int OWN = 0x3B6FD9, ALLY = 0x3FAF4A, ENEMY = 0xD23B2E, NEUTRAL = 0x9A9A9A;

    private MapOverlayRenderer() {}

    public static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || !StrategicCamera.isActive()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || e.getPoseStack() == null) return;
        Camera cam = e.getCamera();
        Vec3 cp = cam.getPosition();
        MapPicker.capture(e.getProjectionMatrix(), e.getModelViewMatrix(), cp);

        MapMode mode = StrategicMapScreen.mode;
        WorldSnapshot s = ClientState.snapshot;
        Nation mine = ClientState.myNation();
        PoseStack ps = e.getPoseStack();
        ps.pushPose();
        ps.translate(-cp.x, -cp.y, -cp.z);
        Matrix4f m = ps.last().pose();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer vc = buffers.getBuffer(RenderType.debugQuads());

        int radius = mc.options.getEffectiveRenderDistance();
        int pcx = mc.player.chunkPosition().x, pcz = mc.player.chunkPosition().z;

        for (int cx = pcx - radius; cx <= pcx + radius; cx++) {
            for (int cz = pcz - radius; cz <= pcz + radius; cz++) {
                if (!level.hasChunk(cx, cz)) continue;
                long key = ChunkPos.asLong(cx, cz);
                Nation owner = s.owner(key);
                float[] h = corners(level, cx, cz);
                int fill = -1, alpha = 0;
                switch (mode) {
                    case POLITICAL -> { if (owner != null) { fill = SubjectLook.fill(s, mine, owner, false, cx, cz); alpha = 90; } }
                    case DIPLOMACY -> { if (owner != null) { fill = SubjectLook.fill(s, mine, owner, true, cx, cz); alpha = 110; } }
                    case RESOURCES -> { fill = ResourceKind.at(level, cx * 16 + 8, cz * 16 + 8).colour; alpha = 100; }
                    case SUPPLY -> {
                        if (mine != null) { fill = supplyColour(supply(s, mine.id, cx, cz)); alpha = 105; }
                    }
                    case TERRAIN -> { }
                }
                if (fill >= 0) drape(vc, m, cx, cz, h, fill, alpha);
                if (owner != null && (mode == MapMode.POLITICAL || mode == MapMode.DIPLOMACY)) {
                    Nation lord = SubjectLook.overlord(s, owner);
                    int bc = mode == MapMode.POLITICAL ? (lord != null ? lord.colour : owner.colour) : relationColour(s, mine, owner);
                    borders(vc, m, s, owner, cx, cz, h, darker(bc));
                }
            }
        }

        // brush preview and hover outline
        LongSet brush = StrategicMapScreen.brush;
        int brushColour = switch (StrategicMapScreen.tool) { case UNCLAIM -> 0xE04030; case MARK -> 0x30D0E0; default -> 0xF0D040; };
        for (long k : brush) {
            ChunkPos c = new ChunkPos(k);
            if (level.hasChunk(c.x, c.z)) drape(vc, m, c.x, c.z, corners(level, c.x, c.z), brushColour, 120);
        }
        for (long k : StrategicMapScreen.marked) {
            ChunkPos c = new ChunkPos(k);
            if (level.hasChunk(c.x, c.z)) drape(vc, m, c.x, c.z, corners(level, c.x, c.z), 0x30D0E0, 110);
        }
        if (MapPicker.hasHover) {
            ChunkPos c = new ChunkPos(MapPicker.hoveredChunk);
            if (level.hasChunk(c.x, c.z)) outline(vc, m, c.x, c.z, corners(level, c.x, c.z), 0xFFFFFF, 220);
        }
        buffers.endBatch(RenderType.debugQuads());

        // nation names: one per piece of land in view (NationLabels: colonies get their own, at the piece's heart)
        if (mode == MapMode.POLITICAL || mode == MapMode.DIPLOMACY) {
            Font font = mc.font;
            double range = (radius + 1) * 16.0;
            boolean any = false;
            for (var l : dev.octocraft.client.worldmap.NationLabels.get()) {
                if (Math.abs(l.x() - mc.player.getX()) > range || Math.abs(l.z() - mc.player.getZ()) > range) continue;
                Nation n = s.nations.get(l.owner());
                if (n == null) continue;
                double x = l.x(), z = l.z(), y = ground(level, x, z) + 10;
                double dist = cp.distanceTo(new Vec3(x, y, z));
                float scale = (float) Math.max(0.03, dist * 0.0022) * (float) Math.min(2.5, 0.6 + Math.sqrt(l.cells()) * 0.15);
                ps.pushPose();
                ps.translate(x, y, z);
                ps.mulPose(cam.rotation());
                ps.scale(scale, -scale, scale);
                String sub = SubjectLook.label(s, n);
                String text = sub != null && l.cells() >= 40 ? sub : n.name;   // "X (subject of Y)" on pieces big enough for it
                font.drawInBatch(text, -font.width(text) / 2f, 0, l.homeland() ? 0xFFF0E2C0 : 0xFFFFFFFF, false, ps.last().pose(), buffers,
                        Font.DisplayMode.SEE_THROUGH, 0x60000000, LightTexture.FULL_BRIGHT);
                ps.popPose();
                any = true;
            }
            if (any) buffers.endBatch();
        }
        towns(mc, level, s, mine, ps, buffers, cp, cam, radius);
        ps.popPose();
    }

    /** town names (★ capital) and settler convoys on the road, in every map mode */
    private static void towns(Minecraft mc, ClientLevel level, WorldSnapshot s, Nation mine, PoseStack ps,
                              MultiBufferSource.BufferSource buffers, Vec3 cp, Camera cam, int radius) {
        Font font = mc.font;
        double range = (radius + 1) * 16.0;
        boolean any = false;
        for (dev.octocraft.world.TownRecord t : ClientTowns.towns()) {
            double x = t.centre().getX() + 0.5, z = t.centre().getZ() + 0.5;
            if (Math.abs(x - mc.player.getX()) > range || Math.abs(z - mc.player.getZ()) > range) continue;
            Nation owner = t.nation() == null ? null : s.nations.get(t.nation());
            boolean capital = owner != null && t.id().equals(owner.capital);
            String txt = (capital ? "★ " : "") + t.name();
            int colour = owner == null ? 0xFFBBBBBB : 0xFF000000 | brighter(owner.colour);
            float size = switch (t.tier()) { case SETTLEMENT -> 0.8f; case TOWN -> 1.0f; case CITY -> 1.25f; case METROPOLIS -> 1.5f; };
            label(font, ps, buffers, cp, cam, x, ground(level, x, z) + 6, z, txt, colour, size * (capital ? 1.2f : 1f));
            any = true;
        }
        long now = level.getGameTime();
        for (dev.octocraft.world.SettlerConvoy v : s.convoys) {
            boolean own = mine != null && v.nation().equals(mine.id);
            double[] p = v.position(now);
            if (Math.abs(p[0] - mc.player.getX()) > range || Math.abs(p[1] - mc.player.getZ()) > range) continue;
            label(font, ps, buffers, cp, cam, p[0], ground(level, p[0], p[1]) + 4, p[1],
                    (v.atSea(now) ? "⛵ " : "⛟ ") + v.name(), own ? 0xFF9FE09F : 0xFFDDDDDD, 0.8f);
            double sx = v.site().getX() + 0.5, sz = v.site().getZ() + 0.5;
            if (own) label(font, ps, buffers, cp, cam, sx, ground(level, sx, sz) + 4, sz, "◌ " + v.name(), 0xFF9FE09F, 0.7f);
            any = true;
        }
        if (any) buffers.endBatch();
    }

    private static double ground(ClientLevel level, double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        return level.hasChunk(bx >> 4, bz >> 4) ? level.getHeight(Heightmap.Types.WORLD_SURFACE, bx, bz) : 64;
    }

    private static void label(Font font, PoseStack ps, MultiBufferSource buffers, Vec3 cp, Camera cam,
                              double x, double y, double z, String txt, int colour, float size) {
        double dist = cp.distanceTo(new Vec3(x, y, z));
        float scale = (float) Math.max(0.025, dist * 0.0018) * size;
        ps.pushPose();
        ps.translate(x, y, z);
        ps.mulPose(cam.rotation());
        ps.scale(scale, -scale, scale);
        font.drawInBatch(txt, -font.width(txt) / 2f, 0, colour, false, ps.last().pose(), buffers,
                Font.DisplayMode.SEE_THROUGH, 0x70000000, LightTexture.FULL_BRIGHT);
        ps.popPose();
    }

    private static int brighter(int rgb) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        return ((r + 255) / 2) << 16 | ((g + 255) / 2) << 8 | (b + 255) / 2;
    }

    // ---- colours -------------------------------------------------------------------------------------
    public static int relationColour(WorldSnapshot s, Nation mine, Nation other) {
        return SubjectLook.relation(s, mine, other);       // subjects as family, not allies (C31)
    }

    /** PLACEHOLDER supply: 100% inside your territory, falling 20% per chunk outside it. Railways, depots and
     *  roads will drive the real value (see docs/NATIONS.md). */
    public static int supply(WorldSnapshot s, UUID nation, int cx, int cz) {
        if (nation.equals(s.claims.get(ChunkPos.asLong(cx, cz)))) return 100;
        for (int d = 1; d <= 5; d++) {
            for (int dx = -d; dx <= d; dx++) {
                for (int dz = -d; dz <= d; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != d) continue;
                    if (nation.equals(s.claims.get(ChunkPos.asLong(cx + dx, cz + dz)))) return 100 - 20 * d;
                }
            }
        }
        return 0;
    }

    private static int supplyColour(int pct) {
        float t = pct / 100f;   // red -> yellow -> green
        int r = (int) (t < 0.5f ? 220 : 220 * (1 - t) * 2);
        int g = (int) (t < 0.5f ? 200 * t * 2 : 200);
        return (r << 16) | (g << 8) | 40;
    }

    private static int darker(int c) {
        return (((c >> 16 & 255) * 3 / 4) << 16) | (((c >> 8 & 255) * 3 / 4) << 8) | ((c & 255) * 3 / 4);
    }

    // ---- geometry -----------------------------------------------------------------------------------
    /** ground height at a 5x5 grid of points across the chunk (every 4 blocks), row-major by z */
    private static float[] corners(ClientLevel level, int cx, int cz) {
        float[] h = new float[25];
        for (int j = 0; j < 5; j++) {
            for (int i = 0; i < 5; i++) {
                int x = cx * 16 + Math.min(i * 4, 15), z = cz * 16 + Math.min(j * 4, 15);
                h[j * 5 + i] = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 0.08f;
            }
        }
        return h;
    }

    private static void drape(VertexConsumer vc, Matrix4f m, int cx, int cz, float[] h, int rgb, int a) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        float x0 = cx * 16, z0 = cz * 16;
        for (int j = 0; j < 4; j++) {
            for (int i = 0; i < 4; i++) {
                float xa = x0 + i * 4, xb = xa + 4, za = z0 + j * 4, zb = za + 4;
                vc.addVertex(m, xa, h[j * 5 + i], za).setColor(r, g, b, a);
                vc.addVertex(m, xa, h[(j + 1) * 5 + i], zb).setColor(r, g, b, a);
                vc.addVertex(m, xb, h[(j + 1) * 5 + i + 1], zb).setColor(r, g, b, a);
                vc.addVertex(m, xb, h[j * 5 + i + 1], za).setColor(r, g, b, a);
            }
        }
    }

    /** a 1-block band just inside each edge of the chunk that faces a different owner (visible from above) */
    private static void borders(VertexConsumer vc, Matrix4f m, WorldSnapshot s, Nation owner, int cx, int cz, float[] h, int rgb) {
        boolean n = !owner.id.equals(s.ownerId(ChunkPos.asLong(cx, cz - 1)));
        boolean so = !owner.id.equals(s.ownerId(ChunkPos.asLong(cx, cz + 1)));
        boolean w = !owner.id.equals(s.ownerId(ChunkPos.asLong(cx - 1, cz)));
        boolean e = !owner.id.equals(s.ownerId(ChunkPos.asLong(cx + 1, cz)));
        edges(vc, m, cx, cz, h, rgb, 230, n, so, w, e, 1.2f);
    }

    private static void outline(VertexConsumer vc, Matrix4f m, int cx, int cz, float[] h, int rgb, int a) {
        edges(vc, m, cx, cz, h, rgb, a, true, true, true, true, 0.6f);
    }

    private static void edges(VertexConsumer vc, Matrix4f m, int cx, int cz, float[] h, int rgb, int a,
                              boolean north, boolean south, boolean west, boolean east, float width) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        float x0 = cx * 16, z0 = cz * 16, lift = 0.05f;
        for (int k = 0; k < 4; k++) {
            float a0 = k * 4, a1 = a0 + 4;
            if (north) band(vc, m, x0 + a0, z0, x0 + a1, z0, 0, width, h[k] + lift, h[k + 1] + lift, r, g, b, a);
            if (south) band(vc, m, x0 + a0, z0 + 16, x0 + a1, z0 + 16, 0, -width, h[20 + k] + lift, h[20 + k + 1] + lift, r, g, b, a);
            if (west) band(vc, m, x0, z0 + a0, x0, z0 + a1, width, 0, h[k * 5] + lift, h[(k + 1) * 5] + lift, r, g, b, a);
            if (east) band(vc, m, x0 + 16, z0 + a0, x0 + 16, z0 + a1, -width, 0, h[k * 5 + 4] + lift, h[(k + 1) * 5 + 4] + lift, r, g, b, a);
        }
    }

    private static void band(VertexConsumer vc, Matrix4f m, float xa, float za, float xb, float zb, float ox, float oz,
                             float ya, float yb, int r, int g, int b, int a) {
        vc.addVertex(m, xa, ya, za).setColor(r, g, b, a);
        vc.addVertex(m, xa + ox, ya, za + oz).setColor(r, g, b, a);
        vc.addVertex(m, xb + ox, yb, zb + oz).setColor(r, g, b, a);
        vc.addVertex(m, xb, yb, zb).setColor(r, g, b, a);
    }
}
