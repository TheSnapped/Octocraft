package dev.octocraft.client.worldmap;

import dev.octocraft.Octocraft;
import dev.octocraft.client.Theme;
import dev.octocraft.client.army.MapKeys;
import dev.octocraft.client.ui.Tips;
import dev.octocraft.town.Deposits;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.fml.loading.FMLPaths;

/**
 * The world map's resource list: which deposits the map shows. Resources are grouped (metals, fuel and chemicals,
 * farm goods...), two to a row; a click on one shows or hides it, a right click shows it alone (again: what was shown
 * before comes back), a group's box switches the whole group and its name folds it away. Typing in the search box lists
 * only the names that match. Low-grade fields can be hidden. Pointing at a resource picks its fields out on the map.
 * The choice is kept between games (config/octocraft/resource_map.txt).
 */
public final class ResourcePanel {
    private ResourcePanel() {}

    /** a field poorer than this counts as low-grade */
    public static final double LOW_GRADE = 0.6;

    private static final Map<String, List<String>> GROUPS = new LinkedHashMap<>();
    static {
        GROUPS.put("Metals", List.of("iron", "copper", "lead", "tin", "zinc", "silver", "gold", "nickel", "bauxite", "chromium", "tungsten"));
        GROUPS.put("Fuel and chemicals", List.of("coal", "oil", "sulphur", "saltpetre", "salt", "guano", "kaolin"));
        GROUPS.put("Forest and wild", List.of("naval_timber", "tar", "rubber", "quinine", "camphor", "gum_arabic", "furs", "ivory", "whaling"));
        GROUPS.put("Food and farm", List.of("rice", "cattle", "sugar", "tea", "coffee", "cocoa", "spices", "tobacco", "wine", "olives", "palm_oil", "opium"));
        GROUPS.put("Fibres and dyes", List.of("cotton", "silk", "jute", "indigo", "madder", "cochineal", "logwood"));
    }

    /** resources on the map; null until loaded */
    private static Set<String> shown;
    private static final Set<String> FOLDED = new HashSet<>();
    private static boolean lowGrade = true;
    /** what was shown before a right click showed one alone */
    @Nullable private static Set<String> before;
    private static int scroll, maxScroll;
    public static String search = "";
    /** the resource pointed at in the list this frame */
    @Nullable public static String hovered;

    private record Hit(int x, int y, int w, int h, Runnable left, @Nullable Runnable right) {}
    private static final List<Hit> HITS = new ArrayList<>();
    private static int x0, y0, x1, y1;

    private static Path file() { return FMLPaths.CONFIGDIR.get().resolve("octocraft").resolve("resource_map.txt"); }

    private static Set<String> shown() {
        if (shown != null) return shown;
        shown = new HashSet<>(GROUPS.get("Metals"));                   // a first look: the ores and the fuel, not all forty
        shown.addAll(GROUPS.get("Fuel and chemicals"));
        FOLDED.addAll(List.of("Forest and wild", "Food and farm", "Fibres and dyes"));
        try {
            if (Files.exists(file())) {
                shown.clear();
                FOLDED.clear();
                for (String l : Files.readAllLines(file())) {
                    if (l.startsWith("show ")) shown.add(l.substring(5).trim());
                    else if (l.startsWith("fold ")) FOLDED.add(l.substring(5).trim());
                    else if (l.equals("hide low-grade")) lowGrade = false;
                }
            }
        } catch (java.io.IOException e) {
            Octocraft.LOGGER.warn("Resource map choice unreadable: {}", e.toString());
        }
        return shown;
    }

    private static void save() {
        List<String> out = new ArrayList<>();
        for (String s : new java.util.TreeSet<>(shown())) out.add("show " + s);
        for (String s : new java.util.TreeSet<>(FOLDED)) out.add("fold " + s);
        if (!lowGrade) out.add("hide low-grade");
        try {
            Files.createDirectories(file().getParent());
            Files.write(file(), out);
        } catch (java.io.IOException e) {
            Octocraft.LOGGER.warn("Resource map choice not saved: {}", e.toString());
        }
    }

    /** the resources this nation knows the worth of: the others are nowhere on its map (docs/TECH_TREE.md) */
    static Map<String, Deposits.Set> known() {
        var s = dev.octocraft.client.ClientState.snapshot;
        var n = dev.octocraft.client.ClientState.myNation();
        Map<String, Deposits.Set> out = new LinkedHashMap<>(Deposits.DEFS.client());
        out.keySet().removeIf(r -> !dev.octocraft.world.tech.TechService.sees(s, n, r));
        return out;
    }

