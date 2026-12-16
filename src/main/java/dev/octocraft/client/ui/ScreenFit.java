package dev.octocraft.client.ui;

import com.mojang.blaze3d.platform.Window;
import dev.octocraft.OctoClientConfig;
import dev.octocraft.Octocraft;
import dev.octocraft.client.StrategicUi;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * Gives the mod's screens the room they are laid out for. Minecraft's automatic GUI scale leaves as little as 427x240
 * units on an ordinary monitor, too little for a map with its panels: while one of our screens is open the scale steps
 * down until it has {@link #W} x {@link #H}, and goes back when it closes. A window with that much room is left alone.
 */
@EventBusSubscriber(modid = Octocraft.MOD_ID, value = Dist.CLIENT)
public final class ScreenFit {
    public static final int W = 600, H = 330;
    private static boolean ours, opening;

    private ScreenFit() {}

    /** the scale to use where Minecraft would use this one (asked by the window's mixin) */
    public static int scale(Window window, int scale) {
        if (!ours) return scale;
        while (scale > 1 && (window.getWidth() / scale < W || window.getHeight() / scale < H)) scale--;
        return scale;
    }

    private static void set(boolean on) {
        if (ours == on) return;
        ours = on;
        Minecraft mc = Minecraft.getInstance();
        int s = mc.getWindow().calculateScale(mc.options.guiScale().get(), mc.isEnforceUnicode());
        if (s != mc.getWindow().getGuiScale()) mc.getWindow().setGuiScale(s);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void opening(ScreenEvent.Opening e) {
        opening = e.getNewScreen() instanceof StrategicUi;
        set(opening && OctoClientConfig.FIT_SCREENS.get());
    }

    /** closed for the game itself: no other screen was announced */
    @SubscribeEvent
    static void closing(ScreenEvent.Closing e) {
        if (!opening) set(false);
    }

    @SubscribeEvent
    static void shown(ScreenEvent.Init.Pre e) {
        opening = false;
    }
}
