package dev.octocraft.client.ui;

import dev.octocraft.Octocraft;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.lwjgl.glfw.GLFW;

/**
 * Keeps the one open {@link Popup} (a drop-down list or a context menu) over whatever screen is up: it is drawn after
 * the screen and its tooltips, and it takes mouse presses, the wheel and keys before the screen does (a press
 * outside closes it and goes no further). It closes when the screen changes. Screens need do nothing for this:
 * it hooks the screen events. Hover tips marked with {@link Tips} are drawn here too, last of all.
 */
@EventBusSubscriber(modid = Octocraft.MOD_ID, value = Dist.CLIENT)
public final class UiOverlay {
    @Nullable private static Popup open;
    @Nullable private static Screen owner;
    /** the press that closed or used a popup: its release goes no further either */
    private static boolean swallowRelease;

    private UiOverlay() {}

    public static void open(Popup p) {
        open = p;
        owner = Minecraft.getInstance().screen;
    }

    public static boolean isOpen() { return open != null; }

    @Nullable
    public static Popup current() { return open; }

    public static void close() {
        open = null;
        owner = null;
    }

    /** closes {@code p} if it is the open one (a newer popup opened by its action stays) */
    static void close(Popup p) {
        if (open == p) close();
    }

    /** is the point over the open popup (screens: no hover effects under it) */
    public static boolean covers(double mx, double my) {
        return open != null && open.contains(mx, my);
    }

    // ------------------------------------------------------------------------------------------- input (also for tests)

    /** a mouse press: true if the overlay took it */
    public static boolean click(double mx, double my, int button) {
        Popup p = open;
        if (p == null) return false;
        if (!p.mouseClicked(mx, my, button)) close(p);
        return true;
    }

    public static boolean scroll(double mx, double my, double dy) {
        Popup p = open;
        if (p == null) return false;
        if (p.contains(mx, my)) p.mouseScrolled(mx, my, dy);
        return true;
    }

    public static boolean key(int key, int mods) {
        Popup p = open;
        if (p == null) return false;
        if (key == GLFW.GLFW_KEY_ESCAPE) close(p);
        else p.keyPressed(key, mods);
        return true;
    }

    public static boolean typed(char c) {
        Popup p = open;
        if (p == null) return false;
        p.charTyped(c);
        return true;
    }

    // ------------------------------------------------------------------------------------------- screen events

    @SubscribeEvent
    static void renderPre(ScreenEvent.Render.Pre e) {
        Tips.clear();
    }

    /** what the server answered (a refusal, mostly), at the top of whichever of our screens is open; the two map views write it themselves */
    private static void messages(GuiGraphics g, int width) {
        var font = net.minecraft.client.Minecraft.getInstance().font;
        long now = System.currentTimeMillis();
        int y = 4, shown = 0;
        for (var m : dev.octocraft.client.ClientState.messages) {
            if (m.until() < now || ++shown > 3) continue;
            var lines = font.split(m.text(), Math.min(360, width - 24));
            int w = 0;
            for (var l : lines) w = Math.max(w, font.width(l));
            int x = (width - w) / 2, h = lines.size() * 10 + 4;
            g.fill(x - 6, y, x + w + 6, y + h, 0xF02A1F16);
            g.renderOutline(x - 6, y, w + 12, h, 0xFFC8A45A);
            for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), x, y + 3 + i * 10, dev.octocraft.client.Theme.PAPER);
            y += h + 2;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void renderPost(ScreenEvent.Render.Post e) {
        if (open != null && owner != e.getScreen()) close();
        GuiGraphics g = e.getGuiGraphics();
        int mx = e.getMouseX(), my = e.getMouseY();
        g.flush();
        g.pose().pushPose();
        g.pose().translate(0, 0, 600);
        try {
            if (open != null) {
                if (open.contains(mx, my)) Tips.clear();             // what's under the list doesn't explain itself
                open.render(g, mx, my);
            }
            if (e.getScreen().getClass().getName().startsWith("dev.octocraft.") && !(e.getScreen() instanceof dev.octocraft.client.StrategicMapScreen)
                    && !e.getScreen().getClass().getName().contains("BattleView")) messages(g, e.getScreen().width);
            Tips.flush(g, mx, my);
        } finally {
            g.flush();
            g.pose().popPose();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void pressed(ScreenEvent.MouseButtonPressed.Pre e) {
        if (open != null && owner != e.getScreen()) close();
        if (click(e.getMouseX(), e.getMouseY(), e.getButton())) {
            swallowRelease = true;
            e.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void released(ScreenEvent.MouseButtonReleased.Pre e) {
        if (swallowRelease) {
            swallowRelease = false;
            e.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void dragged(ScreenEvent.MouseDragged.Pre e) {
        if (open != null || swallowRelease) e.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void scrolled(ScreenEvent.MouseScrolled.Pre e) {
        if (scroll(e.getMouseX(), e.getMouseY(), e.getScrollDeltaY())) e.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void keyPressed(ScreenEvent.KeyPressed.Pre e) {
        if (key(e.getKeyCode(), e.getModifiers())) e.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void charTyped(ScreenEvent.CharacterTyped.Pre e) {
        if (typed(e.getCodePoint())) e.setCanceled(true);
    }

    @SubscribeEvent
    static void opening(ScreenEvent.Opening e) {
        close();
    }

    @SubscribeEvent
    static void closing(ScreenEvent.Closing e) {
        if (owner == e.getScreen()) close();
    }
}
