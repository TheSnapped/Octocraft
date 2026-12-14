package dev.octocraft.client;

import dev.octocraft.Octocraft;
import dev.octocraft.citizen.CitizenEntity;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;

/** Citizens use the player model with a skin per town style: textures/entity/citizen/{style}_{n}.png. */
public class CitizenRenderer extends HumanoidMobRenderer<CitizenEntity, PlayerModel<CitizenEntity>> {
    public CitizenRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
        addLayer(new CitizenGearLayer(this));                     // the 3D hats (tools/gen_skins.py)
    }

    @Override
    public ResourceLocation getTextureLocation(CitizenEntity e) {
        return Octocraft.id("textures/entity/citizen/" + e.style() + "_" + e.skin() + ".png");
    }
}