    /** is this resource on the map */
    public static boolean on(String resource) { return shown().contains(resource); }

    /** is this field on the map (the resource shown, and rich enough when low-grade fields are hidden) */
    public static boolean on(String resource, Deposits.Deposit d) { return on(resource) && Deposits.found(resource, d) && (lowGrade || d.richness() >= LOW_GRADE); }

    /** devtest: show just these (not saved) */
    public static void only(String... resources) { shown(); shown = new HashSet<>(List.of(resources)); before = null; }

    private static void toggle(String r) {
        if (!shown().remove(r)) shown().add(r);
        before = null;
        save();
    }

    private static void solo(String r) {
        if (before != null && shown().size() == 1 && shown().contains(r)) {
            shown = before;
            before = null;
        } else {
            if (before == null) before = new HashSet<>(shown());
            shown = new HashSet<>(Set.of(r));
        }
        save();
    }

    private static void all(java.util.Collection<String> rs, boolean on) {
        if (on) shown().addAll(rs); else shown().removeAll(rs);
        before = null;
        save();
    }

    /** the groups with the resources this game has; anything a datapack adds goes under "Other" */
    private static Map<String, List<String>> groups() {
        Set<String> have = known().keySet(), left = new java.util.TreeSet<>(have);
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (var e : GROUPS.entrySet()) {
            List<String> l = new ArrayList<>();
            for (String r : e.getValue()) if (left.remove(r)) l.add(r);
            if (!l.isEmpty()) out.put(e.getKey(), l);
        }
        if (!left.isEmpty()) out.put("Other", new ArrayList<>(left));
        return out;
    }

    public static boolean over(double mx, double my) { return mx >= x0 && mx < x1 && my >= y0 && my < y1; }

    /** the search box's place for the panel's corner (x, y) and width w: {x, y, w, h} */
    static int[] searchBox(int x, int y, int w) { return new int[] {x + 4, y + 17, w - 8, 12}; }

