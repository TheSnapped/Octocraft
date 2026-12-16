package dev.octocraft.client.army;

import dev.octocraft.client.ClientState;
import dev.octocraft.client.ClientTowns;
import dev.octocraft.client.army.ClientArmy.Unit;
import dev.octocraft.client.ui.ContextMenu;
import dev.octocraft.war.ArmyQuality;
import dev.octocraft.war.ArmyService;
import dev.octocraft.war.Barracks;
import dev.octocraft.war.Division;
import dev.octocraft.war.DivisionTemplate;
import dev.octocraft.war.Drill;
import dev.octocraft.war.General;
import dev.octocraft.war.Logistics;
import dev.octocraft.war.Order;
import dev.octocraft.war.UnitType;
import dev.octocraft.world.Nation;
import dev.octocraft.world.TownRecord;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The barracks on the commander's map (war.Barracks): a badge on every own barracks town (divisions stationed there,
 * men / beds; hover lists them, click opens the barracks list, right-click its menu), the unit details panel (any own
 * division: who, what, how strong, supplied, paid, where and doing what, its orders; with station / transfer / muster /
 * return-when-idle / Army screen) and the barracks list (each barracks, its beds and who is in it; drag a division
 * onto another barracks to move it there, or use its menu).
 */
public final class BarracksUi {
    private BarracksUi() {}

    /** the division whose details are shown (null: none) */
    @Nullable public static UUID detail;
    /** the barracks list is open */
    public static boolean listOpen;
    /** a division being dragged in the barracks list, and the barracks headers it may be dropped on (town, x, y, w, h) */
    @Nullable private static UUID dragDiv;
    private static final List<Object[]> DROPS = new ArrayList<>();

    private static final int BG = dev.octocraft.client.Theme.PANEL_DEEP, EDGE = dev.octocraft.client.Theme.EDGE, GOLD = dev.octocraft.client.Theme.BRASS,
            TEXT = dev.octocraft.client.Theme.KHAKI, DIM = dev.octocraft.client.Theme.DIM, GREEN = 0xFF60C060, RED = 0xFFE06050;

    // ------------------------------------------------------------------------------------------- data

    /** my nation's towns with barracks */
    public static List<TownRecord> towns() {
        Nation n = ClientState.myNation();
        List<TownRecord> out = new ArrayList<>();
        if (n == null) return out;
        for (TownRecord t : ClientTowns.towns())
            if (n.id.equals(t.nation()) && Barracks.beds(ClientTowns.state(t.id())) > 0) out.add(t);
        return out;
    }

    public static int beds(UUID town) { return Barracks.beds(ClientTowns.state(town)); }

    /** beds free in the town for d (d may be null: free beds) */
    public static int room(UUID town, @Nullable Division d) { return beds(town) - Barracks.used(ClientState.snapshot, town, d); }

    public static List<Division> stationedAt(UUID town) {
        List<Division> out = new ArrayList<>();
        for (Division d : ClientState.snapshot.divisions) if (town.equals(d.station)) out.add(d);
        return out;
    }

    @Nullable
    public static Division division(UUID id) {
        for (Division d : ClientState.snapshot.divisions) if (d.id.equals(id)) return d;
        return null;
    }

    private static String townName(@Nullable UUID id) { return id == null ? "?" : ClientTowns.town(id).map(TownRecord::name).orElse("?"); }

