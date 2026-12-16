package dev.octocraft.client.army;

import dev.octocraft.client.ClientState;
import dev.octocraft.client.army.ClientArmy.Unit;
import dev.octocraft.war.Command;
import dev.octocraft.war.Drill;
import dev.octocraft.war.Order;
import dev.octocraft.war.UnitType;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The commander's map's tactical controls (docs/TACTICS.md): each counter's facing (an arrow on its edge), drill
 * formation (a code over it) and morale (a dot); the selected units' queued orders as numbered markers; the drill
 * bar (formations, limber, fire, ammunition, guard, order, run, face, detach, rejoin); the unit cards; the detach and
 * rejoin entries of a unit's menu; and the tactical hotkeys.
 */
final class TacticsUi {
    private TacticsUi() {}

    private static final int TEXT = dev.octocraft.client.Theme.KHAKI, DIM = dev.octocraft.client.Theme.DIM, GOLD = dev.octocraft.client.Theme.BRASS;

    // ------------------------------------------------------------------------------------------------ the counters

    static int moraleColour(String morale) {
        return switch (morale) {
            case "Routing" -> 0xFFE03020;
            case "Wavering" -> 0xFFE0C020;
            case "Shattered" -> 0xFF808080;
            default -> 0xFF4CC24C;
        };
    }

    /** "L" / "Sq·Dp" / "C…" (… while forming): the codes of the formations its arms stand in */
    static String codes(Unit u) {
        StringBuilder b = new StringBuilder();
        for (Drill.Arm a : Drill.Arm.values()) {
            if (!u.has(a)) continue;
            Drill.Form f = u.form(a);
            if (f == null) continue;
            if (!b.isEmpty()) b.append('·');
            b.append(f.code);
            if (u.forming(a)) b.append('…');
        }
        return b.toString();
    }

