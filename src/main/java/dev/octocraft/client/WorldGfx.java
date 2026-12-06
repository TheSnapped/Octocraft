package dev.octocraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.model.data.ModelData;

/** World-space drawing helpers for camera modes: see-through block ghosts and line boxes. */
public final class WorldGfx {
    /** Draws a block model see-through and tinted at {@code pos}. Call {@link #flush()} after a batch. */
    public static void ghost(PoseStack pose, BlockState state, BlockPos pos, float r, float g, float b, float alpha) {
        if (state.getRenderShape() != RenderShape.MODEL) return;
        Minecraft mc = Minecraft.getInstance();
        BlockRenderDispatcher brd = mc.getBlockRenderer();
        VertexConsumer vc = new Alpha(buffers().getBuffer(Sheets.translucentCullBlockSheet()), alpha);
        pose.pushPose();
        pose.translate(pos.getX(), pos.getY(), pos.getZ());
        // slightly shrunk so ghosts don't z-fight with real blocks next to them
        pose.translate(0.5, 0.5, 0.5);
        pose.scale(0.998f, 0.998f, 0.998f);
        pose.translate(-0.5, -0.5, -0.5);
        brd.getModelRenderer().renderModel(pose.last(), vc, state, brd.getBlockModel(state), r, g, b,
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, Sheets.translucentCullBlockSheet());
        pose.popPose();
    }

    /**
     * A thin plate of the block's texture lying on top of the block at {@code pos}: used for road ghosts,
     * which would otherwise sit inside the terrain they replace and flicker or vanish.
     */
    public static void plate(PoseStack pose, BlockState state, BlockPos pos, float r, float g, float b, float alpha) {
        if (state.getRenderShape() != RenderShape.MODEL) return;
        Minecraft mc = Minecraft.getInstance();
        BlockRenderDispatcher brd = mc.getBlockRenderer();
        VertexConsumer vc = new Alpha(buffers().getBuffer(Sheets.translucentCullBlockSheet()), alpha);
        pose.pushPose();
        pose.translate(pos.getX(), pos.getY() + 1.015, pos.getZ());
        pose.scale(1f, 0.0625f, 1f);
        brd.getModelRenderer().renderModel(pose.last(), vc, state, brd.getBlockModel(state), r, g, b,
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, Sheets.translucentCullBlockSheet());
        pose.popPose();
    }

    public static void box(PoseStack pose, AABB box, float r, float g, float b, float a) {
        LevelRenderer.renderLineBox(pose, buffers().getBuffer(RenderType.lines()), box, r, g, b, a);
    }

    public static void line(PoseStack pose, double x1, double y1, double z1, double x2, double y2, double z2, float r, float g, float b, float a) {
        VertexConsumer vc = buffers().getBuffer(RenderType.lines());
        float nx = (float) (x2 - x1), ny = (float) (y2 - y1), nz = (float) (z2 - z1);
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < 1e-4) return;
        nx /= len;
        ny /= len;
        nz /= len;
        PoseStack.Pose p = pose.last();
        vc.addVertex(p, (float) x1, (float) y1, (float) z1).setColor(r, g, b, a).setNormal(p, nx, ny, nz);
        vc.addVertex(p, (float) x2, (float) y2, (float) z2).setColor(r, g, b, a).setNormal(p, nx, ny, nz);
    }

    public static MultiBufferSource.BufferSource buffers() {
        return Minecraft.getInstance().renderBuffers().bufferSource();
    }

    public static void flush() {
        buffers().endBatch(Sheets.translucentCullBlockSheet());
        buffers().endBatch(RenderType.lines());
    }

    /** Passes vertices through, replacing their alpha. */
    private record Alpha(VertexConsumer inner, float alpha) implements VertexConsumer {
        @Override public VertexConsumer addVertex(float x, float y, float z) { inner.addVertex(x, y, z); return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { inner.setColor(r, g, b, (int) (a * alpha)); return this; }
        @Override public VertexConsumer setUv(float u, float v) { inner.setUv(u, v); return this; }
        @Override public VertexConsumer setUv1(int u, int v) { inner.setUv1(u, v); return this; }
        @Override public VertexConsumer setUv2(int u, int v) { inner.setUv2(u, v); return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { inner.setNormal(x, y, z); return this; }
    }

    private WorldGfx() {}
}