    static void render(GuiGraphics g, Font font, int x, int y, int w, int bottom, int mx, int my) {
        HITS.clear();
        hovered = null;
        x0 = x; y0 = y; x1 = x + w;
        var defs = known();
        String find = search.trim().toLowerCase(java.util.Locale.ROOT);
        // what to list: rows of {group} or {resource, resource}
        List<Object> rows = new ArrayList<>();
        for (var e : groups().entrySet()) {
            List<String> rs = new ArrayList<>(e.getValue());
            if (!find.isEmpty()) rs.removeIf(r -> !defs.get(r).name().toLowerCase(java.util.Locale.ROOT).contains(find));
            if (rs.isEmpty()) continue;
            rows.add(Map.entry(e.getKey(), rs));
            if (find.isEmpty() && FOLDED.contains(e.getKey())) continue;
            for (int i = 0; i < rs.size(); i += 2) rows.add(i + 1 < rs.size() ? new String[] {rs.get(i), rs.get(i + 1)} : new String[] {rs.get(i)});
        }
        final int rowH = 10, top = y + 43;
        int fit = Math.max(3, (bottom - top - 3) / rowH), n = Math.min(fit, rows.size());
        maxScroll = Math.max(0, rows.size() - fit);
        scroll = Math.max(0, Math.min(scroll, maxScroll));
        y1 = top + n * rowH + 4;
        Theme.panel(g, x0, y0, x1, y1);
        long on = defs.keySet().stream().filter(ResourcePanel::on).count();
        g.drawString(font, "Resources", x + 5, y + 5, Theme.BRASS, false);
        String count = on + "/" + defs.size();
        g.drawString(font, count, x1 - 5 - font.width(count), y + 5, Theme.DIM, false);
        // all, none, low-grade
        int bw = (w - 8) / 4, by = y + 31;
        button(g, font, x + 4, by, bw - 1, "All", on == defs.size(), "Show every resource", mx, my, () -> all(defs.keySet(), true));
        button(g, font, x + 4 + bw, by, bw - 1, "None", on == 0, "Hide every resource", mx, my, () -> all(defs.keySet(), false));
        button(g, font, x + 4 + 2 * bw, by, 2 * bw, "Low-grade", lowGrade,
                "Poor fields (richness below " + LOW_GRADE + "): shown or hidden", mx, my, () -> { lowGrade = !lowGrade; save(); });
        for (int i = 0; i < n; i++) {
            Object row = rows.get(i + scroll);
            int ry = top + i * rowH;
            if (row instanceof Map.Entry<?, ?> e) {
                String name = (String) e.getKey();
                @SuppressWarnings("unchecked") List<String> rs = (List<String>) e.getValue();
                long k = rs.stream().filter(ResourcePanel::on).count();
                boolean in = mx >= x + 2 && mx < x1 - 2 && my >= ry && my < ry + rowH;
                g.fill(x + 2, ry, x1 - 2, ry + rowH - 1, in ? 0x60C8A45A : 0x40000000);
                box(g, x + 4, ry + 1, 0xFF000000 | Theme.BRASS, k == rs.size() ? 2 : k > 0 ? 1 : 0);
                boolean folded = find.isEmpty() && FOLDED.contains(name);
                g.drawString(font, (folded ? "▸ " : "▾ ") + name, x + 14, ry + 1, Theme.KHAKI, false);
                String c = k + "/" + rs.size();
                g.drawString(font, c, x1 - 6 - font.width(c), ry + 1, Theme.DIM, false);
                HITS.add(new Hit(x + 2, ry, 11, rowH, () -> all(rs, k < rs.size()), null));
                HITS.add(new Hit(x + 13, ry, w - 15, rowH, () -> { if (!FOLDED.remove(name)) FOLDED.add(name); save(); }, null));
                if (in) Tips.show(mx < x + 13 ? (k < rs.size() ? "Show all of: " : "Hide all of: ") + name : folded ? "Unfold " + name : "Fold " + name);
            } else {
                String[] rs = (String[]) row;
                int cw = (w - 6) / 2;
                for (int c = 0; c < rs.length; c++) {
                    String r = rs[c];
                    var set = defs.get(r);
                    int cx = x + 4 + c * cw;
                    boolean in = mx >= cx && mx < cx + cw && my >= ry && my < ry + rowH;
                    if (in) { g.fill(cx, ry, cx + cw - 1, ry + rowH - 1, 0x50C8A45A); hovered = r; }
                    box(g, cx, ry + 1, 0xFF000000 | set.rgb(), on(r) ? 2 : 0);
                    g.drawString(font, MapKeys.ellipsis(font, set.name(), cw - 12), cx + 10, ry + 1, on(r) ? Theme.PAPER : Theme.DIM, false);
                    HITS.add(new Hit(cx, ry, cw, rowH, () -> toggle(r), () -> solo(r)));
                    if (in) Tips.show(set.name() + ": " + set.deposits().stream().filter(d -> Deposits.found(r, d)).count() + " fields\nClick: show or hide. Right-click: this one alone");
                }
            }
        }
        if (maxScroll > 0) {                                            // where in the list
            int h = n * rowH, bar = Math.max(8, h * n / rows.size()), at = (h - bar) * scroll / maxScroll;
            g.fill(x1 - 3, top + at, x1 - 1, top + at + bar, Theme.BRASS);
        }
    }

    private static void button(GuiGraphics g, Font font, int x, int y, int w, String s, boolean on, String tip, int mx, int my, Runnable act) {
        boolean in = mx >= x && mx < x + w && my >= y && my < y + 11;
        g.fill(x, y, x + w, y + 11, in || on ? Theme.BRASS : Theme.EDGE);
        g.fill(x + 1, y + 1, x + w - 1, y + 10, on ? Theme.OLIVE_LIGHT : Theme.OLIVE);
        String t = MapKeys.ellipsis(font, s, w - 3);
        g.drawString(font, t, x + (w - font.width(t)) / 2, y + 2, on || in ? Theme.PAPER : Theme.KHAKI, false);
        HITS.add(new Hit(x, y, w, 11, act, null));
        if (in) Tips.show(tip);
    }

    /** a tick box in the resource's colour: 0 empty, 1 some, 2 on */
    private static void box(GuiGraphics g, int x, int y, int col, int state) {
        g.fill(x, y, x + 7, y + 7, state == 0 ? 0xFF6B5A3A : 0xFFEDE3C4);
        g.fill(x + 1, y + 1, x + 6, y + 6, state == 2 ? col : 0xFF1E150F);
        if (state == 1) g.fill(x + 2, y + 3, x + 5, y + 4, col);
    }

    static boolean clicked(double mx, double my, int button) {
        if (!over(mx, my)) return false;
        for (Hit h : HITS)
            if (mx >= h.x && mx < h.x + h.w && my >= h.y && my < h.y + h.h) {
                if (button == 0) h.left.run();
                else if (button == 1 && h.right != null) h.right.run();
                break;
            }
        return true;
    }

    static boolean scrolled(double mx, double my, double dy) {
        if (!over(mx, my)) return false;
        scroll = Math.max(0, Math.min(maxScroll, scroll - (int) Math.signum(dy) * 2));
        return true;
    }
}
