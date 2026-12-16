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
        return Octocraft.id("textures/entity/citizen/" + key(e) + ".png");
    }

    /** how the people of a town dress: town id -> when it was looked up (ticks), and the age of their clothes (1836, 1855, 1890, 1912) */
    private static final java.util.Map<String, long[]> OLD = new java.util.HashMap<>();

    /** his clothes: "{style}_{n}" (1855), or "1836/...", "1890/...", "1912/..." by what his nation knows (world.tech); a man whose dress didn't change has no file of that age */
    static String key(CitizenEntity e) {
        String k = e.style() + "_" + e.skin(), town = e.townText();
        var s = ClientState.snapshot;
        if (town.isEmpty() || s == null || !s.techOn || e.style().startsWith("native")) return k;
        long now = e.level().getGameTime();
        long[] was = OLD.get(town);
        if (was == null || Math.abs(now - was[0]) > 40) {
            if (OLD.size() > 2000) OLD.clear();
            var t = dev.octocraft.client.ClientTowns.town(java.util.UUID.fromString(town)).orElse(null);
            var n = t == null || t.nation() == null ? null : s.nations.get(t.nation());
            was = new long[]{now, 1855};
            if (n != null) {
                if (!dev.octocraft.world.tech.TechService.allowed(s, n, "look:citizen_1855")) was[1] = 1836;
                for (int y : new int[]{1890, 1912}) if (dev.octocraft.world.tech.TechService.allowed(s, n, "look:citizen_" + y)) was[1] = y;
            }
            OLD.put(town, was);
        }
        for (String age : was[1] == 1836 ? new String[]{"1836/"} : was[1] == 1890 ? new String[]{"1890/"} : was[1] == 1912 ? new String[]{"1912/", "1890/"} : new String[0])
            if (SoldierRenderer.GearLayer.has("textures/entity/citizen/" + age + k + ".png")) return age + k;
        return k;
    }
}
