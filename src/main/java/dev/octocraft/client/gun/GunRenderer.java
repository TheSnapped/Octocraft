package dev.octocraft.client.gun;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.octocraft.Octocraft;
import dev.octocraft.client.ClientState;
import dev.octocraft.client.rail.TrainModels;
import dev.octocraft.war.GunItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Draws the hand-held weapons from their Blender models (tools/blender_guns.py: x along the barrel, muzzle +x,
 * y up, metres) at full size. In first person the gun sits at the hip and comes up so the sights line up with the
 * eye when aiming; in third person both arms hold it levelled (the crossbow pose); in the inventory it is drawn
 * side-on, fitted to the slot.
 */
public final class GunRenderer extends BlockEntityWithoutLevelRenderer {
    public static final GunRenderer INSTANCE = new GunRenderer();

    /** sight x, sight y, muzzle x, muzzle y, butt x */
    private static final Map<String, float[]> META = new HashMap<>();

    private GunRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    public static void register(RegisterClientExtensionsEvent e) {
        e.registerItem(new IClientItemExtensions() {
            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() { return INSTANCE; }

            @Override
            public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
                return hand == InteractionHand.MAIN_HAND ? HumanoidModel.ArmPose.CROSSBOW_HOLD : null;
            }

            @Override
            public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm, ItemStack stack, float pt,
                                                   float equip, float swing) {
                handTransform(pose, arm, stack, pt, equip);
                return true;
            }
        }, dev.octocraft.registry.ModItems.RIFLE.get(), dev.octocraft.registry.ModItems.MAGAZINE_RIFLE.get(),
                dev.octocraft.registry.ModItems.MUSKET.get());
    }

    static String modelOf(ItemStack stack) {
        GunItem g = (GunItem) stack.getItem();
        String c = GunItem.culture(stack);
        if (c.isEmpty()) {
            var n = ClientState.myNation();
            c = n != null ? n.culture : "";
        }
        return g.model(stack, c);
    }

    /**
     * where the eye goes when aiming, from the model: {eye x, eye y, eye z, muzzle x, butt x}. The line of sight
     * clears the front sight and everything on top of the gun between the cheek and the muzzle; a gun with its
     * magazine on top (Bren, FM 24/29, Type 99, Madsen) is sighted from the left of it, as the real ones are
     */
    static float[] meta(String model) {
        return META.computeIfAbsent(model, name -> {
            float mx = 0.6f, butt = -0.4f, sx = -0.05f, scope = Float.NaN;
            var res = Minecraft.getInstance().getResourceManager().getResource(Octocraft.id("train_models/" + name + ".json"));
            if (res.isPresent()) {
                try (var r = new InputStreamReader(res.get().open(), StandardCharsets.UTF_8)) {
                    JsonObject o = JsonParser.parseReader(r).getAsJsonObject();
                    if (o.has("weapon")) {
                        JsonObject w = o.getAsJsonObject("weapon");
                        sx = w.getAsJsonArray("sight").get(0).getAsFloat();
                        mx = w.getAsJsonArray("muzzle").get(0).getAsFloat();
                        butt = w.get("butt").getAsFloat();
                        BORE.put(name, w.getAsJsonArray("muzzle").get(1).getAsFloat());
                        if (w.has("scope")) scope = w.get("scope").getAsFloat();
                    }
                } catch (Exception ignored) {}
            }
            float eyeX = Math.min(butt + 0.12f, sx - 0.2f);
            float top = 0, front = 0;
            boolean topMag = false;
            for (TrainModels.Part part : TrainModels.get(name).parts()) {
                float[] v = part.verts(), an = part.anim();
                boolean mag = an != null && an[0] == 10;
                for (int i = 0; i < v.length; i += 5) {
                    float x = v[i], y = v[i + 1], z = v[i + 2];
                    if (mag) {
                        topMag |= y > 0.12f;
                        continue;
                    }
                    if (Math.abs(z) > 0.014f || x < eyeX + 0.12f || x > mx + 0.01f) continue;
                    if (x > mx - 0.1f) front = Math.max(front, y);
                    top = Math.max(top, y);
                }
            }
            float eyeY = Float.isNaN(scope) ? Math.max(front, top) + 0.004f : scope;     // a telescope: looked through, on its axis
            return new float[] {eyeX, eyeY, topMag ? -0.05f : 0, mx, butt};
        });
    }

    public static void clearCache() { META.clear(); }

    /** where the shoulders are in camera space (x right, y up, -z ahead): the arms reach from them to the gun */
    public static float SHOULDER_X = 0.24f, SHOULDER_Y = -0.42f, SHOULDER_Z = 0.12f;
    /** a Minecraft arm is 25 cm thick; the guns are real size, so the arms are drawn at a forearm's 10 cm */
    public static float ARM_SCALE = 0.4f;

    /**
     * first person: the player's own arms (skin and sleeves) holding the gun, the right hand on the grip behind the
     * trigger and the left under the fore-end. The pose stack is in the gun's frame here; the shoulders are fixed in
     * camera space, so the arms follow the gun from the hip to the aim.
     */
    private static void arms(PoseStack pose, MultiBufferSource buffers, int light, float[] m) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.player instanceof net.minecraft.client.player.AbstractClientPlayer pl) || pl.isInvisible()) return;
        if (!(mc.getEntityRenderDispatcher().getRenderer(pl) instanceof net.minecraft.client.renderer.entity.player.PlayerRenderer pr)) return;
        var model = pr.getModel();
        var skin = pl.getSkin().texture();
        float len = Math.max(0.3f, m[3] - m[4]);
        org.joml.Matrix4f toGun = new org.joml.Matrix4f(pose.last().pose()).invert();
        float[][] hands = {
                {m[4] + len * (len < 0.8f ? 0.42f : 0.33f), -0.075f, 0.01f},              // right: the grip / wrist of the stock
                {m[4] + len * (len < 0.8f ? 0.68f : 0.6f), -0.045f, -0.01f}};              // left: under the fore-end
        for (int i = 0; i < 2; i++) {
            boolean right = i == 0;
            org.joml.Vector3f sh = toGun.transformPosition(new org.joml.Vector3f(right ? SHOULDER_X : -SHOULDER_X, SHOULDER_Y, SHOULDER_Z));
            org.joml.Vector3f h = new org.joml.Vector3f(hands[i][0], hands[i][1], hands[i][2]);
            org.joml.Vector3f d = new org.joml.Vector3f(sh).sub(h);
            if (d.lengthSquared() < 1e-6f) continue;
            d.normalize();
            var arm = right ? model.rightArm : model.leftArm;
            var sleeve = right ? model.rightSleeve : model.leftSleeve;
            pose.pushPose();
            pose.translate(h.x, h.y, h.z);
            pose.mulPose(new org.joml.Quaternionf().rotationTo(0, -1, 0, d.x, d.y, d.z));
            pose.mulPose(Axis.YP.rotationDegrees(right ? 90 : -90));                       // palm in towards the gun
            pose.scale(ARM_SCALE, ARM_SCALE, ARM_SCALE);                                   // a real arm next to a real-size gun
            pose.translate((right ? 1 : -1) / 16f, -10 / 16f, 0);                        // the hand's tip on the point
            for (var part : new net.minecraft.client.model.geom.ModelPart[] {arm, sleeve}) {
                var saved = part.storePose();
                part.resetPose();
                part.x = part.y = part.z = 0;
                part.xRot = part.yRot = part.zRot = 0;
                part.visible = true;
                part.render(pose, buffers.getBuffer(part == arm ? net.minecraft.client.renderer.RenderType.entitySolid(skin)
                        : net.minecraft.client.renderer.RenderType.entityTranslucent(skin)), light, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
                part.loadPose(saved);
            }
            pose.popPose();
        }
    }

    /** first person, in camera space (x right, y up, looking down -z): from the hip to the eye as the aim comes in */
    private static void handTransform(PoseStack pose, HumanoidArm arm, ItemStack stack, float pt, float equip) {
        float[] m = meta(modelOf(stack));
        float side = arm == HumanoidArm.RIGHT ? 1 : -1;
        float a = GunClient.aim(pt);
        a = a * a * (3 - 2 * a);
        float k = GunClient.kick(pt);
        float r = GunClient.reload(pt);
        // the gun's frame maps (x, y, z) -> (z, y, -x): put the aiming eye point at the camera
        float adsX = -m[2], adsY = -m[1], adsZ = m[0];
        float hipX = 0.15f * side, hipY = -0.15f, hipZ = m[0] + 0.02f;
        pose.translate(hipX + (adsX - hipX) * a, hipY + (adsY - hipY) * a - equip * 0.5f, hipZ + (adsZ - hipZ) * a + k * 0.045f);
        if (a < 1) pose.mulPose(Axis.YP.rotationDegrees(4 * side * (1 - a)));          // canted in a little at the hip
        pose.mulPose(Axis.XP.rotationDegrees(k * (3.5f - a * 1.5f)));                    // the muzzle climbs
        float th = GunClient.thrust(pt), fix = GunClient.fixing(pt);
        if (th > 0) {                                                                      // driven forward, the point towards the middle
            pose.translate(-0.10f * side * th, 0.05f * th, -0.42f * th);
            pose.mulPose(Axis.XP.rotationDegrees(-3 * th));
        }
        if (fix > 0) {                                                                     // the muzzle brought in to the hands
            pose.translate(0, -0.05f * fix, 0.35f * fix);
            pose.mulPose(Axis.XP.rotationDegrees(26 * fix));
        }
        if (r < 1) {                                                                       // tipped over to change the magazine
            float t = (float) Math.sin(Math.min(1, r) * Math.PI);
            pose.translate(0, -0.06f * t, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(-28 * t * side));
            pose.mulPose(Axis.XP.rotationDegrees(10 * t));
        }
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext ctx, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!(stack.getItem() instanceof GunItem)) return;
        String name = modelOf(stack);
        TrainModels.Model model = TrainModels.get(name);
        float[] m = meta(name);
        boolean firstPerson = ctx.firstPerson();
        if (firstPerson && GunClient.scoped(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false))) return;
        pose.pushPose();
        pose.translate(0.5f, 0.5f, 0.5f);                    // undo the item renderer's corner offset
        switch (ctx) {
            case GUI, FIXED, GROUND -> {
                float len = Math.max(0.3f, m[3] - m[4]);
                float s = (ctx == ItemDisplayContext.GROUND ? 0.8f : ctx == ItemDisplayContext.GUI ? 1.45f : 0.98f) / len;
                if (ctx == ItemDisplayContext.GUI) pose.mulPose(Axis.ZP.rotationDegrees(35));
                else if (ctx == ItemDisplayContext.FIXED) pose.mulPose(Axis.YP.rotationDegrees(180));
                pose.scale(s, s, s);
                pose.translate(-(m[3] + m[4]) / 2, 0.03f, 0);
            }
            case THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND -> {
                pose.mulPose(Axis.YP.rotationDegrees(90));
                pose.translate(0.1f, 0.05f, 0);
            }
            case FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND -> pose.mulPose(Axis.YP.rotationDegrees(90));
            default -> {
                pose.popPose();
                return;
            }
        }
        if (firstPerson) arms(pose, buffers, light, m);
        float bolt = firstPerson ? GunClient.bolt(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false)) : 0;
        float mag = firstPerson ? GunClient.magazine(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false)) : 0;
        for (TrainModels.Part part : model.parts()) {
            float[] an = part.anim();
            if (an != null && an[0] == 9 && bolt > 0) {                     // the bolt runs back along the receiver
                pose.pushPose();
                pose.translate(-bolt * an[3], 0, 0);
                TrainModels.drawPart(part, pose, buffers, light, 255, 0);
                pose.popPose();
            } else if (an != null && an[0] == 10 && mag > 0) {              // the magazine comes away (top ones up)
                if (mag > 0.97f) continue;
                pose.pushPose();
                pose.translate(0, (an[2] > m[3] + 0.02f ? 1 : -1) * mag * 0.3f, mag * 0.05f);
                TrainModels.drawPart(part, pose, buffers, light, 255, 0);
                pose.popPose();
            } else {
                TrainModels.drawPart(part, pose, buffers, light, 255, 0);
            }
        }
        String kind = GunItem.bayonet(stack) ? ((GunItem) stack.getItem()).bayonetKind(stack) : null;
        if (kind != null && ctx != ItemDisplayContext.GUI) {                  // fixed on the muzzle (the slot shows the gun alone)
            pose.translate(m[3], muzzleY(name), 0);
            for (TrainModels.Part part : TrainModels.get("wpn_bayonet_" + kind).parts()) TrainModels.drawPart(part, pose, buffers, light, 255, 0);
        }
        pose.popPose();
    }

    private static final Map<String, Float> BORE = new HashMap<>();

    /** the height of the bore's axis at the muzzle */
    private static float muzzleY(String model) {
        meta(model);
        return BORE.getOrDefault(model, 0.022f);
    }
}
