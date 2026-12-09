package dev.octocraft.client.gun;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.octocraft.Octocraft;
import dev.octocraft.client.rail.TrainModels;
import dev.octocraft.registry.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Draws the utility items (jerry can, ammunition box, shells, charges, radio, engines, bombs...) from their
 * Blender models (tools/blender_props.py, train_models/item_&lt;item&gt;.json). The model is fitted, keeping its
 * proportions, into the block-sized cube the item renderer draws in; the item model's display transforms
 * (block-like, models/item/&lt;item&gt;.json) then place it in the slot, the hand, the frame and on the ground.
 */
public final class PropRenderer extends BlockEntityWithoutLevelRenderer {
    public static final PropRenderer INSTANCE = new PropRenderer();

    /** min x, y, z, max x, y, z of each model */
    private static final Map<String, float[]> BOUNDS = new HashMap<>();

    private PropRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    public static void register(RegisterClientExtensionsEvent e) {
        e.registerItem(new IClientItemExtensions() {
            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() { return INSTANCE; }
        }, ModItems.FUEL.get(), ModItems.SMALL_ARMS_AMMO.get(), ModItems.ARTILLERY_SHELLS.get(), ModItems.AP_SHELLS.get(),
                ModItems.SHELL_CASINGS.get(), ModItems.EXPLOSIVES.get(), ModItems.MEDICAL_SUPPLIES.get(), ModItems.RADIO_SET.get(),
                ModItems.TYRES.get(), ModItems.ENGINE.get(), ModItems.AERO_ENGINE.get(), ModItems.GUN_BARREL.get(),
                ModItems.ARMOUR_PLATE.get(), ModItems.AERIAL_BOMBS.get(), ModItems.BOMB_500KG.get(), ModItems.BOMB_1000LB.get(),
                ModItems.BOMB_2000LB.get(), ModItems.HAND_GRENADE.get());
    }

    private static float[] bounds(String name) {
        return BOUNDS.computeIfAbsent(name, n -> {
            var res = Minecraft.getInstance().getResourceManager().getResource(Octocraft.id("train_models/" + n + ".json"));
            if (res.isPresent()) {
                try (var r = new InputStreamReader(res.get().open(), StandardCharsets.UTF_8)) {
                    JsonObject o = JsonParser.parseReader(r).getAsJsonObject();
                    if (o.has("prop")) {
                        JsonArray lo = o.getAsJsonObject("prop").getAsJsonArray("min"), hi = o.getAsJsonObject("prop").getAsJsonArray("max");
                        return new float[] {lo.get(0).getAsFloat(), lo.get(1).getAsFloat(), lo.get(2).getAsFloat(),
                                hi.get(0).getAsFloat(), hi.get(1).getAsFloat(), hi.get(2).getAsFloat()};
                    }
                } catch (Exception ignored) {}
            }
            return new float[] {-0.5f, 0, -0.5f, 0.5f, 1, 0.5f};
        });
    }

    public static void clearCache() { BOUNDS.clear(); }

    /**
     * the grenade an army used: the stick grenade (German, Finnish/Swedish), the Mk 2 "pineapple" (US, Brazil), the
     * Mills bomb (British, Belgian/Dutch in exile), the F-1 (Soviet, French F1), the red SRCM 35 (Italian), the
     * Type 97 (Japanese). The stack's culture (a soldier's throw), else the player's own nation's
     */
    static String grenade(ItemStack stack) {
        String c = dev.octocraft.war.GunItem.culture(stack);
        if (c.isEmpty()) {
            var n = dev.octocraft.client.ClientState.myNation();
            c = n != null ? n.culture : "";
        }
        return switch (c) {
            case "anglo_american", "south_american" -> "mk2";
            case "north_african", "low_countries" -> "mills";
            case "eastern_european", "french" -> "f1";
            case "mediterranean" -> "srcm";
            case "east_asian" -> "type97";
            default -> "stick";
        };
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext ctx, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        String name = "item_" + BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        if (stack.is(ModItems.HAND_GRENADE.get())) name = "item_hand_grenade_" + grenade(stack);
        TrainModels.Model model = TrainModels.get(name);
        if (model == null) return;
        float[] b = bounds(name);
        float size = Math.max(b[3] - b[0], Math.max(b[4] - b[1], b[5] - b[2]));
        float s = 0.92f / Math.max(0.05f, size);
        pose.pushPose();
        pose.translate(0.5f, 0.5f, 0.5f);                                   // the centre of the item's cube
        pose.scale(s, s, s);
        pose.translate(-(b[0] + b[3]) / 2, -(b[1] + b[4]) / 2, -(b[2] + b[5]) / 2);
        for (TrainModels.Part part : model.parts()) TrainModels.drawPart(part, pose, buffers, light, 255, 0);
        pose.popPose();
    }
}
