package dev.octocraft.client.army;

import dev.octocraft.client.ClientState;
import dev.octocraft.client.MapOverlayRenderer;
import dev.octocraft.client.army.ClientArmy.Unit;
import dev.octocraft.war.Command;
import dev.octocraft.war.Doctrine;
import dev.octocraft.war.Order;
import dev.octocraft.world.Nation;
import dev.octocraft.world.Relation;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The commander's layer over a map (the strategic view or the world map): NATO counters for every division in
 * sight, battles, the selected divisions' orders drawn as routes and arrows, box and click selection, control
 * groups, and the order panel (orders, formation, stance, tactics, rules of engagement, army group). The air
 * and naval layers plug in beside it (tabs at the top right).
 *
 * <p>Mouse: left click a counter to select it (shift adds), drag a box to select several; right click the ground
 * to move there (ctrl: attack, alt: fall back, shift: add to the route), right click an enemy to attack it.
 * Keys with divisions selected: H hold, V move, T attack, F fall back, L defend line, P patrol, R redeploy,
 * G fire mission, X stop; ctrl+1-9 makes a control group, shift+1-9 selects it.
 */
public final class ArmyMapUi {
    /** what the map projects through */
    public interface View {
        @Nullable float[] screen(double x, double z);

        @Nullable double[] world(double mx, double my);

        /** counter size */
        float scale();

        /** box-select on a plain left drag (the world map pans with that, so it needs ctrl) */
        boolean plainDragSelects();

        /** where the counter of a division at (x, z) is drawn (the battle view floats it over the men) */
        @Nullable default float[] unit(double x, double z) { return screen(x, z); }

        /** the battle view: looking across the field, not down on a map */
        default boolean inTheField() { return false; }

        /** the general whose rider is under the cursor (battle view) */
        @Nullable default UUID generalAt(double mx, double my) { return null; }

        /** the division whose soldier is under the cursor (battle view) */
        @Nullable default UUID soldierAt(double mx, double my) { return null; }
    }

    public enum Layer { ARMY, NAVY, AIR }

    /** the air layer is there once the nation has an air service, or squadrons */
    private static boolean air() {
        Nation n = ClientState.myNation();
        return !ClientArmy.air.isEmpty() || n != null && ClientState.snapshot.techOn && dev.octocraft.world.tech.TechService.allowed(ClientState.snapshot, n, dev.octocraft.war.air.AirWar.TECH);
    }

    public static Layer layer = Layer.ARMY;
    /** the open tab was clicked again: the layer's counters, list and panels are off the map until a tab is clicked (or something is selected) */
    public static boolean hidden;
    /** closed with its x: the division list, the navy's and the air service's panel (the tab, or picking something, opens them again) */
    public static boolean listClosed, panelClosed;

    /** the x on the right edge of a panel at the bottom */
    static void closeButton(Consumer<Object> add, int x, int y, String tip, Runnable act) { button(add, x + 1, y, 15, 14, "×", tip, act, false); }

    /** put away by its x: what was selected is let go, and the panel goes with it */
    static void closePanel() {
        NavyMapUi.cancel();
        AirMapUi.cancel();
        pending = null;
        pendingOp = null;
        pendingGunMark = false;
        pendingPts.clear();
        tool = Tool.NONE;
        clickOff();
        panelClosed = true;
    }

    /** a click on bare map: the selection and its panels go. True if there was anything to put away */
    public static boolean clickOff() {
        if (busy()) return false;
        boolean any = BarracksUi.detail != null;
        BarracksUi.detail = null;
        if (layer != Layer.ARMY && !panelClosed) any = panelClosed = true;         // (the navy's panel stands there with nothing selected too)
        switch (layer) {
            case ARMY -> {
                any |= !ClientArmy.SELECTED.isEmpty() || ClientArmy.selectedGeneral() != null;
                ClientArmy.SELECTED.clear();
                ClientArmy.general = null;
                SquadView.PICKED.clear();
            }
            case NAVY -> {
                any |= !NavyMapUi.SELECTED.isEmpty() || !NavyBattleUi.SHIPS.isEmpty();
                NavyMapUi.SELECTED.clear();
                NavyBattleUi.SHIPS.clear();
            }
            case AIR -> { any |= !AirMapUi.SELECTED.isEmpty(); AirMapUi.SELECTED.clear(); }
        }
        return any;
    }

    /** an order waiting for its place on the map */
    private static Order.Type pending;
    /** waiting for a click on the line to put the selected divisions on */
    private static boolean pendingGunMark;
    private static final List<double[]> pendingPts = new ArrayList<>();
    private static double boxX = Double.NaN, boxY, boxX1, boxY1, rightX = Double.NaN, rightY;
    private static int fireRounds = 20, fireSpread = 25;

    /** a hand-drawn button; {@code menu}: what a right click on it opens (at the mouse), or null */
    private record Btn(int x, int y, int w, int h, String label, String tip, Runnable act, boolean on, @Nullable Consumer<double[]> menu) {
        Btn(int x, int y, int w, int h, String label, String tip, Runnable act, boolean on) { this(x, y, w, h, label, tip, act, on, null); }
    }

    private static final List<Btn> BUTTONS = new ArrayList<>();
    /** invisible click regions (the unit cards) */
    private record Region(int x, int y, int w, int h, Runnable act, @Nullable Consumer<double[]> menu) {}
    private static final List<Region> REGIONS = new ArrayList<>();
    /** the height of the map screens' top row of buttons */
    private static final int TOP_BAR = 26;
    private static int panelTop = Integer.MAX_VALUE, panelX0, panelX1;

    // ---- tactical command (TacticsUi): the face and front tools, a right-drag, a dragged waypoint, the last right click
    private enum Tool { NONE, FACE, FRONT, LINE }
    private static Tool tool = Tool.NONE;
    private static boolean rightDrag;
    private static double rightX1, rightY1;
    @Nullable private static TacticsUi.Marker dragMarker;
    private static double markerX, markerY;
    private static long lastRightAt;
    private static double lastRightX, lastRightY;
    /** the enemy clicked for an attack or charge (followed; the order is done when it breaks) */
    @Nullable private static UUID pendingTarget;

    static void btn(int x, int y, int w, int h, String label, String tip, Runnable act, boolean on) {
        BUTTONS.add(new Btn(x, y, w, h, label, tip, act, on));
    }

    static void region(int x, int y, int w, int h, Runnable act, @Nullable Consumer<double[]> menu) {
        REGIONS.add(new Region(x, y, w, h, act, menu));
    }

    static void pendingFace() { tool = Tool.FACE; pending = null; pendingPts.clear(); }

    static boolean facing() { return tool == Tool.FACE; }

    static void pendingFront() { tool = Tool.FRONT; pending = null; pendingPts.clear(); }

    static boolean fronting() { return tool == Tool.FRONT; }

    static void pendingCharge() { tool = Tool.NONE; pending = Order.Type.CHARGE; pendingGunMark = false; pendingPts.clear(); }

    static boolean charging() { return pending == Order.Type.CHARGE; }
    /** where the division list starts (below the screen's own right-hand panel) */
    public static int listTop = 50;

    private static final int BG = dev.octocraft.client.Theme.PANEL_DEEP, EDGE = dev.octocraft.client.Theme.EDGE, GOLD = dev.octocraft.client.Theme.BRASS,
            TEXT = dev.octocraft.client.Theme.KHAKI, DIM = dev.octocraft.client.Theme.DIM;

    private ArmyMapUi() {}

    // ------------------------------------------------------------------------------------------------ drawing

