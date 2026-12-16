package dev.octocraft.client;

import dev.octocraft.client.worldmap.ExploredMap;
import dev.octocraft.network.ExplorePayload;
import dev.octocraft.network.ExploredPayload;
import dev.octocraft.world.Explorers;
import dev.octocraft.world.Regions;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Where the explorers go (world.Explorers): the regions of the world by continent, how much of each is known, who is
 * there, and buttons to send one explorer or all of them.
 */
public class ExplorersScreen extends Screen implements StrategicUi {
    private static final int W = 360, ROW = 17, TOP = 58, ROWS = 11;
    private static String group = "Europe";
    private final Screen parent;

    public ExplorersScreen(Screen parent) {
        super(Component.literal("Explorers"));
        this.parent = parent;
    }

    /** opens on the continent of this region */
    public static void show(String g) { group = g; }

    @Override
    public boolean isPauseScreen() { return false; }

    private int h() { return TOP + ROWS * ROW + 26; }

    private int left() { return (width - W) / 2; }

    private int top() { return Math.max(2, (height - h()) / 2); }

    @Override
    protected void init() {
        int x = left(), y = top(), tw = (W - 2 * Theme.PAD - 4 * 4) / 5;
        int i = 0;
        for (String g : Regions.GROUPS) {
            Component label = Component.literal((g.equals(group) ? "» " : "") + g);
            addRenderableWidget(Theme.button(label, b -> {
                group = g;
                rebuildWidgets();
            }).bounds(x + Theme.PAD + i++ * (tw + 4), y + 20, tw, 16).build());
        }
        int ry = y + TOP;
        for (Regions.Region r : Regions.of(group)) {
            addRenderableWidget(order("Send one", Explorers.ONE_TO_REGION, r, x + W - Theme.PAD - 116, ry, 66,
                    "The nearest explorer without orders goes to explore " + r.name() + ". With nobody free, your nearest town sends someone new"));
            addRenderableWidget(order("All", Explorers.ALL_TO_REGION, r, x + W - Theme.PAD - 46, ry, 46,
                    "Every explorer you have goes to explore " + r.name()));
            ry += ROW;
        }
        int by = y + h() - 22;
        addRenderableWidget(Theme.button(Component.translatable("gui.back"), b -> onClose()).bounds(x + Theme.PAD, by, 60, 18).build());
        addRenderableWidget(Theme.button(Component.literal("Explore freely"), b -> ExploredMap.order(Explorers.FREE, ""))
                .tooltip(Tooltip.create(Component.literal("Takes back every order: they explore the nearest unknown land again. To call them home, lower "
                        + "the Explore job in the town's job list"))).bounds(x + W - Theme.PAD - 96, by, 96, 18).build());
    }

    private static Button order(String label, int op, Regions.Region r, int x, int y, int w, String tip) {
        return Theme.button(Component.literal(label), b -> ExploredMap.order(op, r.id())).tooltip(Tooltip.create(Component.literal(tip)))
                .bounds(x, y, w, ROW - 2).build();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        super.renderBackground(g, mx, my, pt);
        int x = left(), y = top();
        Theme.panel(g, x, y, x + W, y + h());
        Theme.header(g, x, y, x + W, "Explorers");
        List<ExploredPayload.Party> out = ExploredMap.parties;
        g.drawString(font, "Region", x + Theme.PAD, y + TOP - 13, Theme.BRASS, false);
        g.drawString(font, "Known", x + 164, y + TOP - 13, Theme.BRASS, false);
        g.drawString(font, "Sent", x + 204, y + TOP - 13, Theme.BRASS, false);
        int ry = y + TOP;
        boolean odd = false;
        for (Regions.Region r : Regions.of(group)) {
            if (odd = !odd) g.fill(x + 4, ry - 1, x + W - 4, ry + ROW - 1, 0x30FFFFFF);
            boolean all = r.outline() == null;
            String name = r.name().substring(0, 1).toUpperCase() + r.name().substring(1);
            g.drawString(font, name, x + Theme.PAD, ry + 4, all ? Theme.AMBER : Theme.PAPER, false);
            double k = ExploredMap.known(r.id());
            g.drawString(font, k == 0 ? "-" : k < 0.01 ? "<1%" : (int) (k * 100) + "%", x + 168, ry + 4, k >= 0.995 ? 0xFF9FE09F : Theme.KHAKI, false);
            long n = out.stream().filter(p -> r.id().equals(p.region())).count();
            if (n > 0) g.drawString(font, String.valueOf(n), x + 212, ry + 4, Theme.KHAKI, false);
            ry += ROW;
        }
        long free = out.stream().filter(p -> p.region().isEmpty()).count();
        String sum = out.isEmpty() ? "No explorers out" : out.size() + " out, " + free + " exploring freely";
        g.drawCenteredString(font, sum, x + W / 2 - 16, y + h() - 17, Theme.DIM);
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }
}
