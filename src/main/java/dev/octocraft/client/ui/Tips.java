package dev.octocraft.client.ui;

import dev.octocraft.client.Theme;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * Hover explanations for anything drawn by hand (a number, a label, a status): while rendering, a screen marks the
 * region with {@link #region} (or draws the text with {@link #text}); when the mouse is over it, the explanation is
 * drawn over everything at the end of the frame by {@link UiOverlay}. Lines are wrapped; "\n" starts a new one.
 */
public final class Tips {
    public static final int WRAP = 240;
    @Nullable private static String pending;
    private static int pendingColour = Theme.KHAKI;

    private Tips() {}

    /** marks a hover region; true if the mouse is in it (the tip then shows this frame) */
    public static boolean region(double mouseX, double mouseY, int x, int y, int w, int h, @Nullable String tip) {
        boolean in = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        if (in && tip != null && !tip.isEmpty()) {
            pending = tip;
            pendingColour = Theme.KHAKI;
        }
        return in;
    }

    /** draws {@code s} and explains it on hover; returns the x after it */
    public static int text(GuiGraphics g, Font font, String s, int x, int y, int colour, double mouseX, double mouseY, @Nullable String tip) {
        g.drawString(font, s, x, y, colour, false);
        int w = font.width(s);
        region(mouseX, mouseY, x - 1, y - 2, w + 2, 11, tip);
        return x + w;
    }

    /** the same with the vanilla drop shadow (screens that draw with it) */
    public static int shadowed(GuiGraphics g, Font font, String s, int x, int y, int colour, double mouseX, double mouseY, @Nullable String tip) {
        g.drawString(font, s, x, y, colour);
        int w = font.width(s);
        region(mouseX, mouseY, x - 1, y - 2, w + 2, 11, tip);
        return x + w;
    }

    /** shows a tip this frame regardless of where the mouse is (the caller checked) */
    public static void show(@Nullable String tip) {
        if (tip != null && !tip.isEmpty()) pending = tip;
    }

    /** a warning (amber): why something can't be done */
    public static void warn(@Nullable String tip) {
        show(tip);
        pendingColour = Theme.AMBER;
    }

    @Nullable
    public static String pending() { return pending; }

    static void clear() { pending = null; }

    /** draws the frame's tip at the mouse (called last in the frame) */
    static void flush(GuiGraphics g, int mouseX, int mouseY) {
        String t = pending;
        pending = null;
        if (t != null) draw(g, t, mouseX + 10, mouseY + 12, pendingColour);
    }

    /** a themed tooltip box with its top-left near {@code x, y}, kept on the screen */
    public static void draw(GuiGraphics g, String text, int x, int y, int colour) {
        Font font = Minecraft.getInstance().font;
        List<FormattedCharSequence> lines = new ArrayList<>();
        for (String part : text.split("\n")) {
            if (part.isEmpty()) { lines.add(FormattedCharSequence.EMPTY); continue; }
            lines.addAll(font.split(Component.literal(part), WRAP));
        }
        int w = 0;
        for (var l : lines) w = Math.max(w, font.width(l));
        int h = lines.size() * 10 + 6;
        int sw = Minecraft.getInstance().getWindow().getGuiScaledWidth(), sh = Minecraft.getInstance().getWindow().getGuiScaledHeight();
        if (x + w + 8 > sw) x = Math.max(2, Math.min(x - w - 24, sw - w - 8));
        if (y + h > sh - 2) y = Math.max(2, sh - h - 2);
        g.pose().pushPose();
        g.pose().translate(0, 0, 50);
        g.fill(x, y, x + w + 8, y + h, 0xF01A120C);
        g.renderOutline(x, y, w + 8, h, Theme.EDGE);
        for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), x + 4, y + 4 + i * 10, i == 0 ? colour : Theme.KHAKI, false);
        g.pose().popPose();
    }
}
