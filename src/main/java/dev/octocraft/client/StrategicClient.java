package dev.octocraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.world.WorldSnapshot;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/** Client setup for the strategic map, nations and diplomacy. Only ever called on the client (see {@link dev.octocraft.Octocraft}). */
public final class StrategicClient {
    public static final String KEY_CATEGORY = "key.categories.octocraft";
    public static final KeyMapping STRATEGIC_MAP_KEY =
            new KeyMapping("key.octocraft.strategic_map", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_M, KEY_CATEGORY);
    public static final KeyMapping WORLD_MAP_KEY =
            new KeyMapping("key.octocraft.world_map", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_N, KEY_CATEGORY);

    private StrategicClient() {}

    public static void init(IEventBus modBus) {
        dev.octocraft.client.compat.DistantView.init();
        dev.octocraft.client.compat.FarAircraft.init();
        SeasonsClient.init();
        modBus.addListener(RegisterKeyMappingsEvent.class, e -> {
            e.register(STRATEGIC_MAP_KEY);
            e.register(WORLD_MAP_KEY);
        });

        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> {
            while (STRATEGIC_MAP_KEY.consumeClick()) {
                StrategicCamera.toggle();
            }
            var mc = net.minecraft.client.Minecraft.getInstance();
            while (WORLD_MAP_KEY.consumeClick()) {
                if (mc.player != null && (mc.screen == null || mc.screen instanceof StrategicUi))
                    mc.setScreen(new dev.octocraft.client.worldmap.WorldMapScreen(mc.screen));
            }
            BorderNotifier.tick();
            dev.octocraft.client.worldmap.LiveTiles.tick();
        });
        NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.level.ChunkEvent.Load.class, e -> {
            if (e.getLevel().isClientSide() && e.getChunk() instanceof net.minecraft.world.level.chunk.LevelChunk c)
                dev.octocraft.client.worldmap.LiveTiles.chunkLoaded(c);
        });
        NeoForge.EVENT_BUS.addListener(ViewportEvent.ComputeCameraAngles.class, DrunkClient::camera);
        NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.client.event.MovementInputUpdateEvent.class, DrunkClient::feet);
        NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, e -> StrategicCamera.frame());
        NeoForge.EVENT_BUS.addListener(ViewportEvent.ComputeCameraAngles.class, e -> {
            if (StrategicCamera.isActive()) {
                e.setYaw(StrategicCamera.yaw());
                e.setPitch(StrategicCamera.pitch());
                e.setRoll(0);
            }
        });
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, MapOverlayRenderer::render);
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, e -> {
            StrategicCamera.deactivate();
            ClientState.reset();
            ClientTravel.reset();
            BorderNotifier.reset();
            dev.octocraft.client.worldmap.MapTiles.clear();
            dev.octocraft.client.worldmap.LiveTiles.clear();
            dev.octocraft.client.worldmap.ClaimLayer.clear();
        });

        // packets from the server (handled on the client main thread)
        OctoNetwork.clientSync = p -> ClientState.apply(WorldSnapshot.fromTag(p.state()));
        dev.octocraft.client.army.ClientArmy.install();
        OctoNetwork.clientFeedback = p -> ClientState.message(p.message());
        OctoNetwork.clientOpenVehicle = p -> net.minecraft.client.Minecraft.getInstance().execute(() -> net.minecraft.client.Minecraft.getInstance()
                .setScreen(new dev.octocraft.client.rail.VehicleScreens.VehicleScreen(p.entity(), p.town())));
    }
}
