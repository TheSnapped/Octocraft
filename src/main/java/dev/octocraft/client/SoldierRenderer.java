package dev.octocraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.octocraft.Octocraft;
import dev.octocraft.war.GunItem;
import dev.octocraft.war.SoldierEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;

/** soldiers: the player model in their army's uniform (textures/entity/soldier/{culture}_{n}.png), the gun held at the ready */
public class SoldierRenderer extends HumanoidMobRenderer<SoldierEntity, PlayerModel<SoldierEntity>> {
    public SoldierRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
    }

    @Override
    public ResourceLocation getTextureLocation(SoldierEntity e) {
        return Octocraft.id("textures/entity/soldier/" + e.culture() + "_" + e.skin() + ".png");
    }

    /** men on the benches of a lorry under canvas are out of sight (their heads would stand through the tilt) */
    @Override
    public boolean shouldRender(SoldierEntity e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) {
        if (e.getVehicle() instanceof dev.octocraft.vehicle.VehicleEntity v && dev.octocraft.vehicle.VehicleSizes.covered(v.model())
                && v.getPassengers().indexOf(e) >= 2) return false;
        return super.shouldRender(e, f, x, y, z);
    }

    @Override
    public void render(SoldierEntity e, float yaw, float pt, PoseStack pose, MultiBufferSource buf, int light) {
        boolean gun = e.getMainHandItem().getItem() instanceof GunItem;
        getModel().rightArmPose = gun ? HumanoidModel.ArmPose.CROSSBOW_HOLD : HumanoidModel.ArmPose.EMPTY;
        getModel().leftArmPose = gun ? HumanoidModel.ArmPose.CROSSBOW_HOLD : HumanoidModel.ArmPose.EMPTY;
        super.render(e, yaw, pt, pose, buf, light);
    }
}
