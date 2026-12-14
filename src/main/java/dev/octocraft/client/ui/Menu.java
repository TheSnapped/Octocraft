package dev.octocraft.client.ui;

import dev.octocraft.client.Theme;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;

/**
 * The popup behind {@link Dropdown} lists and {@link ContextMenu}s: rows (an action, a heading or a separator), a
 * scroll when there are more than fit, a search line when the list is long (just type), the highlighted row moved
 * with the arrow keys and picked with Enter, and a hover explanation per row (why a greyed row can't be picked).
 */
public final class Menu implements Popup {
    public static final int ROW = 12, SEP = 5, MAX_ROWS = 14, SEARCH_FROM = 13, MAX_W = 280;

    enum Kind { ITEM, HEADER, SEPARATOR }

    /** one row; {@code marked}: the current choice of a drop-down */
    record Row(Kind kind, String label, boolean enabled, @Nullable String tip, @Nullable Runnable action, boolean marked) {
        int height() { return kind == Kind.SEPARATOR ? SEP : ROW; }
    }

    private final List<Row> all;
    private List<Row> shown;
    private final boolean searchable;
    private final StringBuilder query = new StringBuilder();
    private int x, y, w, scroll, hot = -1;
    private final int anchorTop;

    /**
     * a menu whose top-left is at {@code x, y} (a drop-down: just under its button, whose top is {@code anchorTop};
     * it opens upwards when there's no room below)
     */
    Menu(List<Row> rows, int x, int y, int minWidth, int anchorTop, boolean searchable) {
        this.all = List.copyOf(rows);
        this.searchable = searchable;
        this.anchorTop = anchorTop;
        Font font = Minecraft.getInstance().font;
        int width = minWidth;
        for (Row r : rows) width = Math.max(width, Math.min(MAX_W, font.width(r.label) + (r.kind == Kind.ITEM ? 14 : 10)));
        this.w = width;
        this.x = x;
        this.y = y;
        refilter();
        for (int i = 0; i < shown.size(); i++) if (shown.get(i).marked) { hot = i; break; }
        place();
        reveal(hot);
    }

    // ------------------------------------------------------------------------------------------- layout

    private static int screenW() { return Minecraft.getInstance().getWindow().getGuiScaledWidth(); }

    private static int screenH() { return Minecraft.getInstance().getWindow().getGuiScaledHeight(); }

    private int searchH() { return searchable ? ROW + 2 : 0; }

    /** rows that fit at most (by the tallest kind) */
    private int capacity() {
        int room = Math.max(ROW * 3, screenH() - 8 - searchH());
        return Math.max(3, Math.min(MAX_ROWS, room / ROW));
    }

    private int bodyH() {
        int h = 0, n = 0;
        for (int i = scroll; i < shown.size() && n < capacity(); i++, n++) h += shown.get(i).height();
        return Math.max(ROW, h);
    }

    /** the full height if every row showed (stable while scrolling) */
    private int fullH() {
        int h = 0, n = 0;
        for (Row r : shown) { if (n++ >= capacity()) break; h += r.height(); }
        return Math.max(ROW, h) + searchH() + 4;
    }

    private void place() {
        int sw = screenW(), sh = screenH(), h = fullH();
        x = Math.max(2, Math.min(x, sw - w - 2));
        if (y + h > sh - 2) {
            int up = anchorTop - h;                                    // no room below: open upwards
            y = up >= 2 ? up : Math.max(2, sh - h - 2);
        }
    }

    private void refilter() {
        String q = query.toString().toLowerCase(Locale.ROOT).trim();
        if (q.isEmpty()) shown = all;
        else {
            shown = new ArrayList<>();
            for (Row r : all) if (r.kind == Kind.ITEM && r.label.toLowerCase(Locale.ROOT).contains(q)) shown.add(r);
        }
        scroll = 0;
        hot = firstPickable(0, 1);
    }

