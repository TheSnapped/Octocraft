package dev.octocraft.client.army;

import dev.octocraft.client.ClientState;
import dev.octocraft.war.navy.Fleets;
import dev.octocraft.war.navy.NavalTactics;
import dev.octocraft.war.navy.NavalWind;
import dev.octocraft.war.navy.ShipClass;
import dev.octocraft.world.Nation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Sea battles on the navy layer of the commander's map (war.navy.NavalBattle): every ship in a battle drawn to scale
 * with her heading, colours, fire and struck flag; your selected ships' broadside arcs (bright when loaded), their
 * orders and the shots flying; the wind; a strip of ship cards (hull, sails, crew, morale, shot, the batteries'
 * reloads) and the battle orders.
 *
 * <p>Controls: click one of your ships to select her (ctrl- or shift-click adds or removes; ctrl+A all your ships in
 * the battle; a click on her card works too). Right-click the sea to send the selection there (several form a line
 * ahead ending there); right-drag to give the heading they end on; right-click an enemy ship to attack her, one of
 * yours to follow her. Keys: 1-4 round, chain, grape, shell; F fire at will / hold fire; L line ahead, K line
 * abreast, J screen; H hold, C close with, D keep off, B board, T follow (then click the ship); R run; E sail / steam /
 * both; Z full / half ahead; X back to the admiral (or captain); Delete scuttle.
 */
public final class NavyBattleUi {
    private NavyBattleUi() {}

    /** your ships selected in battle (ids) */
    public static final Set<String> SHIPS = new LinkedHashSet<>();
    /** a targeted order waiting for its ship: CLOSE, KEEP, BOARD, FOLLOW */
    private static String pendingTarget;
    private static double rightX = Double.NaN, rightY, rightX1, rightY1;
    private static final int OP = 200;

    /** a ship on the map this frame */
    record Mark(CompoundTag t, boolean own, int nation, float x, float z, float h) {}

    private static final List<Mark> MARKS = new ArrayList<>();
    private static final Map<String, float[]> PREV = new HashMap<>(), CUR = new HashMap<>();
    private static ListTag seen;
    private static int cardTop = Integer.MAX_VALUE, cardX0, cardX1;
    private static final List<Object[]> CARDS = new ArrayList<>();
    private static float ppb = 1;

    // ------------------------------------------------------------------------------------------- reading the sync

    /** the ships in battle this frame, positions glided between the last two updates */
    private static void gather() {
        if (seen != ClientArmy.navy) {
            seen = ClientArmy.navy;
            PREV.clear();
            PREV.putAll(CUR);
            CUR.clear();
            for (Tag x : ClientArmy.navy) for (Tag s : ((CompoundTag) x).getList("tac", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) s;
                CUR.put(c.getString("id"), new float[] {c.getFloat("x"), c.getFloat("z"), c.getFloat("h")});
            }
        }
        MARKS.clear();
        float p = ClientArmy.progress();
        WorldSnap s = new WorldSnap();
        for (Tag x : ClientArmy.navy) {
            CompoundTag f = (CompoundTag) x;
            if (!f.contains("tac")) continue;
            Nation n = s.nation(f);
            boolean own = f.getBoolean("own");
            for (Tag st : f.getList("tac", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) st;
                float[] a = PREV.get(c.getString("id")), b = CUR.get(c.getString("id"));
                float px = c.getFloat("x"), pz = c.getFloat("z"), ph = c.getFloat("h");
                if (a != null && b != null) {
                    px = a[0] + (b[0] - a[0]) * p;
                    pz = a[1] + (b[1] - a[1]) * p;
                    ph = a[2] + (float) dev.octocraft.war.navy.NavalBattle.diff(b[2], a[2]) * p;
                }
                MARKS.add(new Mark(c, own, n == null ? 0x808080 : n.colour, px, pz, ph));
            }
        }
        SHIPS.removeIf(id -> MARKS.stream().noneMatch(m -> m.own && m.t.getString("id").equals(id) && !m.t.getBoolean("struck")));
    }

    private static final class WorldSnap {
        Nation nation(CompoundTag f) { return ClientState.snapshot.nations.get(f.getUUID("nation")); }
    }

    /** fleets of yours in a battle: some ships to command */
    public static boolean anyBattle() {
        for (Tag x : ClientArmy.navy) if (((CompoundTag) x).contains("tac")) return true;
        return false;
    }

