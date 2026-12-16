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
        TrainModels.Model m = TrainModels.of(v);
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
        sway -= Mth.lerp(partial, v.bankO, v.bankC);                     // an aeroplane banks into its turn
        pose.mulPose(Axis.XP.rotationDegrees(-v.getRoll() + sway));     // lean with the ground across
        boolean wreck = v.wrecked();
        java.util.UUID id = v.getUUID();
        long seed = wreck ? id.getLeastSignificantBits() ^ id.getMostSignificantBits() | 1 : 0;
        if (wreck && !v.ship()) {                                        // burnt out: sunk on its wheels or tracks, at an angle
            pose.translate(0, -0.22, 0);
            pose.mulPose(Axis.XP.rotationDegrees((float) (dev.octocraft.vehicle.Wrecks.seed(id, 1) * 10 - 5)));
            pose.mulPose(Axis.ZP.rotationDegrees((float) (dev.octocraft.vehicle.Wrecks.seed(id, 2) * 6 - 3)));
        }
        double travel = Mth.lerp(partial, v.travelO, v.travel);
        float turret = -(float) Math.toRadians(v.turretO + Mth.wrapDegrees(v.turretC - v.turretO) * partial);   // + right in degrees -> model's + left
        float gun = (float) Math.toRadians(Mth.lerp(partial, v.gunO, v.gunC));
        if (wreck) {                                                     // knocked askew, the gun hanging
            turret += (float) Math.toRadians(dev.octocraft.vehicle.Wrecks.seed(id, 3) * 70 - 35);
            gun = (float) Math.toRadians(-4 - dev.octocraft.vehicle.Wrecks.seed(id, 4) * 6);
        }
        TrainModels.render(m, pose, buffers, light,
                new TrainModels.Pose(travel, wreck ? 90 : 255, turret, gun,
                        Mth.lerp(partial, v.recoilO, v.recoil), seed, 0));
        pose.popPose();
        if (v.model().startsWith("balloon_") && !wreck) {                // the cable down to the winch
            int down = v.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, v.getBlockX(), v.getBlockZ());
            float h = (float) (down - v.getY()), x = (float) (fx * 2), z = (float) (fz * 2);
            var line = buffers.getBuffer(net.minecraft.client.renderer.RenderType.lines());
            var at = pose.last();
            for (int i = 0; i < 12; i++) {                               // it sags a little
                float a = i / 12f, b = (i + 1) / 12f, sa = 1.6f * (float) Math.sin(a * Math.PI), sb = 1.6f * (float) Math.sin(b * Math.PI);
                line.addVertex(at, x - (float) fz * sa, h * a + 0.4f, z + (float) fx * sa).setColor(50, 48, 44, 255).setNormal(at, 0, -1, 0);
                line.addVertex(at, x - (float) fz * sb, h * b + 0.4f, z + (float) fx * sb).setColor(50, 48, 44, 255).setNormal(at, 0, -1, 0);
            }
        }
        super.render(v, entityYaw, partial, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(VehicleEntity v) { return NONE; }
}
