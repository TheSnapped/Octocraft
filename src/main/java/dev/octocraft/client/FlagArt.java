package dev.octocraft.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.octocraft.Octocraft;
import dev.octocraft.world.Flag;
import dev.octocraft.world.Nation;
import dev.octocraft.world.TownRecord;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.HashMap;
import java.util.Map;

/** Draws nations' flags ({@link Flag}): on the screens, and on a staff over every town hall near the player. */
public final class FlagArt {
    private FlagArt() {}

    private static final Map<String, ResourceLocation> TEXTURES = new HashMap<>();
    private static int made;

    /** the flag as a texture (made once for each different flag; the designer's many tries are cleared now and then) */
    public static ResourceLocation texture(Flag f) {
        String key = f.text();
        ResourceLocation r = TEXTURES.get(key);
        if (r != null) return r;
        if (TEXTURES.size() > 400) {
            TEXTURES.values().forEach(t -> Minecraft.getInstance().getTextureManager().release(t));
            TEXTURES.clear();
        }
        NativeImage img = new NativeImage(Flag.W, Flag.H, false);
        for (int x = 0; x < Flag.W; x++)
            for (int y = 0; y < Flag.H; y++) {
                int c = f.pixel(x, y);
                img.setPixelRGBA(x, y, 0xFF000000 | (c & 255) << 16 | c & 0xFF00 | c >> 16 & 255);
            }
        r = Octocraft.id("flag/" + made++);
        Minecraft.getInstance().getTextureManager().register(r, new DynamicTexture(img));
        TEXTURES.put(key, r);
        return r;
    }

    /** the flag at x, y, {@code w} wide (two thirds as high), with a thin dark edge */
    public static void draw(GuiGraphics g, Flag f, int x, int y, int w) {
        int h = Math.round(w * Flag.H / (float) Flag.W);
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF1A120B);
        g.blit(texture(f), x, y, w, h, 0, 0, Flag.W, Flag.H, Flag.W, Flag.H);
    }

    /** blocks from which the flags over the towns are drawn, the height of the cloth's top over the roofs, and the cloth */
    private static final double SEEN = 192;
    private static final float STAFF = 7, CLOTH_W = 3.6f, CLOTH_H = 2.4f;

    /** the flags over the town halls */
    static void world(RenderLevelStageEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || e.getPoseStack() == null || mc.level.dimension() != net.minecraft.world.level.Level.OVERWORLD) return;
        var cp = e.getCamera().getPosition();
        var buffers = mc.renderBuffers().bufferSource();
        boolean any = false;
        for (TownRecord t : ClientTowns.towns()) {
            Nation n = t.nation() == null ? null : ClientState.snapshot.nations.get(t.nation());
            if (n == null) continue;
            double dx = t.centre().getX() + 0.5 - cp.x, dz = t.centre().getZ() + 0.5 - cp.z;
            if (dx * dx + dz * dz > SEEN * SEEN || !mc.level.hasChunk(t.centre().getX() >> 4, t.centre().getZ() >> 4)) continue;
            int roof = mc.level.getHeight(Heightmap.Types.WORLD_SURFACE, t.centre().getX(), t.centre().getZ());
            PoseStack ps = e.getPoseStack();
            ps.pushPose();
            ps.translate(dx, roof - cp.y, dz);
            var m = ps.last();
            VertexConsumer staff = buffers.getBuffer(RenderType.entitySolid(WHITE));
            box(staff, m, -0.07f, 0, -0.07f, 0.07f, STAFF, 0.07f, 0xFF5A4430);
            box(staff, m, -0.13f, STAFF, -0.13f, 0.13f, STAFF + 0.22f, 0.13f, 0xFFC8A45A);
            VertexConsumer v = buffers.getBuffer(RenderType.entityCutoutNoCull(texture(Flag.of(n))));
            // the cloth hangs in still folds
            int parts = 12;
            for (int i = 0; i < parts; i++) {
                float u0 = i / (float) parts, u1 = (i + 1) / (float) parts;
                float z0 = fold(u0), z1 = fold(u1), d0 = u0 * 0.18f, d1 = u1 * 0.18f, top = STAFF - 0.15f;
                vertex(v, m, 0.07f + u0 * CLOTH_W, top - d0, z0, u0, 0, z1 - z0);
                vertex(v, m, 0.07f + u0 * CLOTH_W, top - CLOTH_H - d0, z0, u0, 1, z1 - z0);
                vertex(v, m, 0.07f + u1 * CLOTH_W, top - CLOTH_H - d1, z1, u1, 1, z1 - z0);
                vertex(v, m, 0.07f + u1 * CLOTH_W, top - d1, z1, u1, 0, z1 - z0);
            }
            ps.popPose();
            any = true;
        }
        if (any) buffers.endBatch();
    }

    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    private static float fold(float u) { return (float) Math.sin(u * 9) * 0.16f * u; }

    private static void vertex(VertexConsumer v, PoseStack.Pose m, float x, float y, float z, float u, float w, float slope) {
        int s = 255 - (int) (Math.min(1, Math.abs(slope) * 12) * 45);
        v.addVertex(m, x, y, z).setColor(s, s, s, 255).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light()).setNormal(m, 0, 1, 0);
    }

    private static int light() {
        var l = Minecraft.getInstance().level;
        int sky = l == null ? 15 : 15 - l.getSkyDarken();
        return LightTexture.pack(0, Math.max(4, sky));
    }

    private static void box(VertexConsumer v, PoseStack.Pose m, float x0, float y0, float z0, float x1, float y1, float z1, int c) {
        float[][] q = {{x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0}, {x1, y0, z1, x1, y1, z1, x0, y1, z1, x0, y0, z1},
                {x0, y0, z1, x0, y1, z1, x0, y1, z0, x0, y0, z0}, {x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1}, {x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0}};
        for (float[] f : q)
            for (int i = 0; i < 4; i++)
                v.addVertex(m, f[i * 3], f[i * 3 + 1], f[i * 3 + 2]).setColor(c).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light()).setNormal(m, 0, 1, 0);
    }
}
