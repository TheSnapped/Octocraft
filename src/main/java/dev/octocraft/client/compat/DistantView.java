package dev.octocraft.client.compat;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.interfaces.config.IDhApiConfigValue;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiAfterDhInitEvent;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiEventParam;
import dev.octocraft.OctoClientConfig;
import dev.octocraft.Octocraft;
import net.neoforged.fml.ModList;

/**
 * Distant Horizons, which ships inside Octocraft: once it is up, Octocraft's far-view defaults are put in where
 * the player hasn't chosen their own (an aircraft at 1,000 m wants the land to the horizon). Only touched through
 * DH's public API, and only if DH is loaded (a player may remove or replace it).
 */
public final class DistantView {
    private DistantView() {}

    public static void init() {
        if (!ModList.get().isLoaded("distanthorizons")) {
            Octocraft.LOGGER.info("Distant Horizons is not loaded: no far view");
            return;
        }
        Hook.bind();
    }

    /** kept apart so nothing of DH's is loaded when it is missing */
    private static final class Hook {
        static void bind() {
            DhApi.events.bind(DhApiAfterDhInitEvent.class, new DhApiAfterDhInitEvent() {
                @Override
                public void afterDistantHorizonsInit(DhApiEventParam<Void> p) { apply(); }
            });
        }

        static void apply() {
            try {
                var cfg = DhApi.Delayed.configs;
                int chunks = OctoClientConfig.DISTANT_VIEW_CHUNKS.get();
                // the far view is on: DH's master switch and renderer (a DH install brought along may have them off)
                if (chunks > 0) {
                    if (!Boolean.TRUE.equals(cfg.graphics().renderingEnabled().getValue())) cfg.graphics().renderingEnabled().setValue(true);
                    if (cfg.graphics().renderingMode().getValue() != com.seibel.distanthorizons.api.enums.rendering.EDhApiRendererMode.DEFAULT)
                        cfg.graphics().renderingMode().setValue(com.seibel.distanthorizons.api.enums.rendering.EDhApiRendererMode.DEFAULT);
                }
                // the first time Octocraft runs here its distance goes in whatever DH had; after that the player's own choice stands
                java.nio.file.Path mark = net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("octocraft").resolve("distant_view_applied");
                boolean first = !java.nio.file.Files.exists(mark);
                if (chunks > 0) {
                    if (first) cfg.graphics().chunkRenderDistance().setValue(chunks);
                    else defaulted(cfg.graphics().chunkRenderDistance(), chunks);
                }
                if (first) cfg.worldGenerator().enableDistantWorldGeneration().setValue(OctoClientConfig.DISTANT_WORLD_GENERATION.get());
                else defaulted(cfg.worldGenerator().enableDistantWorldGeneration(), OctoClientConfig.DISTANT_WORLD_GENERATION.get());
                if (first) {
                    java.nio.file.Files.createDirectories(mark.getParent());
                    java.nio.file.Files.writeString(mark, "Octocraft set Distant Horizons' far view once; delete this file to have it do so again.");
                }
                Octocraft.LOGGER.info("Distant Horizons {} ready: LOD distance {} chunks", DhApi.getModVersion(),
                        cfg.graphics().chunkRenderDistance().getValue());
            } catch (Throwable t) {
                Octocraft.LOGGER.warn("Couldn't apply far-view settings to Distant Horizons", t);
            }
        }

        /** sets the value only while the player's own setting is still DH's default */
        static <T> void defaulted(IDhApiConfigValue<T> v, T want) {
            T own = v.getTrueValue();
            if (own == null || own.equals(v.getDefaultValue())) v.setValue(want);
        }
    }
}
