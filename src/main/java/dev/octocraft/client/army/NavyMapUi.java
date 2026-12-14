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
 * divisions, land them, merge, rename and lay up.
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
        // counters
        CompoundTag hover = null;
        for (CompoundTag f : fleets) {
            float[] p = v.screen(f.getDouble("x"), f.getDouble("z"));
            if (p == null || p[0] < -40 || p[1] < -40 || p[0] > width + 40 || p[1] > height + 40) continue;
            Nation n = s.nations.get(f.getUUID("nation"));
            int frame = n == null ? 0xFFD23B2E : 0xFF000000 | MapOverlayRenderer.relationColour(s, mine, n);
            float str = f.getFloat("strength");
            Draw.counter(g, p[0], p[1], sc, f.getString("symbol"), "", n == null ? 0x808080 : n.colour, frame, str, str,
                    SELECTED.contains(f.getString("id")), f.contains("fighting"), f.getString("status"));
            if (sc >= 0.9f) {
                String label = f.getString("name");
                g.drawString(font, label, (int) (p[0] - font.width(label) / 2f), (int) (p[1] + 13 * sc + 3), 0xFFFFFFFF, true);
            }
            if (Math.abs(mx - p[0]) < 14 * sc && Math.abs(my - p[1]) < 10 * sc) hover = f;
        }
        if (hover != null) {
            List<String> lines = new ArrayList<>();
            lines.add(hover.getString("name"));
            lines.add(hover.getString("ships"));
            lines.add(title(hover.getString("mission")) + " · " + title(hover.getString("status")) + " · " + Math.round(hover.getFloat("strength") * 100) + " %");
            if (hover.getInt("capacity") > 0) lines.add("Divisions aboard: " + hover.getInt("embarked") + " / " + hover.getInt("capacity"));
            if (hover.contains("coal")) lines.add(hover.getBoolean("dead") ? "Out of coal: lying stopped"
                    : "Coal: " + Math.round(hover.getFloat("coal") * 100) + " % · range " + hover.getInt("range") + " blocks");
            int y = my + 12;
            for (String l : lines) { g.drawString(font, l, mx + 12, y, 0xFFFFFFFF, true); y += 10; }
        }
        // the panel
        int pw = Math.min(560, width - 12), x0 = (width - pw) / 2, y0 = height - 60;
        dev.octocraft.client.Theme.panel(g, x0, y0, x0 + pw, height - 4, 0xD82A1F16);
        List<String> sel = new ArrayList<>(SELECTED);
        String head = sel.isEmpty() ? "Navy: click a fleet to select it (shift adds), or form fleets from the warships in your ports"
                : sel.size() == 1 ? fleets.stream().filter(f -> f.getString("id").equals(sel.getFirst())).map(f -> f.getString("name") + ": " + f.getString("ships")).findFirst().orElse("")
                : sel.size() + " fleets selected";
        if (pending != null) head = title(pending.name()) + ": click the map" + (multi(pending) ? " (shift-click adds points, right-click to cancel)" : " (right-click to cancel)");
        if (pendingLand) head = "Land the divisions: click the beach";
        g.drawString(font, head.length() > 92 ? head.substring(0, 91) + "…" : head, x0 + 6, y0 + 5, 0xFFFFFFFF, false);
        int bx = x0 + 6, by = y0 + 18;
        ArmyMapUi.button(add, x0 + pw - 70, y0 + 3, 64, 12, "Draw area", "Draw a sea area: fleets you send into it patrol round it, or hunt, raid, escort and bombard inside it",
                () -> RegionTools.start(dev.octocraft.war.Region.Kind.SEA), RegionTools.drawing == dev.octocraft.war.Region.Kind.SEA);
        if (!sel.isEmpty()) {
            int pr = fleets.stream().filter(f -> f.getString("id").equals(sel.getFirst())).mapToInt(f -> f.getInt("priority")).findFirst().orElse(2);
            int px = x0 + pw - 186, py = y0 + 36;
            ArmyMapUi.button(add, px, py, 90, 14, "Priority: " + (pr == 1 ? "high" : pr == 3 ? "low" : "normal") + " ▾",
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
            Fleet.Mission[] ms = {Fleet.Mission.HOLD, Fleet.Mission.MOVE, Fleet.Mission.PATROL, Fleet.Mission.STRIKE, Fleet.Mission.RAID,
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
        }
    }

    public static boolean mouseClicked(ArmyMapUi.View v, double mx, double my, int button) {
        if (button == 1 && (pending != null || pendingLand)) {
            pending = null;
            pendingLand = false;
            PTS.clear();
            return true;
        }
        if (button != 0) return false;
        double[] w = v.world(mx, my);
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

    public static boolean busy() { return pending != null || pendingLand; }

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
        };
    }
}