    private int firstPickable(int from, int dir) {
        for (int i = from; i >= 0 && i < shown.size(); i += dir) if (shown.get(i).kind == Kind.ITEM && shown.get(i).enabled) return i;
        return -1;
    }

    private void reveal(int i) {
        if (i < 0) return;
        if (i < scroll) scroll = i;
        while (i >= scroll + capacity() && scroll < shown.size() - 1) scroll++;
        clampScroll();
    }

    private void clampScroll() {
        scroll = Math.max(0, Math.min(scroll, Math.max(0, shown.size() - capacity())));
    }

    /** the screen y of the shown row {@code i}, or -1 if it's scrolled out */
    public int rowY(int i) {
        if (i < scroll) return -1;
        int ry = y + 2 + searchH(), n = 0;
        for (int k = scroll; k < shown.size() && n < capacity(); k++, n++) {
            if (k == i) return ry;
            ry += shown.get(k).height();
        }
        return -1;
    }

    private int rowAt(double mx, double my) {
        if (mx < x || mx >= x + w) return -1;
        int ry = y + 2 + searchH(), n = 0;
        for (int k = scroll; k < shown.size() && n < capacity(); k++, n++) {
            int h = shown.get(k).height();
            if (my >= ry && my < ry + h) return k;
            ry += h;
        }
        return -1;
    }

    // ------------------------------------------------------------------------------------------- test and screen access

    public int x() { return x; }

    public int y() { return y; }

    public int width() { return w; }

    /** the rows shown now (after the search), by label */
    public List<String> labels() { return shown.stream().map(Row::label).toList(); }

    /** index of the first shown row whose label contains {@code text}, or -1 */
    public int find(String text) {
        for (int i = 0; i < shown.size(); i++) if (shown.get(i).label.contains(text)) return i;
        return -1;
    }

    /** picks row {@code i} as a click would (false if it can't be picked) */
    public boolean pick(int i) {
        if (i < 0 || i >= shown.size()) return false;
        Row r = shown.get(i);
        if (r.kind != Kind.ITEM || !r.enabled || r.action == null) return false;
        UiOverlay.close(this);
        r.action.run();
        return true;
    }

    /** types into the search line (tests) */
    public void type(String s) { for (char c : s.toCharArray()) charTyped(c); }

    // ------------------------------------------------------------------------------------------- Popup

