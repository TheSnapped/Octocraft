package dev.octocraft.client;

import dev.octocraft.client.ui.FilterSortBar;
import dev.octocraft.client.ui.Tips;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

/**
 * "Travel by rail / sea": the journeys from the station or port the player stands at (sent by the server, which
 * checks everything again on "Go"), each with its kind, distance, time and fare. Narrowed by kind, sorted, searched;
 * opened for one town (from a map or town menu) it shows that town's journeys first.
 */
public class TravelScreen extends Screen {
    private static final int MAX_W = 500, ROW = 20;

    private final Screen parent;
    private CompoundTag offer;
    private String focus;
    private int W = MAX_W, H = 260;
    private final Scroller scroll = new Scroller(this::rebuildWidgets);
    final FilterSortBar<CompoundTag> bar = new FilterSortBar<CompoundTag>("travel", this::rebuildWidgets)
            .filter("Every journey", o -> true)
            .filter("By rail", o -> o.getString("mode").equals("RAIL"), "Train all the way")
            .filter("By sea", o -> o.getString("mode").equals("SEA"), "Ship all the way")
            .filter("Rail + sea", o -> o.getString("mode").equals("MIXED"), "Train to a port, ship, train on")
            .filter("Our own towns", o -> o.getBoolean("own"), "Free: your nation's own lines")
            .sort("Fastest", Comparator.comparingDouble(o -> o.getDouble("secs")))
            .sort("Name", Comparator.comparing((CompoundTag o) -> o.getString("townName"), String.CASE_INSENSITIVE_ORDER))
            .sort("Nearest", Comparator.comparingDouble(o -> o.getDouble("km")))
            .sort("Cheapest", Comparator.comparingInt((CompoundTag o) -> o.getInt("fare")).thenComparingDouble(o -> o.getDouble("secs")))
            .search(o -> o.getString("townName") + " " + o.getString("nation"))
            .counting(this::all);

    public TravelScreen(@Nullable Screen parent, CompoundTag offer) {
        super(Component.literal("Travel by rail and sea"));
        this.parent = parent;
        offer(offer);
    }

    /** a new list from the server */
    void offer(CompoundTag o) {
        offer = o;
        focus = o.getString("focus");
        if (minecraft != null) rebuildWidgets();
    }

    List<CompoundTag> all() {
        List<CompoundTag> out = new ArrayList<>();
        for (Tag t : offer.getList("options", Tag.TAG_COMPOUND)) out.add((CompoundTag) t);
        return out;
    }

