package dev.octocraft.client.army;

import dev.octocraft.client.ClientState;
import dev.octocraft.client.MapOverlayRenderer;
import dev.octocraft.war.navy.Fleet;
import dev.octocraft.war.navy.Fleets;
import dev.octocraft.world.Nation;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The navy layer of the commander's map: every fleet you can see as a NATO counter (its biggest ship's symbol, the
 * strength bar under it), your selected fleets' mission areas, and a panel to form fleets, give missions (click
 * points on the map; shift-click adds more points to a patrol, raid, escort or strike area), embark the selected
 * divisions, land them, merge, rename and lay up. A fleet under an admiral shows his strip above the panel: his
 * operations (Hunt, Blockade, Escort, Bombard: click the objective on the map; Halt, Return) and his latest reports. A
 * right click on one of your fleets offers its menu (rename it or a ship, its admiral's orders, the Navy screen).
 */
public final class NavyMapUi {
    private NavyMapUi() {}

    public static final Set<String> SELECTED = new LinkedHashSet<>();
    private static Fleet.Mission pending;
    private static boolean pendingLand;
    private static final List<Double> PTS = new ArrayList<>();

    private static final int OP = 200;

    public static void render(GuiGraphics g, ArmyMapUi.View v, int mx, int my, int width, int height, Consumer<Object> add) {
        Font font = Minecraft.getInstance().font;
        WorldSnapshot s = ClientState.snapshot;
        Nation mine = ClientState.myNation();
        float sc = v.scale();
        List<CompoundTag> fleets = fleets();
        SELECTED.removeIf(id -> fleets.stream().noneMatch(f -> f.getString("id").equals(id) && f.getBoolean("own")));
        // mission areas of the selected fleets
        for (CompoundTag f : fleets) {
            if (!SELECTED.contains(f.getString("id"))) continue;
            float[] at = v.screen(f.getDouble("x"), f.getDouble("z"));
            float[] prev = at;
            for (Tag x : f.getList("points", Tag.TAG_COMPOUND)) {
                CompoundTag pt = (CompoundTag) x;
                float[] q = v.screen(pt.getDouble("x"), pt.getDouble("z"));
                if (q == null) continue;
                if (prev != null) Draw.dashed(g, prev[0], prev[1], q[0], q[1], 1.5f, 4, 0xC060C0FF);
                Draw.ring(g, q[0], q[1], 6, 6, 1.5f, 0xFF60C0FF);
                prev = q;
            }
        }
        // the minefields on our charts: ours, our allies', and the enemy's we have found
        for (Tag t : ClientArmy.mines) {
            CompoundTag m = (CompoundTag) t;
            float[] c = v.screen(m.getDouble("x"), m.getDouble("z")), e = v.screen(m.getDouble("x") + dev.octocraft.war.navy.Mines.RADIUS, m.getDouble("z"));
            if (c == null || e == null) continue;
            float r = Math.max(5, Math.abs(e[0] - c[0]));
            int col = m.getBoolean("own") ? 0xFF60C0FF : 0xFFFF5040;
            Draw.ring(g, c[0], c[1], r, r, 1, col);
            for (int i = 0; i < 7; i++)
                Draw.disc(g, c[0] + (float) Math.cos(i * 2.4) * r * (0.15f + 0.1f * i), c[1] + (float) Math.sin(i * 2.4) * r * (0.15f + 0.1f * i), Math.max(1, r * 0.05f), col);
            dev.octocraft.client.ui.Tips.region(mx, my, (int) (c[0] - r), (int) (c[1] - r), (int) (2 * r), (int) (2 * r),
                    (m.getBoolean("own") ? "Our minefield: " : "Enemy minefield: ") + m.getInt("n") + " mines"
                            + (m.getBoolean("own") ? "" : ". Destroyers, torpedo cruisers and corvettes sweep it: move them there."));
        }
        // points being placed
        float[] prev = null;
        for (int i = 0; i + 1 < PTS.size(); i += 2) {
            float[] q = v.screen(PTS.get(i), PTS.get(i + 1));
            if (q == null) continue;
            if (prev != null) Draw.line(g, prev[0], prev[1], q[0], q[1], 2, 0xC060C0FF);
            Draw.disc(g, q[0], q[1], 2.5f, 0xFF60C0FF);
            prev = q;
        }
        if (prev != null) Draw.dashed(g, prev[0], prev[1], mx, my, 1.2f, 3, 0x9060C0FF);
        // counters (fleets in a battle near enough to see are drawn ship by ship instead: NavyBattleUi)
        CompoundTag hover = null;
        Set<String> asShips = NavyBattleUi.fleetsAsShips(v);
        for (CompoundTag f : fleets) {
            if (asShips.contains(f.getString("id"))) continue;
            float[] p = v.screen(f.getDouble("x"), f.getDouble("z"));
            if (p == null || p[0] < -40 || p[1] < -40 || p[0] > width + 40 || p[1] > height + 40) continue;
            Nation n = s.nations.get(f.getUUID("nation"));
            int frame = n == null ? 0xFFD23B2E : 0xFF000000 | MapOverlayRenderer.relationColour(s, mine, n);
            float str = f.getFloat("strength");
            Draw.counter(g, p[0], p[1], sc, f.getString("symbol"), "", n == null ? 0x808080 : n.colour, frame, str, str,
                    SELECTED.contains(f.getString("id")), f.contains("fighting"), f.getString("status"));
            if (sc >= 0.9f) {
                String label = f.getString("name") + (f.contains("admiral") ? " ⚑" : "");
                g.drawString(font, label, (int) (p[0] - font.width(label) / 2f), (int) (p[1] + 13 * sc + 3), 0xFFFFFFFF, true);
            }
            if (Math.abs(mx - p[0]) < 14 * sc && Math.abs(my - p[1]) < 10 * sc) hover = f;
        }
        if (hover != null) {
            List<String> lines = new ArrayList<>();
            lines.add(hover.getString("name") + (hover.contains("admiral") ? " · " + hover.getString("admiral") : ""));
            lines.add(hover.getString("ships"));
            String flag = hover.getString("flagship");
            int shown = 0;
            for (Tag t : hover.getList("shipNames", Tag.TAG_STRING)) {
                String[] p = t.getAsString().split("\\|", 4);
                if (p.length < 4) continue;
                if (shown++ >= 6) { lines.add("  …"); break; }
                lines.add((p[0].equals(flag) ? "  ⚑ " : "  ") + p[1] + " (" + p[2] + ", " + p[3] + "%)");
            }
            if (hover.getBoolean("openSea")) lines.add("Monitors out of their depth: half speed, double coal");
            lines.add(title(hover.getString("mission")) + " · " + title(hover.getString("status")) + " · " + Math.round(hover.getFloat("strength") * 100) + " %");
            if (hover.getInt("capacity") > 0) lines.add("Divisions aboard: " + hover.getInt("embarked") + " / " + hover.getInt("capacity"));
            if (hover.contains("coal")) lines.add(hover.getBoolean("dead") ? "Out of coal: lying stopped"
                    : "Coal: " + Math.round(hover.getFloat("coal") * 100) + " % · range " + hover.getInt("range") + " blocks");
            dev.octocraft.client.ui.Tips.show(String.join("\n", lines));   // the shared tooltip box, kept on the screen
        }
        // the panel
        int pw = Math.min(560, width - 12), x0 = (width - pw) / 2, y0 = height - 60;
        g.flush();                                                     // the names on the map stay under the panel
        g.pose().translate(0, 0, 20);
        NavyBattleUi.render(g, v, mx, my, width, height, y0, add);
        stripTop = Integer.MAX_VALUE;
        dev.octocraft.client.Theme.panel(g, x0, y0, x0 + pw, height - 4, 0xFF2A1F16);
        List<String> sel = new ArrayList<>(SELECTED);
        String head = sel.isEmpty() ? "Navy: click a fleet to select it (shift adds), or form fleets from the warships in your ports"
                : sel.size() == 1 ? fleets.stream().filter(f -> f.getString("id").equals(sel.getFirst())).map(f -> f.getString("name") + ": " + f.getString("ships")).findFirst().orElse("")
                : sel.size() + " fleets selected";
        if (pending != null) head = title(pending.name()) + ": click the map" + (multi(pending) ? " (shift-click adds points, right-click to cancel)" : " (right-click to cancel)");
        if (pendingLand) head = "Land the divisions: click the beach";
        if (pendingBattle) head = "Give battle: click an enemy fleet near yours (right-click to cancel)";
        if (!NavyBattleUi.SHIPS.isEmpty())
            head = NavyBattleUi.SHIPS.size() + " ship" + (NavyBattleUi.SHIPS.size() == 1 ? "" : "s")
                    + " in battle: right-click the sea to sail there (drag for the heading), an enemy to attack; keys on the buttons";
        else if (sel.isEmpty() && NavyBattleUi.anyBattle()) head = "A sea battle is on: click your ships (ctrl adds, ctrl+A all) to command them; the rest fight under their admiral or captains";
        boolean form = !sel.isEmpty() && NavyBattleUi.SHIPS.isEmpty();
        int headW = pw - 12 - (form ? 246 : 140);                      // clear of the Formation, Navy… and Draw area buttons
        g.drawString(font, MapKeys.ellipsis(font, head, headW), x0 + 6, y0 + 5, dev.octocraft.client.Theme.PAPER, false);
        if (font.width(head) > headW) dev.octocraft.client.ui.Tips.region(mx, my, x0 + 6, y0 + 4, headW, 10, head);
        int bx = x0 + 6, by = y0 + 18;
        if (sel.size() == 1) admiralStrip(g, font, sel.getFirst(), x0, y0, pw, add);
        if (form) {
            var now = dev.octocraft.war.navy.Formation.of(fleets.stream().filter(f -> f.getString("id").equals(sel.getFirst())).map(f -> f.getString("formation")).findFirst().orElse(""));
            List<dev.octocraft.client.ui.Choice<dev.octocraft.war.navy.Formation>> all = new ArrayList<>();
            for (var o : dev.octocraft.war.navy.Formation.values()) all.add(new dev.octocraft.client.ui.Choice<>(o, o.title, true, o.tip));
            int fx = x0 + pw - 242, fy = y0 + 3;
            ArmyMapUi.button(add, fx, fy, 102, 12, now.title + " ▾", "Formation: how the fleet's ships sail together. " + now.tip,
                    () -> dev.octocraft.client.ui.Dropdown.openBelow(fx, fy, 102, 12, all, now, o -> send(Fleets.Op.FORMATION, sel, List.of(), o.name())), false);
        }
        ArmyMapUi.button(add, x0 + pw - 136, y0 + 3, 62, 12, "Navy…", "Admirals, the Naval Academy and the fleets' ships by name",
                () -> Minecraft.getInstance().setScreen(new dev.octocraft.client.NavyScreen(Minecraft.getInstance().screen)), false);
        ArmyMapUi.button(add, x0 + pw - 70, y0 + 3, 64, 12, "Draw area", "Draw a sea area: fleets you send into it patrol round it, or hunt, raid, escort and bombard inside it",
                () -> RegionTools.start(dev.octocraft.war.Region.Kind.SEA), RegionTools.drawing == dev.octocraft.war.Region.Kind.SEA);
        if (!NavyBattleUi.SHIPS.isEmpty()) {                       // ships in battle selected: the battle orders
            NavyBattleUi.buttons(add, x0, y0 + 18, pw);
            return;
        }
        if (!sel.isEmpty()) {
            int pr = fleets.stream().filter(f -> f.getString("id").equals(sel.getFirst())).mapToInt(f -> f.getInt("priority")).findFirst().orElse(2);
            // right of Embark, Land, Merge, Lay up and Refit (which end at x0 + 324), left of Leave area: narrower on a small screen
            int px = Math.max(x0 + pw - 186, x0 + 326), py = y0 + 36, pwid = Math.max(30, Math.min(90, x0 + pw - 96 - px));
            ArmyMapUi.button(add, px, py, pwid, 14, "Priority: " + (pr == 1 ? "high" : pr == 3 ? "low" : "normal") + " ▾",
                    "Who is stored, fuelled and repaired first in port (click to choose)", () -> dev.octocraft.client.ui.Dropdown.openBelow(px, py, 90, 14,
                            List.of(new dev.octocraft.client.ui.Choice<>(1, "high", true, "Served first in port"),
                                    new dev.octocraft.client.ui.Choice<>(2, "normal"),
                                    new dev.octocraft.client.ui.Choice<>(3, "low", true, "Served after the others")), pr,
                            p -> RegionTools.priority(sel, p)), false);
            if (fleets.stream().anyMatch(f -> sel.contains(f.getString("id")) && f.contains("region")))
                ArmyMapUi.button(add, x0 + pw - 94, y0 + 36, 88, 14, "Leave area", "Off its area: it keeps to its last points", () -> RegionTools.release(sel), false);
        }
        ArmyMapUi.button(add, bx, by, 60, 14, "Form fleet", "Form fleets from the warships in stock at each of your ports", () -> send(Fleets.Op.CREATE, List.of(), List.of(), ""), false);
        bx += 62;
        if (!sel.isEmpty()) {
            boolean mines = fleets.stream().anyMatch(f -> sel.contains(f.getString("id")) && f.getBoolean("mines"));
            Fleet.Mission[] ms = mines ? Fleet.Mission.values() : new Fleet.Mission[] {Fleet.Mission.HOLD, Fleet.Mission.MOVE, Fleet.Mission.PATROL, Fleet.Mission.STRIKE, Fleet.Mission.RAID,
                    Fleet.Mission.ESCORT, Fleet.Mission.BOMBARD, Fleet.Mission.INVASION, Fleet.Mission.RETURN};
            int bw = (pw - 12 - 62) / ms.length - 2;
            for (Fleet.Mission m : ms) {
                final Fleet.Mission mm = m;
                ArmyMapUi.button(add, bx, by, bw, 14, title(m.name()), help(m), () -> choose(mm, sel), pending == m);
                bx += bw + 2;
            }
            bx = x0 + 6;
            by += 18;
            ArmyMapUi.button(add, bx, by, 70, 14, "Embark", "Take the selected divisions (within 120 blocks) aboard the fleet's landing ships", () -> {
                List<String> ids = new ArrayList<>(sel.subList(0, 1));
                for (UUID u : ClientArmy.SELECTED) ids.add(u.toString());
                ClientArmy.sendIds(OP + Fleets.Op.EMBARK.ordinal(), ids, List.of(), "", false);
            }, false);
            bx += 72;
            ArmyMapUi.button(add, bx, by, 60, 14, "Land", "Put the divisions aboard ashore at a point you click", () -> { pendingLand = true; pending = null; PTS.clear(); }, pendingLand);
            bx += 62;
            ArmyMapUi.button(add, bx, by, 60, 14, "Merge", "Join the selected fleets (within 120 blocks of each other) into one", () -> send(Fleets.Op.MERGE, sel, List.of(), ""), false);
            bx += 62;
            ArmyMapUi.button(add, bx, by, 60, 14, "Lay up", "Fleets in their home port: the ships go back into the town's stock", () -> send(Fleets.Op.DISBAND, sel, List.of(), ""), false);
            bx += 62;
            ArmyMapUi.button(add, bx, by, 60, 14, "Refit", "In a home port with a naval dockyard: each ship is rebuilt as the next type of her kind you know (frigate to steam corvette, ironclad to battleship ...). Her old hull saves a quarter to a half of the cost.", () -> send(Fleets.Op.REFIT, sel, List.of(), ""), false);
        }
    }

    public static boolean mouseClicked(ArmyMapUi.View v, double mx, double my, int button) {
        if (button == 1 && (pending != null || pendingLand || pendingOp != null || pendingBattle)) {
            pending = null;
            pendingLand = false;
            pendingOp = null;
            pendingBattle = false;
            PTS.clear();
            return true;
        }
        if (my >= stripTop && my < stripBottom && mx >= stripX0 && mx < stripX1) return true;
        if (pendingBattle && button == 0) {                            // give battle: the enemy fleet
            CompoundTag hit = fleetAt(v, mx, my);
            if (hit != null && !hit.getBoolean("own")) {
                List<String> ids = new ArrayList<>(SELECTED);
                ids.add(hit.getString("id"));
                send(Fleets.Op.ENGAGE, ids, List.of(), "");
            }
            pendingBattle = false;
            return true;
        }
        if (pending == null && !pendingLand && pendingOp == null && NavyBattleUi.mouseClicked(v, mx, my, button)) return true;
        if (button == 1) {
            CompoundTag f = fleetAt(v, mx, my);
            if (f != null && f.getBoolean("own")) { fleetMenu(f, mx, my); return true; }
            return false;
        }
        if (button != 0) return false;
        double[] w = v.world(mx, my);
        if (pendingOp != null) {                                        // the objective of an admiral's operation
            if (w == null) return true;
            String arg = pendingOp + "|" + Math.round(w[0]) + "|" + Math.round(w[1]);
            CompoundTag hit = fleetAt(v, mx, my);
            if (hit != null && !hit.getBoolean("own") && pendingOp.equals("HUNT")) arg += "|" + hit.getString("id");
            else if (!pendingOp.equals("HUNT") && !pendingOp.equals("ESCORT")) {
                var town = dev.octocraft.client.ClientTowns.towns().stream()
                        .filter(t -> Math.hypot(t.centre().getX() - w[0], t.centre().getZ() - w[1]) < 150)
                        .min(java.util.Comparator.comparingDouble(t -> Math.hypot(t.centre().getX() - w[0], t.centre().getZ() - w[1]))).orElse(null);
                if (town != null) arg += "|" + town.id();
            }
            sendAdmiral(dev.octocraft.war.ArmyService.Op.NAVAL_OPERATION, pendingAdmiral, arg);
            pendingOp = null;
            return true;
        }
        if (pendingLand) {
            if (w != null) send(Fleets.Op.LAND, new ArrayList<>(SELECTED), List.of(w[0], w[1]), "");
            pendingLand = false;
            return true;
        }
        if (pending != null) {
            String area = pending == Fleet.Mission.PATROL || pending == Fleet.Mission.STRIKE || pending == Fleet.Mission.RAID || pending == Fleet.Mission.ESCORT
                    || pending == Fleet.Mission.BOMBARD ? RegionTools.pick(v, mx, my, List.of(dev.octocraft.war.Region.Kind.SEA)) : null;
            if (area != null && PTS.isEmpty()) {
                RegionTools.assign(area, new ArrayList<>(SELECTED), pending.name());
                pending = null;
                return true;
            }
            if (w == null) return true;
            PTS.add(w[0]);
            PTS.add(w[1]);
            if (!(multi(pending) && Screen.hasShiftDown())) {
                send(Fleets.Op.MISSION, new ArrayList<>(SELECTED), new ArrayList<>(PTS), pending.name());
                pending = null;
                PTS.clear();
            }
            return true;
        }
        float sc = v.scale();
        for (CompoundTag f : fleets()) {
            if (!f.getBoolean("own")) continue;
            float[] p = v.screen(f.getDouble("x"), f.getDouble("z"));
            if (p == null || Math.abs(mx - p[0]) > 14 * sc || Math.abs(my - p[1]) > 10 * sc) continue;
            if (!Screen.hasShiftDown()) SELECTED.clear();
            String id = f.getString("id");
            if (!SELECTED.remove(id) || !Screen.hasShiftDown()) SELECTED.add(id);
            return true;
        }
        if (!Screen.hasShiftDown() && !SELECTED.isEmpty()) { SELECTED.clear(); return true; }
        return false;
    }

    public static boolean busy() { return pending != null || pendingLand || pendingOp != null || pendingBattle || NavyBattleUi.busy(); }

    /** waiting for the enemy fleet the selected fleets are to give battle to */
    private static boolean pendingBattle;

    public static boolean mouseDragged(double mx, double my, int button) { return NavyBattleUi.mouseDragged(mx, my, button); }

    public static boolean mouseReleased(ArmyMapUi.View v, double mx, double my, int button) { return NavyBattleUi.mouseReleased(v, mx, my, button); }

    public static boolean keyPressed(int key, int mods) {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && pendingBattle) { pendingBattle = false; return true; }
        return NavyBattleUi.keyPressed(key, mods);
    }

    // ------------------------------------------------------------------------------------------- admirals

    /** an admiral's operation waiting for its objective on the map: his id and HUNT, BLOCKADE, ESCORT or BOMBARD */
    private static String pendingOp, pendingAdmiral;
    /** where the admiral's strip is drawn this frame (clicks there are the strip's) */
    private static int stripTop = Integer.MAX_VALUE, stripBottom, stripX0, stripX1;

    /** the admiral commanding fleet {@code id}, from the synced state */
    static dev.octocraft.war.navy.Admiral admiralOf(String id) {
        for (var a : ClientState.snapshot.admirals) if (a.commands(UUID.fromString(id))) return a;
        return null;
    }

    private static void sendAdmiral(dev.octocraft.war.ArmyService.Op op, String a, String b) {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.octocraft.network.OctoNetwork.ArmyRequest(op.ordinal(), a, b, List.of()));
    }

    private static CompoundTag fleetAt(ArmyMapUi.View v, double mx, double my) {
        float sc = v.scale();
        for (CompoundTag f : fleets()) {
            float[] p = v.screen(f.getDouble("x"), f.getDouble("z"));
            if (p != null && Math.abs(mx - p[0]) <= 14 * sc && Math.abs(my - p[1]) <= 10 * sc) return f;
        }
        return null;
    }

    /** over the panel: the selected fleet's admiral, his operations and his latest reports */
    private static void admiralStrip(GuiGraphics g, Font font, String fleetId, int x0, int y0, int pw, Consumer<Object> add) {
        var adm = admiralOf(fleetId);
        if (adm == null) return;
        int top = y0 - 52;
        stripTop = top;
        stripBottom = y0 - 2;
        stripX0 = x0;
        stripX1 = x0 + pw;
        g.fill(x0, top, x0 + pw, y0 - 2, 0xD82A1F16);
        g.renderOutline(x0, top, pw, y0 - 2 - top, 0xFF6B5A3A);
        String plan = switch (adm.plan) {
            case HUNT -> "Hunting";
            case BLOCKADE -> "Blockading";
            case ESCORT -> "Escorting";
            case BOMBARD -> "Bombarding";
            default -> "No operation";
        };
        if (adm.adviseOnly) plan = "Advising: you command";
        String head = adm.title() + "  ·  " + adm.fleets().size() + " fleet" + (adm.fleets().size() == 1 ? "" : "s") + "  ·  " + plan
                + (adm.traits.isEmpty() ? "" : "  ·  " + adm.traitList());
        int bw = 50, bx = x0 + pw - 7 * (bw + 2) - 4;
        dev.octocraft.client.Theme.line(g, font, head, bx - x0 - 10, x0 + 6, top + 4, dev.octocraft.client.Theme.BRASS, true);
        if (ClientState.may(dev.octocraft.world.Council.Power.ARMY) && !adm.atSchool()) {
            String id = adm.id.toString();
            ArmyMapUi.button(add, bx, top + 2, bw, 13, adm.adviseOnly ? "Command" : "Advise",
                    adm.adviseOnly ? adm.name + " only advises (his bonuses still count). Let him command again: operations, and fighting his ships in battle"
                            : "Advise only: he keeps his bonuses but leaves every order to you, in battle too (ships you don't order are fought by their captains)",
                    () -> send(Fleets.Op.ADVISE, List.of(), List.of(), id + "|" + (adm.adviseOnly ? "off" : "on")), adm.adviseOnly);
            bx += bw + 2;
            String[][] ops = {
                    {"HUNT", "Hunt", "Hunt: click an area or an enemy fleet. He seeks out enemy ships there and engages at good odds, else keeps clear"},
                    {"BLOCKADE", "Blockade", "Blockade: click an enemy port. His fleets lie off it, stop its shipping and sink blockade runners"},
                    {"ESCORT", "Escort", "Escort: click an area. His fleets guard our shipping there and drive off raiders"},
                    {"BOMBARD", "Bombard", "Bombard: click a shore target. His fleets shell enemy troops there (monitors excel)"}};
            for (String[] o : ops) {
                ArmyMapUi.button(add, bx, top + 2, bw, 13, o[1], o[2], () -> { pendingOp = o[0]; pendingAdmiral = id; pending = null; pendingLand = false; },
                        adm.plan.name().equals(o[0]) || o[0].equals(pendingOp));
                bx += bw + 2;
            }
            ArmyMapUi.button(add, bx, top + 2, bw, 13, "Halt", "End the operation: his fleets heave to where they are",
                    () -> sendAdmiral(dev.octocraft.war.ArmyService.Op.NAVAL_OPERATION, id, "HALT"), false);
            bx += bw + 2;
            ArmyMapUi.button(add, bx, top + 2, bw, 13, "Return", "End the operation: his fleets go back to port",
                    () -> sendAdmiral(dev.octocraft.war.ArmyService.Op.NAVAL_OPERATION, id, "RETURN"), false);
        }
        int y = top + 17;
        List<String> log = adm.log;
        for (int i = Math.max(0, log.size() - 3); i < log.size(); i++) {
            dev.octocraft.client.Theme.line(g, font, log.get(i), pw - 12, x0 + 6, y, 0xFFD8CFB0, true);
            y += 10;
        }
        if (log.isEmpty()) g.drawString(font, "No reports yet. Give an operation; a direct order to one of his fleets takes it out of his hands.",
                x0 + 6, y, 0xFF9A9080);
    }

    /** one of your fleets' menu (a right click on its counter) */
    private static void fleetMenu(CompoundTag f, double mx, double my) {
        String id = f.getString("id");
        var adm = admiralOf(id);
        boolean leader = ClientState.may(dev.octocraft.world.Council.Power.ARMY);
        Minecraft mc = Minecraft.getInstance();
        var m = dev.octocraft.client.ui.ContextMenu.titled(f.getString("name") + (adm == null ? "" : " · " + adm.title()))
                .item("Select", () -> { SELECTED.clear(); SELECTED.add(id); })
                .item("Rename the fleet…", leader, leader ? null : "Only the nation's leader names fleets", () -> {
                    var back = mc.screen;
                    mc.setScreen(new dev.octocraft.client.NamePromptScreen(back, net.minecraft.network.chat.Component.literal("Rename fleet"),
                            net.minecraft.network.chat.Component.literal("Its name"), f.getString("name"), 1, dev.octocraft.war.Officer.NAME_MAX, name -> {
                        send(Fleets.Op.RENAME, List.of(id), List.of(), name);
                        mc.setScreen(back);
                    }));
                })
                .item("Ships, names and admiral…", "The Navy screen's Fleets tab", () -> {
                    var ns = new dev.octocraft.client.NavyScreen(mc.screen);
                    mc.setScreen(ns);
                })
                .item("Give battle…", f.contains("tac") ? "Already in battle" : "Click an enemy fleet within " + Math.round(Fleets.GIVE_BATTLE)
                        + " blocks that this fleet can see: they fight it out ship by ship", () -> {
                    SELECTED.clear();
                    SELECTED.add(id);
                    pendingBattle = true;
                    pending = null;
                    pendingLand = false;
                    pendingOp = null;
                });
        if (adm != null && leader && !adm.atSchool())
            m.item(adm.adviseOnly ? "Let " + adm.name + " command" : "Admiral advises only (you command)",
                    "Advise only: he keeps his bonuses, gives no operations and fights none of his ships in battle",
                    () -> send(Fleets.Op.ADVISE, List.of(), List.of(), adm.id + "|" + (adm.adviseOnly ? "off" : "on")));
        if (adm != null && leader && !adm.atSchool()) {
            String aid = adm.id.toString();
            m.separator()
                    .item("Hunt…", "Click an area or an enemy fleet on the map", () -> { SELECTED.clear(); SELECTED.add(id); pendingOp = "HUNT"; pendingAdmiral = aid; })
                    .item("Blockade…", "Click an enemy port on the map", () -> { SELECTED.clear(); SELECTED.add(id); pendingOp = "BLOCKADE"; pendingAdmiral = aid; })
                    .item("Halt the operation", () -> sendAdmiral(dev.octocraft.war.ArmyService.Op.NAVAL_OPERATION, aid, "HALT"))
                    .item("Return to port", () -> sendAdmiral(dev.octocraft.war.ArmyService.Op.NAVAL_OPERATION, aid, "RETURN"));
        }
        m.openAt(mx, my);
    }

    private static void choose(Fleet.Mission m, List<String> sel) {
        pendingLand = false;
        PTS.clear();
        if (m == Fleet.Mission.HOLD || m == Fleet.Mission.RETURN) {
            send(Fleets.Op.MISSION, sel, List.of(), m.name());
            pending = null;
            return;
        }
        pending = m;
    }

    private static boolean multi(Fleet.Mission m) {
        return m == Fleet.Mission.PATROL || m == Fleet.Mission.RAID || m == Fleet.Mission.ESCORT || m == Fleet.Mission.STRIKE;
    }

    private static void send(Fleets.Op op, List<String> ids, List<Double> pts, String arg) {
        ClientArmy.sendIds(OP + op.ordinal(), ids, pts, arg, false);
    }

    private static List<CompoundTag> fleets() {
        List<CompoundTag> l = new ArrayList<>();
        for (Tag t : ClientArmy.navy) l.add((CompoundTag) t);
        return l;
    }

    static String title(String e) {
        String s = e.replace('_', ' ').toLowerCase();
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String help(Fleet.Mission m) {
        return switch (m) {
            case HOLD -> "Stay where it is; in its home port it repairs from the town's steel";
            case MOVE -> "Sail to a point and wait there";
            case PATROL -> "Sail round the points, fighting any enemy it meets";
            case STRIKE -> "Hunt enemy fleets near the points and give battle";
            case RAID -> "Sink enemy merchant ships on the sea lanes near the point";
            case ESCORT -> "Guard your shipping near the points: spoils raids and joins any fight";
            case BOMBARD -> "Shell enemy divisions in battle within 220 blocks of the point";
            case INVASION -> "Carry the divisions aboard to the beach and land them there";
            case RETURN -> "Back to the home port to repair";
            case LAY_MINES -> "Take mines aboard in the home port, lay them at the point you click, and come home";
        };
    }
}
