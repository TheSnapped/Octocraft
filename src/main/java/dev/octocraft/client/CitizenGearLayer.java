package dev.octocraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.octocraft.Octocraft;
import dev.octocraft.citizen.CitizenEntity;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;

/**
 * a townsperson's hat as cuboids on the head: the top hat, bonnet, sombrero, turban, kasa... that a flat skin can't
 * draw (assets/octocraft/gear/citizen/{style}_{n}.json and textures/entity/citizen_gear/{style}_{n}.png, from
 * tools/skingear.py through tools/gen_skins.py); a skin without one has no file and nothing is drawn. The cubes are
 * read as the soldiers' gear is (SoldierRenderer.GearLayer).
 */
final class CitizenGearLayer extends RenderLayer<CitizenEntity, PlayerModel<CitizenEntity>> {
    CitizenGearLayer(RenderLayerParent<CitizenEntity, PlayerModel<CitizenEntity>> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buf, int light, CitizenEntity e, float limb, float limbAmount,
                       float pt, float age, float headYaw, float headPitch) {
        if (e.isInvisible()) return;
        String key = e.style() + "_" + e.skin();
        if (!SoldierRenderer.GearLayer.has("gear/citizen/" + key + ".json")) return;
        var set = SoldierRenderer.GearLayer.SETS.computeIfAbsent("citizen/" + key, SoldierRenderer.GearLayer::load);
        if (set.isEmpty()) return;
        var vc = buf.getBuffer(RenderType.entityCutoutNoCull(Octocraft.id("textures/entity/citizen_gear/" + key + ".png")));
        int overlay = LivingEntityRenderer.getOverlayCoords(e, 0);
        SoldierRenderer.GearLayer.draw(set.get("head"), getParentModel().head, pose, vc, light, overlay);
    }
}
