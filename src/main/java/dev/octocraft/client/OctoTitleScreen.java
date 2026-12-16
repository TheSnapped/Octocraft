package dev.octocraft.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.octocraft.Octocraft;
import net.minecraft.SharedConstants;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlainTextButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.CreditsAndAttributionScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.SafetyScreen;
import net.minecraft.client.gui.screens.options.AccessibilityOptionsScreen;
import net.minecraft.client.gui.screens.options.LanguageSelectScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * The mod's own main menu: an old sea chart of the world drifting slowly past (tools/menu_art.py, drawn from the
 * mod's own map), the Octocraft title over it and the buttons on brown plates. It is a TitleScreen, so everything
 * that looks for one finds it; a demo keeps Minecraft's own.
 */
@EventBusSubscriber(modid = Octocraft.MOD_ID, value = Dist.CLIENT)
public final class OctoTitleScreen extends TitleScreen {
    private static final ResourceLocation CHART = Octocraft.id("textures/gui/menu/chart.png"), LOGO = Octocraft.id("textures/gui/menu/title.png");
    private static final int CHART_W = 2688, CHART_H = 1344, LOGO_W = 1600, LOGO_H = 330;
    /** one way round the world in this many milliseconds */
    private static final double ROUND = 600_000;
    /** Minecraft's own line, which stays on the menu and opens its credits */
    private static final Component RIGHTS = Component.translatable("title.credits");
    /** the first time the menu opens it fades in */
    private static long opened;

    @SubscribeEvent
    static void opening(ScreenEvent.Opening e) {
        if (e.getNewScreen() instanceof TitleScreen && !(e.getNewScreen() instanceof OctoTitleScreen) && !Minecraft.getInstance().isDemo())
            e.setNewScreen(new OctoTitleScreen());
    }

    @Override
    protected void init() {
        if (opened == 0) opened = Util.getMillis();
        int w = Math.min(200, width - 20), x = (width - w) / 2, half = (w - 4) / 2;
        // the buttons start under the title and keep clear of the last line on a low window
        int gap = height < 230 ? 20 : 24, bh = height < 230 ? 18 : 20;
        int y = Math.min(Math.max(logoBottom() + 10, height / 2 - 20), height - 16 - 4 * gap);
        addRenderableWidget(Theme.button(Component.translatable("menu.singleplayer"), b -> minecraft.setScreen(new SelectWorldScreen(this))).bounds(x, y, w, bh).build());
        Button multi = addRenderableWidget(Theme.button(Component.translatable("menu.multiplayer"), b -> minecraft.setScreen(
                minecraft.options.skipMultiplayerWarning ? new JoinMultiplayerScreen(this) : new SafetyScreen(this))).bounds(x, y + gap, w, bh).build());
        if (!minecraft.allowsMultiplayer()) {
            multi.active = false;
            multi.setTooltip(Tooltip.create(Component.translatable("title.multiplayer.disabled")));
        }
        addRenderableWidget(Theme.button(Component.translatable("fml.menu.mods"),
                b -> minecraft.setScreen(new net.neoforged.neoforge.client.gui.ModListScreen(this))).bounds(x, y + 2 * gap, half, bh).build());
        addRenderableWidget(Theme.button(Component.translatable("menu.options"), b -> minecraft.setScreen(new OptionsScreen(this, minecraft.options)))
                .bounds(x + w - half, y + 2 * gap, half, bh).build());
        int third = (w - 8) / 3;
        addRenderableWidget(Theme.button(Component.translatable("options.language"), b -> minecraft.setScreen(
                new LanguageSelectScreen(this, minecraft.options, minecraft.getLanguageManager()))).bounds(x, y + 3 * gap, third, bh).build());
        addRenderableWidget(Theme.button(Component.translatable("ui.octocraft.menu.accessibility"), b -> minecraft.setScreen(
                new AccessibilityOptionsScreen(this, minecraft.options))).bounds(x + third + 4, y + 3 * gap, third, bh)
                .tooltip(Tooltip.create(Component.translatable("options.accessibility"))).build());
        addRenderableWidget(Theme.button(Component.translatable("menu.quit"), b -> minecraft.stop()).bounds(x + w - third, y + 3 * gap, third, bh).build());
        int cw = font.width(RIGHTS);
        addRenderableWidget(new PlainTextButton(width - cw - 4, height - 11, cw, 10, RIGHTS,
                b -> minecraft.setScreen(new CreditsAndAttributionScreen(this)), font));
    }

    private int logoWidth() { return (int) Math.min(width - 24, Math.min(420, height * 1.35)); }

    private int logoTop() { return Math.max(6, height / 9); }

    private int logoBottom() { return logoTop() + logoWidth() * LOGO_H / LOGO_W; }

    @Override
    public void tick() {}

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        chart(g, width, height);
        int lw = logoWidth(), lh = lw * LOGO_H / LOGO_W, lx = (width - lw) / 2, ly = logoTop();
        RenderSystem.enableBlend();
        minecraft.getTextureManager().getTexture(LOGO).setFilter(true, false);
        g.blit(LOGO, lx, ly, lw, lh, 0, 0, LOGO_W, LOGO_H, LOGO_W, LOGO_H);
        g.fillGradient(0, height - 26, width, height, 0x00180E08, 0xB0180E08);
        for (var r : renderables) r.render(g, mouseX, mouseY, partial);
        String v = "Octocraft " + ModList.get().getModContainerById(Octocraft.MOD_ID).map(c -> c.getModInfo().getVersion().toString()).orElse("")
                + "  ·  Minecraft " + SharedConstants.getCurrentVersion().getName();
        Theme.line(g, font, v, width - font.width(RIGHTS) - 16, 4, height - 11, 0xFFE0CDA6, true);
        float in = (Util.getMillis() - opened) / 1400f;                        // in from the dark, once
        if (in < 1) g.fill(0, 0, width, height, Mth.ceil((1 - Math.max(0, in)) * 255) << 24 | 0x100A06);
    }

    /** the sea chart filling the window, drifting west to east for ever, dark at the edges */
    private static void chart(GuiGraphics g, int width, int height) {
        Minecraft.getInstance().getTextureManager().getTexture(CHART).setFilter(true, false);
        float s = Math.max(height / (CHART_H * 0.62f), width / (CHART_W * 0.8f));
        float w = CHART_W * s, h = CHART_H * s;
        float x = -(float) (Util.getMillis() % (long) ROUND / ROUND) * w, y = -(h - height) * 0.30f;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(s, s, 1);
        for (int i = 0; i * w + x < width; i++) g.blit(CHART, i * CHART_W, 0, 0, 0, CHART_W, CHART_H, CHART_W, CHART_H);
        g.pose().popPose();
        RenderSystem.enableBlend();
        g.fillGradient(0, 0, width, height / 3, 0x70180E08, 0x00180E08);
        int side = width / 5;
        for (int i = 0; i < side; i += 2) {
            int a = (int) (0x60 * Math.pow(1 - i / (double) side, 2)) << 24 | 0x180E08;
            g.fill(i, 0, i + 2, height, a);
            g.fill(width - i - 2, 0, width - i, height, a);
        }
    }
}