    /** the facing arrow on the counter's edge, the formation codes over it, the morale dot, a detachment's mark */
    static void decorate(GuiGraphics g, Font font, ArmyMapUi.View v, Unit u, float[] p, float sc, float t) {
        double yaw = Math.toRadians(u.facing);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);
        float[] q = v.unit(u.x(t) + fx * 30, u.z(t) + fz * 30);
        if (q != null) {
            float dx = q[0] - p[0], dy = q[1] - p[1], l = (float) Math.max(1e-3, Math.hypot(dx, dy));
            dx /= l; dy /= l;
            float r0 = 12 * sc, r1 = 19 * sc;
            boolean held = u.own != null && u.own.getBoolean("faceHeld");
            Draw.arrow(g, p[0] + dx * r0, p[1] + dy * r0, p[0] + dx * r1, p[1] + dy * r1, 1.6f * sc, held ? 0xFF60C0FF : 0xFFFFFFFF);
        }
        String morale = u.seen("morale");
        Draw.disc(g, p[0] - 15 * sc, p[1] - 7 * sc, 2.2f * sc, moraleColour(morale.isEmpty() ? "Steady" : morale));
        if (u.tag.getBoolean("det")) Draw.dashed(g, p[0] - 14 * sc, p[1] + 10 * sc, p[0] + 14 * sc, p[1] + 10 * sc, 1, 2, 0xFFFFE060);
        if (sc >= 0.7f) {
            String c = codes(u);
            if (!c.isEmpty()) {
                int w = font.width(c);
                int x = (int) (p[0] - w / 2f), y = (int) (p[1] - 10 * sc - 10);
                g.fill(x - 1, y - 1, x + w + 1, y + 8, 0xC0101010);
                g.drawString(font, c, x, y, c.contains("…") ? 0xFFFFB040 : 0xFFE8E4D8, false);
            }
        }
    }

    /** the counter's tooltip lines about the drill */
    static void tooltip(List<String> lines, Unit u) {
        String morale = u.seen("morale");
        if (!morale.isEmpty()) lines.add("Morale: " + morale + (u.own != null ? "   " + Drill.fatigue(u.own.getFloat("fatigue")) : ""));
        for (Drill.Arm a : Drill.Arm.values()) {
            if (!u.has(a)) continue;
            Drill.Form f = u.form(a);
            if (f == null) continue;
            String arm = switch (a) { case FOOT -> "Foot"; case HORSE -> "Horse"; case GUNS -> "Guns"; };
            lines.add(arm + ": " + f.title + (u.forming(a) ? " (forming)" : "") + " — " + f.help);
        }
        if (u.own != null) {
            Drill.Fire fire = dev.octocraft.war.Doctrine.parse(Drill.Fire.class, u.own.getString("fire"), Drill.Fire.BY_RANK);
            Drill.Ammo ammo = dev.octocraft.war.Doctrine.parse(Drill.Ammo.class, u.own.getString("ammo"), Drill.Ammo.AUTO);
            lines.add(fire.title + (u.has(Drill.Arm.GUNS) ? "   guns: " + ammo.title : "") + (u.own.getBoolean("guard") ? "   guard" : "")
                    + (u.own.getBoolean("loose") ? "   loose order" : ""));
            Order o = Order.fromTag(u.own.getCompound("order"));
            List<Order> chain = o.chain();
            if (chain.size() > 1) {
                StringBuilder b = new StringBuilder("Queue:");
                for (int i = 0; i < chain.size() && i < 6; i++) b.append(' ').append(i + 1).append('.').append(label(chain.get(i)));
                lines.add(b.toString());
            }
        }
        if (u.tag.getBoolean("det")) lines.add("A detachment" + (u.own != null && parent(u) != null ? " of " + parent(u).name : ""));
    }

    static Unit parent(Unit u) {
        if (u.own == null || !u.own.hasUUID("parent")) return null;
        return ClientArmy.UNITS.get(u.own.getUUID("parent"));
    }

    // ------------------------------------------------------------------------------------------------ the queue

    /** a queued order's marker on the map */
    record Marker(Unit unit, int index, float x, float y) {}

    static final List<Marker> MARKERS = new ArrayList<>();

    /** the short label of an order: "Move", "Attack", "Hold 30s", "Line" */
    static String label(Order o) {
        return switch (o.type) {
            case DRILL -> { Drill.Form f = Drill.Form.parse(o.arg, null); yield f == null ? "Form" : f.title; }
            case HOLD -> o.secs > 0 ? "Hold " + o.secs + "s" : "Hold";
            default -> o.type.title;
        };
    }

    static String icon(Order o) {
        return switch (o.type) {
            case MOVE -> "M"; case ATTACK -> "A"; case CHARGE -> "C"; case HOLD -> "H"; case DEFEND_LINE -> "D"; case FALL_BACK -> "F";
            case REDEPLOY -> "R"; case PATROL -> "P"; case SCREEN -> "S"; case RESERVE -> "Rs"; case FIRE_MISSION -> "G"; case SUPPORT -> "Sp";
            case REJOIN -> "J"; case STATION -> "B"; case RESUPPLY -> "+";
            case DRILL -> { Drill.Form f = Drill.Form.parse(o.arg, null); yield f == null ? "?" : f.code; }
        };
    }

    /** numbered markers at each step of a selected unit's queue (the lines between them are ArmyMapUi's) */
    static void queue(GuiGraphics g, Font font, ArmyMapUi.View v, Unit u, float t) {
        if (u.own == null) return;
        Order o = Order.fromTag(u.own.getCompound("order"));
        List<Order> chain = o.chain();
        if (chain.size() <= 1 && o.type != Order.Type.HOLD) {
            // a single order: its end still gets a marker, to drag it
        }
        double[] prev = {u.x(t), u.z(t)};
        int stack = 0;
        for (int i = 0; i < chain.size(); i++) {
            Order step = chain.get(i);
            double[] at = step.last();
            if (at == null) { at = prev; stack++; } else stack = 0;
            float[] q = v.screen(at[0], at[1]);
            prev = at;
            if (q == null) continue;
            if (chain.size() == 1 && (step.type == Order.Type.HOLD || step.points.isEmpty())) continue;
            float x = q[0] + stack * 11, y = q[1] - 9;
            String s = (i + 1) + icon(step);
            int w = font.width(s) + 4;
            g.fill((int) x - w / 2, (int) y - 5, (int) x + w / 2, (int) y + 5, i == 0 ? 0xE0806020 : 0xE0283038);
            g.renderOutline((int) x - w / 2, (int) y - 5, w, 10, 0xFFFFE060);
            g.drawString(font, s, (int) x - w / 2 + 2, (int) y - 4, 0xFFFFFFFF, false);
            MARKERS.add(new Marker(u, i, x, y));
        }
    }

    static Marker markerAt(double mx, double my) {
        for (int i = MARKERS.size() - 1; i >= 0; i--) {
            Marker m = MARKERS.get(i);
            if (Math.abs(mx - m.x()) <= 9 && Math.abs(my - m.y()) <= 6) return m;
        }
        return null;
    }

    static void markerMenu(Marker m, double mx, double my) {
        Order o = Order.fromTag(m.unit().own.getCompound("order"));
        List<Order> chain = o.chain();
        if (m.index() >= chain.size()) return;
        var menu = dev.octocraft.client.ui.ContextMenu.titled(m.unit().name + " · step " + (m.index() + 1) + ": " + label(chain.get(m.index())))
                .item(m.index() == 0 ? "Skip this order" : "Remove this step", "Take it out of the queue (the rest move up)",
                        () -> ClientArmy.send(Command.Op.UNQUEUE.ordinal(), List.of(m.unit()), List.of(), String.valueOf(m.index()), false))
                .item("Clear the queue", "Keep the order in hand, drop everything after it",
                        () -> ClientArmy.send(Command.Op.UNQUEUE.ordinal(), List.of(m.unit()), List.of(), "all", false));
        menu.openAt(mx, my);
    }

    // ------------------------------------------------------------------------------------------------ the drill bar

    /** sends a formation change (queued with shift: it happens when the order before it is done) */
    static void drill(List<Unit> sel, String form) {
        ClientArmy.send(Command.Op.DRILL.ordinal(), sel, List.of(), form, Screen.hasShiftDown());
    }

    private static boolean any(List<Unit> sel, Drill.Arm a) {
        for (Unit u : sel) if (u.has(a)) return true;
        return false;
    }

    private static boolean all(List<Unit> sel, java.util.function.Predicate<Unit> p) {
        for (Unit u : sel) if (!p.test(u)) return false;
        return !sel.isEmpty();
    }

    /** the drill bar: one row of buttons from x across w */
    static void bar(int x, int y, int w, List<Unit> sel) {
        List<Object[]> b = new ArrayList<>();       // label, tip, action, on
        boolean foot = any(sel, Drill.Arm.FOOT), horse = any(sel, Drill.Arm.HORSE), guns = any(sel, Drill.Arm.GUNS);
        for (Drill.Form f : new Drill.Form[] {Drill.Form.LINE, Drill.Form.COLUMN, Drill.Form.SQUARE, Drill.Form.SKIRMISH}) {
            if (!foot && !(horse && (f == Drill.Form.LINE || f == Drill.Form.COLUMN))) continue;
            String key = MapKeys.name(switch (f) { case LINE -> MapKeys.LINE; case COLUMN -> MapKeys.COLUMN; case SQUARE -> MapKeys.SQUARE; default -> MapKeys.SKIRMISH; });
            String extra = f == Drill.Form.LINE && horse ? "\nHorse: " + Drill.Form.CHARGE.title + " — " + Drill.Form.CHARGE.help
                    : f == Drill.Form.COLUMN && horse ? "\nHorse: " + Drill.Form.HORSE_COLUMN.help : "";
            String no = null, how = null;                       // square and skirmish need the right companies (UnitProfile)
            for (Unit u : sel)
                for (dev.octocraft.war.Division d : dev.octocraft.client.ClientState.snapshot.divisions)
                    if (d.id.equals(u.id)) { if (no == null) no = Drill.refusal(d, f); how = dev.octocraft.war.Manual.of(d).title; }
            b.add(new Object[] {f == Drill.Form.SKIRMISH ? "Skirm." : f.title, f.title + " (" + key + ", " + f.secs + " s to form): " + f.help + extra + "\nShift: after the queued orders"
                    + (how == null ? "" : "\nManual: " + how) + (no == null ? "" : "\n§c" + no),
                    (Runnable) () -> drill(sel, f.name()), all(sel, u -> u.form(f.arm) == f || f == Drill.Form.LINE && u.form(Drill.Arm.HORSE) == Drill.Form.CHARGE && !u.has(Drill.Arm.FOOT))});
        }
        if (guns) {
            boolean lim = all(sel, u -> !u.has(Drill.Arm.GUNS) || u.form(Drill.Arm.GUNS) == Drill.Form.LIMBERED);
            b.add(new Object[] {lim ? "Unlimber" : "Limber", (lim ? Drill.Form.UNLIMBERED : Drill.Form.LIMBERED).title + " (" + MapKeys.name(MapKeys.LIMBER) + ", "
                    + (lim ? Drill.Form.UNLIMBERED : Drill.Form.LIMBERED).secs + " s): " + (lim ? Drill.Form.UNLIMBERED : Drill.Form.LIMBERED).help,
                    (Runnable) () -> drill(sel, "LIMBER"), false});
            Drill.Ammo cur = dev.octocraft.war.Doctrine.parse(Drill.Ammo.class, sel.getFirst().get("ammo"), Drill.Ammo.AUTO);
            b.add(new Object[] {cur.title.split(" ")[0] + " ▾", "The guns' shot: " + cur.title + " — " + cur.help + "\nClick to choose", (Runnable) () -> {
                List<dev.octocraft.client.ui.Choice<Drill.Ammo>> c = new ArrayList<>();
                for (Drill.Ammo a : Drill.Ammo.values()) c.add(new dev.octocraft.client.ui.Choice<>(a, a.title, true, a.title + ": " + a.help));
                double[] m = mouse();
                dev.octocraft.client.ui.Dropdown.openBelow((int) m[0], (int) m[1], 110, 14, c, cur,
                        a -> ClientArmy.send(Command.Op.AMMO.ordinal(), sel, List.of(), a.name(), false));
            }, false});
        }
        Drill.Fire fire = dev.octocraft.war.Doctrine.parse(Drill.Fire.class, sel.getFirst().get("fire"), Drill.Fire.BY_RANK);
        b.add(new Object[] {fire == Drill.Fire.BY_RANK ? "By rank" : "At will", fire.title + " (" + MapKeys.name(MapKeys.FIRE_MODE) + " toggles): " + fire.help,
                (Runnable) () -> ClientArmy.send(Command.Op.FIRE.ordinal(), sel, List.of(), fire == Drill.Fire.BY_RANK ? "AT_WILL" : "BY_RANK", false), false});
        boolean hold = all(sel, u -> u.get("roe").equals("HOLD_FIRE"));
        b.add(new Object[] {"Hold fire", "Hold fire (" + MapKeys.name(MapKeys.HOLD_FIRE) + " toggles): silent and hidden until told to fire",
                (Runnable) () -> ClientArmy.send(Command.Op.ROE.ordinal(), sel, List.of(), hold ? "FIRE_AT_WILL" : "HOLD_FIRE", false), hold});
        boolean guard = all(sel, u -> u.own.getBoolean("guard"));
        b.add(new Object[] {"Guard", "Guard mode (" + MapKeys.name(MapKeys.GUARD) + "): holds its ground, never advances or gives chase by itself, stands until it breaks",
                (Runnable) () -> ClientArmy.send(Command.Op.GUARD.ordinal(), sel, List.of(), guard ? "off" : "on", false), guard});
        boolean loose = all(sel, u -> u.own.getBoolean("loose"));
        b.add(new Object[] {"Loose", "Loose order (" + MapKeys.name(MapKeys.LOOSE) + "): -25% casualties from fire and guns, -15% fire, -20% melee, cavalry hits it 25% harder",
                (Runnable) () -> ClientArmy.send(Command.Op.SPACING.ordinal(), sel, List.of(), loose ? "off" : "on", false), loose});
        boolean run = all(sel, u -> Order.fromTag(u.own.getCompound("order")).run);
        b.add(new Object[] {"Run", "At the double (" + MapKeys.name(MapKeys.RUN) + ", or double right-click): x" + Drill.RUN_SPEED + " speed, but the men tire fast and tired men fight worse",
                (Runnable) () -> ClientArmy.send(Command.Op.RUN.ordinal(), sel, List.of(), run ? "off" : "on", false), run});
        b.add(new Object[] {"Face", "Face (" + MapKeys.name(MapKeys.FACE) + "): click the point to face. Or right-drag to move: the drag sets the facing and frontage at the destination",
                (Runnable) ArmyMapUi::pendingFace, ArmyMapUi.facing()});
        b.add(new Object[] {"Charge", "Charge (" + MapKeys.name(MapKeys.CHARGE) + "): click an enemy. The run-up builds momentum (" + Drill.CHARGE_IMPACT_HORSE + "x for horse, "
                + Drill.CHARGE_IMPACT_FOOT + "x for foot, fading in " + Math.round(Drill.CHARGE_FADE) + " s). Horse can't break a formed square.",
                (Runnable) () -> ArmyMapUi.pendingCharge(), ArmyMapUi.charging()});
        if (sel.size() == 1) {
            Unit u = sel.getFirst();
            b.add(new Object[] {"Detach ▾", "Split off a detachment: its own counter, orders and soldiers, a fair share of the men and supplies",
                    (Runnable) () -> { double[] m = mouse(); detachMenu(u, m[0], m[1]); }, false});
            Unit par = parent(u);
            if (par != null) b.add(new Object[] {"Rejoin", "Rejoin " + par.name + " (it marches there first if it is more than "
                    + Math.round(Drill.REJOIN_RANGE) + " blocks off; shift: after the queued orders)",
                    (Runnable) () -> ClientArmy.send(Command.Op.MERGE.ordinal(), sel, List.of(), "", Screen.hasShiftDown()), false});
        } else if (sel.size() >= 2) {
            b.add(new Object[] {"Form front", "Form a line on a front: click its two ends; the selected units spread along it side by side, facing outward",
                    (Runnable) ArmyMapUi::pendingFront, ArmyMapUi.fronting()});
        }
        // all in one row when each gets 28 px; otherwise the last ones go in a "More" menu so the row stays in the panel
        for (int i = 0; i < b.size(); i++)                       // the charge up front, never in "More"
            if (b.get(i)[0].equals("Charge")) { b.add(Math.min(i, foot ? 4 : horse ? 2 : 0), b.remove(i)); break; }
        int fit = Math.max(2, (w + 2) / 46);
        List<Object[]> rest = new ArrayList<>();
        if (b.size() > fit) {
            rest.addAll(b.subList(fit - 1, b.size()));
            b = new ArrayList<>(b.subList(0, fit - 1));
            List<Object[]> more = rest;
            b.add(new Object[] {"More ▾", "The rest of the drill: " + String.join(", ", more.stream().map(o -> (String) o[0]).toList()), (Runnable) () -> {
                double[] m = mouse();
                var menu = dev.octocraft.client.ui.ContextMenu.create();
                for (Object[] o : more) menu.item((Boolean) o[3] ? "» " + o[0] : (String) o[0], ((String) o[1]).replaceAll("§.", ""), (Runnable) o[2]);
                menu.openAt(m[0], m[1]);
            }, false});
        }
        int bw = (w - (b.size() - 1) * 2) / Math.max(1, b.size());
        for (Object[] o : b) {
            ArmyMapUi.btn(x, y, bw, 14, (String) o[0], (String) o[1], (Runnable) o[2], (Boolean) o[3]);
            x += bw + 2;
        }
    }

    private static double[] mouse() {
        var mc = net.minecraft.client.Minecraft.getInstance();
        double s = mc.getWindow().getGuiScale();
        return new double[] {mc.mouseHandler.xpos() / s, mc.mouseHandler.ypos() / s};
    }

    // ------------------------------------------------------------------------------------------------ detach and rejoin

    /** the units in a unit's tag: slot, unit type */
    static List<Object[]> units(Unit u) {
        List<Object[]> out = new ArrayList<>();
        if (u.own == null) return out;
        for (String part : u.own.getString("units").split(",")) {
            int c = part.indexOf(':');
            if (c < 0) continue;
            UnitType t = UnitType.get(part.substring(c + 1));
            if (t == null || !Drill.fighting(t)) continue;
            try { out.add(new Object[] {Integer.parseInt(part.substring(0, c)), t}); } catch (NumberFormatException ignored) {}
        }
        return out;
    }

    static void detachMenu(Unit u, double mx, double my) {
        var m = dev.octocraft.client.ui.ContextMenu.titled("Detach from " + u.name);
        entries(m, u);
        m.openAt(mx, my);
    }

    /** the detach and rejoin entries for a unit's menu */
    static void entries(dev.octocraft.client.ui.ContextMenu m, Unit u) {
        List<Object[]> units = units(u);
        String why = units.size() < 2 ? "It is down to one unit: it can't be split further" : null;
        for (Drill.Arm a : Drill.Arm.values()) {
            if (!u.has(a)) continue;
            String label = switch (a) { case FOOT -> "Detach the infantry"; case HORSE -> "Detach the cavalry"; case GUNS -> "Detach the guns"; };
            boolean ok = why == null && units.stream().anyMatch(x -> Drill.arm((UnitType) x[1]) != a);
            m.item(label, ok, ok ? "All its " + a.name().toLowerCase() + " as a detachment of their own" : "That is all it has: there would be nothing left",
                    () -> ClientArmy.send(Command.Op.SPLIT.ordinal(), List.of(u), List.of(), "ARM:" + a.name(), false));
        }
        m.item("Detach a unit…", why == null, why, () -> {
            double[] p = mouse();
            var sub = dev.octocraft.client.ui.ContextMenu.titled("Detach which unit?");
            int k = 0;
            for (Object[] x : units) {
                int slot = (Integer) x[0];
                UnitType t = (UnitType) x[1];
                sub.item(++k + ". " + t.name(), t.description(), () -> ClientArmy.send(Command.Op.SPLIT.ordinal(), List.of(u), List.of(), "UNIT:" + slot, false));
            }
            sub.openAt(p[0], p[1]);
        });
        m.item("Split in two", why == null, why == null ? "Half its fighting units as a detachment (the staff and trains stay with the larger half)" : why,
                () -> ClientArmy.send(Command.Op.SPLIT.ordinal(), List.of(u), List.of(), "HALF", false));
        Unit par = parent(u);
        if (par != null) m.item("Rejoin " + par.name, "March to it and rejoin it (shift: after the queued orders)",
                () -> ClientArmy.send(Command.Op.MERGE.ordinal(), List.of(u), List.of(), "", Screen.hasShiftDown()));
    }

    // ------------------------------------------------------------------------------------------------ the unit cards

    /** the cards: the selection's army (its army group, or its divisions and their detachments) */
    static List<Unit> cardUnits(List<Unit> sel) {
        Set<Unit> out = new LinkedHashSet<>();
        String group = sel.getFirst().get("group");
        Set<UUID> roots = new java.util.HashSet<>();
        for (Unit u : sel) roots.add(u.own != null && u.own.hasUUID("parent") ? u.own.getUUID("parent") : u.id);
        for (Unit u : ClientArmy.UNITS.values()) {
            if (u.own == null) continue;
            UUID root = u.own.hasUUID("parent") ? u.own.getUUID("parent") : u.id;
            if (!group.isEmpty() ? group.equals(u.get("group")) : roots.contains(root)) out.add(u);
        }
        out.addAll(sel);
        return new ArrayList<>(out);
    }

    static final int CARD_W = 58, CARD_H = 30;

    /** draws the cards along y (their top), centred on x0..x1; returns how many were drawn */
    static int cards(GuiGraphics g, Font font, List<Unit> sel, int x0, int x1, int y, int mx, int my) {
        List<Unit> units = cardUnits(sel);
        int fit = Math.max(1, (x1 - x0) / (CARD_W + 2));
        // more than fit: the last place shows "+N" (its tip names the rest; the division list has them all)
        boolean over = units.size() > fit;
        int n = over ? Math.max(0, fit - 1) : units.size();
        int all = over ? fit : n;
        int x = x0 + ((x1 - x0) - all * (CARD_W + 2)) / 2;
        for (int i = 0; i < n; i++) {
            Unit u = units.get(i);
            boolean on = ClientArmy.SELECTED.contains(u.id);
            g.fill(x, y, x + CARD_W, y + CARD_H, on ? 0xF0403018 : 0xE0182028);
            g.renderOutline(x, y, CARD_W, CARD_H, on ? 0xFFFFE060 : 0xFF5A5040);
            g.drawString(font, MapKeys.ellipsis(font, u.name, CARD_W - 4), x + 2, y + 2, on ? GOLD : TEXT, false);
            g.drawString(font, codes(u), x + 2, y + 11, 0xFFE8E4D8, false);
            String men = String.valueOf(u.men);
            g.drawString(font, men, x + CARD_W - 2 - font.width(men), y + 11, DIM, false);
            // morale (organisation) and ammunition bars
            int bw = CARD_W - 4;
            g.fill(x + 2, y + 21, x + 2 + bw, y + 24, 0xFF101010);
            g.fill(x + 2, y + 21, x + 2 + Math.round(bw * Math.max(0, Math.min(1, u.org))), y + 24, moraleColour(u.seen("morale")));
            g.fill(x + 2, y + 25, x + 2 + bw, y + 28, 0xFF101010);
            g.fill(x + 2, y + 25, x + 2 + Math.round(bw * Math.max(0, Math.min(1, u.own == null ? 0 : u.own.getFloat("supply")))), y + 28, 0xFFE0A030);
            final Unit uu = u;
            ArmyMapUi.region(x, y, CARD_W, CARD_H, () -> {
                if (Screen.hasControlDown() || Screen.hasShiftDown()) { if (!ClientArmy.SELECTED.remove(uu.id)) ClientArmy.SELECTED.add(uu.id); }
                else { ClientArmy.SELECTED.clear(); ClientArmy.SELECTED.add(uu.id); }
            }, p -> ArmyMapUi.unitMenu(uu, p[0], p[1]));
            if (mx >= x && mx < x + CARD_W && my >= y && my < y + CARD_H) {
                List<String> lines = new ArrayList<>();
                lines.add(u.name + " · " + u.men + " men");
                tooltip(lines, u);
                lines.add("Morale " + Math.round(u.org * 100) + "%   ammunition " + Math.round((u.own == null ? 0 : u.own.getFloat("supply")) * 100) + "%");
                lines.add("Click: select   ctrl/shift-click: add   right-click: orders");
                dev.octocraft.client.ui.Tips.show(String.join("\n", lines));
            }
            x += CARD_W + 2;
        }
        if (over) {
            int left = units.size() - n;
            g.fill(x, y, x + CARD_W, y + CARD_H, 0xE0182028);
            g.renderOutline(x, y, CARD_W, CARD_H, 0xFF5A5040);
            String s = "+" + left + " more";
            g.drawString(font, s, x + (CARD_W - font.width(s)) / 2, y + 11, DIM, false);
            if (mx >= x && mx < x + CARD_W && my >= y && my < y + CARD_H) {
                StringBuilder t = new StringBuilder(left + " more in this army (all in the division list on the right):");
                for (int i = n; i < units.size() && i < n + 12; i++) t.append("\n").append(units.get(i).name);
                if (left > 12) t.append("\n…");
                dev.octocraft.client.ui.Tips.show(t.toString());
            }
            ArmyMapUi.region(x, y, CARD_W, CARD_H, () -> {}, null);
        }
        return all;
    }

    // ------------------------------------------------------------------------------------------------ hotkeys

    /**
     * the drill keys ({@link MapKeys}; by default L line, C column, Q square, K skirmish, U limber/unlimber (shift:
     * queued), Y fire by rank / at will, O hold fire, I guard, N loose order, J run, E face, Z charge, Backspace drop
     * the last queued order); ctrl+G group the selection, ctrl+U ungroup it
     */
    static boolean key(int key, int mods, List<Unit> sel) {
        boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
        if (ctrl && key == GLFW.GLFW_KEY_G) {
            java.util.TreeSet<String> used = new java.util.TreeSet<>();
            for (Unit u : ClientArmy.UNITS.values()) if (u.own != null) used.add(u.get("group"));
            int k = 1;
            while (used.contains("Group " + k)) k++;
            ClientArmy.send(Command.Op.GROUP.ordinal(), sel, List.of(), "Group " + k, false);
            ClientState.message(net.minecraft.network.chat.Component.literal(sel.size() + (sel.size() == 1 ? " division" : " divisions") + " formed into an army group: Group " + k + "."));
            return true;
        }
        if (ctrl && key == GLFW.GLFW_KEY_U) { ClientArmy.send(Command.Op.GROUP.ordinal(), sel, List.of(), "", false); return true; }
        if (ctrl) return false;
        if (MapKeys.is(MapKeys.LINE, key)) drill(sel, "LINE");
        else if (MapKeys.is(MapKeys.COLUMN, key)) drill(sel, "COLUMN");
        else if (MapKeys.is(MapKeys.SQUARE, key)) drill(sel, "SQUARE");
        else if (MapKeys.is(MapKeys.SKIRMISH, key)) drill(sel, "SKIRMISH");
        else if (MapKeys.is(MapKeys.LIMBER, key)) drill(sel, "LIMBER");
        else if (MapKeys.is(MapKeys.FIRE_MODE, key)) ClientArmy.send(Command.Op.FIRE.ordinal(), sel, List.of(), "", false);
        else if (MapKeys.is(MapKeys.HOLD_FIRE, key)) ClientArmy.send(Command.Op.ROE.ordinal(), sel, List.of(),
                all(sel, u -> u.get("roe").equals("HOLD_FIRE")) ? "FIRE_AT_WILL" : "HOLD_FIRE", false);
        else if (MapKeys.is(MapKeys.GUARD, key)) ClientArmy.send(Command.Op.GUARD.ordinal(), sel, List.of(), "toggle", false);
        else if (MapKeys.is(MapKeys.LOOSE, key)) ClientArmy.send(Command.Op.SPACING.ordinal(), sel, List.of(), "toggle", false);
        else if (MapKeys.is(MapKeys.RUN, key)) ClientArmy.send(Command.Op.RUN.ordinal(), sel, List.of(), "toggle", false);
        else if (MapKeys.is(MapKeys.FACE, key)) ArmyMapUi.pendingFace();
        else if (MapKeys.is(MapKeys.CHARGE, key)) ArmyMapUi.pendingCharge();
        else if (MapKeys.is(MapKeys.UNQUEUE, key)) {
            for (Unit u : sel) {
                Order o = Order.fromTag(u.own.getCompound("order"));
                if (!o.then.isEmpty()) ClientArmy.send(Command.Op.UNQUEUE.ordinal(), List.of(u), List.of(), String.valueOf(o.then.size()), false);
            }
        } else return false;
        return true;
    }
}