    /** blocks to pixels here */
    private static float ppb(ArmyMapUi.View v, double x, double z) {
        float[] a = v.screen(x, z), b = v.screen(x + 10, z);
        return a == null || b == null ? 1 : (float) Math.hypot(b[0] - a[0], b[1] - a[1]) / 10f;
    }

    /** the fleets drawn as ships this frame (their counters are left out) */
    public static Set<String> fleetsAsShips(ArmyMapUi.View v) {
        Set<String> out = new java.util.HashSet<>();
        for (Tag x : ClientArmy.navy) {
            CompoundTag f = (CompoundTag) x;
            if (f.contains("tac") && ppb(v, f.getDouble("x"), f.getDouble("z")) * 8 >= 5) out.add(f.getString("id"));
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------- drawing

    public static void render(GuiGraphics g, ArmyMapUi.View v, int mx, int my, int width, int height, int panelTop, Consumer<Object> add) {
        Font font = Minecraft.getInstance().font;
        gather();
        wind(g, font, v, width);
        CARDS.clear();
        cardTop = Integer.MAX_VALUE;
        if (MARKS.isEmpty()) return;
        // the shots of the last two seconds
        for (Mark m : MARKS) {
            float[] a = v.screen(m.x, m.z);
            if (a == null) continue;
            for (Tag t : m.t.getList("fired", Tag.TAG_STRING)) {
                String[] p = t.getAsString().split("\\|");
                Mark to = mark(p[0]);
                if (to == null) continue;
                float[] b = v.screen(to.x, to.z);
                if (b != null) Draw.dashed(g, a[0], a[1], b[0], b[1], p.length > 1 && p[1].equals("1") ? 1.6f : 0.8f, 3,
                        p.length > 1 && p[1].equals("1") ? 0xD0FF4020 : 0x90FFE0A0);
            }
        }
        // the selected ships' arcs and orders
        for (Mark m : MARKS) {
            if (!m.own || !SHIPS.contains(m.t.getString("id"))) continue;
            arcs(g, v, m);
            float[] a = v.screen(m.x, m.z);
            if (a == null) continue;
            if (m.t.contains("tx")) {
                float[] b = v.screen(m.t.getFloat("tx"), m.t.getFloat("tz"));
                if (b != null) { Draw.dashed(g, a[0], a[1], b[0], b[1], 1.2f, 4, 0xC060FF60); Draw.ring(g, b[0], b[1], 4, 4, 1.2f, 0xFF60FF60); }
            }
            Mark tg = mark(m.t.getString("target"));
            if (tg != null) {
                float[] b = v.screen(tg.x, tg.z);
                if (b != null) Draw.dashed(g, a[0], a[1], b[0], b[1], 1.2f, 4, tg.own ? 0xC060C0FF : 0xC0FF6060);
            }
        }
        // the ships
        Mark hover = null;
        for (Mark m : MARKS) {
            float[] a = v.screen(m.x, m.z);
            if (a == null || a[0] < -40 || a[1] < -40 || a[0] > width + 40 || a[1] > height + 40) continue;
            ppb = ppb(v, m.x, m.z);
            ship(g, v, m, SHIPS.contains(m.t.getString("id")));
            if (Math.hypot(mx - a[0], my - a[1]) < Math.max(6, 4 * ppb)) hover = m;
        }
        // the drag: where and heading
        if (!Double.isNaN(rightX) && Math.hypot(rightX1 - rightX, rightY1 - rightY) > 6) {
            Draw.arrow(g, (float) rightX, (float) rightY, (float) rightX1, (float) rightY1, 2, 0xE060FF60);
            Draw.ring(g, (float) rightX, (float) rightY, 5, 5, 1.5f, 0xFF60FF60);
        }
        if (hover != null) tip(g, font, hover, mx, my);
        cards(g, font, mx, my, width, panelTop);
        if (pendingTarget != null) {
            String h = switch (pendingTarget) {
                case "FOLLOW" -> "Follow: click one of your ships (right-click cancels)";
                case "BOARD" -> "Board: click an enemy ship (right-click cancels)";
                case "KEEP" -> "Keep off: click an enemy ship (right-click cancels)";
                default -> "Close with: click an enemy ship (right-click cancels)";
            };
            g.drawCenteredString(font, h, width / 2, 50, 0xFFFFE060);
        }
    }

    private static Mark mark(String id) {
        if (id == null || id.isEmpty()) return null;
        for (Mark m : MARKS) if (m.t.getString("id").equals(id)) return m;
        return null;
    }

    /** a hull to scale (at least a few pixels): pointed bow, the nation's colour, a dark edge or the selection's */
    private static void ship(GuiGraphics g, ArmyMapUi.View v, Mark m, boolean sel) {
        ShipClass c = cls(m.t);
        float len = c == null ? 8 : Math.max(5, sizeOf(c) * ppb), beam = len * 0.28f;
        float[] p = v.screen(m.x, m.z);
        double h = Math.toRadians(m.h), cx = Math.cos(h), sz = Math.sin(h);
        // screen direction of the heading: project a point ahead
        float[] ahead = v.screen(m.x + cx * 10, m.z + sz * 10);
        if (ahead == null) return;
        float dx = ahead[0] - p[0], dy = ahead[1] - p[1], dl = (float) Math.hypot(dx, dy);
        if (dl < 1e-3) return;
        dx /= dl;
        dy /= dl;
        float nx = -dy, ny = dx;
        float bx = p[0] + dx * len / 2, by = p[1] + dy * len / 2;
        float sx = p[0] - dx * len / 2, sy = p[1] - dy * len / 2;
        int fill = 0xFF000000 | m.nation;
        boolean struck = m.t.getBoolean("struck");
        if (sel) Draw.quad(g, bx + dx * 2, by + dy * 2, sx + nx * (beam + 2) - dx * 2, sy + ny * (beam + 2) - dy * 2,
                sx - dx * 2, sy - dy * 2, sx - nx * (beam + 2) - dx * 2, sy - ny * (beam + 2) - dy * 2, 0xFFFFE060);
        float mx = p[0] - dx * len * 0.1f, my = p[1] - dy * len * 0.1f;
        Draw.quad(g, bx, by, mx + nx * beam, my + ny * beam, sx, sy, mx - nx * beam, my - ny * beam, m.own ? 0xFF101010 : 0xFF501010);
        float k = 0.75f;
        Draw.quad(g, p[0] + dx * len / 2 * k, p[1] + dy * len / 2 * k, mx + nx * beam * k, my + ny * beam * k, p[0] - dx * len / 2 * k, p[1] - dy * len / 2 * k,
                mx - nx * beam * k, my - ny * beam * k, struck ? 0xFFB0B0B0 : fill);
        if (m.t.getFloat("fire") > 0.05) Draw.disc(g, p[0], p[1], Math.max(1.5f, beam * 0.8f * m.t.getFloat("fire") + 1), 0xE0FF7020);
        if (struck) {                                                         // a white flag
            Draw.line(g, p[0], p[1], p[0], p[1] - 9, 1, 0xFF202020);
            Draw.rect(g, p[0], p[1] - 9, p[0] + 5, p[1] - 6, 0xFFFFFFFF);
        }
        if (m.t.getBoolean("flag")) Draw.rect(g, p[0] - 1, p[1] - beam - 4, p[0] + 3, p[1] - beam - 2, 0xFFFFD040);
        if (m.t.contains("boarding")) Draw.ring(g, p[0], p[1], len * 0.6f, len * 0.6f, 1, 0xFFFF4040);
        // her hull left, a thin bar under her
        float hull = m.t.getFloat("hull");
        Draw.rect(g, p[0] - 5, p[1] + beam + 3, p[0] + 5, p[1] + beam + 4.5f, 0xC0101010);
        Draw.rect(g, p[0] - 5, p[1] + beam + 3, p[0] - 5 + 10 * hull, p[1] + beam + 4.5f, hull > 0.5f ? 0xFF4CC24C : hull > 0.25f ? 0xFFE0A030 : 0xFFE04030);
    }

    /** blocks long on the map, by class */
    static float sizeOf(ShipClass c) {
        return switch (c) {
            case MAN_OF_WAR, IRONCLAD -> 9;
            case FRIGATE, CLIPPER, STEAM_CLIPPER -> 7;
            case MONITOR -> 6;
        };
    }

    static ShipClass cls(CompoundTag t) {
        try { return ShipClass.valueOf(t.getString("k")); } catch (IllegalArgumentException e) { return null; }
    }

    /** a selected ship's arcs: each battery's wedge out to her shot's reach, bright when loaded */
    private static void arcs(GuiGraphics g, ArmyMapUi.View v, Mark m) {
        ShipClass c = cls(m.t);
        if (c == null) return;
        NavalTactics.Battery bat = NavalTactics.battery(c);
        NavalTactics.Ammo am = ammo(m.t);
        double reach = am.reach();
        ListTag rl = m.t.getList("reload", Tag.TAG_FLOAT);
        for (NavalTactics.Slot s : NavalTactics.Slot.values()) {
            if (bat.weight(s) <= 0) continue;
            float r = rl.size() > s.ordinal() ? rl.getFloat(s.ordinal()) : 0;
            int col = r <= 0.001f ? 0x5060FF60 : 0x30FFFFFF;
            double[][] spans = switch (s) {
                case PORT -> new double[][] {{-135, -45}};
                case STARBOARD -> new double[][] {{45, 135}};
                case BOW -> new double[][] {{-30, 30}};
                case STERN -> new double[][] {{150, 210}};
                case TURRET -> c == ShipClass.MONITOR ? new double[][] {{12, 348}} : new double[][] {{25, 160}, {-160, -25}};
            };
            double rr = s == NavalTactics.Slot.BOW || s == NavalTactics.Slot.STERN ? reach * 0.9 : reach;
            for (double[] sp : spans) wedge(g, v, m.x, m.z, m.h, sp[0], sp[1], rr, col);
        }
    }

    private static void wedge(GuiGraphics g, ArmyMapUi.View v, double x, double z, double h, double a0, double a1, double r, int col) {
        float[] c = v.screen(x, z);
        if (c == null) return;
        int n = Math.max(3, (int) ((a1 - a0) / 12));
        float[] prev = null;
        for (int i = 0; i <= n; i++) {
            double a = Math.toRadians(h + a0 + (a1 - a0) * i / n);
            float[] p = v.screen(x + Math.cos(a) * r, z + Math.sin(a) * r);
            if (p == null) continue;
            if (prev != null) Draw.quad(g, c[0], c[1], prev[0], prev[1], p[0], p[1], c[0], c[1], col);
            prev = p;
        }
    }

    static NavalTactics.Ammo ammo(CompoundTag t) {
        try { return NavalTactics.Ammo.valueOf(t.getString("ammo")); } catch (IllegalArgumentException e) { return NavalTactics.Ammo.ROUND; }
    }

    /** the wind, top right under the layer tabs: an arrow blowing the way it blows, its force and quarter */
    private static void wind(GuiGraphics g, Font font, ArmyMapUi.View v, int width) {
        NavalWind.Wind w = null;
        for (Tag x : ClientArmy.navy) {
            CompoundTag f = (CompoundTag) x;
            if (f.contains("windFrom") && (f.getBoolean("own") || w == null)) w = new NavalWind.Wind(f.getFloat("windFrom"), f.getFloat("windStr"));
        }
        if (w == null) {
            double[] c = v.world(width / 2.0, Minecraft.getInstance().getWindow().getGuiScaledHeight() / 2.0);
            if (c == null || Minecraft.getInstance().level == null) return;
            w = NavalWind.at(c[0], c[1], Minecraft.getInstance().level.getDayTime());
        }
        // in the right-hand column, under the layer tabs (which sit below the screen's own panels there)
        int cx = width - ArmyMapUi.COLUMN_W - 4 + 16, cy = ArmyMapUi.listTop + 18 + 16, r = 11;
        g.fill(cx - 16, cy - 16, width - 4, cy + 16, 0xC0201810);
        g.renderOutline(cx - 16, cy - 16, width - 4 - (cx - 16), 32, dev.octocraft.client.Theme.EDGE);
        Draw.ring(g, cx, cy, r, r, 1, 0xFF8A6A3A);
        // the wind blows toward from + 180: the arrow on the map's own projection
        double to = Math.toRadians(w.from() + 180);
        float[] a = v.screen(0, 0), b = v.screen(Math.cos(to) * 100, Math.sin(to) * 100);
        float dx = 0, dy = 1;
        if (a != null && b != null) {
            float l = (float) Math.hypot(b[0] - a[0], b[1] - a[1]);
            if (l > 1e-3) { dx = (b[0] - a[0]) / l; dy = (b[1] - a[1]) / l; }
        }
        Draw.arrow(g, cx - dx * r, cy - dy * r, cx + dx * r, cy + dy * r, 1.5f + 2 * (float) w.strength(), 0xFFB0D8FF);
        g.drawString(font, "Wind", cx + 16, cy - 12, dev.octocraft.client.Theme.BRASS, false);
        g.drawString(font, "from " + w.compass(), cx + 16, cy - 2, dev.octocraft.client.Theme.KHAKI, false);
        String f = w.force();
        g.drawString(font, font.plainSubstrByWidth(f, width - 10 - (cx + 16)), cx + 16, cy + 8, 0xFF9A9080, false);
    }

    private static void tip(GuiGraphics g, Font font, Mark m, int mx, int my) {
        List<String> l = new ArrayList<>();
        ShipClass c = cls(m.t);
        l.add(m.t.getString("n") + " (" + (c == null ? "?" : c.title()) + ")" + (m.t.getBoolean("flag") ? " ⚑" : "") + (m.t.getBoolean("prize") ? " · prize" : ""));
        l.add(String.format("Hull %d%%  Sails %d%%", Math.round(m.t.getFloat("hull") * 100), Math.round(m.t.getFloat("sails") * 100)));
        if (m.own) {
            l.add(String.format("Crew %d%%  Morale %d%%  Shot: %s%s", Math.round(m.t.getFloat("crew") * 100), Math.round(m.t.getFloat("morale") * 100),
                    ammo(m.t).title, m.t.getBoolean("faw") ? "" : " (holding fire)"));
            l.add("Order: " + NavyMapUi.title(m.t.getString("order").equals("AUTO") ? "admiral's: " + m.t.getString("plan") : m.t.getString("order"))
                    + (m.t.getBoolean("steam") ? " · under steam" : " · under sail"));
        }
        if (m.t.getFloat("fire") > 0.05) l.add("On fire!");
        if (m.t.getBoolean("struck")) l.add(m.own ? "Has struck her colours" : "Struck: close with her to take her as a prize");
        dev.octocraft.client.ui.Tips.show(String.join("\n", l));           // the shared tooltip box, kept on the screen
    }

    // ------------------------------------------------------------------------------------------- the cards

    /** one card per selected ship (or each of yours in battle when none is): click to select */
    private static void cards(GuiGraphics g, Font font, int mx, int my, int width, int panelTop) {
        List<Mark> show = new ArrayList<>();
        for (Mark m : MARKS) if (m.own && !m.t.getBoolean("out") && (SHIPS.isEmpty() || SHIPS.contains(m.t.getString("id")))) show.add(m);
        if (show.isEmpty()) return;
        int cw = 78, ch = 46, n = Math.min(show.size(), Math.max(1, (width - 20) / (cw + 2)));
        int x0 = (width - n * (cw + 2)) / 2, y0 = panelTop - ch - 58;
        cardTop = y0;
        cardX0 = x0;
        cardX1 = x0 + n * (cw + 2);
        for (int i = 0; i < n; i++) {
            Mark m = show.get(i);
            int x = x0 + i * (cw + 2);
            boolean sel = SHIPS.contains(m.t.getString("id"));
            g.fill(x, y0, x + cw, y0 + ch, sel ? 0xE8403018 : 0xE0281E14);
            g.renderOutline(x, y0, cw, ch, sel ? 0xFFFFE060 : 0xFF6B5A3A);
            g.fill(x + 1, y0 + 1, x + 4, y0 + ch - 1, 0xFF000000 | m.nation);
            ShipClass c = cls(m.t);
            g.drawString(font, font.plainSubstrByWidth(m.t.getString("n"), cw - 8), x + 6, y0 + 2, m.t.getBoolean("struck") ? 0xFFA0A0A0 : 0xFFFFFFFF, false);
            String sub = (c == null ? "" : c.title()) + (m.t.getBoolean("flag") ? " ⚑" : "");
            g.pose().pushPose();
            g.pose().scale(0.75f, 0.75f, 1);
            g.drawString(font, font.plainSubstrByWidth(sub, (int) ((cw - 8) / 0.75f)), (int) ((x + 6) / 0.75f), (int) ((y0 + 11) / 0.75f), 0xFFB0A890, false);
            g.pose().popPose();
            bar(g, x + 6, y0 + 19, cw - 24, m.t.getFloat("hull"), 0xFF4CC24C);
            bar(g, x + 6, y0 + 23, cw - 24, m.t.getFloat("sails"), 0xFFE8E4D8);
            bar(g, x + 6, y0 + 27, cw - 24, m.t.getFloat("crew"), 0xFF60A0FF);
            bar(g, x + 6, y0 + 31, cw - 24, m.t.getFloat("morale"), 0xFFE0C040);
            // shot and fire orders, at the right
            NavalTactics.Ammo a = ammo(m.t);
            g.drawString(font, String.valueOf(a.key), x + cw - 14, y0 + 18, m.t.getBoolean("faw") ? 0xFFFFE060 : 0xFF808080, false);
            if (m.t.getFloat("fire") > 0.05) Draw.disc(g, x + cw - 10, y0 + 31, 2.5f, 0xFFFF7020);
            if (m.t.getFloat("leaks") > 0.1f) Draw.disc(g, x + cw - 5, y0 + 31, 2f, 0xFF4080FF);
            // reload pips: port, starboard, bow, stern, turret (green: loaded)
            ListTag rl = m.t.getList("reload", Tag.TAG_FLOAT), gn = m.t.getList("guns", Tag.TAG_FLOAT);
            NavalTactics.Battery bat = c == null ? null : NavalTactics.battery(c);
            int px = x + 6;
            String[] lab = {"P", "S", "B", "A", "T"};
            for (NavalTactics.Slot s : NavalTactics.Slot.values()) {
                if (bat == null || bat.weight(s) <= 0) continue;
                int i2 = s.ordinal();
                float r = rl.size() > i2 ? rl.getFloat(i2) : 0, gun = gn.size() > i2 ? gn.getFloat(i2) : 1;
                g.fill(px, y0 + 36, px + 12, y0 + 43, 0xFF202020);
                g.fill(px, y0 + 36, px + Math.round(12 * (1 - r)), y0 + 43, gun < 0.05f ? 0xFF602020 : r <= 0.001f ? 0xFF40C040 : 0xFF707060);
                g.pose().pushPose();
                g.pose().scale(0.6f, 0.6f, 1);
                g.drawString(font, lab[i2], (int) ((px + 4) / 0.6f), (int) ((y0 + 37) / 0.6f), 0xFFFFFFFF, false);
                g.pose().popPose();
                px += 14;
            }
            if (m.t.getBoolean("struck")) g.drawString(font, "struck", x + cw - 34, y0 + 37, 0xFFFF8080, false);
            CARDS.add(new Object[] {x, y0, cw, ch, m.t.getString("id")});
            if (mx >= x && mx < x + cw && my >= y0 && my < y0 + ch)
                dev.octocraft.client.ui.Tips.show(String.format("%s\nHull %d%%, sails %d%%, crew %d%%, morale %d%%\nShot: %s%s. Order: %s",
                        m.t.getString("n"), Math.round(m.t.getFloat("hull") * 100), Math.round(m.t.getFloat("sails") * 100), Math.round(m.t.getFloat("crew") * 100),
                        Math.round(m.t.getFloat("morale") * 100), a.title, m.t.getBoolean("faw") ? "" : " (holding fire)", NavyMapUi.title(m.t.getString("order"))));
        }
        if (show.size() > n) g.drawString(font, "+" + (show.size() - n), x0 + n * (cw + 2) + 2, y0 + 2, dev.octocraft.client.Theme.KHAKI, true);
    }

    private static void bar(GuiGraphics g, int x, int y, int w, float v, int col) {
        g.fill(x, y, x + w, y + 3, 0xFF181818);
        g.fill(x, y, x + Math.round(w * Math.max(0, Math.min(1, v))), y + 3, col);
    }

    /** the battle orders, in the panel's place of the fleet missions */
    public static int buttons(Consumer<Object> add, int x0, int y, int pw) {
        if (SHIPS.isEmpty()) return y;
        List<Mark> sel = selected();
        Mark first = sel.isEmpty() ? null : sel.getFirst();
        String[][] row1 = {
                {"AMMO|ROUND", "Round", "Round shot. Smashes hulls; the only shot that pierces armour"},
                {"AMMO|CHAIN", "Chain", "Chain shot. Shreds sails and rigging (slows a sailing ship), short range"},
                {"AMMO|GRAPE", "Grape", "Grape and canister. Cuts down the crew, close range; ready the boarders"},
                {"AMMO|SHELL", "Shell", "Explosive shell. Wrecks and fires wooden ships, bursts on iron"},
                {"FIRE", first != null && !first.t.getBoolean("faw") ? "Hold fire" : "Fire at will", "Fire at will, or hold fire until you say"},
                {"LINE_AHEAD", "Line ahead", "The others fall in astern of the first ship selected"},
                {"LINE_ABREAST", "Abreast", "The others form abreast of the first ship selected"},
                {"SCREEN", "Screen", "The others spread ahead of the first ship selected, between her and the enemy"},
        };
        String[][] row2 = {
                {"HOLD", "Hold", "Heave to where she is"},
                {"@CLOSE", "Close", "Close with an enemy ship (click her) and fight her broadside to broadside"},
                {"@KEEP", "Keep off", "Keep a long range from an enemy ship (click her), broadside on"},
                {"@BOARD", "Board", "Lay her alongside an enemy ship (click her) and board; struck ships are taken without a fight"},
                {"@FOLLOW", "Follow", "Keep station astern of one of your ships (click her)"},
                {"FLEE", "Run", "Break off and run from the enemy"},
                {"PROP", first == null ? "Sail" : first.t.getString("prop").equals("SAIL") ? "Sail only" : first.t.getString("prop").equals("STEAM") ? "Steam only" : "Sail+steam",
                        "Sail and steam (the faster), sail only (saves coal; no way into the wind), or steam only (ignores the wind, burns coal)"},
                {"SPEED", first != null && first.t.getFloat("thr") < 0.99f ? "Half ahead" : "Full ahead", "Full ahead burns coal faster; half ahead saves it"},
                {"AUTO", "Admiral", "Hand her back to her admiral (or, without one, her captain) to fight"},
                {"SCUTTLE", "Scuttle", "Scuttle her (burn her rather than let her be taken; a prize you can't keep)"},
        };
        int bw = (pw - 12) / row2.length - 2, bx = x0 + 6;
        for (String[] b : row1) {
            boolean on = first != null && b[0].startsWith("AMMO|") && first.t.getString("ammo").equals(b[0].substring(5));
            ArmyMapUi.button(add, bx, y, bw, 14, b[1], keyOf(b[0]) + ": " + b[2], () -> act(b[0]), on);
            bx += bw + 2;
        }
        bx = x0 + 6;
        y += 16;
        for (String[] b : row2) {
            boolean on = b[0].startsWith("@") && b[0].substring(1).equals(pendingTarget);
            ArmyMapUi.button(add, bx, y, bw, 14, b[1], keyOf(b[0]) + ": " + b[2], () -> act(b[0]), on);
            bx += bw + 2;
        }
        return y + 16;
    }

    private static List<Mark> selected() {
        List<Mark> l = new ArrayList<>();
        for (String id : SHIPS) { Mark m = mark(id); if (m != null) l.add(m); }
        return l;
    }

    /** an order to the selection; "@KIND": waits for a ship to be clicked */
    static void act(String what) {
        if (SHIPS.isEmpty()) return;
        if (what.startsWith("@")) { pendingTarget = what.substring(1); return; }
        List<Mark> sel = selected();
        Mark first = sel.isEmpty() ? null : sel.getFirst();
        String arg = switch (what) {
            case "FIRE" -> "FIRE|" + (first != null && first.t.getBoolean("faw") ? "off" : "on");
            case "PROP" -> "PROP|" + (first == null ? "AUTO" : switch (first.t.getString("prop")) { case "AUTO" -> "SAIL"; case "SAIL" -> "STEAM"; default -> "AUTO"; });
            case "SPEED" -> "SPEED|" + (first != null && first.t.getFloat("thr") >= 0.99f ? "half" : "full");
            default -> what;
        };
        send(arg, List.of());
    }

    private static void send(String arg, List<Double> pts) {
        ClientArmy.sendIds(OP + Fleets.Op.BATTLE.ordinal(), new ArrayList<>(SHIPS), pts, arg, false);
    }

    // ------------------------------------------------------------------------------------------- input

    private static Mark at(ArmyMapUi.View v, double mx, double my) {
        Mark best = null;
        double bd = Double.MAX_VALUE;
        for (Mark m : MARKS) {
            float[] p = v.screen(m.x, m.z);
            if (p == null) continue;
            double d = Math.hypot(mx - p[0], my - p[1]), r = Math.max(7, sizeOf(cls(m.t) == null ? ShipClass.MAN_OF_WAR : cls(m.t)) * ppb(v, m.x, m.z) * 0.6);
            if (d < r && d < bd) { bd = d; best = m; }
        }
        return best;
    }

    /** true if the click was the battle's */
    public static boolean mouseClicked(ArmyMapUi.View v, double mx, double my, int button) {
        if (MARKS.isEmpty()) return false;
        // the cards
        if (my >= cardTop && mx >= cardX0 && mx < cardX1) {
            for (Object[] c : CARDS) {
                int x = (int) c[0], y = (int) c[1], w = (int) c[2], h = (int) c[3];
                if (mx >= x && mx < x + w && my >= y && my < y + h && button == 0) {
                    String id = (String) c[4];
                    if (Screen.hasControlDown() || Screen.hasShiftDown()) { if (!SHIPS.remove(id)) SHIPS.add(id); }
                    else { SHIPS.clear(); SHIPS.add(id); }
                    return true;
                }
            }
            if (my < cardTop + 46) return true;
        }
        Mark hit = at(v, mx, my);
        if (button == 1) {
            if (pendingTarget != null) { pendingTarget = null; return true; }
            if (SHIPS.isEmpty()) return false;
            double[] w = v.world(mx, my);
            if (w == null) return false;
            rightX = rightX1 = mx;
            rightY = rightY1 = my;
            return true;
        }
        if (button != 0) return false;
        if (pendingTarget != null) {
            if (hit != null) send(pendingTarget + "|" + hit.t.getString("id"), List.of());
            pendingTarget = null;
            return true;
        }
        if (hit != null && hit.own && !hit.t.getBoolean("struck")) {
            String id = hit.t.getString("id");
            if (Screen.hasControlDown() || Screen.hasShiftDown()) { if (!SHIPS.remove(id)) SHIPS.add(id); }
            else { SHIPS.clear(); SHIPS.add(id); }
            NavyMapUi.SELECTED.clear();
            return true;
        }
        if (!SHIPS.isEmpty() && !Screen.hasControlDown() && !Screen.hasShiftDown()) {
            SHIPS.clear();
            return hit == null;
        }
        return false;
    }

    public static boolean mouseDragged(double mx, double my, int button) {
        if (button != 1 || Double.isNaN(rightX)) return false;
        rightX1 = mx;
        rightY1 = my;
        return true;
    }

    public static boolean mouseReleased(ArmyMapUi.View v, double mx, double my, int button) {
        if (button != 1 || Double.isNaN(rightX)) return false;
        double x0 = rightX, y0 = rightY;
        rightX = Double.NaN;
        double[] a = v.world(x0, y0);
        if (a == null) return true;
        if (Math.hypot(mx - x0, my - y0) > 6) {
            double[] b = v.world(mx, my);
            double h = b == null ? Double.NaN : Math.toDegrees(Math.atan2(b[1] - a[1], b[0] - a[0]));
            send("MOVE|" + (Double.isNaN(h) ? "NaN" : String.format(java.util.Locale.ROOT, "%.1f", h)), List.of(a[0], a[1]));
            return true;
        }
        Mark hit = at(v, x0, y0);
        if (hit != null && !hit.own) send("ATTACK|" + hit.t.getString("id"), List.of());
        else if (hit != null && !SHIPS.contains(hit.t.getString("id"))) send("FOLLOW|" + hit.t.getString("id"), List.of());
        else send("MOVE", List.of(a[0], a[1]));
        return true;
    }

    /** each battle order's key ({@link MapKeys}, rebindable) */
    private static final Object[][] KEYS = {
            {MapKeys.ROUND, "AMMO|ROUND"}, {MapKeys.CHAIN, "AMMO|CHAIN"}, {MapKeys.GRAPE, "AMMO|GRAPE"}, {MapKeys.SHELL, "AMMO|SHELL"},
            {MapKeys.SHIP_FIRE, "FIRE"}, {MapKeys.LINE_AHEAD, "LINE_AHEAD"}, {MapKeys.LINE_ABREAST, "LINE_ABREAST"}, {MapKeys.SCREEN, "SCREEN"},
            {MapKeys.HEAVE_TO, "HOLD"}, {MapKeys.CLOSE, "@CLOSE"}, {MapKeys.KEEP_OFF, "@KEEP"}, {MapKeys.BOARD, "@BOARD"},
            {MapKeys.FOLLOW, "@FOLLOW"}, {MapKeys.FLEE, "FLEE"}, {MapKeys.PROPULSION, "PROP"}, {MapKeys.SPEED, "SPEED"},
            {MapKeys.ADMIRAL, "AUTO"}, {MapKeys.SCUTTLE, "SCUTTLE"}};

    /** the key bound to a battle order, for its button's tip */
    static String keyOf(String what) {
        for (Object[] k : KEYS) if (k[1].equals(what)) return MapKeys.name((net.minecraft.client.KeyMapping) k[0]);
        return "";
    }

    public static boolean keyPressed(int key, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE && pendingTarget != null) { pendingTarget = null; return true; }
        boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
        if (key == GLFW.GLFW_KEY_A && ctrl && !MARKS.isEmpty()) {
            for (Mark m : MARKS) if (m.own && !m.t.getBoolean("struck") && !m.t.getBoolean("out")) SHIPS.add(m.t.getString("id"));
            return !SHIPS.isEmpty();
        }
        if (SHIPS.isEmpty() || ctrl) return false;
        String what = null;
        for (Object[] k : KEYS) if (MapKeys.is((net.minecraft.client.KeyMapping) k[0], key)) { what = (String) k[1]; break; }
        if (what == null) return false;
        act(what);
        return true;
    }

    public static boolean busy() { return pendingTarget != null || !Double.isNaN(rightX); }
}
