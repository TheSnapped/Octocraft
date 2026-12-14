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
        super(ctx, new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER), false) {
            @Override
            public void setupAnim(SoldierEntity e, float limb, float limbAmount, float age, float headYaw, float headPitch) {
                super.setupAnim(e, limb, limbAmount, age, headYaw, headPitch);
                if (e.getPose() == net.minecraft.world.entity.Pose.SWIMMING) {     // lying prone: the head raised to look ahead
                    head.xRot = -1.25f;
                    hat.copyFrom(head);
                }
            }
        }, 0.5f);
        addLayer(new GearLayer(this));
    }


    /**
     * the army's steel helmet, field kit and boots or puttees as extra cuboids on the model, in the skin's pixel
     * style (assets/octocraft/gear/{culture}.json and textures/entity/soldier_gear/{culture}.png, from
     * tools/gen_soldier_gear.py): each set follows its part (head, body, legs) as it turns and swings
     */
    static final class GearLayer extends net.minecraft.client.renderer.entity.layers.RenderLayer<SoldierEntity, PlayerModel<SoldierEntity>> {
        static final java.util.Map<String, java.util.Map<String, net.minecraft.client.model.geom.ModelPart>> SETS = new java.util.HashMap<>();

        GearLayer(net.minecraft.client.renderer.entity.RenderLayerParent<SoldierEntity, PlayerModel<SoldierEntity>> parent) {
            super(parent);
        }

        static void clear() { SETS.clear(); HAS.clear(); }

        /** whether a resource is in the loaded packs, remembered */
        private static final java.util.Map<String, Boolean> HAS = new java.util.HashMap<>();

        static boolean has(String path) {
            return HAS.computeIfAbsent(path, k -> net.minecraft.client.Minecraft.getInstance().getResourceManager()
                    .getResource(Octocraft.id(k)).isPresent());
        }

        /** a man's unit's own dress ({culture}_{unit id} or {culture}_officer), null for the line infantry */
        static String dressKey(SoldierEntity e) {
            String d = e.dress();
            return d == null || d.isEmpty() ? null : e.culture() + "_" + d;
        }

        /** his branch's dress ({culture}_cavalry, {culture}_artillery), from his unit's tags */
        static String branchKey(SoldierEntity e) {
            var u = dev.octocraft.war.UnitType.get(e.dress());
            if (u == null) return null;
            if (u.has(dev.octocraft.war.UnitType.Tag.CAVALRY)) return e.culture() + "_cavalry";
            if (u.has(dev.octocraft.war.UnitType.Tag.ARTILLERY)) return e.culture() + "_artillery";
            return null;
        }

        /** the gear of a man: his unit's own (gear/{culture}_{dress}.json), his branch's, his skin's (the native
         *  warriors: gear/{culture}_{n}.json), else his army's (gear/{culture}.json) */
        static String key(SoldierEntity e) {
            for (String k : new String[]{dressKey(e), branchKey(e), e.culture() + "_" + e.skin()})
                if (k != null && has("gear/" + k + ".json")) return k;
            return e.culture();
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buf, int light, SoldierEntity e, float limb, float limbAmount,
                           float pt, float age, float headYaw, float headPitch) {
            if (e.isInvisible()) return;
            String key = key(e);
            var set = SETS.computeIfAbsent(key, GearLayer::load);
            if (set.isEmpty()) return;
            var vc = buf.getBuffer(net.minecraft.client.renderer.RenderType.entityCutoutNoCull(
                    Octocraft.id("textures/entity/soldier_gear/" + key + ".png")));
            int overlay = net.minecraft.client.renderer.entity.LivingEntityRenderer.getOverlayCoords(e, 0);
            var m = getParentModel();
            draw(set.get("head"), m.head, pose, vc, light, overlay);
            draw(set.get("body"), m.body, pose, vc, light, overlay);
            draw(set.get("right_leg"), m.rightLeg, pose, vc, light, overlay);
            draw(set.get("left_leg"), m.leftLeg, pose, vc, light, overlay);
        }

        static void draw(net.minecraft.client.model.geom.ModelPart gear, net.minecraft.client.model.geom.ModelPart on,
                                 PoseStack pose, com.mojang.blaze3d.vertex.VertexConsumer vc, int light, int overlay) {
            if (gear == null) return;
            pose.pushPose();
            on.translateAndRotate(pose);
            gear.render(pose, vc, light, overlay);
            pose.popPose();
        }

        /** the cubes of one army's set, per body part; a cube with "rot" sits in a child part turned about "pivot" */
        static java.util.Map<String, net.minecraft.client.model.geom.ModelPart> load(String culture) {
            java.util.Map<String, net.minecraft.client.model.geom.ModelPart> out = new java.util.HashMap<>();
            var res = net.minecraft.client.Minecraft.getInstance().getResourceManager().getResource(Octocraft.id("gear/" + culture + ".json"));
            if (res.isEmpty()) return out;
            try (var r = res.get().openAsReader()) {
                var root = com.google.gson.JsonParser.parseReader(r).getAsJsonObject();
                float tw = root.get("tw").getAsFloat(), th = root.get("th").getAsFloat();
                for (var pe : root.getAsJsonObject("parts").entrySet()) {
                    java.util.List<net.minecraft.client.model.geom.ModelPart.Cube> cubes = new java.util.ArrayList<>();
                    java.util.Map<String, net.minecraft.client.model.geom.ModelPart> kids = new java.util.HashMap<>();
                    int n = 0;
                    for (var je : pe.getValue().getAsJsonArray()) {
                        var c = je.getAsJsonObject();
                        float[] o = f(c, "o"), sz = f(c, "s"), g = f(c, "g"), uv = f(c, "uv");
                        if (c.has("rot")) {
                            float[] rot = f(c, "rot"), pv = f(c, "pivot");
                            var cube = new net.minecraft.client.model.geom.ModelPart.Cube((int) uv[0], (int) uv[1],
                                    o[0] - pv[0], o[1] - pv[1], o[2] - pv[2], sz[0], sz[1], sz[2], g[0], g[1], g[2], false, tw, th,
                                    java.util.EnumSet.allOf(net.minecraft.core.Direction.class));
                            var kid = new net.minecraft.client.model.geom.ModelPart(java.util.List.of(cube), java.util.Map.of());
                            kid.setPos(pv[0], pv[1], pv[2]);
                            kid.setRotation(rot[0], rot[1], rot[2]);
                            kids.put("k" + n++, kid);
                        } else {
                            cubes.add(new net.minecraft.client.model.geom.ModelPart.Cube((int) uv[0], (int) uv[1],
                                    o[0], o[1], o[2], sz[0], sz[1], sz[2], g[0], g[1], g[2], false, tw, th,
                                    java.util.EnumSet.allOf(net.minecraft.core.Direction.class)));
                        }
                    }
                    out.put(pe.getKey(), new net.minecraft.client.model.geom.ModelPart(cubes, kids));
                }
            } catch (Exception ex) {
                Octocraft.LOGGER.warn("Soldier gear {} unreadable: {}", culture, ex.toString());
            }
            return out;
        }

        private static float[] f(com.google.gson.JsonObject c, String k) {
            var a = c.getAsJsonArray(k);
            float[] r = new float[a.size()];
            for (int i = 0; i < r.length; i++) r[i] = a.get(i).getAsFloat();
            return r;
        }
    }

    /**
     * his uniform: his unit's own (textures/entity/soldier/{culture}_{dress}_{n}.png: the officer, zouaves,
     * highlanders...), else his branch's ({culture}_cavalry_{n}, {culture}_artillery_{n}), else his army's line
     * infantry ({culture}_{n}); tools/gen_soldier_skins.py draws them
     */
    @Override
    public ResourceLocation getTextureLocation(SoldierEntity e) {
        for (String k : new String[]{GearLayer.dressKey(e), GearLayer.branchKey(e)}) {
            if (k == null) continue;
            String path = "textures/entity/soldier/" + k + "_" + e.skin() + ".png";
            if (GearLayer.has(path)) return Octocraft.id(path);
        }
        return Octocraft.id("textures/entity/soldier/" + e.culture() + "_" + e.skin() + ".png");
    }

    /** a man lying prone (pinned in the open) is drawn flat on the ground, head toward the enemy */
    @Override
    protected void setupRotations(SoldierEntity e, PoseStack pose, float bob, float yaw, float pt, float scale) {
        super.setupRotations(e, pose, bob, yaw, pt, scale);
        if (e.getPose() == net.minecraft.world.entity.Pose.SWIMMING) {
            pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-90));
            pose.translate(0, -1.0f, 0.3f);
        }
    }

    @Override
    public void render(SoldierEntity e, float yaw, float pt, PoseStack pose, MultiBufferSource buf, int light) {
        var held = e.getMainHandItem().getItem();
        boolean gun = held instanceof GunItem;
        // the native warriors (world.Tribes): the bow drawn, the spear levelled
        HumanoidModel.ArmPose arms = gun ? HumanoidModel.ArmPose.CROSSBOW_HOLD
                : held instanceof net.minecraft.world.item.BowItem ? HumanoidModel.ArmPose.BOW_AND_ARROW
                : held instanceof net.minecraft.world.item.SwordItem ? HumanoidModel.ArmPose.ITEM : HumanoidModel.ArmPose.EMPTY;
        getModel().rightArmPose = arms;
        getModel().leftArmPose = gun || arms == HumanoidModel.ArmPose.BOW_AND_ARROW ? arms : HumanoidModel.ArmPose.EMPTY;
        super.render(e, yaw, pt, pose, buf, light);
    }
}