    public static void render(GuiGraphics g, View v, int mouseX, int mouseY, int width, int height) {
        g.flush();
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);                  // over the screen's own panels and widgets
        try {
            if (!v.inTheField()) g.enableScissor(0, TOP_BAR, width, height);   // counters and names stay clear of the screen's top buttons
            draw(g, v, mouseX, mouseY, width, height);
        } finally {
            g.flush();
            if (!v.inTheField()) g.disableScissor();
            g.pose().popPose();
        }
    }

    private static void draw(GuiGraphics g, View v, int mouseX, int mouseY, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        BUTTONS.clear();
        REGIONS.clear();
        TacticsUi.MARKERS.clear();
        panelTop = Integer.MAX_VALUE;
        listX0 = Integer.MAX_VALUE;
        MOUSE[0] = mouseX;
        MOUSE[1] = mouseY;
        if (v.inTheField() || !ClientArmy.SELECTED.isEmpty() || !NavyMapUi.SELECTED.isEmpty() || !AirMapUi.SELECTED.isEmpty()) hidden = false;
        layerTabs(g, font, width);
        if (hidden) {
            BarracksUi.render(g, font, v, mouseX, mouseY, width, height);
            hits(g, font, mouseX, mouseY);
            return;
        }
        switch (layer) {
            case NAVY -> { RegionTools.render(g, font, v, mouseX, mouseY, List.of(dev.octocraft.war.Region.Kind.SEA)); NavyMapUi.render(g, v, mouseX, mouseY, width, height, o -> BUTTONS.add((Btn) o)); hits(g, font, mouseX, mouseY); return; }
            case AIR -> {
                RegionTools.render(g, font, v, mouseX, mouseY, List.of(dev.octocraft.war.Region.Kind.AIR));
                AirMapUi.render(g, v, mouseX, mouseY, width, height, o -> BUTTONS.add((Btn) o));
                hits(g, font, mouseX, mouseY);
                return;
            }
            default -> { }
        }
        if (RegionTools.lines()) RegionTools.liveFront(g, v);
        RegionTools.render(g, font, v, mouseX, mouseY, List.of(dev.octocraft.war.Region.Kind.FRONT, dev.octocraft.war.Region.Kind.OBJECTIVE));
        WorldSnapshot s = ClientState.snapshot;
        Nation mine = ClientState.myNation();
        float t = ClientArmy.progress();
        float sc = v.scale();

        // the ring forts, ours and the enemy's, with the reach of their cupolas
        for (net.minecraft.nbt.Tag q : ClientArmy.forts) {
            var f = (net.minecraft.nbt.CompoundTag) q;
            float[] c = v.screen(f.getDouble("x"), f.getDouble("z")), e = v.screen(f.getDouble("x") + dev.octocraft.war.Forts.REACH, f.getDouble("z"));
            if (c == null || e == null) continue;
            boolean own = f.getBoolean("own"), dead = f.getDouble("ruin") >= 1;
            int col = own ? 0xFF60C0FF : 0xFFFF5040;
            float r = Math.abs(e[0] - c[0]);
            if (!dead && r < 4000) Draw.ring(g, c[0], c[1], r, r, 1, col & 0x80FFFFFF);
            Draw.disc(g, c[0], c[1], 5, 0xFF202428);
            Draw.ring(g, c[0], c[1], 5, 5, 1.5f, dead ? 0xFF808080 : col);
            Draw.disc(g, c[0] - 1.8f, c[1], 1.2f, dead ? 0xFF808080 : col);
            Draw.disc(g, c[0] + 1.8f, c[1], 1.2f, dead ? 0xFF808080 : col);
            dev.octocraft.client.ui.Tips.region(mouseX, mouseY, (int) c[0] - 6, (int) c[1] - 6, 12, 12,
                    (own ? "Our fort at " : "Enemy fort at ") + f.getString("town") + (dead ? ": silenced" : f.getDouble("ruin") > 0.02 ? ": " + Math.round(f.getDouble("ruin") * 100) + "% broken up" : "")
                            + (own ? "\nGarrison " + f.getInt("men") + " of 16 (it needs " + dev.octocraft.war.Forts.CREW + " to fire)" + (f.getBoolean("dry") ? "\nOut of artillery shells: send them to the town" : "") : "\nOnly heavy howitzers and siege howitzers can break it"));
        }

        // battles: a red line between the two sides, dashed for skirmishes
        for (Object[] b : ClientArmy.BATTLES) {
            Unit a = ClientArmy.UNITS.get((UUID) b[0]), d = ClientArmy.UNITS.get((UUID) b[1]);
            if (a == null || d == null) continue;
            float[] pa = v.screen(a.x(t), a.z(t)), pd = v.screen(d.x(t), d.z(t));
            if (pa == null || pd == null) continue;
            if ((Boolean) b[2]) Draw.dashed(g, pa[0], pa[1], pd[0], pd[1], 1.5f, 3, 0xC0E03020);
            else Draw.arrow(g, pa[0], pa[1], pa[0] + (pd[0] - pa[0]) * 0.8f, pa[1] + (pd[1] - pa[1]) * 0.8f, 2.2f, 0xE0E03020);
        }
        // the selected divisions' orders
        for (Unit u : ClientArmy.selectedUnits()) drawOrder(g, v, u, t);
        for (Unit u : ClientArmy.selectedUnits()) TacticsUi.queue(g, font, v, u, t);
        // a right-drag: the destination, the facing there and the frontage
        if (rightDrag && !Double.isNaN(rightX) && !v.inTheField()) {
            float dx = (float) (rightX1 - rightX), dy = (float) (rightY1 - rightY), l = (float) Math.max(1, Math.hypot(dx, dy));
            float px = -dy / l * l / 2, py = dx / l * l / 2;
            Draw.line(g, (float) rightX - px, (float) rightY - py, (float) rightX + px, (float) rightY + py, 2.5f, 0xC060E060);
            Draw.arrow(g, (float) rightX, (float) rightY, (float) rightX1, (float) rightY1, 2, 0xE0FFE060);
        }
        if (dragMarker != null) Draw.disc(g, (float) markerX, (float) markerY, 4, 0xC0FFE060);
        // pending multi-point order
        if (pending != null && !pendingPts.isEmpty()) {
            float[] prev = null;
            for (double[] p : pendingPts) {
                float[] q = v.screen(p[0], p[1]);
                if (q == null) continue;
                if (prev != null) Draw.line(g, prev[0], prev[1], q[0], q[1], 2, 0xC0FFE060);
                Draw.disc(g, q[0], q[1], 2.5f, 0xFFFFE060);
                prev = q;
            }
            if (prev != null) Draw.dashed(g, prev[0], prev[1], mouseX, mouseY, 1.2f, 3, 0x90FFE060);
        }
        // counters
        Unit hover = null;
        for (Unit u : ClientArmy.UNITS.values()) {
            float[] p = v.unit(u.x(t), u.z(t));
            if (p == null || p[0] < -40 || p[1] < -40 || p[0] > width + 40 || p[1] > height + 40) continue;
            Nation n = s.nations.get(u.nation);
            int frame = n == null ? 0xFFD23B2E : 0xFF000000 | MapOverlayRenderer.relationColour(s, mine, n);
            Draw.counter(g, p[0], p[1], sc, u.symbol, "XX", n == null ? 0x808080 : n.colour, frame, u.org, u.equipment,
                    ClientArmy.SELECTED.contains(u.id), ClientArmy.inBattle(u.id), u.status);
            TacticsUi.decorate(g, font, v, u, p, sc, t);
            if (sc >= 0.9f) {
                String label = u.name.length() > 18 ? u.name.substring(0, 17) + "…" : u.name;
                g.drawString(font, label, (int) (p[0] - font.width(label) / 2f), (int) (p[1] + 13 * sc + 3), 0xFFFFFFFF, true);
            }
            if (Math.abs(mouseX - p[0]) < 14 * sc && Math.abs(mouseY - p[1]) < 10 * sc) hover = u;
        }
        for (ClientArmy.Rider r : ClientArmy.GENERALS.values()) generalMark(g, font, v, r, t, mouseX, mouseY, s, mine);
        SquadView.render(g, font, v);
        BarracksUi.render(g, font, v, mouseX, mouseY, width, height);     // barracks badges, unit details, barracks list
        // box
        if (!Double.isNaN(boxX)) {
            Draw.rect(g, (float) Math.min(boxX, boxX1), (float) Math.min(boxY, boxY1), (float) Math.max(boxX, boxX1), (float) Math.max(boxY, boxY1), 0x30FFE060);
            g.renderOutline((int) Math.min(boxX, boxX1), (int) Math.min(boxY, boxY1), (int) Math.abs(boxX1 - boxX), (int) Math.abs(boxY1 - boxY), 0xFFFFE060);
        }
        g.flush();
        g.pose().translate(0, 0, 1);                    // shadowed text stands a little proud: the panels go over the counters' names
        panel(g, font, width, height);
        String rp = RegionTools.prompt();
        if (rp != null) {
            int w = font.width(rp) + 10;
            g.fill(width / 2 - w / 2, 46, width / 2 + w / 2, 60, BG);
            g.drawCenteredString(font, rp, width / 2, 49, GOLD);
        } else if (pending != null || pendingGunMark || pendingOp != null || tool != Tool.NONE) {
            String msg = tool == Tool.LINE ? "Click the front or objective line to put them on (Esc cancels)" : tool == Tool.FACE ? "Face: click the point to face (Esc cancels)"
                    : tool == Tool.FRONT ? (pendingPts.isEmpty() ? "Form front: click one end of the front (Esc cancels)" : "Form front: click the other end")
                    : pending == Order.Type.CHARGE ? "Charge: click the enemy to charge (shift: after the queued orders; Esc cancels)"
                    : pendingOp != null ? (pendingOp.equals("OFFENSIVE") ? "Offensive: click the objective (a town, an area or an enemy force; shift: add to his plan; Esc cancels)"
                    : pendingOp.equals("MARCH") ? "March: click where the army is to go (shift: add to his plan; Esc cancels)"
                    : "Defend: click the town or area to hold (shift: add to his plan; Esc cancels)")
                    : pendingGunMark ? "Click the target for the guns you crew (lay data shows in the sight)"
                    : pending == Order.Type.DEFEND_LINE || pending == Order.Type.PATROL
                    ? pending.title + ": click points along it, right click to finish (Esc cancels)"
                    : pending.title + ": click the place on the map (Esc cancels)";
            int w = font.width(msg) + 10;
            g.fill(width / 2 - w / 2, 46, width / 2 + w / 2, 60, BG);
            g.drawCenteredString(font, msg, width / 2, 49, GOLD);
        }
        pointed = hover != null;
        if (hover != null && panelTop > mouseY && !dev.octocraft.client.ui.UiOverlay.isOpen()) tooltip(g, font, hover, mouseX, mouseY, s, mine);
        hits(g, font, mouseX, mouseY);
    }

    /** a general in the field: a gold star on his nation's colour, his name when picked or under the mouse */
    private static void generalMark(GuiGraphics g, Font font, View v, ClientArmy.Rider r, float t, int mx, int my, WorldSnapshot s, @Nullable Nation mine) {
        float[] p = v.unit(r.x(t), r.z(t));
        if (p == null) return;
        Nation n = s.nations.get(r.nation);
        boolean on = r == ClientArmy.selectedGeneral(), over = Math.abs(mx - p[0]) < 8 && Math.abs(my - p[1]) < 8;
        if (on && r.held) {
            float[] f = v.screen(r.x(t), r.z(t));
            if (f != null) Draw.ring(g, f[0], f[1], 10, v.inTheField() ? 5 : 10, 1, 0xA0FFE060);
        }
        Draw.disc(g, p[0], p[1], on ? 8 : 7, on ? 0xFFFFE060 : 0xFF000000 | (n == null ? 0x808080 : MapOverlayRenderer.relationColour(s, mine, n)));
        Draw.disc(g, p[0], p[1], 5.6f, 0xFF000000 | (n == null ? 0x505050 : n.colour));
        g.drawString(font, "★", (int) (p[0] - font.width("★") / 2f), (int) (p[1] - 4), 0xFFFFD75E, true);
        if (on || over) g.drawString(font, r.name, (int) (p[0] - font.width(r.name) / 2f), (int) p[1] + 10, 0xFFFFE9B0, true);
        if (over && panelTop > my && !dev.octocraft.client.ui.UiOverlay.isOpen())
            dev.octocraft.client.ui.Tips.show(r.name + "\n" + (r.own ? (r.held ? "Standing where you sent him" : "Riding with his army")
                    + ". Men within " + Math.round(dev.octocraft.war.Drill.GENERAL_AURA) + " blocks of him stand firmer.\nClick: pick him, then right-click where he should ride. Right-click him: his menu"
                    : "Men near him stand firmer"));
    }

    @Nullable
    private static ClientArmy.Rider riderAt(View v, double mx, double my) {
        float t = ClientArmy.progress();
        for (ClientArmy.Rider r : ClientArmy.GENERALS.values()) {
            float[] p = v.unit(r.x(t), r.z(t));
            if (p != null && Math.hypot(mx - p[0], my - p[1]) < 8) return r;
        }
        UUID id = v.generalAt(mx, my);
        return id == null ? null : ClientArmy.GENERALS.get(id);
    }

    /** picks a general of yours: the divisions are let go, and the next right click sends him */
    static void pickGeneral(UUID id) {
        ClientArmy.SELECTED.clear();
        ClientArmy.general = id;
    }

    private static void riderMenu(ClientArmy.Rider r, double mx, double my) {
        boolean leader = ClientState.may(dev.octocraft.world.Council.Power.ARMY);
        dev.octocraft.client.ui.ContextMenu.titled(r.name)
                .item("Ride to…", "Pick him, then right-click the place", () -> pickGeneral(r.id))
                .item("Ride with the army", r.held && leader, r.held ? "Back behind the middle of his army, and follow it" : "He is with it already",
                        () -> sendGeneral(dev.octocraft.war.ArmyService.Op.RIDE, r.id.toString(), "ARMY"))
                .item("Select his army", "Every division under him", () -> {
                    ClientArmy.SELECTED.clear();
                    for (dev.octocraft.war.General o : ClientState.snapshot.generals) if (o.id.equals(r.id)) ClientArmy.SELECTED.addAll(o.army());
                })
                .item("Go to him", () -> focus.accept(new double[] {r.x, r.z}))
                .openAt(mx, my);
    }

    /** the right-hand column's width: the layer tabs, the division list */
    public static final int COLUMN_W = 150;

    /**
     * the layer tabs at the top of the right-hand column ({@link #listTop}, below the screen's own panels there):
     * Army and Navy, then (set apart: not a layer) the barracks list and the keys help
     */
    private static void layerTabs(GuiGraphics g, Font font, int width) {
        boolean air = air();
        if (!air && layer == Layer.AIR) layer = Layer.ARMY;
        int x = width - COLUMN_W - 4 - (air ? 32 : 0), y = listTop;
        for (Layer l : Layer.values()) {
            if (l == Layer.AIR && !air) continue;
            String label = switch (l) { case ARMY -> "Army"; case NAVY -> "Navy"; case AIR -> "Air"; };
            BUTTONS.add(new Btn(x, y, l == Layer.AIR ? 30 : 40, 14, label, l == Layer.AIR ? "Show and command your squadrons on the map" : "Show and command your " + label.toLowerCase() + " on the map; click again to put it away", () -> {
                pending = null;
                pendingPts.clear();
                boolean closed = l == Layer.ARMY ? listClosed : panelClosed;
                listClosed = panelClosed = false;
                if (layer == l && !hidden && !closed) {                              // the open tab again: off the map
                    clickOff();
                    hidden = true;
                } else hidden = false;
                layer = l;
            }, layer == l && !hidden));
            x += l == Layer.AIR ? 32 : 42;
        }
        x += 4;
        BUTTONS.add(new Btn(x, y, 48, 14, "Barracks", "The barracks list: each barracks, its beds and the divisions stationed in it"
                + " (drag a division onto another barracks to move it there)", () -> BarracksUi.listOpen = !BarracksUi.listOpen, BarracksUi.listOpen));
        x += 50;
        BUTTONS.add(new Btn(x, y, width - 4 - x, 14, "?", "The keys of this layer (" + MapKeys.name(MapKeys.HELP) + " or ?)",
                () -> MapKeys.helpOpen = !MapKeys.helpOpen, MapKeys.helpOpen));
    }

    /** the order's key, for its button's tip ("" for orders without one) */
    private static String orderKey(Order.Type t) {
        var k = switch (t) {
            case HOLD -> MapKeys.HOLD; case MOVE -> MapKeys.MOVE; case ATTACK -> MapKeys.ATTACK; case FALL_BACK -> MapKeys.FALL_BACK;
            case DEFEND_LINE -> MapKeys.DEFEND_LINE; case PATROL -> MapKeys.PATROL; case REDEPLOY -> MapKeys.REDEPLOY;
            case FIRE_MISSION -> MapKeys.FIRE_MISSION; default -> null;
        };
        return k == null ? "" : " (" + MapKeys.name(k) + ")";
    }

    private static void drawOrder(GuiGraphics g, View v, Unit u, float t) {
        if (u.own == null) return;
        Order o = Order.fromTag(u.own.getCompound("order"));
        float[] from = v.screen(u.x(t), u.z(t));
        if (from == null) return;
        int col = switch (o.type) {
            case ATTACK -> 0xE0E04030;
            case FALL_BACK -> 0xE0E0C020;
            case DEFEND_LINE, HOLD -> 0xE040A0F0;
            case FIRE_MISSION -> 0xE0FF8000;
            case REDEPLOY -> 0xE0A0A0A0;
            default -> 0xE060E060;
        };
        float[] prev = from;
        List<Order> chain = new ArrayList<>();
        chain.add(o);
        chain.addAll(o.then);
        for (Order step : chain) {
            for (int i = step == o ? o.at : 0; i < step.points.size(); i++) {
                double[] p = step.points.get(i);
                float[] q = v.screen(p[0], p[1]);
                if (q == null) continue;
                if (step.type == Order.Type.FIRE_MISSION) {
                    Draw.dashed(g, prev[0], prev[1], q[0], q[1], 1.5f, 4, col);
                    float r = (float) Math.max(4, step.spread * v.scale() / 4);
                    Draw.ring(g, q[0], q[1], r, r, 1.5f, col);
                    Draw.line(g, q[0] - r, q[1], q[0] + r, q[1], 1, col);
                    Draw.line(g, q[0], q[1] - r, q[0], q[1] + r, 1, col);
                } else if (i == step.points.size() - 1) Draw.arrow(g, prev[0], prev[1], q[0], q[1], step.type == Order.Type.ATTACK ? 3 : 2, col);
                else Draw.line(g, prev[0], prev[1], q[0], q[1], 2, col);
                prev = q;
            }
        }
        // its fire range
        float range = u.own.getFloat("range");
        if (range > 0 && !v.inTheField()) {
            float[] e = v.screen(u.x(t) + range, u.z(t)), n = v.screen(u.x(t), u.z(t) + range);
            if (e != null && n != null) Draw.ring(g, from[0], from[1], Math.abs(e[0] - from[0]), Math.abs(n[1] - from[1]), 1, 0x50FF8000);
        }
    }

    /** a division is under the cursor: its tip is shown, so the town and freight under it keep theirs back */
    public static boolean pointed;

    private static void tooltip(GuiGraphics g, Font font, Unit u, int mx, int my, WorldSnapshot s, Nation mine) {
        Nation n = s.nations.get(u.nation);
        List<String> lines = new ArrayList<>();
        lines.add(u.name + (n == null ? "" : "  (" + n.name + ")"));
        lines.add(u.men + " men   organisation " + Math.round(u.org * 100) + "%   equipment " + Math.round(u.equipment * 100) + "%");
        lines.add(pretty(u.status));
        if (u.own != null) {
            Order o = Order.fromTag(u.own.getCompound("order"));
            lines.add("Order: " + o.type.title + (o.then.isEmpty() ? "" : " (+" + o.then.size() + " queued)"));
            lines.add("Dug in " + Math.round(u.own.getFloat("entrench") * 100) + "%");
            if (u.own.contains("trench")) lines.add("In a " + u.own.getString("trench"));
            if (u.own.getBoolean("digging")) lines.add("Digging a trench line");
            lines.add(supplies(u));
            if (u.own.contains("arming")) lines.add("Arms: " + u.own.getString("arming"));
            if (u.own.contains("general")) lines.add("Commanded by " + u.own.getString("general"));
            dev.octocraft.war.General cmd = commander(u.id);
            if (cmd != null && !cmd.id.equals(generalOf(u.id))) lines.add("In the army of " + cmd.title());
        }
        if (ClientArmy.SELECTED.contains(u.id) && panelTop > 0 && ClientArmy.selectedUnits().size() == 1) {       // the panel below says the rest
            lines.subList(1, lines.size()).clear();
            lines.add(u.men + " men   " + pretty(u.status));
        } else TacticsUi.tooltip(lines, u);
        dev.octocraft.client.ui.Tips.show(String.join("\n", lines));       // the shared tooltip box, kept on the screen
    }

    private static String pretty(String status) {
        return switch (status) {
            case "IDLE" -> "Waiting for orders";
            case "MOVING" -> "On the march";
            case "ATTACKING" -> "Attacking";
            case "DEFENDING" -> "Defending";
            case "RETREATING" -> "Falling back";
            case "ROUTED" -> "Routed";
            case "DUG_IN" -> "Dug in";
            case "FIRING" -> "Firing";
            case "TRAINING" -> "Training";
            default -> status;
        };
    }

    // ------------------------------------------------------------------------------------------------ the order panel

    private static void panel(GuiGraphics g, Font font, int width, int height) {
        List<Unit> sel = ClientArmy.selectedUnits();
        // the division list down the right: every own division, by army group
        list(g, font, width, height);
        if (sel.isEmpty()) {
            if (RegionTools.lines()) {
                BUTTONS.add(new Btn(width - 160, height - 70, 48, 14, "Front", "Draw a line to hold: divisions you put on it share it out and dig in along it."
                        + " Draw it with the enemy on your left as you go (the teeth point at them)", () -> RegionTools.start(dev.octocraft.war.Region.Kind.FRONT),
                        RegionTools.drawing == dev.octocraft.war.Region.Kind.FRONT));
                BUTTONS.add(new Btn(width - 110, height - 70, 48, 14, "Objective", "Draw a line to take: divisions you put on it attack to their stretch of it, then dig in there",
                        () -> RegionTools.start(dev.octocraft.war.Region.Kind.OBJECTIVE), RegionTools.drawing == dev.octocraft.war.Region.Kind.OBJECTIVE));
                BUTTONS.add(new Btn(width - 60, height - 70, 50, 14, "As it is", "The front as it stands (orange): where your divisions and the enemy's you can see meet. Click to show or hide it",
                        () -> RegionTools.showFront = !RegionTools.showFront, RegionTools.showFront));
            }
            if (ClientState.myNation() != null)
                BUTTONS.add(new Btn(width - 160, height - 34, 150, 14, "Mark gun target", "Pick a target for guns and mortars you crew yourself:"
                        + " the sight shows its bearing, range and the elevation to lay", () -> { pendingGunMark = true; pending = null; }, pendingGunMark));
            double[] mark = dev.octocraft.client.rail.TankControls.gunTarget;
            if (ClientState.myNation() != null && mark != null) {
                BUTTONS.add(new Btn(width - 160, height - 52, 150, 14, "Crews: fire 6 rounds", "Your unmanned mortars and field guns in range of the marked target"
                        + " fire 6 rounds each at it (shift: 20); their crews lay the guns themselves", () ->
                        ClientArmy.sendIds(300, List.of(), List.of(mark[0], mark[1]), Screen.hasShiftDown() ? "20" : "6", false), false));
            }
            return;
        }
        int pw = Math.min(560, width - 44), x0 = (width - pw) / 2, y0 = height - (moreRows ? 136 : 100);
        closeButton(b -> BUTTONS.add((Btn) b), x0 + pw, y0, "Close: let go of the selection (or click the bare map)", ArmyMapUi::closePanel);
        panelTop = y0;
        panelX0 = x0;
        panelX1 = x0 + pw;
        g.fill(x0, y0, x0 + pw, height - 18, BG);
        g.renderOutline(x0, y0, pw, height - 18 - y0, EDGE);
        Unit first = sel.getFirst();
        int men = 0;
        float org = 0, eq = 0;
        for (Unit u : sel) { men += u.men; org += u.org; eq += u.equipment; }
        String head = sel.size() == 1 ? first.name + " — " + pretty(first.status) + (first.own.contains("grade") ? " — " + first.own.getString("grade") : "")
                : sel.size() + " divisions, " + men + " men";
        int right = sel.size() == 1 ? 122 : 0;
        boolean onLine = sel.stream().anyMatch(u -> u.own.hasUUID("front"));
        if (onLine || RegionTools.lines()) {
            BUTTONS.add(onLine ? new Btn(x0 + pw - right - 60, y0 + 6, 54, 14, "Off line", "Take them off their line: they hold where they are, under your direct orders",
                    () -> RegionTools.release(sel.stream().map(u -> u.id.toString()).toList()), false)
                    : new Btn(x0 + pw - right - 60, y0 + 6, 54, 14, "To line", "Put them on a front or objective line you click: they share it out and take their orders from it",
                    () -> { tool = Tool.LINE; pending = null; pendingPts.clear(); }, tool == Tool.LINE));
            right += 62;
        }
        var own = ClientState.myNation();
        if (own != null && ClientState.snapshot.trenches.stream().anyMatch(t -> t.nation.equals(own.id) && !t.done())) {
            boolean at = sel.stream().anyMatch(u -> u.own.getBoolean("digging"));
            BUTTONS.add(new Btn(x0 + pw - right - 42, y0 + 6, 36, 14, "Dig", "Send them to dig the nearest unfinished trench line: they work along it and stay in it", () -> ClientArmy.send(Command.Op.DIG.ordinal(), sel, List.of(), "", false), at));
            right += 44;
        }
        int headW = pw - 12 - right;                   // clear of the Details and Rejoin buttons
        g.drawString(font, MapKeys.ellipsis(font, head, headW), x0 + 6, y0 + 5, GOLD);
        if (font.width(head) > headW) dev.octocraft.client.ui.Tips.region(MOUSE[0], MOUSE[1], x0 + 6, y0 + 4, headW, 10, head);
        int horses = 0;
        for (Unit u : sel) horses += u.own == null ? 0 : u.own.getInt("horses");
        String sub = String.format("Org %d%%  Equip %d%%  Dug in %d%%  ", Math.round(org / sel.size() * 100),
                Math.round(eq / sel.size() * 100), Math.round(avg(sel, "entrench") * 100))
                + dev.octocraft.war.Logistics.readout(avg(sel, "supply"), avg(sel, "food"), avgHorsed(sel), horses);
        dev.octocraft.client.Theme.line(g, font, sub, pw - 12, x0 + 6, y0 + 16, TEXT, true);
        generalStrip(g, font, sel, x0, y0, pw);
        // the unit cards: the selection's army, above the panel
        {
            int cy = panelTop - TacticsUi.CARD_H - 4;
            // on a short screen the cards would run into the map's top bar and tabs: left out (the list and the menus remain)
            if (cy >= 48 && TacticsUi.cards(g, font, sel, x0, x0 + pw, cy, MOUSE[0], MOUSE[1]) > 0) panelTop = cy;
        }
        int buttons = 0;
        for (Order.Type ty : Order.Type.values()) if (ty.button()) buttons++;

        // orders
        int bx = x0 + 6, by = y0 + 28, bw = (pw - 12 - 38) / buttons - 2;
        Order.Type cur = sel.size() == 1 ? Order.fromTag(first.own.getCompound("order")).type : null;
        if (bw < 40) {                                      // a narrow screen: the five common orders and the rest in a list
            Order.Type[] common = {Order.Type.MOVE, Order.Type.ATTACK, Order.Type.HOLD, Order.Type.FALL_BACK, Order.Type.RESUPPLY};
            int cw = (pw - 12 - 38 - 70) / common.length - 2;
            for (Order.Type ty : common) {
                BUTTONS.add(new Btn(bx, by, cw, 14, ty == Order.Type.FALL_BACK ? "Back" : ty.title, ty.title + orderKey(ty) + ": " + ty.help,
                        () -> choose(ty, sel), cur == ty || pending == ty));
                bx += cw + 2;
            }
            List<dev.octocraft.client.ui.Choice<Order.Type>> all = new ArrayList<>();
            for (Order.Type ty : Order.Type.values()) if (ty.button()) all.add(new dev.octocraft.client.ui.Choice<>(ty, ty.title, true, ty.help));
            int mx0 = bx, my0 = by;
            BUTTONS.add(new Btn(bx, by, 68, 14, "More ▾", "Every order: patrol, defend line, redeploy, screen, reserve, fire mission, support",
                    () -> dev.octocraft.client.ui.Dropdown.openBelow(mx0, my0, 120, 14, all, pending != null ? pending : cur, t -> choose(t, sel)), false));
            bx += 70;
        } else for (Order.Type ty : Order.Type.values()) {
            if (!ty.button()) continue;
            String label = switch (ty) {
                case DEFEND_LINE -> "Line"; case FALL_BACK -> "Back"; case FIRE_MISSION -> "Fire"; case SUPPORT -> "Support";
                case REDEPLOY -> "Redepl."; case RESUPPLY -> "Supply"; default -> ty.title;
            };
            final Order.Type type = ty;
            BUTTONS.add(new Btn(bx, by, bw, 14, label, ty.title + orderKey(ty) + ": " + ty.help, () -> choose(type, sel), cur == ty || pending == ty));
            bx += bw + 2;
        }
        BUTTONS.add(new Btn(bx, by, 36, 14, "Stop", "Stop (" + MapKeys.name(MapKeys.STOP) + "): cancel all orders and hold where they stand", () -> ClientArmy.send(Command.Op.STOP.ordinal(), sel, List.of(), "", false), false));
        if (sel.size() == 1)
            BUTTONS.add(new Btn(x0 + pw - 118, y0 + 6, 54, 14, "Details", "The unit details panel: its units, strength, supplies, pay, orders;"
                    + " station it in a barracks or move it between them", () -> BarracksUi.detail = first.id, first.id.equals(BarracksUi.detail)));
        if (sel.size() == 1 && SquadView.any())
            BUTTONS.add(new Btn(x0 + pw - 60, y0 + 6, 54, 14, "Rejoin", "Squads: click a numbered marker to pick a squad (shift adds). Right-click: hold that spot in cover; ctrl + right-click: assault it; alt + right-click: rejoin. With squads picked, F fire at will, R return fire, H hold fire, D the division's rules. This button puts every squad back in the division's formation",
                    SquadView::rejoinAll, false));

        // the drill: formations, limber, fire, ammunition, guard, order, run, face, charge, detach and rejoin (TacticsUi)
        by += 18;
        TacticsUi.bar(x0 + 6, by, pw - 12, sel);

        if (moreRows) settings(sel, first, x0, by + 18, pw);
        String help = "Right-click: move (drag: facing and frontage; twice: at the double)  ctrl: attack  alt: fall back  shift: queue  " + MapKeys.name(MapKeys.HELP) + ": the keys";
        if (font.width(help) > pw - 96) help = "Right-click: move  ctrl: attack  alt: fall back  shift: queue  " + MapKeys.name(MapKeys.HELP) + ": the keys";
        help = MapKeys.ellipsis(font, help, pw - 96);
        g.drawString(font, help, x0 + 6, height - 31, DIM);
        BUTTONS.add(new Btn(x0 + pw - 84, height - 35, 78, 14, moreRows ? "Less ▾" : "Settings ▴", "How they fight: stance, attack and defence tactics, when to fire, fire missions, army group, name, brigade",
                () -> moreRows = !moreRows, moreRows));
    }

    /** the order panel's lower rows (stance, tactics, fire missions, group) are open */
    public static boolean moreRows;

    private static void settings(List<Unit> sel, Unit first, int x0, int by, int pw) {
        int bx;
        // doctrine (the old march-order "formation" is left at its default: the drill formations above replace it)
        bx = x0 + 6;
        int dw = (pw - 12) / 4 - 2;
        bx = cycle(bx, by, dw, "Stance", Doctrine.Stance.values(), first.get("stance"), sel, Command.Op.STANCE, f -> f.title, f -> f.effect);
        bx = cycle(bx, by, dw, "Attack", java.util.Arrays.stream(Doctrine.Tactic.values()).filter(x -> x.attack).toArray(Doctrine.Tactic[]::new),
                first.get("attackTactic"), sel, Command.Op.ATTACK_TACTIC, f -> f.title, f -> f.effect);
        bx = cycle(bx, by, dw, "Defend", java.util.Arrays.stream(Doctrine.Tactic.values()).filter(x -> !x.attack).toArray(Doctrine.Tactic[]::new),
                first.get("defenceTactic"), sel, Command.Op.DEFENCE_TACTIC, f -> f.title, f -> f.effect);
        cycle(bx, by, dw, "Fire", Doctrine.Roe.values(), first.get("roe"), sel, Command.Op.ROE, f -> f.title, f -> f.effect);

        // fire mission settings and army group
        by += 18;
        bx = x0 + 6;
        int fw = (pw - 12) / 4 - 2;
        int rx = bx, sx = bx + fw + 2, gx = bx + 2 * (fw + 2), fy = by;
        BUTTONS.add(new Btn(bx, by, fw, 14, "Rounds: " + fireRounds + " ▾", "Rounds each gun fires on a fire mission (click to choose)",
                () -> dev.octocraft.client.ui.Dropdown.openBelow(rx, fy, fw, 14, steps(5, 60, 5, " rounds"), fireRounds, v -> fireRounds = v), false));
        bx += fw + 2;
        BUTTONS.add(new Btn(bx, by, fw, 14, "Spread: " + fireSpread + " ▾", "How wide the shells fall around the target, blocks (click to choose)",
                () -> dev.octocraft.client.ui.Dropdown.openBelow(sx, fy, fw, 14, steps(10, 60, 10, " blocks"), fireSpread, v -> fireSpread = v), false));
        bx += fw + 2;
        String group = first.get("group");
        BUTTONS.add(new Btn(bx, by, fw, 14, "Group: " + (group.isEmpty() ? "none" : group) + " ▾",
                "Put the selected divisions in an army group (they're listed together on the right)",
                () -> dev.octocraft.client.ui.Dropdown.openBelow(gx, fy, fw, 14, groupChoices(), group, v -> {
                    if (v.equals(NEW_GROUP)) nameGroup(sel);
                    else ClientArmy.send(Command.Op.GROUP.ordinal(), sel, List.of(), v, false);
                }), false));
        bx += fw + 2;
        if (sel.size() == 1)
            BUTTONS.add(new Btn(bx, by, fw, 14, "Rename", "Rename the division", () -> rename(first), false));
        else if (ClientState.may(dev.octocraft.world.Council.Power.ARMY)) {
            dev.octocraft.war.General lead = commander(first.id);
            boolean whole = lead != null && !lead.brigade.isEmpty() && lead.army().size() == sel.size() && sel.stream().allMatch(u -> lead.commands(u.id));
            BUTTONS.add(whole ? new Btn(bx, by, fw, 14, "Break up", "Break up the " + lead.brigade + ": its divisions take your orders again",
                    () -> sendGeneral(dev.octocraft.war.ArmyService.Op.DISBAND_BRIGADE, lead.id.toString(), ""), false)
                    : new Btn(bx, by, fw, 14, "Form brigade", "Combine the selected divisions (any mix of foot, horse and guns) into a brigade. Its general fights the battle for you:"
                    + " guns first, foot in line, cavalry on the flank, a reserve behind. Takes a general without a command, or raises one ("
                    + Math.round(dev.octocraft.war.General.COST) + " from the treasury)", () -> formBrigade(sel), false));
        }
    }

    // ------------------------------------------------------------------------------------------------ generals

    /** an operation waiting for its objective on the map: the general's id and "OFFENSIVE" or "DEFEND" */
    private static String pendingOp, pendingGeneral;

    /** "Ammunition 80%  Food 60%  Fodder 40% (24 horses)" for one division */
    private static String supplies(Unit u) {
        return dev.octocraft.war.Logistics.readout(u.own.getFloat("supply"), u.own.contains("food") ? u.own.getFloat("food") : 1,
                u.own.contains("fodder") ? u.own.getFloat("fodder") : 1, u.own.getInt("horses"));
    }

    /** the fodder of the selected divisions that have horses */
    private static double avgHorsed(List<Unit> sel) {
        double s = 0;
        int n = 0;
        for (Unit u : sel) if (u.own != null && u.own.getInt("horses") > 0) { s += u.own.getFloat("fodder"); n++; }
        return n == 0 ? 1 : s / n;
    }

    /** the general whose army division {@code id} is in (his own or attached), from the synced state */
    @Nullable
    static dev.octocraft.war.General commander(UUID id) {
        for (dev.octocraft.war.General g : ClientState.snapshot.generals) if (g.commands(id)) return g;
        return null;
    }

    /** the id of the general at the head of division {@code id}, or null */
    @Nullable
    private static UUID generalOf(UUID id) {
        for (dev.octocraft.war.General g : ClientState.snapshot.generals) if (id.equals(g.division)) return g.id;
        return null;
    }

    private static void sendGeneral(dev.octocraft.war.ArmyService.Op op, String a, String b) {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.octocraft.network.OctoNetwork.ArmyRequest(op.ordinal(), a, b, List.of()));
    }

    /** over the order panel: the selected division's general, his operational orders and his latest reports */
    private static void generalStrip(GuiGraphics g, Font font, List<Unit> sel, int x0, int y0, int pw) {
        dev.octocraft.war.General gen = commander(sel.getFirst().id);
        if (gen == null) return;
        int top = y0 - 52;
        panelTop = top;
        g.fill(x0, top, x0 + pw, y0 - 2, BG);
        g.renderOutline(x0, top, pw, y0 - 2 - top, EDGE);
        String plan = switch (gen.plan) {
            case OFFENSIVE -> "Offensive";
            case DEFEND -> "Defending";
            case MARCH -> "Marching";
            default -> gen.adviseOnly ? "Advising: you command" : "No operation";
        };
        if (!gen.queue.isEmpty()) plan += " (+" + gen.queue.size() + " planned)";
        String head = (gen.brigade.isEmpty() ? "" : gen.brigade + "  ·  ") + gen.title() + "  ·  " + gen.army().size() + " division" + (gen.army().size() == 1 ? "" : "s") + "  ·  " + plan
                + (gen.traits.isEmpty() ? "" : "  ·  " + gen.traitList());
        int bw = 46, bx = x0 + pw - 6 * (bw + 2) - 4;
        dev.octocraft.client.Theme.line(g, font, head, bx - x0 - 10, x0 + 6, top + 4, GOLD, true);
        boolean leader = ClientState.may(dev.octocraft.world.Council.Power.ARMY);
        String gid = gen.id.toString();
        if (leader && gen.adviseOnly) {
            BUTTONS.add(new Btn(bx + 3 * (bw + 2), top + 2, bw, 13, "Command", gen.name + " only advises (his bonuses still count). Let him command:"
                    + " he can then be given an offensive or a defence and acts on his own",
                    () -> sendGeneral(dev.octocraft.war.ArmyService.Op.ADVISE, gid, "off"), false));
        } else if (leader) {
            BUTTONS.add(new Btn(bx, top + 2, bw, 13, "Offensive", "Offensive: click a town, an area or an enemy force on the map. "
                    + gen.name + " picks the targets, attacks at the odds his risk setting allows, waits for supplies and sends hurt divisions back to refit",
                    () -> { pendingOp = "OFFENSIVE"; pendingGeneral = gid; pending = null; }, gen.plan == dev.octocraft.war.General.Plan.OFFENSIVE || "OFFENSIVE".equals(pendingOp)));
            BUTTONS.add(new Btn(bx + bw + 2, top + 2, bw, 13, "Defend", "Defend: click a town or an area; the army takes post round it, digs in and counter-attacks",
                    () -> { pendingOp = "DEFEND"; pendingGeneral = gid; pending = null; }, gen.plan == dev.octocraft.war.General.Plan.DEFEND || "DEFEND".equals(pendingOp)));
            BUTTONS.add(new Btn(bx + 2 * (bw + 2), top + 2, bw, 13, "March", "March: click a place; the army marches there as a body."
                    + " Shift (on any of these three): add the step to his plan, begun when the one before is done",
                    () -> { pendingOp = "MARCH"; pendingGeneral = gid; pending = null; }, gen.plan == dev.octocraft.war.General.Plan.MARCH || "MARCH".equals(pendingOp)));
            BUTTONS.add(new Btn(bx + 3 * (bw + 2), top + 2, bw, 13, "Halt", "End the operation and his plan: the army stands where it is."
                    + (gen.queue.isEmpty() ? "" : " Right-click: drop only the planned steps"),
                    () -> sendGeneral(dev.octocraft.war.ArmyService.Op.OPERATION, gid, "HALT"), false,
                    p -> sendGeneral(dev.octocraft.war.ArmyService.Op.OPERATION, gid, "UNQUEUE|all")));
            BUTTONS.add(new Btn(bx + 4 * (bw + 2), top + 2, bw, 13, "Return", "End the operation: the army marches home",
                    () -> sendGeneral(dev.octocraft.war.ArmyService.Op.OPERATION, gid, "RETURN"), false));
            BUTTONS.add(new Btn(bx + 5 * (bw + 2), top + 2, bw, 13, gen.risk == dev.octocraft.war.General.Risk.MEDIUM ? "Risk: Med" : "Risk: " + gen.risk.title,
                    "The risk he may take: " + gen.risk.title + ". " + gen.risk.what + ". Click for " + gen.risk.next().title + ": " + gen.risk.next().what,
                    () -> sendGeneral(dev.octocraft.war.ArmyService.Op.RISK, gid, gen.risk.next().name()), gen.risk == dev.octocraft.war.General.Risk.HIGH));
        }
        int y = top + 17;
        List<String> log = new ArrayList<>(gen.log);
        if (!gen.queue.isEmpty()) {                                  // his plan, after what he is doing now
            StringBuilder b = new StringBuilder("Plan: ");
            for (int i = 0; i < gen.queue.size(); i++) {
                String[] p = gen.queue.get(i).split("\\|");
                b.append(i == 0 ? "" : " → ").append(i + 2).append(". ").append(switch (p[0]) { case "OFFENSIVE" -> "Offensive"; case "MARCH" -> "March"; default -> "Defend"; })
                        .append(p.length > 2 ? " " + p[1] + "," + p[2] : "");
            }
            log.add(b.toString());
        }
        for (int i = Math.max(0, log.size() - 3); i < log.size(); i++) {
            dev.octocraft.client.Theme.line(g, font, log.get(i), pw - 12, x0 + 6, y, TEXT, true);
            y += 10;
        }
        if (log.isEmpty()) g.drawString(font, "No reports yet. Give an operational order; a direct order to a division takes it out of his hands.",
                x0 + 6, y, DIM);
    }

    private static double avg(List<Unit> sel, String key) {
        double s = 0;
        for (Unit u : sel) s += u.own == null ? 0 : u.own.getFloat(key);
        return sel.isEmpty() ? 0 : s / sel.size();
    }

    private static List<dev.octocraft.client.ui.Choice<Integer>> steps(int from, int to, int step, String unit) {
        List<dev.octocraft.client.ui.Choice<Integer>> out = new ArrayList<>();
        for (int v = from; v <= to; v += step) out.add(new dev.octocraft.client.ui.Choice<>(v, v + unit));
        return out;
    }

    private static final String NEW_GROUP = "\u0000new";

    /** the army groups in use, "none" and a new one */
    private static List<dev.octocraft.client.ui.Choice<String>> groupChoices() {
        java.util.TreeSet<String> names = new java.util.TreeSet<>();
        for (Unit u : ClientArmy.UNITS.values()) if (u.own != null && !u.get("group").isEmpty()) names.add(u.get("group"));
        List<dev.octocraft.client.ui.Choice<String>> out = new ArrayList<>();
        out.add(new dev.octocraft.client.ui.Choice<>("", "none", true, "Out of any army group"));
        for (String n : names) out.add(new dev.octocraft.client.ui.Choice<>(n, n));
        out.add(new dev.octocraft.client.ui.Choice<>(NEW_GROUP, "New group…", true, "Name a new army group for the selected divisions"));
        return out;
    }

    private static <E extends Enum<E>> int cycle(int x, int y, int w, String name, E[] values, String current, List<Unit> sel, Command.Op op,
                                                 java.util.function.Function<E, String> title, java.util.function.Function<E, String> effect) {
        E cur = values[0];
        for (E e : values) if (e.name().equals(current)) cur = e;
        String tip = name + ": " + title.apply(cur) + " — " + effect.apply(cur) + "\nClick to choose another";
        List<dev.octocraft.client.ui.Choice<E>> choices = new ArrayList<>();
        for (E e : values) choices.add(new dev.octocraft.client.ui.Choice<>(e, title.apply(e), true, title.apply(e) + ": " + effect.apply(e)));
        E shown = cur;
        BUTTONS.add(new Btn(x, y, w, 14, title.apply(cur) + " ▾", tip, () -> dev.octocraft.client.ui.Dropdown.openBelow(x, y, w, 14, choices, shown,
                e -> ClientArmy.send(op.ordinal(), sel, List.of(), e.name(), false)), false));
        return x + w + 2;
    }

    private static void list(GuiGraphics g, Font font, int width, int height) {
        List<Unit> own = new ArrayList<>();
        for (Unit u : ClientArmy.UNITS.values()) if (u.own != null) own.add(u);
        if (own.isEmpty() || listClosed) return;
        own.sort((a, b) -> a.get("group").equals(b.get("group")) ? a.name.compareTo(b.name) : a.get("group").compareTo(b.get("group")));
        // the rows: an army group's heading before its divisions
        List<Object> rowsAll = new ArrayList<>();
        String lastGroup = null;
        for (Unit u : own) {
            String gname = u.get("group");
            if (!gname.equals(lastGroup) && !gname.isEmpty()) rowsAll.add(gname);
            lastGroup = gname;
            rowsAll.add(u);
        }
        int x = width - COLUMN_W, y = listTop + 22;
        // room down to the order panel (or its place when nothing is selected)
        int pw = Math.min(560, width - 44), panelRight = (width + pw) / 2 + 16;
        int bottom = ClientArmy.selectedUnits().isEmpty() ? height - 76                  // above the line and gun buttons
                : panelRight <= x - 6 ? height - 24                                  // the order panel is clear of the column
                : height - 230;     // above the panel, its general and cards
        int rows = Math.max(0, Math.min(rowsAll.size(), (bottom - y - 14) / 12));
        if (rows == 0) return;
        listScroll = Math.max(0, Math.min(listScroll, rowsAll.size() - rows));
        listX0 = x - 4;
        listY0 = y - 4;
        listY1 = y + rows * 12 + 14;
        g.fill(x - 4, y - 4, width - 4, listY1, BG);
        g.renderOutline(x - 4, y - 4, width - x, listY1 - y + 4, EDGE);
        String title = "Divisions (" + own.size() + ")" + (rowsAll.size() > rows ? "  " + (listScroll + 1) + "-" + (listScroll + rows) + " ▴▾" : "");
        g.drawString(font, title, x, y - 1, GOLD);
        BUTTONS.add(new Btn(width - 18, y - 3, 13, 11, "×", "Close the list (the Army tab brings it back)", () -> listClosed = true, false));
        if (rowsAll.size() > rows) dev.octocraft.client.ui.Tips.region(MOUSE[0], MOUSE[1], x, y - 2, COLUMN_W - 8, 10,
                "Scroll with the mouse wheel over the list for the rest");
        y += 11;
        for (int i = listScroll; i < listScroll + rows; i++) {
            Object row = rowsAll.get(i);
            if (row instanceof String gg) {
                Runnable pickGroup = () -> {
                    if (!Screen.hasShiftDown()) ClientArmy.SELECTED.clear();
                    for (Unit w : ClientArmy.UNITS.values()) if (w.own != null && gg.equals(w.get("group"))) ClientArmy.SELECTED.add(w.id);
                };
                BUTTONS.add(new Btn(x, y, COLUMN_W - 8, 11, "§6" + gg, "The army group " + gg + ": click to select all of it (right-click: orders for all of it)", pickGroup, false, p -> {
                    ClientArmy.SELECTED.clear();
                    pickGroup.run();
                    selectionMenu(gg, p[0], p[1]);
                }));
            } else {
                final Unit uu = (Unit) row;
                String label = (ClientArmy.inBattle(uu.id) ? "§c" : "") + uu.name;
                BUTTONS.add(new Btn(x, y, COLUMN_W - 8, 11, label, uu.name + ": " + uu.men + " men, " + Math.round(uu.org * 100)
                        + "% organisation" + (ClientArmy.inBattle(uu.id) ? ", in battle" : "") + ". Double-click to find it, right-click for orders", () -> {
                    if (!Screen.hasShiftDown()) ClientArmy.SELECTED.clear();
                    ClientArmy.SELECTED.add(uu.id);
                    if (dev.octocraft.client.ui.DoubleClick.check(uu.id)) focus.accept(new double[] {uu.x, uu.z});
                }, ClientArmy.SELECTED.contains(uu.id), p -> unitMenu(uu, p[0], p[1])));
            }
            y += 12;
        }
    }

    /** the division list's scroll (first row shown) and its box (for the wheel) */
    private static int listScroll, listX0 = Integer.MAX_VALUE, listY0, listY1;
    /** the mouse this frame (for hover tips drawn outside the buttons) */
    private static final int[] MOUSE = new int[2];

    /** the mouse wheel: scrolls the division list or the barracks list when over one; true if taken */
    public static boolean mouseScrolled(double mx, double my, double dy) {
        if (MapKeys.helpOpen) return true;
        if (BarracksUi.scrolled(mx, my, dy)) return true;
        if (layer == Layer.ARMY && mx >= listX0 && my >= listY0 && my < listY1) {
            listScroll = Math.max(0, listScroll - (int) Math.signum(dy) * 2);
            return true;
        }
        return false;
    }
    /** set by the screen: centre the view on a point */
    public static Consumer<double[]> focus = p -> {};

    private static void hits(GuiGraphics g, Font font, int mx, int my) {
        String tip = null;
        boolean help = MapKeys.helpOpen;
        for (Btn b : BUTTONS) {
            boolean over = !help && mx >= b.x && mx < b.x + b.w && my >= b.y && my < b.y + b.h;
            // the Theme's plate: olive, brass edge when hovered or on
            g.fill(b.x, b.y, b.x + b.w, b.y + b.h, b.on || over ? dev.octocraft.client.Theme.BRASS : EDGE);
            g.fill(b.x + 1, b.y + 1, b.x + b.w - 1, b.y + b.h - 1, b.on ? dev.octocraft.client.Theme.OLIVE_LIGHT : over ? 0xF074502E : 0xF05A3A22);
            String l = b.label;
            boolean cut = font.width(l) > b.w - 4;
            dev.octocraft.client.Theme.centred(g, font, l, b.x + 2, b.x + b.w - 2, b.y + (b.h - 8) / 2, b.on || over ? dev.octocraft.client.Theme.PAPER : TEXT, true);
            if (over) tip = cut && !b.tip.startsWith(b.label.replace("§6", "").replace("§c", "")) ? b.label.replaceAll("§.", "") + "\n" + b.tip : b.tip;
        }
        if (help) MapKeys.renderHelp(g, font, Minecraft.getInstance().getWindow().getGuiScaledWidth(), Minecraft.getInstance().getWindow().getGuiScaledHeight());
        else if (tip != null && !tip.isEmpty()) dev.octocraft.client.ui.Tips.show(tip);
    }

    static List<String> wrap(Font font, String s, int w) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : s.split(" ")) {
            if (!line.isEmpty() && font.width(line + " " + word) > w) { out.add(line.toString()); line.setLength(0); }
            if (!line.isEmpty()) line.append(' ');
            line.append(word);
        }
        if (!line.isEmpty()) out.add(line.toString());
        return out;
    }

    private static void choose(Order.Type type, List<Unit> sel) {
        if (!type.moves() && type != Order.Type.FIRE_MISSION || type == Order.Type.RESUPPLY) {
            ClientArmy.send(Command.Op.ORDER.ordinal(), sel, List.of(), type.name(), Screen.hasShiftDown());
            return;
        }
        pending = type;
        pendingGunMark = false;
        pendingPts.clear();
    }

    /** the order entries of a menu for {@code units}: the ones that need a place select them and wait for the click */
    private static void orderEntries(dev.octocraft.client.ui.ContextMenu m, List<Unit> units) {
        Runnable select = () -> {
            ClientArmy.SELECTED.clear();
            for (Unit u : units) ClientArmy.SELECTED.add(u.id);
        };
        for (Order.Type t : new Order.Type[] {Order.Type.MOVE, Order.Type.ATTACK, Order.Type.FALL_BACK, Order.Type.DEFEND_LINE, Order.Type.FIRE_MISSION})
            m.item(t.title + "…", t.title + ": " + t.help + "\nThen click the place on the map", () -> {
                select.run();
                choose(t, units);
            });
        for (Order.Type t : new Order.Type[] {Order.Type.HOLD, Order.Type.RESERVE, Order.Type.RESUPPLY})
            m.item(t.title, t.title + ": " + t.help, () -> ClientArmy.send(Command.Op.ORDER.ordinal(), units, List.of(), t.name(), false));
        m.item("Stop", "Cancel all orders and hold where they stand", () -> ClientArmy.send(Command.Op.STOP.ordinal(), units, List.of(), "", false));
    }

    /** an own division's menu (a right click on its counter or its row) */
    static void unitMenu(Unit u, double mx, double my) {
        if (u.own == null) return;
        var m = dev.octocraft.client.ui.ContextMenu.titled(u.name + " · " + u.men + " men")
                .item("Select", () -> { ClientArmy.SELECTED.clear(); ClientArmy.SELECTED.add(u.id); })
                .item("Add to the selection", () -> ClientArmy.SELECTED.add(u.id))
                .item("Centre the map on it", () -> focus.accept(new double[] {u.x, u.z}))
                .item("Battle view here", "Command it on the spot, with a free camera over the field (" + dev.octocraft.client.OctocraftClient.BATTLE_VIEW.getTranslatedKeyMessage().getString() + ")",
                        () -> BattleView.open(u.x, u.z))
                .item("Details", "The unit details panel", () -> BarracksUi.detail = u.id);
        dev.octocraft.war.Division div = BarracksUi.division(u.id);
        if (div != null)
            m.item("Station at a barracks…", ClientState.may(dev.octocraft.world.Council.Power.ARMY) && div.parent == null, div.parent != null ? "A detachment: rejoin it first."
                    : "March it to a barracks and put it in garrison", () -> BarracksUi.stationMenu(List.of(div), mx, my));
        m.separator();
        orderEntries(m, List.of(u));
        m.item("Charge…", "Charge: then click the enemy. " + Order.Type.CHARGE.help, () -> {
            ClientArmy.SELECTED.clear();
            ClientArmy.SELECTED.add(u.id);
            pendingCharge();
        });
        m.separator();
        TacticsUi.entries(m, u);                                   // detach the cavalry / guns / a unit / in two; rejoin
        m.separator();
        for (dev.octocraft.war.Drill.Arm a : dev.octocraft.war.Drill.Arm.values()) {
            if (!u.has(a)) continue;
            for (dev.octocraft.war.Drill.Form f : dev.octocraft.war.Drill.Form.values()) {
                if (f.arm != a || u.form(a) == f) continue;
                m.item("Form " + f.title.toLowerCase(), f.title + " (" + f.secs + " s): " + f.help,
                        () -> ClientArmy.send(Command.Op.DRILL.ordinal(), List.of(u), List.of(), f.name(), Screen.hasShiftDown()));
            }
        }
        Order cur = Order.fromTag(u.own.getCompound("order"));
        if (!cur.then.isEmpty())
            m.item("Clear its queue (" + cur.then.size() + ")", "Keep the order in hand, drop the ones queued after it",
                    () -> ClientArmy.send(Command.Op.UNQUEUE.ordinal(), List.of(u), List.of(), "all", false));
        m.separator()
                .item("Army group…", "Put it in an army group (listed together on the right)", () -> nameGroup(List.of(u)))
                .item("Rename…", () -> rename(u))
                .openAt(mx, my);
    }

    /** orders for the whole selection (a right click on an army group's heading) */
    static void selectionMenu(String title, double mx, double my) {
        List<Unit> sel = ClientArmy.selectedUnits();
        if (sel.isEmpty()) return;
        var m = dev.octocraft.client.ui.ContextMenu.titled(title + " · " + sel.size() + " divisions");
        orderEntries(m, sel);
        if (sel.size() > 1 && ClientState.may(dev.octocraft.world.Council.Power.ARMY))
            m.item("Form brigade…", "Combine them under one general who fights the battle himself, each arm at its own work", () -> formBrigade(sel));
        m.openAt(mx, my);
    }

    private static void formBrigade(List<Unit> sel) {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new dev.octocraft.client.NamePromptScreen(mc.screen, net.minecraft.network.chat.Component.literal("Form a brigade"),
                net.minecraft.network.chat.Component.literal("Its name (empty: numbered)"), "", 0, dev.octocraft.war.General.NAME_MAX,
                name -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.octocraft.network.OctoNetwork.ArmyRequest(
                        dev.octocraft.war.ArmyService.Op.FORM_BRIGADE.ordinal(), "", name, sel.stream().map(u -> u.id.toString()).toList()))));
    }

    private static void nameGroup(List<Unit> sel) {
        Minecraft mc = Minecraft.getInstance();
        Screen back = mc.screen;
        mc.setScreen(new dev.octocraft.client.NamePromptScreen(back, net.minecraft.network.chat.Component.literal("Army group"),
                net.minecraft.network.chat.Component.literal("Name of the army group (empty: none)"), name -> {
            ClientArmy.send(Command.Op.GROUP.ordinal(), sel, List.of(), name, false);
            mc.setScreen(back);
        }));
    }

    private static void rename(Unit u) {
        Minecraft mc = Minecraft.getInstance();
        Screen back = mc.screen;
        mc.setScreen(new dev.octocraft.client.NamePromptScreen(back, net.minecraft.network.chat.Component.literal("Rename division"),
                net.minecraft.network.chat.Component.literal(u.name), name -> {
            ClientArmy.send(Command.Op.RENAME.ordinal(), List.of(u), List.of(), name, false);
            mc.setScreen(back);
        }));
    }

    // ------------------------------------------------------------------------------------------------ input

    /** true if the click was the army layer's */
    public static boolean mouseClicked(View v, double mx, double my, int button) {
        if (MapKeys.helpOpen) { MapKeys.helpOpen = false; return true; }      // a click closes the keys help
        for (Btn b : BUTTONS)
            if (mx >= b.x && mx < b.x + b.w && my >= b.y && my < b.y + b.h) {
                if (button == 0) b.act.run();
                else if (button == 1 && b.menu != null) b.menu.accept(new double[] {mx, my});
                return true;
            }
        for (Region r : REGIONS)
            if (mx >= r.x() && mx < r.x() + r.w() && my >= r.y() && my < r.y() + r.h()) {
                if (button == 0) r.act().run();
                else if (button == 1 && r.menu() != null) r.menu().accept(new double[] {mx, my});
                return true;
            }
        if (hidden) return false;
        if (RegionTools.click(v, mx, my, button)) return true;
        if (layer == Layer.NAVY) return NavyMapUi.mouseClicked(v, mx, my, button);
        if (layer == Layer.AIR) return AirMapUi.mouseClicked(v, mx, my, button);
        if (my >= panelTop && mx >= panelX0 && mx <= panelX1) return true;
        if (button == 0) {
            if (pendingGunMark) {
                double[] w = v.world(mx, my);
                if (w != null) {
                    dev.octocraft.client.rail.TankControls.gunTarget = w;
                    ClientState.message(net.minecraft.network.chat.Component.literal(String.format("Gun target marked at %d, %d.", Math.round(w[0]), Math.round(w[1]))));
                }
                pendingGunMark = false;
                return true;
            }
            if (pendingOp != null) {                            // the objective of a general's operation
                Unit hit = unitAt(v, mx, my);
                double[] w = hit != null && hit.own == null && hostile(hit) ? new double[] {hit.x, hit.z} : v.world(mx, my);
                if (w == null) return true;
                String arg = pendingOp + "|" + Math.round(w[0]) + "|" + Math.round(w[1]);
                if (hit != null && hit.own == null && hostile(hit)) arg += "|" + hit.id;
                else {
                    var town = dev.octocraft.client.ClientTowns.towns().stream()
                            .filter(t -> Math.hypot(t.centre().getX() - w[0], t.centre().getZ() - w[1]) < 60).findFirst().orElse(null);
                    if (town != null) arg = pendingOp + "|" + town.centre().getX() + "|" + town.centre().getZ() + "|" + town.id();
                }
                sendGeneral(dev.octocraft.war.ArmyService.Op.OPERATION, pendingGeneral, (Screen.hasShiftDown() ? "+" : "") + arg);
                pendingOp = null;
                return true;
            }
            if (tool == Tool.LINE) {
                String r = RegionTools.pick(v, mx, my, List.of(dev.octocraft.war.Region.Kind.FRONT, dev.octocraft.war.Region.Kind.OBJECTIVE));
                if (r == null) return true;
                RegionTools.assign(r, ClientArmy.selectedUnits().stream().map(u -> u.id.toString()).toList(), "");
                tool = Tool.NONE;
                return true;
            }
            if (tool == Tool.FACE) {                              // the face tool: the selection turns to the point
                double[] w = v.world(mx, my);
                if (w != null) ClientArmy.send(Command.Op.FACE.ordinal(), ClientArmy.selectedUnits(), List.of(w[0], w[1]), "", false);
                tool = Tool.NONE;
                return true;
            }
            if (tool == Tool.FRONT) {                             // form a line on a front: two clicks, its ends
                double[] w = v.world(mx, my);
                if (w == null) return true;
                pendingPts.add(w);
                if (pendingPts.size() >= 2) {
                    double[] a = pendingPts.get(0), b = pendingPts.get(1);
                    ClientArmy.send(Command.Op.FRONT.ordinal(), ClientArmy.selectedUnits(), List.of(a[0], a[1], b[0], b[1]), "", Screen.hasShiftDown());
                    pendingPts.clear();
                    tool = Tool.NONE;
                }
                return true;
            }
            if (pending != null) {
                Unit hit = unitAt(v, mx, my);
                double[] w = hit != null && hit.own == null && hostile(hit) ? new double[] {hit.x, hit.z} : v.world(mx, my);
                if (w == null) return true;
                if (pending == Order.Type.CHARGE || pending == Order.Type.ATTACK)
                    pendingTarget = hit != null && hit.own == null && hostile(hit) ? hit.id : null;
                pendingPts.add(w);
                if (pending != Order.Type.DEFEND_LINE && pending != Order.Type.PATROL) issue(pending, Screen.hasShiftDown());
                return true;
            }
            if (SquadView.click(v, mx, my)) return true;
            TacticsUi.Marker mk = TacticsUi.markerAt(mx, my);
            if (mk != null) {                                     // a queued waypoint: drag it somewhere else
                dragMarker = mk;
                markerX = mx;
                markerY = my;
                return true;
            }
            ClientArmy.Rider gen = riderAt(v, mx, my);
            if (gen != null && gen.own) { pickGeneral(gen.id); return true; }
            Unit hit = unitAt(v, mx, my);
            if (hit != null) {
                if (hit.own == null) return true;
                if (Screen.hasShiftDown()) { if (!ClientArmy.SELECTED.remove(hit.id)) ClientArmy.SELECTED.add(hit.id); }
                else { ClientArmy.SELECTED.clear(); ClientArmy.SELECTED.add(hit.id); }
                return true;
            }
            if (v.plainDragSelects() || Screen.hasControlDown()) {
                boxX = boxX1 = mx;
                boxY = boxY1 = my;
                return !ClientArmy.SELECTED.isEmpty() || v.plainDragSelects() && hasOwn();
            }
            return false;
        }
        if (button == 1) {
            if (pending != null && (pending == Order.Type.DEFEND_LINE || pending == Order.Type.PATROL)) {
                if (pendingPts.size() >= (pending == Order.Type.DEFEND_LINE ? 2 : 1)) issue(pending, Screen.hasShiftDown());
                else { pending = null; pendingPts.clear(); }
                return true;
            }
            TacticsUi.Marker mk = TacticsUi.markerAt(mx, my);
            if (mk != null) { TacticsUi.markerMenu(mk, mx, my); return true; }   // a queued step: remove it, or clear the queue
            rightX = mx;                                        // a move order (or, with nothing selected, a menu) on release
            rightY = my;
            rightX1 = mx;
            rightY1 = my;
            rightDrag = false;
            return false;                                       // let the screen rotate the camera if this becomes a drag (nothing selected)
        }
        return false;
    }

    /** a right-drag in hand: {where the line's middle stands, where it faces}, on the ground; null when there is none */
    @Nullable
    static double[][] formationDrag(View v) {
        if (!rightDrag || Double.isNaN(rightX)) return null;
        double[] a = v.world(rightX, rightY), b = v.world(rightX1, rightY1);
        return a == null || b == null ? null : new double[][] {a, b};
    }

    private static boolean hasOwn() {
        for (Unit u : ClientArmy.UNITS.values()) if (u.own != null) return true;
        return false;
    }

    public static boolean mouseDragged(double mx, double my, int button) {
        if (BarracksUi.dragging()) return true;                            // a division dragged in the barracks list
        if (hidden) return false;
        if (layer == Layer.NAVY && NavyMapUi.mouseDragged(mx, my, button)) return true;      // a ship's course and heading
        if (button == 0 && !Double.isNaN(boxX)) {
            boxX1 = mx;
            boxY1 = my;
            return Math.abs(boxX1 - boxX) + Math.abs(boxY1 - boxY) > 4;
        }
        if (button == 0 && dragMarker != null) { markerX = mx; markerY = my; return true; }
        if (button == 1 && !Double.isNaN(rightX) && Math.abs(mx - rightX) + Math.abs(my - rightY) > 5) {
            // with units selected a right-drag sets the destination (its start), the facing (its direction) and the frontage
            // (its length); with none, the screen turns the camera
            if (layer == Layer.ARMY && !ClientArmy.selectedUnits().isEmpty() && pending == null) {
                rightDrag = true;
                rightX1 = mx;
                rightY1 = my;
                return true;
            }
            rightX = Double.NaN;
        }
        return false;
    }

    public static boolean mouseReleased(View v, double mx, double my, int button) {
        if (button == 0 && BarracksUi.dragging()) { BarracksUi.released(mx, my); return true; }
        if (hidden) return false;
        if (layer == Layer.NAVY) return NavyMapUi.mouseReleased(v, mx, my, button);          // ships in a sea battle
        if (layer != Layer.ARMY) return false;
        if (button == 0 && dragMarker != null) {                   // a waypoint dropped in its new place
            TacticsUi.Marker m = dragMarker;
            dragMarker = null;
            if (Math.abs(mx - m.x()) + Math.abs(my - m.y()) > 4) {
                double[] w = v.world(mx, my);
                if (w != null) ClientArmy.send(Command.Op.UNQUEUE.ordinal(), List.of(m.unit()), List.of(w[0], w[1]), "move:" + m.index(), false);
            }
            return true;
        }
        if (button == 1 && rightDrag && !Double.isNaN(rightX)) {     // right-drag: move there, face the drag's way, take its frontage
            rightDrag = false;
            double[] a = v.world(rightX, rightY), b = v.world(rightX1, rightY1);
            rightX = Double.NaN;
            List<Unit> sel = ClientArmy.selectedUnits();
            if (a == null || b == null || sel.isEmpty()) return true;
            float face = dev.octocraft.war.Field.yaw(b[0] - a[0], b[1] - a[1]);
            double len = Math.hypot(b[0] - a[0], b[1] - a[1]);
            Order.Type type = Screen.hasControlDown() ? Order.Type.ATTACK : Screen.hasAltDown() ? Order.Type.FALL_BACK : Order.Type.MOVE;
            String arg = type.name() + "|face=" + face + (len >= 8 ? "|width=" + Math.round(len) : "");
            ClientArmy.send(Command.Op.ORDER.ordinal(), sel, List.of(a[0], a[1]), arg, Screen.hasShiftDown());
            return true;
        }
        if (button == 0 && !Double.isNaN(boxX)) {
            boolean box = Math.abs(boxX1 - boxX) + Math.abs(boxY1 - boxY) > 4;
            if (box) {
                if (!Screen.hasShiftDown()) ClientArmy.SELECTED.clear();
                double x0 = Math.min(boxX, boxX1), x1 = Math.max(boxX, boxX1), y0 = Math.min(boxY, boxY1), y1 = Math.max(boxY, boxY1);
                float t = ClientArmy.progress();
                for (Unit u : ClientArmy.UNITS.values()) {
                    if (u.own == null) continue;
                    float[] p = v.unit(u.x(t), u.z(t));
                    if (p != null && p[0] >= x0 && p[0] <= x1 && p[1] >= y0 && p[1] <= y1) ClientArmy.SELECTED.add(u.id);
                }
            } else if (!Screen.hasShiftDown() && unitAt(v, mx, my) == null && pending == null) clickOff();
            boxX = Double.NaN;
            return box;
        }
        if (button == 1 && !Double.isNaN(rightX)) {
            rightX = Double.NaN;
            List<Unit> sel = ClientArmy.selectedUnits();
            if (sel.isEmpty()) {                                       // nothing selected: an own division's menu
                ClientArmy.Rider at = riderAt(v, mx, my), gen = ClientArmy.selectedGeneral();
                if (at != null && at.own) { riderMenu(at, mx, my); return true; }
                if (gen != null) {                                     // the general picked: he rides there
                    double[] w = v.world(mx, my);
                    if (w != null) sendGeneral(dev.octocraft.war.ArmyService.Op.RIDE, gen.id.toString(), w[0] + "|" + w[1]);
                    return true;
                }
                Unit u = unitAt(v, mx, my);
                if (u == null || u.own == null) return false;
                unitMenu(u, mx, my);
                return true;
            }
            if (SquadView.order(v, mx, my)) return true;              // picked squads move on their own
            Unit target = unitAt(v, mx, my);
            double[] w = target != null ? new double[] {target.x, target.z} : v.world(mx, my);
            if (w == null) return true;
            boolean enemy = target != null && target.own == null && hostile(target);
            Order.Type type = enemy || Screen.hasControlDown() ? Order.Type.ATTACK : Screen.hasAltDown() ? Order.Type.FALL_BACK : Order.Type.MOVE;
            // a second right click on the same spot: at the double
            long nowMs = System.currentTimeMillis();
            boolean run = nowMs - lastRightAt < 350 && Math.abs(mx - lastRightX) + Math.abs(my - lastRightY) < 8;
            lastRightAt = run ? 0 : nowMs;
            lastRightX = mx;
            lastRightY = my;
            pendingPts.clear();
            pendingPts.add(w);
            pendingTarget = enemy ? target.id : null;
            pendingRun = run;
            issue(type, Screen.hasShiftDown() && !run);
            return true;
        }
        return false;
    }

    private static boolean hostile(Unit u) {
        Nation mine = ClientState.myNation();
        return mine != null && ClientState.snapshot.relation(mine.id, u.nation) == Relation.WAR;
    }

    private static boolean pendingRun;

    private static void issue(Order.Type type, boolean queue) {
        List<Unit> sel = ClientArmy.selectedUnits();
        List<Double> pts = new ArrayList<>();
        for (double[] p : pendingPts) { pts.add(p[0]); pts.add(p[1]); }
        String arg = type == Order.Type.FIRE_MISSION ? type.name() + "|" + fireRounds + "|" + fireSpread : type.name();
        if (pendingTarget != null && (type == Order.Type.ATTACK || type == Order.Type.CHARGE)) arg += "|target=" + pendingTarget;
        if (pendingRun) arg += "|run";
        if (!sel.isEmpty() && !pts.isEmpty()) ClientArmy.send(Command.Op.ORDER.ordinal(), sel, pts, arg, queue);
        pending = null;
        pendingTarget = null;
        pendingRun = false;
        pendingPts.clear();
    }

    @Nullable
    private static Unit unitAt(View v, double mx, double my) {
        float t = ClientArmy.progress(), sc = v.scale();
        Unit best = null;
        double bd = Double.MAX_VALUE;
        for (Unit u : ClientArmy.UNITS.values()) {
            float[] p = v.unit(u.x(t), u.z(t));
            if (p == null) continue;
            double dx = Math.abs(mx - p[0]), dy = Math.abs(my - p[1]);
            if (dx < 14 * sc && dy < 12 * sc && dx + dy < bd) { bd = dx + dy; best = u; }
        }
        if (best == null) {
            UUID id = v.soldierAt(mx, my);
            if (id != null) best = ClientArmy.UNITS.get(id);
        }
        return best;
    }

    /** true if the key was the army layer's */
    public static boolean keyPressed(int key, int mods) {
        if (handleKey(key, mods)) {
            MapKeys.held(key);                                      // the map doesn't pan with it while it's held
            return true;
        }
        return false;
    }

    private static boolean handleKey(int key, int mods) {
        boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0, shift = (mods & GLFW.GLFW_MOD_SHIFT) != 0;
        // the keys help: F1 (or as rebound) or "?"; while it's open any key closes it
        if (MapKeys.helpOpen) {
            MapKeys.helpOpen = false;
            return true;
        }
        if (MapKeys.is(MapKeys.HELP, key) || key == GLFW.GLFW_KEY_SLASH && shift) {
            MapKeys.helpOpen = true;
            return true;
        }
        if (hidden) return false;
        if (layer == Layer.NAVY && NavyMapUi.keyPressed(key, mods)) return true;             // the sea battle's keys
        if (layer == Layer.ARMY && SquadView.key(key)) return true;
        boolean nothingSelected = layer == Layer.ARMY ? ClientArmy.selectedUnits().isEmpty() : layer == Layer.AIR ? AirMapUi.SELECTED.isEmpty() : NavyBattleUi.SHIPS.isEmpty() && NavyMapUi.SELECTED.isEmpty();
        if (RegionTools.key(key, nothingSelected)) return true;
        if (key == GLFW.GLFW_KEY_ESCAPE && (pending != null || pendingGunMark || pendingOp != null || tool != Tool.NONE)) {
            tool = Tool.NONE;
            pending = null;
            pendingOp = null;
            pendingGunMark = false;
            pendingPts.clear();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER && pending != null && pendingPts.size() >= 1) { issue(pending, shift); return true; }
        if (key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_9 && (ctrl || shift)) {
            int n = key - GLFW.GLFW_KEY_0;
            if (ctrl) { ClientArmy.GROUPS.put(n, new HashSet<>(ClientArmy.SELECTED)); return true; }
            Set<UUID> gset = ClientArmy.GROUPS.get(n);
            if (gset != null) { ClientArmy.SELECTED.clear(); ClientArmy.SELECTED.addAll(gset); }
            return true;
        }
        if (layer != Layer.ARMY) return false;
        if (key == GLFW.GLFW_KEY_A && ctrl) {                     // all own divisions (with or without a selection)
            boolean any = false;
            for (Unit u : ClientArmy.UNITS.values()) if (u.own != null) { ClientArmy.SELECTED.add(u.id); any = true; }
            return any;
        }
        List<Unit> sel = ClientArmy.selectedUnits();
        if (sel.isEmpty()) return false;
        if (TacticsUi.key(key, mods, sel)) return true;            // the drill, fire, guard, run, face, charge, queue keys
        if (ctrl) return false;
        Order.Type t = MapKeys.is(MapKeys.HOLD, key) ? Order.Type.HOLD
                : MapKeys.is(MapKeys.MOVE, key) ? Order.Type.MOVE
                : MapKeys.is(MapKeys.ATTACK, key) ? Order.Type.ATTACK
                : MapKeys.is(MapKeys.FALL_BACK, key) ? Order.Type.FALL_BACK
                : MapKeys.is(MapKeys.DEFEND_LINE, key) ? Order.Type.DEFEND_LINE
                : MapKeys.is(MapKeys.PATROL, key) ? Order.Type.PATROL
                : MapKeys.is(MapKeys.REDEPLOY, key) ? Order.Type.REDEPLOY
                : MapKeys.is(MapKeys.FIRE_MISSION, key) ? Order.Type.FIRE_MISSION : null;
        if (MapKeys.is(MapKeys.STOP, key)) { ClientArmy.send(Command.Op.STOP.ordinal(), sel, List.of(), "", false); return true; }
        if (t == null) return false;
        choose(t, sel);
        return true;
    }

    /** is the mouse over the layer's own panels (so the map shouldn't take the click) */
    public static boolean over(double mx, double my) {
        if (MapKeys.helpOpen) return true;
        for (Btn b : BUTTONS) if (mx >= b.x && mx < b.x + b.w && my >= b.y && my < b.y + b.h) return true;
        for (Region r : REGIONS) if (mx >= r.x() && mx < r.x() + r.w() && my >= r.y() && my < r.y() + r.h()) return true;
        if (TacticsUi.markerAt(mx, my) != null) return true;
        return my >= panelTop && mx >= panelX0 && mx <= panelX1;
    }

    /** a button added by the air and naval layers */
    public static void button(Consumer<Object> add, int x, int y, int w, int h, String label, String tip, Runnable act, boolean on) {
        add.accept(new Btn(x, y, w, h, label, tip, act, on));
    }

    public static boolean busy() {
        return RegionTools.busy() || pending != null || pendingGunMark || pendingOp != null || !Double.isNaN(boxX) || NavyMapUi.busy() || AirMapUi.busy()
                || tool != Tool.NONE || dragMarker != null || rightDrag;
    }

    static CompoundTag tag(Tag t) { return (CompoundTag) t; }
}
