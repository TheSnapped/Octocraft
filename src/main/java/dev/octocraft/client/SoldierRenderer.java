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
                if (onHorse(e)) { riding = true; limbAmount = 0; }             // in the saddle: his legs don't walk
                super.setupAnim(e, limb, limbAmount, age, headYaw, headPitch);
                serve(this, e.gunAct(), age);
                if (e.getPose() == net.minecraft.world.entity.Pose.SWIMMING) {     // lying prone: the head raised to look ahead
                    head.xRot = -1.25f;
                    hat.copyFrom(head);
                }
            }
        }, 0.5f);
        addLayer(new GearLayer(this));
        addLayer(new StaffLayer(this));
        horse = new net.minecraft.client.model.HorseModel<>(ctx.bakeLayer(ModelLayers.HORSE));
    }

    // ---------------------------------------------------------------- the gunners at their work

    /** the arms of a man serving a gun: ramming home, hands on the elevating screw, the lanyard taut */
    private static void serve(PlayerModel<SoldierEntity> m, int act, float age) {
        switch (act) {
            case dev.octocraft.war.DivisionVehicles.ACT_RAM -> {
                float push = (float) Math.sin(age * 0.35f) * 0.35f;
                m.rightArm.xRot = -1.35f + push;
                m.leftArm.xRot = -1.15f + push;
                m.rightArm.yRot = -0.25f;
                m.leftArm.yRot = 0.45f;
            }
            case dev.octocraft.war.DivisionVehicles.ACT_LAY -> {
                m.rightArm.xRot = m.leftArm.xRot = -1.1f;
                m.rightArm.yRot = -0.2f;
                m.leftArm.yRot = 0.2f;
            }
            case dev.octocraft.war.DivisionVehicles.ACT_LANYARD -> {
                m.rightArm.xRot = -0.9f;
                m.rightArm.zRot = 0.5f;
                m.leftArm.xRot = -0.2f;
            }
            default -> { return; }
        }
        m.rightSleeve.copyFrom(m.rightArm);
        m.leftSleeve.copyFrom(m.leftArm);
    }

    /** the rammer's staff in his right hand: a long ash pole with a block head */
    static final class StaffLayer extends net.minecraft.client.renderer.entity.layers.RenderLayer<SoldierEntity, PlayerModel<SoldierEntity>> {
        private static final ResourceLocation WOOD = ResourceLocation.withDefaultNamespace("textures/block/stripped_oak_log.png");
        private final net.minecraft.client.model.geom.ModelPart staff = new net.minecraft.client.model.geom.ModelPart(java.util.List.of(
                cube(-1.5f, 9.5f, -22, 1, 1, 34), cube(-2, 9, -25, 2, 2, 3)), java.util.Map.of());

        private static net.minecraft.client.model.geom.ModelPart.Cube cube(float x, float y, float z, float w, float h, float d) {
            return new net.minecraft.client.model.geom.ModelPart.Cube(0, 0, x, y, z, w, h, d, 0, 0, 0, false, 128, 128,
                    java.util.EnumSet.allOf(net.minecraft.core.Direction.class));
        }

        StaffLayer(net.minecraft.client.renderer.entity.RenderLayerParent<SoldierEntity, PlayerModel<SoldierEntity>> parent) { super(parent); }

        @Override
        public void render(PoseStack pose, MultiBufferSource buf, int light, SoldierEntity e, float limb, float limbAmount, float pt,
                           float age, float headYaw, float headPitch) {
            if (e.gunAct() != dev.octocraft.war.DivisionVehicles.ACT_RAM || e.isInvisible()) return;
            pose.pushPose();
            getParentModel().rightArm.translateAndRotate(pose);
            pose.translate(0, 9.5f / 16, 0);
            pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(77));         // level with the ground while the arm reaches out
            pose.translate(0, -9.5f / 16, 0);
            staff.render(pose, buf.getBuffer(net.minecraft.client.renderer.RenderType.entityCutoutNoCull(WOOD)), light,
                    net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
    }

    // ---------------------------------------------------------------- the cavalryman's horse

    private final net.minecraft.client.model.HorseModel<net.minecraft.world.entity.animal.horse.Horse> horse;
    /** a horse for the model to look at (saddled, ridden); never in the world */
    private static net.minecraft.world.entity.animal.horse.Horse mount;
    private static final String[] COATS = {"brown", "chestnut", "darkbrown", "black", "brown", "chestnut", "gray"};
    /** blocks his seat is above the ground a man stands on */
    static final float SADDLE = 0.92f;

    static boolean onHorse(SoldierEntity e) { return e.mounted() && (!e.isPassenger()
            || e.getVehicle() instanceof dev.octocraft.vehicle.VehicleEntity v && v.beachCraft()); }

    private static net.minecraft.world.entity.animal.horse.Horse mount(SoldierEntity e) {
        if (mount == null || mount.level() != e.level())
            mount = new net.minecraft.world.entity.animal.horse.Horse(net.minecraft.world.entity.EntityType.HORSE, e.level()) {
                @Override public boolean isSaddled() { return true; }
                @Override public boolean isVehicle() { return true; }
            };
        return mount;
    }

    private void drawHorse(SoldierEntity e, float pt, PoseStack pose, MultiBufferSource buf, int light) {
        var h = mount(e);
        float limb = e.walkAnimation.position(pt) * 0.8f, amount = Math.min(1, e.walkAnimation.speed(pt));
        pose.pushPose();
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180 - net.minecraft.util.Mth.rotLerp(pt, e.yBodyRotO, e.yBodyRot)));
        if (e.deathTime > 0) pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(Math.min(1, (e.deathTime + pt - 1) / 12f) * 90));
        pose.scale(-1.1f, -1.1f, 1.1f);
        pose.translate(0, -1.501f, 0);
        h.tickCount = e.tickCount;
        horse.attackTime = 0;
        horse.riding = false;
        horse.young = false;
        horse.prepareMobModel(h, limb, amount, pt);
        horse.setupAnim(h, limb, amount, e.tickCount + pt, 0, 0);
        String coat = e.dress().equals("officer") || e.dress().equals("general") ? "white"
                : COATS[Math.floorMod(e.slotTag() * 31 + e.divisionTag().hashCode(), COATS.length)];
        horse.renderToBuffer(pose, buf.getBuffer(horse.renderType(ResourceLocation.withDefaultNamespace("textures/entity/horse/horse_" + coat + ".png"))),
                light, net.minecraft.client.renderer.entity.LivingEntityRenderer.getOverlayCoords(e, 0));
        pose.popPose();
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
            String era = era(e);
            if (!era.isEmpty())
                for (String k : new String[]{dressKey(e), branchKey(e)}) {
                    if (k == null) continue;
                    if (has("gear/" + era + k + ".json")) return era + k;
                    if (has("gear/" + k + ".json")) return k;                 // a dress that looked the same then
                }
            for (String k : new String[]{dressKey(e), branchKey(e), e.culture() + "_" + e.skin()})
                if (k != null && has("gear/" + k + ".json")) return k;
            return !era.isEmpty() && has("gear/" + era + e.culture() + ".json") ? era + e.culture() : e.culture();
        }

        /** the folder of the uniforms his nation wears ("1836/": before the field tunic; "": the 1850s on; "1914/": khaki and field grey; "1916/": helmets and trench dress) */
        static String era(SoldierEntity e) {
            var s = ClientState.snapshot;
            if (s == null || !s.techOn || e.culture().startsWith("native")) return "";
            var n = e.nationId() == null ? null : s.nations.get(e.nationId());
            for (String y : new String[]{"1916", "1914"}) if (dev.octocraft.world.tech.TechService.allowed(s, n, "look:soldier_" + y)) return y + "/";
            return dev.octocraft.world.tech.TechService.allowed(s, n, "look:soldier_1854") ? "" : "1836/";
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
        String era = GearLayer.era(e);
        for (String k : new String[]{GearLayer.dressKey(e), GearLayer.branchKey(e)}) {
            if (k == null) continue;
            if (!era.isEmpty() && GearLayer.has("textures/entity/soldier/" + era + k + "_" + e.skin() + ".png"))
                return Octocraft.id("textures/entity/soldier/" + era + k + "_" + e.skin() + ".png");
            String path = "textures/entity/soldier/" + k + "_" + e.skin() + ".png";
            if (GearLayer.has(path)) return Octocraft.id(path);
        }
        String line = e.culture() + "_" + e.skin() + ".png";
        if (!era.isEmpty() && GearLayer.has("textures/entity/soldier/" + era + line)) return Octocraft.id("textures/entity/soldier/" + era + line);
        return Octocraft.id("textures/entity/soldier/" + line);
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
        if (!onHorse(e)) { super.render(e, yaw, pt, pose, buf, light); return; }
        drawHorse(e, pt, pose, buf, light);
        pose.pushPose();
        pose.translate(0, SADDLE, 0);
        super.render(e, yaw, pt, pose, buf, light);
        pose.popPose();
    }
}
