package dev.octocraft.client.rail;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.octocraft.vehicle.SearchlightBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

/**
 * A searchlight's beam: a long, widening shaft of light from the lamp along the crew's aim, faint at its far end,
 * swinging smoothly after the aim the server sends. Drawn additive, so it glows against the night sky.
 */
public class SearchlightRenderer implements BlockEntityRenderer<SearchlightBlockEntity> {
    /** how far the beam is drawn (blocks) */
    public static float LENGTH = 260;

    public SearchlightRenderer(BlockEntityRendererProvider.Context c) {}

    @Override
    public void render(SearchlightBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (Float.isNaN(be.shownYaw)) { be.shownYaw = be.yaw; be.shownPitch = be.pitch; }
        // the crew swings it at a hand-wheel's pace
        be.shownYaw += Mth.clamp(Mth.wrapDegrees(be.yaw - be.shownYaw), -1.5f, 1.5f);
        be.shownPitch += Mth.clamp(be.pitch - be.shownPitch, -1f, 1f);
        be.shownOn = Mth.clamp(be.shownOn + (be.on ? 0.03f : -0.05f), 0, 1);   // the arc strikes up, and dies
        if (be.shownOn <= 0) return;
        pose.pushPose();
        pose.translate(0.5, 1.05, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-be.shownYaw));
        pose.mulPose(Axis.XP.rotationDegrees(-be.shownPitch));
        Matrix4f m = pose.last().pose();
        VertexConsumer vc = buffers.getBuffer(RenderType.lightning());
        int a0 = (int) (150 * be.shownOn), a1 = 0;
        float r0 = 0.45f, r1 = 5.5f, L = LENGTH;
        int sides = 8;
        for (int i = 0; i < sides; i++) {                             // a widening eight-sided shaft along +z
            double t0 = Math.PI * 2 * i / sides, t1 = Math.PI * 2 * (i + 1) / sides;
            float c0 = (float) Math.cos(t0), s0 = (float) Math.sin(t0), c1 = (float) Math.cos(t1), s1 = (float) Math.sin(t1);
            vc.addVertex(m, c0 * r0, s0 * r0, 0).setColor(255, 250, 225, a0);
            vc.addVertex(m, c1 * r0, s1 * r0, 0).setColor(255, 250, 225, a0);
            vc.addVertex(m, c1 * r1, s1 * r1, L).setColor(255, 250, 225, a1);
            vc.addVertex(m, c0 * r1, s0 * r1, L).setColor(255, 250, 225, a1);
        }
        // the glare of the lens
        float g = 0.55f;
        int ga = (int) (220 * be.shownOn);
        vc.addVertex(m, -g, -g, 0.02f).setColor(255, 255, 240, ga);
        vc.addVertex(m, g, -g, 0.02f).setColor(255, 255, 240, ga);
        vc.addVertex(m, g, g, 0.02f).setColor(255, 255, 240, ga);
        vc.addVertex(m, -g, g, 0.02f).setColor(255, 255, 240, ga);
        pose.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(SearchlightBlockEntity be) { return true; }

    @Override
    public int getViewDistance() { return 320; }

    @Override
    public AABB getRenderBoundingBox(SearchlightBlockEntity be) { return new AABB(be.getBlockPos()).inflate(LENGTH); }
}
