package dev.octocraft.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * The 1860s campaign-desk look shared by every Octocraft screen and panel: walnut and leather, brass edges, paper for
 * text that's read like a document. Vanilla's own menus keep their look; only Octocraft's widgets use this.
 */
public final class Theme {
    /** panel fills (translucent over the world or map) */
    public static final int PANEL = 0xF52A1F16, PANEL_DEEP = 0xF81E150F, PANEL_LIGHT = 0xF03A2B1E;
    /** edges and accents */
    public static final int EDGE = 0xFF8A6A3A, BRASS = 0xFFC8A45A, OLIVE = 0xFF5A3A22, OLIVE_LIGHT = 0xFF7A5232;
    /** text */
    public static final int KHAKI = 0xFFD9CBA0, PAPER = 0xFFEDE3C4, DIM = 0xFF8A8670, AMBER = 0xFFE0A040,
            RED = 0xFFD0503C, GREEN = 0xFF8FC07A;

    /** spacing shared by the screens: the inner margin of a panel, the gap between widgets, a widget row's height */
    public static final int PAD = 8, GAP = 4, ROW_H = 18, LINE = 11;

    private Theme() {}

    /** a panel width that fits the screen: {@code max} or the screen less a margin, whichever is smaller */
    public static int fit(int screen, int max) {
        return Math.max(Math.min(max, 160), Math.min(max, screen - 8));
    }

    /** a section heading inside a panel (brass, with a hairline under it to {@code x1}) */
    public static void heading(GuiGraphics g, String text, int x, int y, int x1) {
        var font = Minecraft.getInstance().font;
        g.drawString(font, text, x, y, BRASS, false);
        g.fill(x + font.width(text) + 4, y + 4, x1, y + 5, 0x60C8A45A);
    }

    /** a panel: olive drab with a brass hairline edge and a darker inner line (a stamped steel plate) */
    public static void panel(GuiGraphics g, int x0, int y0, int x1, int y1) {
        panel(g, x0, y0, x1, y1, PANEL);
    }

    public static void panel(GuiGraphics g, int x0, int y0, int x1, int y1, int fill) {
        g.fill(x0, y0, x1, y1, fill);
        g.fill(x0, y0, x1, y0 + 1, EDGE);
        g.fill(x0, y1 - 1, x1, y1, EDGE);
        g.fill(x0, y0, x0 + 1, y1, EDGE);
        g.fill(x1 - 1, y0, x1, y1, EDGE);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y0 + 2, 0x30EDE3C4);                      // a lit inner edge
        // corner rivets
        for (int[] c : new int[][] {{x0 + 2, y0 + 2}, {x1 - 4, y0 + 2}, {x0 + 2, y1 - 4}, {x1 - 4, y1 - 4}})
            g.fill(c[0], c[1], c[0] + 2, c[1] + 2, BRASS);
    }

    /** a stencilled title bar across the top of a panel */
    public static void header(GuiGraphics g, int x0, int y0, int x1, String title) {
        g.fill(x0 + 1, y0 + 1, x1 - 1, y0 + 13, OLIVE);
        g.fill(x0 + 1, y0 + 13, x1 - 1, y0 + 14, BRASS);
        g.drawString(Minecraft.getInstance().font, title.toUpperCase(java.util.Locale.ROOT), x0 + 6, y0 + 3, PAPER, false);
    }

    /** a button in the theme: {@code Theme.button(label, onPress).bounds(...).build()}, like Button.builder */
    public static Button.Builder button(Component message, Button.OnPress onPress) {
        return new Button.Builder(message, onPress) {
            @Override
            public Button build() {
                return build(Plate::new);
            }
        };
    }

    /** an olive-drab plate with a brass edge when hovered; greyed when it can't be pressed */
    public static final class Plate extends Button {
        Plate(Builder b) { super(b); }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            int x0 = getX(), y0 = getY(), x1 = x0 + getWidth(), y1 = y0 + getHeight();
            boolean hot = active && isHoveredOrFocused();
            int fill = !active ? 0xFF2E241B : hot ? 0xFF74502E : OLIVE;
            int edge = !active ? 0xFF3E3024 : hot ? BRASS : EDGE;
            RenderSystem.enableBlend();
            g.fill(x0, y0, x1, y1, edge);
            g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, fill);
            if (active) {
                g.fill(x0 + 1, y0 + 1, x1 - 1, y0 + 2, hot ? 0xFF8C643C : 0xFF6A4628);      // lit top edge
                g.fill(x0 + 1, y1 - 2, x1 - 1, y1 - 1, 0xFF2A1A10);                         // shadowed bottom edge
            }
            int text = !active ? DIM : hot ? PAPER : KHAKI;
            renderString(g, Minecraft.getInstance().font, text | Mth.ceil(alpha * 255.0F) << 24);
        }
    }
}
