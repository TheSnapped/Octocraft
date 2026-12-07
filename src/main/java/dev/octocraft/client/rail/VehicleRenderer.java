package dev.octocraft.client.rail;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.octocraft.vehicle.VehicleEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Draws a {@link VehicleEntity}: its model turned to its heading and slope, wheels and horses moving with it. */
public class VehicleRenderer extends EntityRenderer<VehicleEntity> {
    private static final ResourceLocation NONE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    public VehicleRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 1.2f;
    }

    @Override
    public void render(VehicleEntity v, float entityYaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        TrainModels.Model m = TrainModels.get(v.model());
        if (m.parts().isEmpty()) return;
        float yaw = Mth.rotLerp(partial, v.yRotO, v.getYRot());
        float pitch = Mth.lerp(partial, v.xRotO, v.getXRot());
        double r = Math.toRadians(yaw);
        double fx = -Math.sin(r), fz = Math.cos(r);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotation((float) Math.atan2(-fz, fx)));     // model +x to the heading
        pose.mulPose(Axis.ZP.rotation((float) Math.toRadians(-pitch)));  // nose up on a climb
        float sway = 0;
        if (v.ship()) {                                                  // riding the swell
            float t = v.tickCount + partial + v.getId() * 13;
            sway = (float) (Math.sin(t * 0.045) * 1.3 + Math.sin(t * 0.11) * 0.4);
            pose.mulPose(Axis.ZP.rotationDegrees((float) Math.sin(t * 0.031) * 0.35f));
        }
        pose.mulPose(Axis.XP.rotationDegrees(-v.getRoll() + sway));     // lean with the ground across
        boolean wreck = v.wrecked();
        if (wreck) pose.mulPose(Axis.XP.rotation(0.14f));                 // slumped on its side
        double travel = Mth.lerp(partial, v.travelO, v.travel);
        TrainModels.render(m, pose, buffers, light, travel, wreck ? 90 : 255);
        pose.popPose();
        super.render(v, entityYaw, partial, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(VehicleEntity v) { return NONE; }
}
