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

    private StrategicClient() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(RegisterKeyMappingsEvent.class, e -> e.register(STRATEGIC_MAP_KEY));

        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> {
            while (STRATEGIC_MAP_KEY.consumeClick()) {
                StrategicCamera.toggle();
            }
            BorderNotifier.tick();
        });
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
            BorderNotifier.reset();
        });

        // packets from the server (handled on the client main thread)
        OctoNetwork.clientSync = p -> ClientState.apply(WorldSnapshot.fromTag(p.state()));
        OctoNetwork.clientFeedback = p -> ClientState.message(p.message());
    }
}
