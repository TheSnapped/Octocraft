package dev.octocraft;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

/** Mod entry point. NeoForge creates this class once when the game starts. */
@Mod(Octocraft.MOD_ID)
public class Octocraft {
    public static final String MOD_ID = "octocraft";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Octocraft(IEventBus modBus) {
        ModItems.ITEMS.register(modBus);
        ModCreativeTabs.TABS.register(modBus);
        LOGGER.info("Octocraft loaded");
    }
}
