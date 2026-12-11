package dev.octocraft.world;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiDistantGeneratorMode;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiAfterDhInitEvent;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiEventParam;
import dev.octocraft.Octocraft;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;

/**
 * The Earth map is saved chunks over a vanilla noise generator: if Distant Horizons generates far terrain itself it
 * draws made-up vanilla land. So on every side (client, integrated and dedicated server) DH is held to building LODs
 * from real saved chunks only, whatever its config file says (the Modrinth App's server-join instances and fresh
 * installs come with DH's default, FEATURES). Set through DH's public API, only when DH is loaded.
 */
public final class RealTerrainOnly {
    private RealTerrainOnly() {}

    public static void init() {
        if (!ModList.get().isLoaded("distanthorizons")) return;
        Hook.bind();
        NeoForge.EVENT_BUS.addListener((ServerAboutToStartEvent e) -> Hook.apply("server start"));
    }

    /** kept apart so nothing of DH's is loaded when it is missing */
    private static final class Hook {
        static void bind() {
            DhApi.events.bind(DhApiAfterDhInitEvent.class, new DhApiAfterDhInitEvent() {
                @Override
                public void afterDistantHorizonsInit(DhApiEventParam<Void> p) { apply("DH init"); }
            });
        }

        static void apply(String when) {
            try {
                var cfg = DhApi.Delayed.configs;
                if (cfg == null) return;
                var mode = cfg.worldGenerator().chunkGeneratorMode();
                if (mode.getValue() != EDhApiDistantGeneratorMode.PRE_EXISTING_ONLY)
                    mode.setValue(EDhApiDistantGeneratorMode.PRE_EXISTING_ONLY);
                Octocraft.LOGGER.info("Distant Horizons held to real saved chunks ({}): generator mode {}", when, mode.getValue());
            } catch (Throwable t) {
                Octocraft.LOGGER.warn("Couldn't hold Distant Horizons to real chunks", t);
            }
        }
    }
}
