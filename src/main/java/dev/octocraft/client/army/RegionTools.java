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
 * Front and objective lines (army layer, with the technology for them) and sea areas (navy layer) on the commander's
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
    /** show the front as it stands (army layer) */
    static boolean showFront = true;

    /** may my nation draw lines? */
    static boolean lines() {
        Nation mine = ClientState.myNation();
        return mine != null && dev.octocraft.world.tech.TechService.allowed(ClientState.snapshot, mine, Fronts.LINES);
    }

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
            if (r.kind.line()) {
                for (int i = 1; i < s.size(); i++) {
                    float[] a = s.get(i - 1), b = s.get(i);
                    if (r.kind == Region.Kind.FRONT) {
                        Draw.line(g, a[0], a[1], b[0], b[1], 3f, col);
                        // teeth toward the enemy side (the left of the line as drawn)
                        float dx = b[0] - a[0], dy = b[1] - a[1], l = (float) Math.hypot(dx, dy);
                        if (l > 1) for (float u = 6; u < l; u += 12) {
                            float px = a[0] + dx * u / l, py = a[1] + dy * u / l;
                            Draw.line(g, px, py, px + dy / l * 5, py - dx / l * 5, 2f, col);
                        }
                    } else {
                        Draw.dashed(g, a[0], a[1], b[0], b[1], 2.5f, 6, col);
                    }
                }
                if (r.kind == Region.Kind.OBJECTIVE) {
                    float[] a = s.get(Math.max(0, s.size() / 2 - 1)), b = s.get(s.size() / 2);
                    float cx = (a[0] + b[0]) / 2, cy = (a[1] + b[1]) / 2, dx = b[0] - a[0], dy = b[1] - a[1], l = (float) Math.max(1, Math.hypot(dx, dy));
                    Draw.arrow(g, cx + dy / l * 26, cy - dx / l * 26, cx + dy / l * 4, cy - dx / l * 4, 2.5f, col);
                }
            } else {
                for (int i = 0; i < s.size(); i++) {
                    float[] a = s.get(i), b = s.get((i + 1) % s.size());
                    Draw.dashed(g, a[0], a[1], b[0], b[1], 2f, 5, col);
                }
            }
            // label in the middle
            double[] c = r.kind.line() ? r.along(r.length() / 2) : r.centre();
            float[] q = v.screen(c[0], c[1]);
            if (q != null) {
                String label = r.name + (t.getInt("assigned") > 0 ? " · " + t.getInt("assigned") : "");
                if (r.kind.line() && t.getInt("assigned") > 0) {
                    double per = t.getDouble("frontage");
                    label += String.format(" · %d blocks each%s", Math.round(per), per > dev.octocraft.war.Field.FRONTAGE * 3 ? " (thin)" : "");
                }
                g.drawString(font, label, (int) (q[0] - font.width(label) / 2f), (int) q[1] - 12, 0xFF000000 | col, true);
            }
            if (own && near(v, r, mx, my)) hover = t;
        }
        if (hover != null) {
            Region r = region(hover);
            int col = colour(r.kind, true);
            for (int i = 1; i < r.points.size() + (r.kind.line() ? 0 : 1); i++) {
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
            if (!drawing.line() && PTS.size() >= 2) {
                float[] first = v.screen(PTS.getFirst()[0], PTS.getFirst()[1]);
                if (first != null) Draw.dashed(g, mx, my, first[0], first[1], 1f, 3, 0x60FFE060);
            }
        }
    }

    static String prompt() {
        if (drawing == null) return null;
        return "Draw " + drawing.label.toLowerCase() + ": click points" + (drawing.line() ? " along it, the enemy on your left" : " round it")
                + ", right click or Enter to finish (Esc cancels)";
    }

    static int colour(Region.Kind k, boolean own) {
        int c = switch (k) {
            case FRONT -> 0x4090FF;
            case OBJECTIVE -> 0xFF5040;
            case SEA -> 0x40E0D0;
            case AIR -> 0xC0A0FF;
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
        if (PTS.size() >= (drawing.line() ? 2 : 3)) {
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

    /**
     * the front where it is: every patch of ground near the fighting goes to whoever's division is nearest it;
     * the edges between own (and allied) patches and enemy patches are the front. Recomputed twice a second,
     * only within reach of divisions of both sides.
     */
    static void liveFront(GuiGraphics g, ArmyMapUi.View v) {
        if (!showFront) return;
        Nation mine = ClientState.myNation();
        if (mine == null) return;
        long now = System.currentTimeMillis();
        if (now - frontAt > 500) {
            frontAt = now;
            computeFront(mine);
        }
        for (float[] s : FRONT) {
            float[] a = v.screen(s[0], s[1]), b = v.screen(s[2], s[3]);
            if (a != null && b != null) Draw.line(g, a[0], a[1], b[0], b[1], 2.2f, 0xD0FF8A20);
        }
    }

    private static void computeFront(Nation mine) {
        FRONT.clear();
        List<double[]> friends = new ArrayList<>(), foes = new ArrayList<>();
        for (ClientArmy.Unit u : ClientArmy.UNITS.values()) {
            Relation rel = u.nation.equals(mine.id) ? Relation.ALLIANCE : ClientState.snapshot.relation(mine.id, u.nation);
            if (rel == Relation.ALLIANCE) friends.add(new double[] {u.x, u.z});
            else if (rel == Relation.WAR) foes.add(new double[] {u.x, u.z});
        }
        if (friends.isEmpty() || foes.isEmpty()) return;
        // only where the two sides are within 600 blocks of each other
        double x0 = Double.MAX_VALUE, z0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, z1 = -Double.MAX_VALUE;
        for (double[] a : friends)
            for (double[] b : foes)
                if (Math.hypot(a[0] - b[0], a[1] - b[1]) < 600) {
                    x0 = Math.min(x0, Math.min(a[0], b[0])); z0 = Math.min(z0, Math.min(a[1], b[1]));
                    x1 = Math.max(x1, Math.max(a[0], b[0])); z1 = Math.max(z1, Math.max(a[1], b[1]));
                }
        if (x0 > x1) return;
        x0 -= 150; z0 -= 150; x1 += 150; z1 += 150;
        int nx = (int) Math.min(160, (x1 - x0) / CELL + 1), nz = (int) Math.min(160, (z1 - z0) / CELL + 1);
        double cx = (x1 - x0) / nx, cz = (z1 - z0) / nz;
        int[][] side = new int[nx][nz];                   // 1 own, -1 enemy, 0 nobody near
        for (int i = 0; i < nx; i++)
            for (int k = 0; k < nz; k++) {
                double x = x0 + (i + 0.5) * cx, z = z0 + (k + 0.5) * cz;
                double df = nearest(friends, x, z), de = nearest(foes, x, z);
                side[i][k] = Math.min(df, de) > 400 ? 0 : df <= de ? 1 : -1;
            }
        for (int i = 0; i < nx; i++)
            for (int k = 0; k < nz; k++) {
                if (i + 1 < nx && side[i][k] * side[i + 1][k] == -1) {
                    float x = (float) (x0 + (i + 1) * cx);
                    FRONT.add(new float[] {x, (float) (z0 + k * cz), x, (float) (z0 + (k + 1) * cz)});
                }
                if (k + 1 < nz && side[i][k] * side[i][k + 1] == -1) {
                    float z = (float) (z0 + (k + 1) * cz);
                    FRONT.add(new float[] {(float) (x0 + i * cx), z, (float) (x0 + (i + 1) * cx), z});
                }
            }
    }

    private static double nearest(List<double[]> l, double x, double z) {
        double best = Double.MAX_VALUE;
        for (double[] p : l) best = Math.min(best, Math.hypot(p[0] - x, p[1] - z));
        return best;
    }

    @SuppressWarnings("unused")
    private static UUID id(CompoundTag t) { return t.getUUID("id"); }

    static ListTag empty() { return new ListTag(); }
}