    private static void send(ArmyService.Op op, String a, String b) {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.octocraft.network.OctoNetwork.ArmyRequest(op.ordinal(), a, b, List.of()));
    }

    /** where it is and what it is doing, in a few words */
    public static String where(Division d) {
        if (d.training()) return "Training in the barracks at " + townName(d.station != null ? d.station : d.home);
        if (d.railTo != null) return "On a troop train to " + townName(d.railTo);
        if (d.stationed()) return "Stationed at " + townName(d.station);
        if (!d.embarked.isEmpty()) return "Aboard a fleet";
        Unit u = ClientArmy.UNITS.get(d.id);
        Order o = u != null && u.own != null ? Order.fromTag(u.own.getCompound("order")) : d.order;
        if (d.routing || u != null && "ROUTED".equals(u.status)) return "Routing";
        if (ClientArmy.inBattle(d.id)) return "In battle";
        if (o.type == Order.Type.STATION) return "Marching to the barracks at " + townName(parse(o.arg));
        double[] to = o.last();
        double x = u != null ? u.x : d.x, z = u != null ? u.z : d.z;
        String at = dev.octocraft.war.Field.placeName(ClientTowns.towns(), x, z);
        if (o.type.moves() && to != null) return o.type.title + " to " + dev.octocraft.war.Field.placeName(ClientTowns.towns(), to[0], to[1]) + " (from " + at + ")";
        return o.type.title + " near " + at;
    }

    @Nullable
    private static UUID parse(String s) {
        try { return UUID.fromString(s); } catch (IllegalArgumentException e) { return null; }
    }

    // ------------------------------------------------------------------------------------------- menus

    /** "Station at…" / "Transfer to…": the barracks to choose from, with the beds each has free for these divisions */
    public static void stationMenu(List<Division> divs, double mx, double my) {
        if (divs.isEmpty()) return;
        boolean transfer = divs.stream().allMatch(Division::stationed);
        ContextMenu m = ContextMenu.titled(transfer ? "Transfer to…" : "Station at…");
        int men = 0;
        for (Division d : divs) men += d.men;
        String ids = String.join(",", divs.stream().map(d -> d.id.toString()).toList());
        List<TownRecord> ts = towns();
        if (ts.isEmpty()) m.header("No barracks: build one (Military buildings)");
        for (TownRecord t : ts) {
            int free = room(t.id(), divs.size() == 1 ? divs.getFirst() : null);
            boolean here = divs.size() == 1 && t.id().equals(divs.getFirst().station);
            boolean ok = !here && free >= (divs.size() == 1 ? divs.getFirst().men : men);
            String tip = here ? "It is stationed here." : ok ? "March there (or by troop train, from barracks the railway joins) and go into garrison."
                    : "Full: " + Math.max(0, free) + " beds free for " + men + " men.";
            m.item(t.name() + "  (" + Math.max(0, free) + " / " + beds(t.id()) + " beds free)", ok, tip, () -> send(ArmyService.Op.STATION, ids, t.id().toString()));
        }
        m.openAt(mx, my);
    }

    /** a division's barracks menu */
    public static void divisionMenu(Division d, double mx, double my) {
        boolean leader = ClientState.may(dev.octocraft.world.Council.Power.ARMY);
        String no = leader ? null : "Only the nation's leader commands the army.";
        ContextMenu m = ContextMenu.titled(d.name + " · " + d.men + " men")
                .item("Details", "The unit details panel", () -> detail = d.id)
                .item(d.stationed() ? "Transfer to…" : "Station at…", leader && !d.training() && d.parent == null,
                        no != null ? no : d.parent != null ? "A detachment: rejoin it first." : "Choose a barracks", () -> stationMenu(List.of(d), mx, my));
        if (d.stationed())
            m.item("Muster", leader && d.railTo == null, no != null ? no : "Bring it out to the field beside the barracks", () -> send(ArmyService.Op.MUSTER, d.id.toString(), ""));
        m.item((d.returnIdle ? "☑" : "☐") + " Return to barracks when idle", leader, no != null ? no
                        : "Once its orders are done and the fighting is over, it marches to the nearest barracks with room after " + Barracks.IDLE_RETURN + " s",
                () -> send(ArmyService.Op.RETURN_IDLE, d.id.toString(), "toggle"));
        m.separator();
        m.item("Open in the Army screen", () -> openArmyScreen());
        if (!d.stationed() && d.placed)
            m.item("Centre the map on it", () -> ArmyMapUi.focus.accept(new double[] {d.x, d.z}));
        m.openAt(mx, my);
    }

    /** a barracks town's menu */
    static void townMenu(TownRecord t, double mx, double my) {
        ContextMenu m = ContextMenu.titled("Barracks at " + t.name() + " · " + Math.max(0, room(t.id(), null)) + " / " + beds(t.id()) + " beds free");
        for (Division d : stationedAt(t.id())) m.item(d.name + " (" + d.men + ")", "Its details", () -> detail = d.id);
        List<Division> sel = new ArrayList<>();
        for (Unit u : ClientArmy.selectedUnits()) { Division d = division(u.id); if (d != null) sel.add(d); }
        if (!sel.isEmpty()) {
            String ids = String.join(",", sel.stream().map(d -> d.id.toString()).toList());
            int men = sel.stream().mapToInt(d -> d.men).sum();
            m.separator().item("Station the selection here (" + sel.size() + ")", ClientState.may(dev.octocraft.world.Council.Power.ARMY) && room(t.id(), null) >= men,
                    room(t.id(), null) >= men ? "March there and go into garrison" : "Not enough beds for " + men + " men",
                    () -> send(ArmyService.Op.STATION, ids, t.id().toString()));
        }
        m.separator().item("Barracks list", () -> listOpen = true)
                .item("Centre the map on it", () -> ArmyMapUi.focus.accept(new double[] {t.centre().getX(), t.centre().getZ()}));
        m.openAt(mx, my);
    }

    private static void openArmyScreen() {
        Minecraft mc = Minecraft.getInstance();
        dev.octocraft.client.ui.UiMemory.put("army.tab", 1);
        mc.setScreen(new dev.octocraft.client.ArmyScreen(mc.screen));
    }

    // ------------------------------------------------------------------------------------------- drawing

    /** the badges, then the details panel and the barracks list (with ArmyMapUi's buttons and regions) */
    static void render(GuiGraphics g, Font font, ArmyMapUi.View v, int mx, int my, int width, int height) {
        DROPS.clear();
        List<String> tip = null;
        for (TownRecord t : towns()) {
            float[] p = v.screen(t.centre().getX() + 0.5, t.centre().getZ() + 0.5);
            if (p == null || p[0] < -20 || p[1] < -20 || p[0] > width + 20 || p[1] > height + 20) continue;
            List<Division> in = stationedAt(t.id());
            String label = "⚑" + in.size();
            int w = font.width(label) + 6, x = (int) p[0] + 8, y = (int) p[1] - 16;
            int used = beds(t.id()) - room(t.id(), null);
            g.fill(x, y, x + w, y + 11, 0xE0283038);
            g.renderOutline(x, y, w, 11, in.isEmpty() ? EDGE : GOLD);
            g.drawString(font, label, x + 3, y + 2, in.isEmpty() ? DIM : GOLD, false);
            int bar = (int) Math.round((w - 2) * Math.min(1, used / (double) Math.max(1, beds(t.id()))));
            g.fill(x + 1, y + 9, x + 1 + bar, y + 10, used >= beds(t.id()) ? RED : GREEN);
            ArmyMapUi.region(x, y, w, 11, () -> { listOpen = true; if (in.size() == 1) detail = in.getFirst().id; }, q -> townMenu(t, q[0], q[1]));
            if (mx >= x && mx < x + w && my >= y && my < y + 11) {
                tip = new ArrayList<>();
                tip.add("Barracks at " + t.name() + ": " + used + " / " + beds(t.id()) + " beds");
                if (in.isEmpty()) tip.add("No division stationed here");
                for (Division d : in) tip.add("  " + d.name + " · " + d.men + " men" + (d.training() ? " (training)" : ""));
                tip.add("Click: the barracks list · right-click: its menu");
            }
        }
        if (detail != null) details(g, font, mx, my, width, height);
        if (listOpen) list(g, font, mx, my, width, height);
        if (tip != null) dev.octocraft.client.ui.Tips.show(String.join("\n", tip));
        if (dragDiv != null) {
            Division d = division(dragDiv);
            if (d != null) g.drawString(font, "→ " + d.name, mx + 8, my - 4, GOLD);
        }
    }

    private static final int PW = 236;

    /** the unit details panel */
    private static void details(GuiGraphics g, Font font, int mx, int my, int width, int height) {
        Division d = division(detail);
        if (d == null) { detail = null; return; }
        Unit u = ClientArmy.UNITS.get(d.id);
        List<String[]> rows = new ArrayList<>();                    // label, value (or a full line when the label is "")
        General gen = ArmyMapUi.commander(d.id);
        rows.add(new String[] {"General", gen == null ? "none" : (d.id.equals(gen.division) ? "" : "army of ") + gen.title()});
        DivisionTemplate tpl = null;
        for (DivisionTemplate t : ClientState.snapshot.templates) if (t.id.toString().equals(d.template)) tpl = t;
        rows.add(new String[] {"Design", tpl == null ? "(deleted)" : tpl.name});
        rows.add(new String[] {"Quality", ArmyQuality.parse(d.quality).label()});
        int men = u != null ? u.men : d.men;
        double org = u != null ? u.org : d.orgShare(), eq = u != null ? u.equipment : d.equipment;
        rows.add(new String[] {"Men", men + " of " + d.menRaised + " raised"});
        rows.add(new String[] {"Strength", Math.round(eq * 100) + "% equipped (" + Math.round(men * eq) + " effective)"});
        String arming = u != null && u.own != null ? u.own.getString("arming") : dev.octocraft.war.Rearm.readout(d);
        if (!arming.isEmpty()) rows.add(new String[] {"Arms", arming});
        rows.add(new String[] {"Organisation", Math.round(org * 100) + "% · morale " + Drill.morale(d)});
        rows.add(new String[] {"Formation", formation(d)});
        rows.add(new String[] {"Experience", d.grade() + " (" + Math.round(d.xp * 100) + "%)"});
        float sup = u != null && u.own != null ? u.own.getFloat("supply") : (float) d.supply;
        float food = u != null && u.own != null ? u.own.getFloat("food") : (float) d.food;
        float fod = u != null && u.own != null ? u.own.getFloat("fodder") : (float) d.fodder;
        rows.add(new String[] {"Supplies", Logistics.readout(sup, food, fod, Logistics.horses(d))});
        double pay = d.stats().upkeepPerDay() * Barracks.upkeep(d);
        rows.add(new String[] {"Upkeep", String.format("%.1f coins a day", pay) + (d.stationed() ? " (barracks x" + Barracks.UPKEEP + ")" : "")});
        rows.add(new String[] {"Status", where(d)});
        rows.add(new String[] {"Barracks", townName(d.home) + (d.returnIdle ? " · returns when idle" : "")});
        Order o = u != null && u.own != null ? Order.fromTag(u.own.getCompound("order")) : d.order;
        StringBuilder q = new StringBuilder();
        for (Order x : o.chain()) q.append(q.isEmpty() ? "" : " → ").append(x.type.title);
        rows.add(new String[] {"Orders", d.stationed() ? "in garrison" : q.toString()});
        // the units: how many of each, with their men
        Map<String, Integer> parts = new LinkedHashMap<>();
        for (String s : d.slots) if (!s.isEmpty()) parts.merge(s, 1, Integer::sum);
        ArmyQuality qual = ArmyQuality.parse(d.quality);
        List<String> units = new ArrayList<>();
        for (var e : parts.entrySet()) {
            UnitType ut = UnitType.get(e.getKey());
            String name = ut == null ? e.getKey() : ut.name();
            units.add(e.getValue() + "× " + name + (ut == null ? "" : " (" + e.getValue() * qual.men(ut.men()) + " men)"));
        }
        List<String> lines = new ArrayList<>();
        int lw = 70;
        for (String[] r : rows) {
            List<String> w = ArmyMapUi.wrap(font, r[1], PW - lw - 10);
            for (int i = 0; i < w.size(); i++) lines.add((i == 0 ? r[0] : "") + "\t" + w.get(i));
        }
        lines.add("\tUnits:");
        for (String s : units) for (String w : ArmyMapUi.wrap(font, s, PW - 20)) lines.add("\t  " + w);
        int x0 = 6, y0 = 46, h = 16 + lines.size() * 10 + 40;
        if (y0 + h > height - 20) h = Math.max(80, height - 20 - y0);         // never so short the buttons run into the name
        g.fill(x0, y0, x0 + PW, y0 + h, BG);
        g.renderOutline(x0, y0, PW, h, EDGE);
        dev.octocraft.client.Theme.line(g, font, d.name, PW - 24, x0 + 5, y0 + 4, GOLD, true);
        ArmyMapUi.btn(x0 + PW - 16, y0 + 2, 13, 12, "×", "Close the details", () -> detail = null, false);
        int y = y0 + 16;
        for (String l : lines) {
            if (y > y0 + h - 44) { g.drawString(font, "…", x0 + 5, y, DIM); break; }
            String[] p = l.split("\t", 2);
            if (!p[0].isEmpty()) g.drawString(font, p[0], x0 + 5, y, DIM);
            g.drawString(font, p[1], x0 + (p[0].isEmpty() && p[1].startsWith("Units") ? 5 : lw), y, TEXT);
            y += 10;
        }
        // actions
        boolean leader = ClientState.may(dev.octocraft.world.Council.Power.ARMY);
        String no = leader ? null : "Only the nation's leader commands the army.";
        int by = y0 + h - 34, bw = (PW - 14) / 3;
        final Division dd = d;
        ArmyMapUi.btn(x0 + 5, by, bw, 14, d.stationed() ? "Transfer to ▾" : "Station at ▾",
                no != null ? no : d.stationed() ? "Move it to another barracks: by troop train where the railway joins them, else it marches"
                        : "March it to a barracks and put it in garrison", () -> {
                    if (leader) stationMenu(List.of(dd), x0 + 5, by + 14);
                }, false);
        if (d.stationed())
            ArmyMapUi.btn(x0 + 7 + bw, by, bw, 14, "Muster", no != null ? no : "Bring it out to the field beside its barracks",
                    () -> { if (leader) send(ArmyService.Op.MUSTER, dd.id.toString(), ""); }, false);
        else
            ArmyMapUi.btn(x0 + 7 + bw, by, bw, 14, "Select", "Select it on the map and centre on it", () -> {
                ClientArmy.SELECTED.clear();
                ClientArmy.SELECTED.add(dd.id);
                ArmyMapUi.focus.accept(new double[] {u != null ? u.x : dd.x, u != null ? u.z : dd.z});
            }, false);
        ArmyMapUi.btn(x0 + 9 + 2 * bw, by, bw, 14, "Army screen", "Open the Army screen's division list", BarracksUi::openArmyScreen, false);
        ArmyMapUi.btn(x0 + 5, by + 16, PW - 10, 14, (d.returnIdle ? "☑" : "☐") + " Return to barracks when idle",
                no != null ? no : "Once its orders are done and the fighting is over (and it is not under a general's operation), it marches to the"
                        + " nearest barracks with room after " + Barracks.IDLE_RETURN + " s idle",
                () -> { if (leader) send(ArmyService.Op.RETURN_IDLE, dd.id.toString(), "toggle"); }, d.returnIdle);
        ArmyMapUi.region(x0, y0, PW, h, () -> {}, at -> divisionMenu(dd, at[0], at[1]));
    }

    private static String formation(Division d) {
        Unit u = ClientArmy.UNITS.get(d.id);
        Drill.Mix m = Drill.mix(d);
        List<String> f = new ArrayList<>();
        for (Drill.Arm a : Drill.Arm.values()) {
            if (!m.has(a)) continue;
            Drill.Form x = u != null ? u.form(a) : Drill.form(d, a);
            if (x != null) f.add(x.title);
        }
        return f.isEmpty() ? "-" : String.join(", ", f);
    }

    /** the barracks list: each barracks, its beds, who is in it */
    private static void list(GuiGraphics g, Font font, int mx, int my, int width, int height) {
        int x0 = detail != null ? 6 + PW + 4 : 6, y0 = 46, w = 190;
        List<TownRecord> ts = towns();
        List<Object[]> rows = new ArrayList<>();                    // town or division
        for (TownRecord t : ts) {
            rows.add(new Object[] {t});
            for (Division d : stationedAt(t.id())) rows.add(new Object[] {d});
            int out = 0;
            for (Division d : ClientState.snapshot.divisions) if (t.id().equals(d.home) && !d.stationed()) out++;
            if (out > 0) rows.add(new Object[] {"  + " + out + " in the field (beds kept)"});
        }
        int maxRows = Math.max(1, (height - y0 - 160) / 11);
        int shown = Math.min(rows.size(), maxRows);
        listScroll = Math.max(0, Math.min(listScroll, rows.size() - shown));
        boolean more = rows.size() > shown;
        int h = 18 + Math.max(1, shown) * 11 + 4 + (more ? 11 : 0);
        if (x0 + w > width - 4) x0 = Math.max(4, width - 4 - w);              // kept on the screen beside the details
        listBox[0] = x0; listBox[1] = y0; listBox[2] = x0 + w; listBox[3] = y0 + h;
        g.fill(x0, y0, x0 + w, y0 + h, BG);
        g.renderOutline(x0, y0, w, h, EDGE);
        g.drawString(font, "Barracks (" + ts.size() + ")", x0 + 5, y0 + 4, GOLD);
        ArmyMapUi.btn(x0 + w - 16, y0 + 2, 13, 12, "×", "Close the barracks list", () -> listOpen = false, false);
        int y = y0 + 17;
        if (ts.isEmpty()) g.drawString(font, "No barracks yet: build one in a town.", x0 + 5, y, DIM);
        for (int i = listScroll; i < listScroll + shown; i++) {
            Object o = rows.get(i)[0];
            if (o instanceof TownRecord t) {
                int used = beds(t.id()) - room(t.id(), null);
                String s = t.name() + "  " + used + "/" + beds(t.id());
                boolean over = mx >= x0 && mx < x0 + w && my >= y && my < y + 11;
                if (over && dragDiv != null) g.fill(x0 + 2, y - 1, x0 + w - 2, y + 10, 0x60806020);
                dev.octocraft.client.Theme.line(g, font, s, w - 10, x0 + 5, y, used >= beds(t.id()) ? RED : GOLD, true);
                DROPS.add(new Object[] {t, x0, y - 1, w, 11});
                ArmyMapUi.region(x0, y - 1, w, 11, () -> ArmyMapUi.focus.accept(new double[] {t.centre().getX(), t.centre().getZ()}),
                        q -> townMenu(t, q[0], q[1]));
            } else if (o instanceof Division d) {
                boolean sel = d.id.equals(detail);
                if (sel) g.fill(x0 + 2, y - 1, x0 + w - 2, y + 10, 0x40FFFFFF);
                String s = "  " + d.name + " · " + d.men + (d.training() ? " (training)" : d.railTo != null ? " (train)" : "");
                dev.octocraft.client.Theme.line(g, font, s, w - 10, x0 + 5, y, TEXT, true);
                ArmyMapUi.region(x0, y - 1, w, 11, () -> { detail = d.id; dragDiv = d.id; }, q -> divisionMenu(d, q[0], q[1]));
            } else g.drawString(font, (String) o, x0 + 5, y, DIM);
            y += 11;
        }
        if (more) g.drawString(font, "rows " + (listScroll + 1) + "-" + (listScroll + shown) + " of " + rows.size() + " (scroll for more)", x0 + 5, y, DIM);
    }

    /** the barracks list's scroll and its box this frame (x0, y0, x1, y1) */
    private static int listScroll;
    private static final int[] listBox = new int[4];

    /** the mouse wheel over the barracks list: true if taken */
    static boolean scrolled(double mx, double my, double dy) {
        if (!listOpen || mx < listBox[0] || mx >= listBox[2] || my < listBox[1] || my >= listBox[3]) return false;
        listScroll = Math.max(0, listScroll - (int) Math.signum(dy) * 2);
        return true;
    }

    // ------------------------------------------------------------------------------------------- dragging

    public static boolean dragging() { return dragDiv != null; }

    /** a division dragged in the barracks list dropped: onto another barracks, it is moved there */
    static boolean released(double mx, double my) {
        if (dragDiv == null) return false;
        UUID id = dragDiv;
        dragDiv = null;
        Division d = division(id);
        if (d == null) return false;
        for (Object[] r : DROPS) {
            int x = (int) r[1], y = (int) r[2], w = (int) r[3], h = (int) r[4];
            if (mx < x || mx >= x + w || my < y || my >= y + h) continue;
            TownRecord t = (TownRecord) r[0];
            if (t.id().equals(d.station)) return true;
            if (ClientState.may(dev.octocraft.world.Council.Power.ARMY)) send(ArmyService.Op.STATION, d.id.toString(), t.id().toString());
            return true;
        }
        return false;
    }
}
