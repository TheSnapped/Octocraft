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
                if (chunks > 0) defaulted(cfg.graphics().chunkRenderDistance(), chunks);
                defaulted(cfg.worldGenerator().enableDistantWorldGeneration(), OctoClientConfig.DISTANT_WORLD_GENERATION.get());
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
