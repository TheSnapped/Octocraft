package dev.octocraft.client;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * A small drop-down list in the {@link Theme}: a button showing the current choice ("From: Hamburg ▾") that opens a
 * popup of the choices under it; a click on one picks it, a click anywhere else (or Esc) shuts it. One popup is open
 * at a time. A screen using it forwards to {@link #renderOpen}, {@link #clicked}, {@link #scrolled} and
 * {@link #keyPressed} before its own handling, and calls {@link #close} when it closes.
 */
public final class Dropdown {
    /** one choice: its value and what the list shows (greyed and not pickable when not {@code enabled}) */
    public record Choice<T>(T value, String label, boolean enabled) {
        public Choice(T value, String label) { this(value, label, true); }
    }

    private static final int ROW = 12, MAX_ROWS = 12;

    @Nullable private static Popup<?> open;

    private record Popup<T>(int x, int y, int w, List<Choice<T>> choices, Consumer<T> pick, Object current, int[] scroll) {}

    private Dropdown() {}

    /**
     * a themed button that opens the list: {@code label} is what it shows now (add " ▾" yourself or not), the choices
     * are fetched when it's pressed; {@code current} is marked in the list
     */
    public static <T> Button.Builder button(Component label, Supplier<List<Choice<T>>> choices, @Nullable T current, Consumer<T> pick) {
        return Theme.button(label.copy().append(" ▾"), b -> show(b.getX(), b.getY() + b.getHeight(), b.getWidth(), choices.get(), current, pick));
    }

    public static <T> void show(int x, int y, int minWidth, List<Choice<T>> choices, @Nullable T current, Consumer<T> pick) {
        Font font = Minecraft.getInstance().font;
        int w = minWidth;
        for (Choice<T> c : choices) w = Math.max(w, Math.min(260, font.width(c.label()) + 12));
        var screen = Minecraft.getInstance().screen;
        int rows = Math.min(MAX_ROWS, Math.max(1, choices.size()));
        if (screen != null) {
            x = Math.max(2, Math.min(x, screen.width - w - 2));
            if (y + rows * ROW + 4 > screen.height) y = Math.max(2, screen.height - rows * ROW - 4);
        }
        int[] scroll = {0};
        int at = choices.stream().map(Choice::value).toList().indexOf(current);
        if (at >= MAX_ROWS) scroll[0] = Math.min(at - MAX_ROWS / 2, choices.size() - MAX_ROWS);
        open = new Popup<>(x, y, w, List.copyOf(choices), pick, current, scroll);
    }

    public static boolean isOpen() { return open != null; }

    public static void close() { open = null; }

    private static int rows(Popup<?> p) { return Math.min(MAX_ROWS, Math.max(1, p.choices.size())); }

    /** draws the open list over everything else; call last in render */
    public static void renderOpen(GuiGraphics g, int mouseX, int mouseY) {
        Popup<?> p = open;
        if (p == null) return;
        Font font = Minecraft.getInstance().font;
        int rows = rows(p), h = rows * ROW + 4;
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        Theme.panel(g, p.x, p.y, p.x + p.w, p.y + h, Theme.PANEL_DEEP | 0xFF000000);
        if (p.choices.isEmpty()) g.drawString(font, "(nothing to choose)", p.x + 5, p.y + 4, Theme.DIM, false);
        for (int r = 0; r < rows && r + p.scroll[0] < p.choices.size(); r++) {
            Choice<?> c = p.choices.get(r + p.scroll[0]);
            int ry = p.y + 2 + r * ROW;
            boolean hot = c.enabled() && mouseX >= p.x && mouseX < p.x + p.w && mouseY >= ry && mouseY < ry + ROW;
            boolean cur = java.util.Objects.equals(c.value(), p.current);
            if (hot) g.fill(p.x + 1, ry, p.x + p.w - 1, ry + ROW, Theme.OLIVE_LIGHT);
            else if (cur) g.fill(p.x + 1, ry, p.x + p.w - 1, ry + ROW, Theme.OLIVE);
            int colour = !c.enabled() ? Theme.DIM : hot ? Theme.PAPER : cur ? Theme.BRASS : Theme.KHAKI;
            g.drawString(font, font.plainSubstrByWidth(c.label(), p.w - 10), p.x + 5, ry + 2, colour, false);
        }
        if (p.choices.size() > rows) {                                  // where in the list we are
            int track = rows * ROW, th = Math.max(8, track * rows / p.choices.size());
            int ty = p.y + 2 + (track - th) * p.scroll[0] / Math.max(1, p.choices.size() - rows);
            g.fill(p.x + p.w - 4, ty, p.x + p.w - 2, ty + th, Theme.BRASS);
        }
        g.pose().popPose();
    }

    /** a click while a list is open: picks or shuts it (true: the click is used up) */
    @SuppressWarnings("unchecked")
    public static boolean clicked(double mx, double my) {
        Popup<Object> p = (Popup<Object>) open;
        if (p == null) return false;
        int rows = rows(p);
        open = null;
        if (mx >= p.x && mx < p.x + p.w && my >= p.y + 2 && my < p.y + 2 + rows * ROW) {
            int i = (int) ((my - p.y - 2) / ROW) + p.scroll[0];
            if (i < p.choices.size() && p.choices.get(i).enabled()) p.pick.accept(p.choices.get(i).value());
            else open = p;                                             // a greyed one: keep the list open
        }
        return true;
    }

    public static boolean scrolled(double mx, double my, double sy) {
        Popup<?> p = open;
        if (p == null) return false;
        int extra = p.choices.size() - rows(p);
        if (extra > 0) p.scroll[0] = Math.max(0, Math.min(extra, p.scroll[0] - (int) Math.signum(sy)));
        return true;
    }

    /** Esc shuts an open list (and not the screen) */
    public static boolean keyPressed(int key) {
        if (open == null || key != 256) return false;
        open = null;
        return true;
    }
}
