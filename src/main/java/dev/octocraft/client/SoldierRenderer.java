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

    private static final ResourceLocation CANOPY = Octocraft.id("textures/entity/parachute.png");

    /**
     * an open parachute over the man: a shallow dome of twelve gores (alternate panels, from the texture's two halves)
     * and the rigging lines down to his shoulders; it breathes a little as it comes down
     */
    private static void canopy(PoseStack pose, MultiBufferSource buf, int light, float t) {
        var vc = buf.getBuffer(net.minecraft.client.renderer.RenderType.entityCutoutNoCull(CANOPY));
        int overlay = net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY;
        pose.pushPose();
        float breathe = 1 + 0.03f * net.minecraft.util.Mth.sin(t * 0.25f);
        var m = pose.last();
        int n = 12;
        float rimR = 3.1f * breathe, midR = 2.3f * breathe, rimY = 6.4f, midY = 7.4f, apex = 7.85f;
        for (int i = 0; i < n; i++) {
            double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n;
            float u0 = i % 2 == 0 ? 0f : 0.5f, u1 = u0 + 0.5f;
            float x0 = (float) Math.cos(a0), z0 = (float) Math.sin(a0), x1 = (float) Math.cos(a1), z1 = (float) Math.sin(a1);
            quad(vc, m, light, overlay, x0 * rimR, rimY, z0 * rimR, x1 * rimR, rimY, z1 * rimR, x1 * midR, midY, z1 * midR, x0 * midR, midY, z0 * midR, u0, u1, 0.5f, 0f);
            quad(vc, m, light, overlay, x0 * midR, midY, z0 * midR, x1 * midR, midY, z1 * midR, 0, apex, 0, 0, apex, 0, u0, u1, 0.5f, 0f);
            // a rigging line from the rim to his shoulders
            float sx = x0 * 0.25f, sz = z0 * 0.25f;
            quad(vc, m, light, overlay, x0 * rimR, rimY, z0 * rimR, x0 * rimR + 0.03f, rimY, z0 * rimR + 0.03f, sx + 0.03f, 1.45f, sz + 0.03f, sx, 1.45f, sz,
                    0f, 0.06f, 1f, 0.94f);
        }
        pose.popPose();
    }

    private static void quad(com.mojang.blaze3d.vertex.VertexConsumer vc, PoseStack.Pose m, int light, int overlay,
                             float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float dx, float dy, float dz,
                             float u0, float u1, float v0, float v1) {
        vc.addVertex(m, ax, ay, az).setColor(255, 255, 255, 255).setUv(u0, v0).setOverlay(overlay).setLight(light).setNormal(m, 0, -1, 0);
        vc.addVertex(m, bx, by, bz).setColor(255, 255, 255, 255).setUv(u1, v0).setOverlay(overlay).setLight(light).setNormal(m, 0, -1, 0);
        vc.addVertex(m, cx, cy, cz).setColor(255, 255, 255, 255).setUv(u1, v1).setOverlay(overlay).setLight(light).setNormal(m, 0, -1, 0);
        vc.addVertex(m, dx, dy, dz).setColor(255, 255, 255, 255).setUv(u0, v1).setOverlay(overlay).setLight(light).setNormal(m, 0, -1, 0);
    }

    /**
     * the army's steel helmet, field kit and boots or puttees as extra cuboids on the model, in the skin's pixel
     * style (assets/octocraft/gear/{culture}.json and textures/entity/soldier_gear/{culture}.png, from
     * tools/gen_soldier_gear.py): each set follows its part (head, body, legs) as it turns and swings
     */
    static final class GearLayer extends net.minecraft.client.renderer.entity.layers.RenderLayer<SoldierEntity, PlayerModel<SoldierEntity>> {
        private static final java.util.Map<String, java.util.Map<String, net.minecraft.client.model.geom.ModelPart>> SETS = new java.util.HashMap<>();

        GearLayer(net.minecraft.client.renderer.entity.RenderLayerParent<SoldierEntity, PlayerModel<SoldierEntity>> parent) {
            super(parent);
        }

        static void clear() { SETS.clear(); }

        @Override
        public void render(PoseStack pose, MultiBufferSource buf, int light, SoldierEntity e, float limb, float limbAmount,
                           float pt, float age, float headYaw, float headPitch) {
            if (e.isInvisible()) return;
            var set = SETS.computeIfAbsent(e.culture(), GearLayer::load);
            if (set.isEmpty()) return;
            var vc = buf.getBuffer(net.minecraft.client.renderer.RenderType.entityCutoutNoCull(
                    Octocraft.id("textures/entity/soldier_gear/" + e.culture() + ".png")));
            int overlay = net.minecraft.client.renderer.entity.LivingEntityRenderer.getOverlayCoords(e, 0);
            var m = getParentModel();
            draw(set.get("head"), m.head, pose, vc, light, overlay);
            draw(set.get("body"), m.body, pose, vc, light, overlay);
            draw(set.get("right_leg"), m.rightLeg, pose, vc, light, overlay);
            draw(set.get("left_leg"), m.leftLeg, pose, vc, light, overlay);
        }

        private static void draw(net.minecraft.client.model.geom.ModelPart gear, net.minecraft.client.model.geom.ModelPart on,
                                 PoseStack pose, com.mojang.blaze3d.vertex.VertexConsumer vc, int light, int overlay) {
            if (gear == null) return;
            pose.pushPose();
            on.translateAndRotate(pose);
            gear.render(pose, vc, light, overlay);
            pose.popPose();
        }

        /** the cubes of one army's set, per body part; a cube with "rot" sits in a child part turned about "pivot" */
        private static java.util.Map<String, net.minecraft.client.model.geom.ModelPart> load(String culture) {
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
        boolean gun = e.getMainHandItem().getItem() instanceof GunItem;
        getModel().rightArmPose = gun ? HumanoidModel.ArmPose.CROSSBOW_HOLD : HumanoidModel.ArmPose.EMPTY;
        getModel().leftArmPose = gun ? HumanoidModel.ArmPose.CROSSBOW_HOLD : HumanoidModel.ArmPose.EMPTY;
        super.render(e, yaw, pt, pose, buf, light);
        if (e.chute()) canopy(pose, buf, light, e.tickCount + pt);   // coming down by parachute
    }
}
