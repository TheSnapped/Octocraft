package dev.octocraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.octocraft.Octocraft;
import dev.octocraft.client.camera.TopDownCamera;
import dev.octocraft.client.town.TownBuildMode;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.lwjgl.glfw.GLFW;

/** Client setup: the eagle view key and the events that drive the top-down camera. */
@EventBusSubscriber(modid = Octocraft.MOD_ID, value = Dist.CLIENT)
public final class OctocraftClient {
    public static final KeyMapping EAGLE_VIEW = new KeyMapping("key.octocraft.eagle_view", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_B, "key.categories.octocraft");

    @EventBusSubscriber(modid = Octocraft.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        @SubscribeEvent
        static void keys(RegisterKeyMappingsEvent e) {
            e.register(EAGLE_VIEW);
            DevDriver.init();
            // equipment tooltips: the real model of the player's culture ("Karabiner 98k")
            dev.octocraft.war.EquipmentItem.clientModel = path -> {
                var nation = ClientState.myNation();
                if (nation == null) return null;
                String key = "model.octocraft." + path + "." + nation.culture;
                return net.minecraft.client.resources.language.I18n.exists(key) ? net.minecraft.client.resources.language.I18n.get(key) : null;
            };
        }

        @SubscribeEvent
        static void renderers(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers e) {
            e.registerEntityRenderer(dev.octocraft.registry.ModEntities.CITIZEN.get(), CitizenRenderer::new);
            e.registerEntityRenderer(dev.octocraft.registry.ModEntities.VEHICLE.get(), dev.octocraft.client.rail.VehicleRenderer::new);
            e.registerBlockEntityRenderer(dev.octocraft.registry.ModBlockEntities.TRACK_BED.get(), dev.octocraft.client.rail.TrackRenderer::new);
        }
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        DevDriver.tick(mc);
        dev.octocraft.client.rail.VehicleScreens.tick(mc);
        dev.octocraft.client.rail.VehicleSounds.tick(mc);
        TopDownCamera cam = TopDownCamera.INSTANCE;
        cam.tick();
        while (EAGLE_VIEW.consumeClick()) {
            if (mc.player == null || mc.screen != null) continue;
            openTownView(mc);
        }
    }

    /** Opens the eagle view on the player's nearest own town. */
    public static boolean openTownView(Minecraft mc) {
        var town = ClientTowns.myNearestTown(mc.player.getUUID(), mc.player.blockPosition());
        if (town.isEmpty()) {
            mc.player.displayClientMessage(Component.literal("You have no town yet. Use a Town Charter on the ground to found one."), true);
            return false;
        }
        var c = town.get().centre();
        TopDownCamera.INSTANCE.enter(new TownBuildMode(town.get().id()), c.getX() + 0.5, c.getZ() + 0.5);
        return true;
    }

    @SubscribeEvent
    static void renderWorld(RenderLevelStageEvent e) {
        TopDownCamera cam = TopDownCamera.INSTANCE;
        if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES && cam.active()) cam.mode().renderWorld(e, cam);
    }

    @SubscribeEvent
    static void fov(ViewportEvent.ComputeFov e) {
        if (TopDownCamera.INSTANCE.active() && e.usedConfiguredFov()) e.setFOV(TopDownCamera.FOV);
    }

    @SubscribeEvent
    static void hand(RenderHandEvent e) {
        if (TopDownCamera.INSTANCE.active()) e.setCanceled(true);
    }

    /** Hide the normal HUD (hotbar, crosshair, hearts...) in the eagle view: the mode draws its own. */
    @SubscribeEvent
    static void hud(RenderGuiLayerEvent.Pre e) {
        if (TopDownCamera.INSTANCE.active() && !e.getName().equals(VanillaGuiLayers.CHAT)) e.setCanceled(true);
    }

    @SubscribeEvent
    static void logout(ClientPlayerNetworkEvent.LoggingOut e) {
        TopDownCamera.INSTANCE.exit();
        ClientTowns.clear();
    }

    private OctocraftClient() {}
}
