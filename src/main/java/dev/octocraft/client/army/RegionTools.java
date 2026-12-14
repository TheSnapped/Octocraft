package dev.octocraft.client.army;

import dev.octocraft.client.ClientState;
import dev.octocraft.war.Fronts;
import dev.octocraft.war.Region;
import dev.octocraft.world.Nation;
import dev.octocraft.world.Relation;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Front and objective lines (army layer), air zones (air layer) and sea areas (navy layer) on the commander's
 * map: drawing them point by point, showing them with what is given to them, picking one to hand formations to,
 * deleting one (hover it and press Delete) or renaming it (R). On the army layer also the front as it stands: where own and enemy
 * divisions in sight meet, worked out from who is nearest each patch of ground.
 */
public final class RegionTools {
    private RegionTools() {}

    /** the kind being drawn, and its points so far */
    @Nullable static Region.Kind drawing;
    static final List<double[]> PTS = new ArrayList<>();
    /** the region under the mouse (for Delete and the tooltip) */
    @Nullable static CompoundTag hover;
    /** show the computed front (army layer) */

    static List<CompoundTag> regions() {
        List<CompoundTag> l = new ArrayList<>();
        for (Tag t : ClientArmy.regions) l.add((CompoundTag) t);
        return l;
    }

    static Region region(CompoundTag t) { return Region.fromTag(t); }

    public static boolean busy() { return drawing != null; }

    static void start(Region.Kind k) {
        drawing = k;
        PTS.clear();
    }

    // ------------------------------------------------------------------------------------------------ drawing

    /** the regions of these kinds, the one being drawn, and a label on each */
    static void render(GuiGraphics g, Font font, ArmyMapUi.View v, int mx, int my, List<Region.Kind> kinds) {
        hover = null;
        for (CompoundTag t : regions()) {
            Region r = region(t);
            if (!kinds.contains(r.kind) || r.points.size() < 2) continue;
            boolean own = t.getBoolean("own");
            int col = colour(r.kind, own);
            List<float[]> s = new ArrayList<>();
            for (double[] p : r.points) { float[] q = v.screen(p[0], p[1]); if (q != null) s.add(q); }
            if (s.size() < 2) continue;
            for (int i = 0; i < s.size(); i++) {
                float[] a = s.get(i), b = s.get((i + 1) % s.size());
                Draw.dashed(g, a[0], a[1], b[0], b[1], 2f, 5, col);
            }
            // label in the middle
            double[] c = r.centre();
            float[] q = v.screen(c[0], c[1]);
            if (q != null) {
                String label = r.name + (t.getInt("assigned") > 0 ? " · " + t.getInt("assigned") : "");
                g.drawString(font, label, (int) (q[0] - font.width(label) / 2f), (int) q[1] - 12, 0xFF000000 | col, true);
            }
            if (own && near(v, r, mx, my)) hover = t;
        }
        if (hover != null) {
            Region r = region(hover);
            int col = colour(r.kind, true);
            for (int i = 1; i < r.points.size() + 1; i++) {
                float[] a = v.screen(r.points.get(i - 1)[0], r.points.get(i - 1)[1]), b = v.screen(r.points.get(i % r.points.size())[0], r.points.get(i % r.points.size())[1]);
                if (a != null && b != null) Draw.line(g, a[0], a[1], b[0], b[1], 1f, 0xFFFFFFFF);
            }
            String tip = r.kind.label + ": " + r.name + "  (R renames, Delete removes it)";
            g.drawString(font, tip, mx + 12, my - 14, 0xFF000000 | col, true);
        }
        if (drawing != null) {
            float[] prev = null;
            for (double[] p : PTS) {
                float[] q = v.screen(p[0], p[1]);
                if (q == null) continue;
                if (prev != null) Draw.line(g, prev[0], prev[1], q[0], q[1], 2, 0xC0FFE060);
                Draw.disc(g, q[0], q[1], 2.5f, 0xFFFFE060);
                prev = q;
            }
            if (prev != null) Draw.dashed(g, prev[0], prev[1], mx, my, 1.2f, 3, 0x90FFE060);
            if (PTS.size() >= 2) {
                float[] first = v.screen(PTS.getFirst()[0], PTS.getFirst()[1]);
                if (first != null) Draw.dashed(g, mx, my, first[0], first[1], 1f, 3, 0x60FFE060);
            }
        }
    }

    static String prompt() {
        if (drawing == null) return null;
        return "Draw " + drawing.label.toLowerCase() + ": click points" + " round it"
                + ", right click or Enter to finish (Esc cancels)";
    }

