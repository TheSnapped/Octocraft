package dev.octocraft.client;

import dev.octocraft.town.Defs;
import dev.octocraft.town.TownState;
import dev.octocraft.world.TownRecord;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;

/**
 * A town's stockpile and today's production at a glance (C18), outside the town view: the Towns screen and the world
 * map (hover or click a town). Drawn from the town state the client already has (ClientTowns.state: the stockpile
 * every second, the per-day ledger every few seconds), so nothing extra is synced.
 */
public final class TownStockPanel {
    public static final int W = 212;
    private static final int CELL = 30, STOCK_ROWS = 2, LEDGER_ROWS = 8;
    private static final int GOLD = Theme.BRASS, TEXT = Theme.KHAKI, DIM = Theme.DIM, GREEN = Theme.GREEN, RED = Theme.RED, AMBER = Theme.AMBER;

    private TownStockPanel() {}

    private static List<Map.Entry<String, Defs.Supply>> supplies() {
        List<Map.Entry<String, Defs.Supply>> l = new ArrayList<>(Defs.SUPPLIES.client().entrySet());
        l.sort((a, b) -> a.getValue().order() - b.getValue().order());
        return l;
    }

    private static int perRow() { return (W - 12) / CELL; }

    /** today's ledger rows, busiest first */
    private static List<Map.Entry<String, int[]>> today(TownState st) {
        if (st.ledger.isEmpty()) return List.of();
        var day = st.ledger.lastEntry();
        var level = net.minecraft.client.Minecraft.getInstance().level;
        if (level != null && day.getKey() < level.getDayTime() / 24000L) return List.of();   // nothing made or used yet today
        List<Map.Entry<String, int[]>> rows = new ArrayList<>(day.getValue().entrySet());
        rows.sort((a, b) -> (b.getValue()[0] + b.getValue()[1]) - (a.getValue()[0] + a.getValue()[1]));
        return rows;
    }

    public static int height(TownState st) {
        int supplyRows = (supplies().size() + perRow() - 1) / perRow();
        int stockRows = st == null ? 0 : Math.min(STOCK_ROWS, (st.stockpile.size() + perRow() - 1) / perRow());
        int ledger = st == null ? 0 : Math.max(1, Math.min(LEDGER_ROWS, today(st).size()));
        return 28 + 11 + supplyRows * 20 + 12 + Math.max(1, stockRows) * 20 + 12 + ledger * 10 + 6;
    }

    /** draws the panel with its top-left at (x, y) */
    public static void draw(GuiGraphics g, Font f, int x, int y, TownRecord t, TownState st) {
        int h = height(st);
        Theme.panel(g, x, y, x + W, y + h);
        g.renderOutline(x, y, W, h, 0xFF6B5A3A);
        int cx = x + 6, cy = y + 5;
        Theme.line(g, f, t.name(), W - 12, cx, cy, GOLD, false);
        cy += 11;
        if (st == null) {
            g.drawString(f, "No report from this town yet.", cx, cy, DIM, false);
            return;
        }
        var s = st.stats;
        g.drawString(f, t.tier().displayName() + " · " + st.population + " pop. · stock " + shortCount(st.total()) + "/" + shortCount(s.storage),
                cx, cy, DIM, false);
        cy += 12;
        g.drawString(f, "SUPPLIES", cx, cy, TEXT, false);
        cy += 11;
        int i = 0;
        for (var e : supplies()) {
            int px = cx + (i % perRow()) * CELL, py = cy + (i / perRow()) * 20;
            g.renderItem(e.getValue().iconStack(), px, py);
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);
            g.drawString(f, shortCount(st.supply(e.getValue())), px + 17 - Math.min(14, f.width(shortCount(st.supply(e.getValue()))) / 2), py + 10, AMBER, true);
            g.pose().popPose();
            i++;
        }
        cy += (supplies().size() + perRow() - 1) / perRow() * 20 + 2;
        g.drawString(f, "STOCK", cx, cy, TEXT, false);
        int stockY = cy;
        cy += 11;
        List<Map.Entry<String, Integer>> items = new ArrayList<>(st.stockpile.entrySet());
        items.sort((a, b) -> b.getValue() - a.getValue());
        int max = perRow() * STOCK_ROWS;
        if (items.isEmpty()) g.drawString(f, "Empty", cx, cy + 4, DIM, false);
        for (i = 0; i < Math.min(max, items.size()); i++) {
            var e = items.get(i);
            int px = cx + (i % perRow()) * CELL, py = cy + (i / perRow()) * 20;
            g.renderItem(new ItemStack(TownState.item(e.getKey())), px, py);
            String n = shortCount(e.getValue());
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);
            g.drawString(f, n, px + 17 - Math.min(14, f.width(n) / 2), py + 10, st.neverSpend.contains(e.getKey()) ? RED : TEXT, true);
            g.pose().popPose();
        }
        int stockRows = Math.max(1, Math.min(STOCK_ROWS, (items.size() + perRow() - 1) / perRow()));
        cy += stockRows * 20 + 1;
        if (items.size() > max) g.drawString(f, "+" + (items.size() - max) + " more", x + W - 6 - f.width("+" + (items.size() - max) + " more"), stockY, DIM, false);
        g.drawString(f, "TODAY  made / used", cx, cy, TEXT, false);
        cy += 11;
        var rows = today(st);
        if (rows.isEmpty()) g.drawString(f, "Nothing made or used yet today.", cx, cy, DIM, false);
        for (int r = 0; r < Math.min(LEDGER_ROWS, rows.size()); r++) {
            var e = rows.get(r);
            ItemStack icon = new ItemStack(TownState.item(e.getKey()));
            g.pose().pushPose();
            g.pose().translate(cx, cy - 1, 0);
            g.pose().scale(0.6f, 0.6f, 1f);
            g.renderItem(icon, 0, 0);
            g.pose().popPose();
            Theme.line(g, f, icon.getHoverName().getString(), W - 90, cx + 12, cy, DIM, false);
            String made = e.getValue()[0] > 0 ? "+" + shortCount(e.getValue()[0]) : "", used = e.getValue()[1] > 0 ? "-" + shortCount(e.getValue()[1]) : "";
            g.drawString(f, made, x + W - 44 - f.width(made), cy, GREEN, false);
            g.drawString(f, used, x + W - 6 - f.width(used), cy, RED, false);
            cy += 10;
        }
    }

    static String shortCount(int n) {
        if (n < 1000) return String.valueOf(n);
        if (n < 10000) return String.format("%.1fk", n / 1000.0);
        return (n / 1000) + "k";
    }
}
