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

    /** whose each shipment, warship and settler ship is, as of the last sync */
    private static final java.util.Map<java.util.UUID, java.util.UUID> OWNERS = new java.util.HashMap<>();
    private static int owners = -1;

    /** the flag her nation flies now (a captured ship her captor's), or null: the one painted for her culture */
    public static ResourceLocation flag(VehicleEntity v) {
        var w = dev.octocraft.client.ClientState.snapshot;
        if (owners != dev.octocraft.client.ClientState.version) {
            owners = dev.octocraft.client.ClientState.version;
            OWNERS.clear();
            for (var f : w.freight) if (f.nation != null) OWNERS.put(f.id, f.nation);
            for (var c : w.convoys) if (c.nation() != null) OWNERS.put(c.id(), c.nation());
        }
        java.util.UUID id = v.freightId(), own = id == null ? null : OWNERS.get(id);
        var n = own == null ? null : w.nations.get(own);
        if (n == null && own != null) n = w.nationOf(own);               // kept under its player's name
        return n == null ? null : dev.octocraft.client.FlagArt.texture(dev.octocraft.world.Flag.of(n));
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
            // one sea for all: a long swell and a shorter one across it run through the fleet, lifting ship after ship
            double t = v.level().getGameTime() % 1_000_000 + partial, x = Mth.lerp(partial, v.xo, v.getX()), z = Mth.lerp(partial, v.zo, v.getZ());
            double size = Mth.clamp(34 / v.size().length(), 0.45, 1.5);      // the big ones hardly feel it
            double a = (x * 0.8 + z * 0.6) * 0.06 - t * 0.042, b = (z * 0.8 - x * 0.6) * 0.11 - t * 0.075;
            double onA = 0.8 * fx + 0.6 * fz, offA = 0.6 * fx - 0.8 * fz, onB = -0.6 * fx + 0.8 * fz, offB = 0.8 * fx + 0.6 * fz;
            sway = (float) ((Math.cos(a) * offA * 1.5 + Math.cos(b) * offB * 0.6 + Math.sin(t * 0.045 + v.getId()) * 0.35) * size);
            pose.mulPose(Axis.ZP.rotationDegrees((float) ((Math.cos(a) * onA * 0.6 + Math.cos(b) * onB * 0.25) * size)));
            pose.translate(0, Math.sin(a) * 0.05 * size, 0);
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
                        Mth.lerp(partial, v.recoilO, v.recoil), seed, 0, v.ship() && !wreck ? flag(v) : null));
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