    static int colour(Region.Kind k, boolean own) {
        int c = switch (k) {
            case SEA -> 0x40E0D0;
        };
        return own ? 0xE0000000 | c : 0x90000000 | c;
    }

    /** is the mouse on this line (within 8 px) or inside this area */
    static boolean near(ArmyMapUi.View v, Region r, double mx, double my) {
        if (!r.kind.line()) {
            double[] w = v.world(mx, my);
            return w != null && r.contains(w[0], w[1]);
        }
        for (int i = 1; i < r.points.size(); i++) {
            float[] a = v.screen(r.points.get(i - 1)[0], r.points.get(i - 1)[1]), b = v.screen(r.points.get(i)[0], r.points.get(i)[1]);
            if (a == null || b == null) continue;
            double dx = b[0] - a[0], dy = b[1] - a[1], l2 = dx * dx + dy * dy;
            double t = l2 < 1e-6 ? 0 : Math.max(0, Math.min(1, ((mx - a[0]) * dx + (my - a[1]) * dy) / l2));
            if (Math.hypot(mx - (a[0] + dx * t), my - (a[1] + dy * t)) < 8) return true;
        }
        return false;
    }

    /** the own region of these kinds under the mouse, or null */
    @Nullable
    static String pick(ArmyMapUi.View v, double mx, double my, List<Region.Kind> kinds) {
        for (CompoundTag t : regions()) {
            if (!t.getBoolean("own")) continue;
            Region r = region(t);
            if (kinds.contains(r.kind) && near(v, r, mx, my)) return r.id.toString();
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------------ input

    /** true if the click was taken by the drawing tool */
    static boolean click(ArmyMapUi.View v, double mx, double my, int button) {
        if (drawing == null) return false;
        if (button == 0) {
            double[] w = v.world(mx, my);
            if (w != null) PTS.add(w);
            return true;
        }
        if (button == 1) { finish(); return true; }
        return false;
    }

    static void finish() {
        if (drawing == null) return;
        if (PTS.size() >= 3) {
            List<Double> pts = new ArrayList<>();
            for (double[] p : PTS) { pts.add(p[0]); pts.add(p[1]); }
            ClientArmy.sendIds(Fronts.OP + Fronts.Op.CREATE.ordinal(), List.of(), pts, drawing.name() + "|", false);
        }
        drawing = null;
        PTS.clear();
    }

    /**
     * true if the key was taken. Enter, Backspace and Esc while drawing; over a drawn area R renames it and Delete
     * removes it, but only with nothing selected ({@code free}), so they don't take an order key from the selection
     */
    static boolean key(int key, boolean free) {
        if (drawing != null) {
            if (key == GLFW.GLFW_KEY_ESCAPE) { drawing = null; PTS.clear(); return true; }
            if (key == GLFW.GLFW_KEY_ENTER) { finish(); return true; }
            if (key == GLFW.GLFW_KEY_BACKSPACE && !PTS.isEmpty()) { PTS.removeLast(); return true; }
        }
        if (!free) return false;
        if (key == GLFW.GLFW_KEY_R && hover != null && hover.contains("name")) {
            var mc = net.minecraft.client.Minecraft.getInstance();
            mc.setScreen(new RenameRegionScreen(mc.screen, hover.getUUID("id").toString(), hover.getString("name")));
            return true;
        }
        if ((key == GLFW.GLFW_KEY_DELETE) && hover != null) {
            ClientArmy.sendIds(Fronts.OP + Fronts.Op.DELETE.ordinal(), List.of(hover.getUUID("id").toString()), List.of(), "", false);
            hover = null;
            return true;
        }
        return false;
    }

    static void assign(String region, List<String> ids, String arg) {
        List<String> all = new ArrayList<>();
        all.add(region);
        all.addAll(ids);
        ClientArmy.sendIds(Fronts.OP + Fronts.Op.ASSIGN.ordinal(), all, List.of(), arg, false);
    }

    static void release(List<String> ids) {
        ClientArmy.sendIds(Fronts.OP + Fronts.Op.RELEASE.ordinal(), ids, List.of(), "", false);
    }

    static void priority(List<String> ids, int p) {
        ClientArmy.sendIds(Fronts.OP + Fronts.Op.PRIORITY.ordinal(), ids, List.of(), String.valueOf(p), false);
    }

    // ------------------------------------------------------------------------------------------------ the front as it stands

    private static final int CELL = 24;
    private static long frontAt;
    private static final List<float[]> FRONT = new ArrayList<>();

    @SuppressWarnings("unused")
    private static UUID id(CompoundTag t) { return t.getUUID("id"); }

    static ListTag empty() { return new ListTag(); }
}