    @Override
    public boolean contains(double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + bodyH() + searchH() + 4;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY) {
        Font font = Minecraft.getInstance().font;
        int h = bodyH() + searchH() + 4;
        Theme.panel(g, x, y, x + w, y + h, Theme.PANEL_DEEP | 0xFF000000);
        int ry = y + 2;
        if (searchable) {
            String q = query.isEmpty() ? "Type to search…" : query + ((System.currentTimeMillis() / 400) % 2 == 0 ? "_" : "");
            g.fill(x + 2, ry, x + w - 2, ry + ROW, 0xFF120C08);
            g.drawString(font, font.plainSubstrByWidth(q, w - 10), x + 5, ry + 2, query.isEmpty() ? Theme.DIM : Theme.PAPER, false);
            ry += ROW + 2;
        }
        if (shown.isEmpty()) g.drawString(font, query.isEmpty() ? "(nothing to choose)" : "(no match)", x + 5, ry + 2, Theme.DIM, false);
        int over = contains(mouseX, mouseY) ? rowAt(mouseX, mouseY) : -1;
        Row tipRow = null;
        int n = 0;
        for (int k = scroll; k < shown.size() && n < capacity(); k++, n++) {
            Row r = shown.get(k);
            int rh = r.height();
            switch (r.kind) {
                case SEPARATOR -> g.fill(x + 4, ry + 2, x + w - 4, ry + 3, Theme.EDGE);
                case HEADER -> {
                    g.fill(x + 1, ry, x + w - 1, ry + rh, Theme.OLIVE);
                    g.drawString(font, font.plainSubstrByWidth(r.label, w - 10), x + 5, ry + 2, Theme.BRASS, false);
                }
                default -> {
                    boolean lit = k == over || (over < 0 && k == hot);
                    if (lit && r.enabled) g.fill(x + 1, ry, x + w - 1, ry + rh, Theme.OLIVE_LIGHT);
                    else if (lit) g.fill(x + 1, ry, x + w - 1, ry + rh, 0xFF3A2E22);
                    else if (r.marked) g.fill(x + 1, ry, x + w - 1, ry + rh, Theme.OLIVE);
                    int colour = !r.enabled ? Theme.DIM : lit ? Theme.PAPER : r.marked ? Theme.BRASS : Theme.KHAKI;
                    g.drawString(font, font.plainSubstrByWidth(r.label, w - 12), x + 6, ry + 2, colour, false);
                    if (k == over && r.tip != null && !r.tip.isEmpty()) tipRow = r;
                }
            }
            ry += rh;
        }
        if (shown.size() > capacity()) {                                // where in the list we are
            int top = y + 2 + searchH(), track = bodyH(), th = Math.max(8, track * capacity() / shown.size());
            int ty = top + (track - th) * scroll / Math.max(1, shown.size() - capacity());
            g.fill(x + w - 4, ty, x + w - 2, ty + th, Theme.BRASS);
        }
        if (tipRow != null) Tips.draw(g, tipRow.tip, x + w + 4, mouseY - 4, !tipRow.enabled ? Theme.AMBER : Theme.KHAKI);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (!contains(mx, my)) return false;
        int i = rowAt(mx, my);
        if (i >= 0 && (button == 0 || button == 1)) pick(i);           // a greyed row: stays open
        return true;
    }

    @Override
    public void mouseScrolled(double mx, double my, double dy) {
        scroll -= (int) Math.signum(dy) * (Minecraft.getInstance().screen != null
                && net.minecraft.client.gui.screens.Screen.hasShiftDown() ? capacity() : 1);
        clampScroll();
    }

    @Override
    public void keyPressed(int key, int mods) {
        switch (key) {
            case GLFW.GLFW_KEY_DOWN -> move(1);
            case GLFW.GLFW_KEY_UP -> move(-1);
            case GLFW.GLFW_KEY_PAGE_DOWN -> { for (int i = 0; i < capacity(); i++) move(1); }
            case GLFW.GLFW_KEY_PAGE_UP -> { for (int i = 0; i < capacity(); i++) move(-1); }
            case GLFW.GLFW_KEY_HOME -> { hot = firstPickable(0, 1); reveal(hot); }
            case GLFW.GLFW_KEY_END -> { hot = firstPickable(shown.size() - 1, -1); reveal(hot); }
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> { if (hot >= 0) pick(hot); }
            case GLFW.GLFW_KEY_BACKSPACE -> {
                if (searchable && !query.isEmpty()) {
                    query.setLength(query.length() - 1);
                    refilter();
                }
            }
            default -> { }
        }
    }

    private void move(int dir) {
        int next = firstPickable(hot < 0 ? (dir > 0 ? 0 : shown.size() - 1) : hot + dir, dir);
        if (next >= 0) hot = next;
        reveal(hot);
    }

    @Override
    public void charTyped(char c) {
        if (c < ' ') return;
        if (searchable) {
            if (query.length() < 32) query.append(c);
            refilter();
            return;
        }
        // a short list: a letter jumps to the next row starting with it
        String l = String.valueOf(c).toLowerCase(Locale.ROOT);
        for (int k = 1; k <= shown.size(); k++) {
            int i = (Math.max(hot, 0) + k) % shown.size();
            Row r = shown.get(i);
            if (r.kind == Kind.ITEM && r.enabled && r.label.toLowerCase(Locale.ROOT).startsWith(l)) { hot = i; reveal(i); return; }
        }
    }
}