    List<CompoundTag> shown() {
        List<CompoundTag> rows = bar.apply(all());
        if (!focus.isEmpty()) rows.removeIf(o -> !o.getString("town").equals(focus));
        return rows;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private int left() { return (width - W) / 2; }

    private int top() { return Math.max(4, (height - H) / 2); }

    @Override
    protected void init() {
        W = Theme.fit(width, MAX_W);
        H = Math.max(160, Math.min(height - 8, 300));
        int x = left(), y = top();
        if (!offer.contains("error")) {
            if (focus.isEmpty()) {
                bar.layout(x + Theme.PAD, y + 34, W - 2 * Theme.PAD).forEach(this::addRenderableWidget);
                bar.refocus(this);
            } else
                addRenderableWidget(Theme.button(Component.literal("Show every journey"), b -> { focus = ""; rebuildWidgets(); })
                        .bounds(x + Theme.PAD, y + 34, 130, 16).build());
            List<CompoundTag> rows = shown();
            scroll.place(x + 4, y + 70, x + W - 4, y + H - 30);
            scroll.content(rows.size() * ROW);
            for (int i = 0; i < rows.size(); i++) {
                CompoundTag o = rows.get(i);
                int ry = scroll.y(i * ROW) + 1;
                String blocked = o.getString("blocked");
                Button go = addRenderableWidget(scroll.clip(Theme.button(Component.literal("Go"),
                        b -> ClientTravel.go(o.getString("town"), o.getString("mode"))).bounds(x + W - 60, ry, 42, 18).build()));
                go.active = blocked.isEmpty();
                go.setTooltip(Tooltip.create(Component.literal(blocked.isEmpty() ? "Board now for " + o.getString("dest")
                        + (o.getInt("fare") > 0 ? " (" + o.getInt("fare") + " coins from your purse)" : " (free)") : blocked)));
                addRenderableWidget(scroll.clip(Theme.button(Component.literal("Map"), b -> {
                    ClientTravel.showOnMap(o);
                    double[] mid = middle(o);
                    dev.octocraft.client.worldmap.WorldMapScreen.focus(mid[0], mid[1], Math.max(2, mid[2] / 300));
                    minecraft.setScreen(new dev.octocraft.client.worldmap.WorldMapScreen(this));
                }).bounds(x + W - 104, ry, 40, 18).tooltip(Tooltip.create(Component.literal("Show the route on the world map"))).build()));
            }
        }
        addRenderableWidget(Theme.button(Component.translatable("gui.back"), b -> onClose())
                .bounds(x + Theme.PAD, y + H - 24, 60, 18).build());
    }

    /** the middle of a journey's route and its size in blocks */
    private static double[] middle(CompoundTag o) {
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (Tag t : o.getList("legs", Tag.TAG_COMPOUND))
            for (long p : ((CompoundTag) t).getLongArray("pts")) {
                int px = dev.octocraft.world.Route.x(p), pz = dev.octocraft.world.Route.z(p);
                minX = Math.min(minX, px); maxX = Math.max(maxX, px); minZ = Math.min(minZ, pz); maxZ = Math.max(maxZ, pz);
            }
        if (minX == Double.MAX_VALUE) return new double[] {0, 0, 300};
        return new double[] {(minX + maxX) / 2, (minZ + maxZ) / 2, Math.max(maxX - minX, maxZ - minZ)};
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        int x = left(), y = top();
        Theme.panel(g, x, y, x + W, y + H);
        g.drawString(font, title, x + Theme.PAD, y + 7, Theme.BRASS);
        if (offer.contains("error")) {
            var lines = font.split(Component.literal(offer.getString("error")), W - 2 * Theme.PAD);
            for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), x + Theme.PAD, y + 26 + i * 10, Theme.AMBER, false);
            g.drawString(font, "Sneak and right-click a station or port with an empty hand to see where you can go.", x + Theme.PAD,
                    y + 30 + lines.size() * 10, Theme.DIM, false);
            for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
            return;
        }
        g.drawString(font, "From " + offer.getString("from"), x + Theme.PAD, y + 20, Theme.PAPER, false);
        List<CompoundTag> rows = shown();
        int hy = y + 58;
        g.drawString(font, "To (" + rows.size() + ")", x + 12, hy, Theme.DIM, false);
        Tips.text(g, font, "By", x + 170, hy, Theme.DIM, mouseX, mouseY, "Rail, sea, or rail to a port, a ship, and rail on");
        Tips.text(g, font, "Distance", x + 236, hy, Theme.DIM, mouseX, mouseY, "Along the track and the sea lanes, in km");
        Tips.text(g, font, "Time", x + 296, hy, Theme.DIM, mouseX, mouseY, "How long you wait on the journey (real time); you can't act meanwhile");
        Tips.text(g, font, "Fare", x + 350, hy, Theme.DIM, mouseX, mouseY, "Free on your nation's own lines; coins from your purse into an ally's or trade partner's treasury");
        scroll.scissor(g);
        if (rows.isEmpty()) {
            String none = !focus.isEmpty() ? unreachable(focus) : all().isEmpty() ? "No other station or port is connected to here." : "No journey matches.";
            g.drawString(font, none, x + 12, scroll.y(0) + 6, Theme.DIM, false);
        }
        for (int i = 0; i < rows.size(); i++) {
            CompoundTag o = rows.get(i);
            int ry = scroll.y(i * ROW);
            if (ry + ROW < scroll.top || ry > scroll.bottom) continue;
            if (i % 2 == 1) g.fill(x + 4, ry, x + W - 10, ry + ROW, 0x14FFFFFF);
            boolean blocked = !o.getString("blocked").isEmpty();
            String name = o.getString("townName") + (o.getBoolean("own") ? "" : " (" + o.getString("nation") + ")");
            Tips.shadowed(g, font, dev.octocraft.client.army.MapKeys.ellipsis(font, name, 154), x + 12, ry + 6, blocked ? Theme.DIM : Theme.PAPER, mouseX, mouseY,
                    route(o) + "\nIn the period: " + o.getString("era"));
            g.drawString(font, ClientTravel.modeName(o.getString("mode")), x + 170, ry + 6, Theme.KHAKI);
            g.drawString(font, String.format("%.0f km", o.getDouble("km")), x + 236, ry + 6, Theme.KHAKI);
            g.drawString(font, ClientTravel.time(o.getDouble("secs")), x + 296, ry + 6, Theme.KHAKI);
            int fare = o.getInt("fare");
            g.drawString(font, fare == 0 ? "free" : fare + " coin" + (fare == 1 ? "" : "s"), x + 350, ry + 6, fare == 0 ? Theme.GREEN : Theme.AMBER);
        }
        g.disableScissor();
        scroll.renderBar(g, mouseX, mouseY);
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
    }

    /** "Linton station → rail 600 km → Coalport station → sea 900 km → ..." */
    private static String route(CompoundTag o) {
        StringBuilder b = new StringBuilder();
        for (Tag t : o.getList("legs", Tag.TAG_COMPOUND)) {
            CompoundTag l = (CompoundTag) t;
            if (b.isEmpty()) b.append(l.getString("from"));
            b.append(String.format(" → %s %.0f km → ", l.getBoolean("sea") ? "ship" : "train", l.getDouble("km"))).append(l.getString("to"));
        }
        return b.toString();
    }

    private String unreachable(String town) {
        for (Tag t : offer.getList("unreachable", Tag.TAG_COMPOUND))
            if (((CompoundTag) t).getString("town").equals(town)) return ((CompoundTag) t).getString("townName") + ": " + ((CompoundTag) t).getString("why") + ".";
        return "That town can't be reached by rail or sea from here.";
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && scroll.clicked(mx, my)) return true;
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (scroll.dragged(my)) return true;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        scroll.released();
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (scroll.scrolled(mx, my, sy)) return true;
        return super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent instanceof TravelScreen || parent instanceof TravelProgressScreen ? null : parent);
    }
}
