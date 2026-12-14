package dev.octocraft.client;

import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownState;
import dev.octocraft.world.TownRecord;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * The nation's bottlenecks: every production line, site and road stretch in every town that is held up, grouped
 * by cause (power, missing inputs, workers, storage, paused or capped, construction), with the town and building.
 */
public class BottleneckScreen extends Screen implements StrategicUi {
    private static final int W = 440, ROW = 11;
    private static final int GOLD = Theme.BRASS, TEXT = Theme.PAPER, DIM = Theme.DIM, RED = Theme.RED, GREEN = Theme.GREEN;

    private final Screen parent;
    private int scroll;

    public BottleneckScreen(Screen parent) {
        super(Component.literal("Bottlenecks"));
        this.parent = parent;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    record Issue(String town, String where, String why) {}

    /** the cause a status line belongs to, or null when it isn't held up */
    static String cause(String status) {
        String s = status.toLowerCase();
        if (s.isEmpty() || s.startsWith("producing") || s.equals("complete") || s.equals("building") || s.equals("retooling")) return null;
        if (s.contains("no power")) return "Power";
        if (s.contains("missing") || s.contains("waiting for")) return "Missing inputs and materials";
        if (s.contains("no workers") || s.contains("no builders")) return "Workers";
        if (s.contains("stockpile full") || s.contains("storage")) return "Storage";
        if (s.contains("paused") || s.contains("its cap")) return "Paused or capped";
        if (s.startsWith("idle") || s.contains("awaiting production orders")) return "Idle (no orders)";
        if (s.contains("deposit")) return "Placement";
        if (s.contains("lines producing")) return null;                      // a summary: its lines are listed one by one
        if (s.startsWith("queued") || s.startsWith("paused")) return null;
        return "Other";
    }

    private Map<String, List<Issue>> issues() {
        Map<String, List<Issue>> out = new LinkedHashMap<>();
        for (String c : List.of("Power", "Missing inputs and materials", "Workers", "Storage", "Paused or capped", "Idle (no orders)", "Placement", "Other"))
            out.put(c, new ArrayList<>());
        var me = minecraft.player.getUUID();
        for (TownRecord t : ClientTowns.towns()) {
            if (!ClientTowns.ownsTown(me, t)) continue;
            TownState st = ClientTowns.state(t.id());
            if (st == null) continue;
            for (PlacedBuilding b : st.buildings) {
                String name = b.label(BuildingTypes.get(b.type).map(e -> e.type().name()).orElse(b.type.getPath()));
                boolean lineIssue = false;
                for (int i = 0; i < b.lines.size(); i++) {
                    String c = cause(b.lines.get(i).status);
                    if (c == null) continue;
                    lineIssue = true;
                    out.get(c).add(new Issue(t.name(), name + (b.lines.size() > 1 ? " line " + (i + 1) : ""), b.lines.get(i).status));
                }
                String c = lineIssue ? null : cause(b.status);
                if (c != null) out.get(c).add(new Issue(t.name(), name + (b.complete ? "" : " (site)"), b.status));
            }
        }
        out.values().removeIf(List::isEmpty);
        return out;
    }

    private int h() { return Math.min(height - 16, 300); }

    @Override
    protected void init() {
        int x = (width - W) / 2, y = (height - h()) / 2;
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("gui.back"), b -> onClose()).bounds(x + W / 2 - 40, y + h() - 24, 80, 18).build());
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scroll = Math.max(0, scroll - (int) Math.signum(dy) * 3);
        return true;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        int h = h(), x = (width - W) / 2, y = (height - h) / 2;
        dev.octocraft.client.Theme.panel(g, x, y, x + W, y + h);
        g.renderOutline(x, y, W, h, 0xFF6B5A3A);
        g.drawString(font, title, x + 8, y + 7, GOLD);
        List<Object[]> rows = new ArrayList<>();                       // {text, colour, indent}
        Map<String, List<Issue>> all = issues();
        int total = all.values().stream().mapToInt(List::size).sum();
        if (all.isEmpty()) rows.add(new Object[] {"Nothing is held up. Every line with orders is producing.", GREEN, 0});
        for (var e : all.entrySet()) {
            rows.add(new Object[] {e.getKey() + " (" + e.getValue().size() + ")", GOLD, 0});
            for (Issue i : e.getValue()) rows.add(new Object[] {i.town + " · " + i.where + ": " + i.why, TEXT, 8});
        }
        g.drawString(font, total + " held up across the nation's towns. Scroll for more.", x + 8, y + 19, DIM);
        int max = (h - 60) / ROW;
        scroll = Math.min(scroll, Math.max(0, rows.size() - max));
        int ry = y + 34;
        for (int i = scroll; i < Math.min(rows.size(), scroll + max); i++, ry += ROW) {
            Object[] r = rows.get(i);
            String text = (String) r[0];
            int indent = (int) r[2];
            g.drawString(font, font.plainSubstrByWidth(text, W - 16 - indent), x + 8 + indent, ry, (int) r[1] == TEXT && text.contains("no power") ? RED : (int) r[1]);
        }
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }
}
