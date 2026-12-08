package dev.octocraft.client.rail;

import dev.octocraft.Octocraft;
import dev.octocraft.vehicle.VehicleEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/** The driver's fuel gauge (every vehicle that burns fuel), bottom right; red and blinking when nearly dry. */
@EventBusSubscriber(modid = Octocraft.MOD_ID, value = Dist.CLIENT)
public final class FuelGauge {
    private FuelGauge() {}

    @SubscribeEvent
    static void draw(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || !(mc.player.getVehicle() instanceof VehicleEntity v)) return;
        if (!v.driven() || v.getControllingPassenger() != mc.player) return;
        float f = v.fuel();
        if (f < 0) return;
        GuiGraphics g = e.getGuiGraphics();
        int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
        int x = w - 112, y = h - 96, bw = 100;
        boolean low = f < 0.15f, blink = low && (mc.level.getGameTime() / 10) % 2 == 0;
        String label = v.model().startsWith("ship_") ? "COAL" : "FUEL";
        g.drawString(mc.font, label + (f <= 0 ? "  EMPTY" : String.format("  %d%%", Math.round(f * 100))), x, y, low ? 0xFFE05040 : 0xFFE0E0E0);
        g.fill(x, y + 10, x + bw, y + 15, 0xA0000000);
        int c = low ? (blink ? 0xFFE05040 : 0xFF902820) : f < 0.35f ? 0xFFE0B040 : 0xFF70C060;
        g.fill(x + 1, y + 11, x + 1 + Math.round((bw - 2) * Math.min(1, f)), y + 14, c);
        if (v.hub()) g.drawString(mc.font, "SUPPLY HUB SET UP", x, y - 11, 0xFFE0C060);
    }
}
