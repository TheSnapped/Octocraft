package dev.octocraft.client.army;

import dev.octocraft.client.ClientState;
import dev.octocraft.client.MapOverlayRenderer;
import dev.octocraft.war.air.AirWar;
import dev.octocraft.war.air.Wing;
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
import java.util.function.Consumer;

/**
 * The air layer of the commander's map: every wing you can see as a counter (its plane type, the number of planes),
 * the selected wings' range from their airfield and their mission areas, and a panel to form wings, give missions
 * (click the centre of the area; shift-click sets a smaller area, ctrl-click a larger one), merge, split and stand
 * them down.
 */
public final class AirMapUi {
    private AirMapUi() {}

    public static final Set<String> SELECTED = new LinkedHashSet<>();
    private static Wing.Mission pending;
    private static final int OP = 100;

    public static void render(GuiGraphics g, ArmyMapUi.View v, int mx, int my, int width, int height, Consumer<Object> add) {
        Font font = Minecraft.getInstance().font;
        WorldSnapshot s = ClientState.snapshot;
        Nation mine = ClientState.myNation();
        float sc = v.scale();
        List<CompoundTag> wings = wings();
        SELECTED.removeIf(id -> wings.stream().noneMatch(f -> f.getString("id").equals(id) && f.getBoolean("own")));
        // range rings and mission areas of the selected wings
        for (CompoundTag f : wings) {
            if (!SELECTED.contains(f.getString("id")) || !f.contains("bx")) continue;
            float[] b = v.screen(f.getDouble("bx"), f.getDouble("bz"));
            float[] e = v.screen(f.getDouble("bx") + f.getDouble("range"), f.getDouble("bz"));
            if (b != null && e != null) Draw.ring(g, b[0], b[1], Math.abs(e[0] - b[0]), Math.abs(e[0] - b[0]), 1, 0x80FFFFFF);
            if (!f.getString("mission").equals("STANDBY")) {
                float[] a = v.screen(f.getDouble("ax"), f.getDouble("az"));
                float[] ae = v.screen(f.getDouble("ax") + f.getDouble("radius"), f.getDouble("az"));
                if (a != null && ae != null) {
                    float r = Math.abs(ae[0] - a[0]);
                    Draw.ring(g, a[0], a[1], r, r, 1.5f, colour(f.getString("mission")));
                    if (b != null) Draw.dashed(g, b[0], b[1], a[0], a[1], 1, 4, 0x90FFFFFF);
                }
            }
        }
        if (pending != null) {
            float[] a = v.screen(0, 0), e = v.screen(radiusNow(), 0);
            float r = a == null || e == null ? 30 : Math.abs(e[0] - a[0]);
            Draw.ring(g, mx, my, r, r, 1.5f, colour(pending.name()));
        }
        // counters
        CompoundTag hover = null;
        for (CompoundTag f : wings) {
            float[] p = v.screen(f.getDouble("x"), f.getDouble("z"));
            if (p == null || p[0] < -40 || p[1] < -40 || p[0] > width + 40 || p[1] > height + 40) continue;
            Nation n = s.nations.get(f.getUUID("nation"));
            int frame = n == null ? 0xFFD23B2E : 0xFF000000 | MapOverlayRenderer.relationColour(s, mine, n);
            float str = Math.min(1, f.getInt("planes") / (float) AirWar.MAX_PLANES);
            Draw.counter(g, p[0], p[1], sc * 0.85f, f.getString("symbol"), String.valueOf(f.getInt("planes")), n == null ? 0x808080 : n.colour, frame,
                    1, str, SELECTED.contains(f.getString("id")), false, f.getString("status"));
            if (sc >= 0.9f) {
                String label = f.getString("name");
                g.drawString(font, label, (int) (p[0] - font.width(label) / 2f), (int) (p[1] + 12 * sc + 3), 0xFFFFFFFF, true);
            }
            if (Math.abs(mx - p[0]) < 12 * sc && Math.abs(my - p[1]) < 9 * sc) hover = f;
        }
        if (hover != null) {
            List<String> lines = new ArrayList<>();
            lines.add(hover.getString("name"));
            lines.add(hover.getInt("planes") + " " + hover.getString("cls") + (hover.getInt("planes") == 1 ? "" : "s"));
            lines.add(title(hover.getString("mission")) + " · " + title(hover.getString("status")));
            int y = my + 12;
            for (String l : lines) { g.drawString(font, l, mx + 12, y, 0xFFFFFFFF, true); y += 10; }
        }
        // the panel
        int pw = Math.min(600, width - 12), x0 = (width - pw) / 2, y0 = height - 60;
        dev.octocraft.client.Theme.panel(g, x0, y0, x0 + pw, height - 4, 0xD8262B1A);
        List<String> sel = new ArrayList<>(SELECTED);
        String head = sel.isEmpty() ? "Air: click a wing to select it (shift adds), or form wings from the aircraft at your airfields"
                : sel.size() == 1 ? wings.stream().filter(f -> f.getString("id").equals(sel.getFirst()))
                        .map(f -> f.getString("name") + ": " + f.getInt("planes") + " " + f.getString("cls") + "s, " + title(f.getString("mission"))).findFirst().orElse("")
                : sel.size() + " wings selected";
        if (pending != null) head = title(pending.name()) + ": click inside one of your air zones to work over it, or the centre of an area (shift: small, ctrl: large; right-click cancels)";
        g.drawString(font, head.length() > 100 ? head.substring(0, 99) + "…" : head, x0 + 6, y0 + 5, 0xFFFFFFFF, false);
        int bx = x0 + 6, by = y0 + 18;
        ArmyMapUi.button(add, bx, by, 62, 14, "Form wings", "Form wings (up to " + AirWar.MAX_PLANES + " planes) from the aircraft in stock at each of your airfields",
                () -> send(AirWar.Op.CREATE, List.of(), List.of(), ""), false);
        bx += 64;
        ArmyMapUi.button(add, x0 + pw - 70, y0 + 3, 64, 12, "Draw zone", "Draw an air zone: wings you send into it pick their own targets inside it"
                + " (the worst-going fight for close support, the enemy town for bombers, enemy planes for fighters)",
                () -> RegionTools.start(dev.octocraft.war.Region.Kind.AIR), RegionTools.drawing == dev.octocraft.war.Region.Kind.AIR);
        if (!sel.isEmpty()) {
            int pr = wings.stream().filter(f -> f.getString("id").equals(sel.getFirst())).mapToInt(f -> f.getInt("priority")).findFirst().orElse(2);
            ArmyMapUi.button(add, x0 + pw - 186, y0 + 36, 90, 14, "Priority: " + (pr == 1 ? "high" : pr == 3 ? "low" : "normal"),
                    "Who is fuelled, armed and sent off first when the airfield runs short (click to change)",
                    () -> RegionTools.priority(sel, pr == 1 ? 3 : pr == 3 ? 2 : 1), false);
            if (wings.stream().anyMatch(f -> sel.contains(f.getString("id")) && f.contains("region")))
                ArmyMapUi.button(add, x0 + pw - 94, y0 + 36, 88, 14, "Leave zone", "Off its zone: it keeps flying its mission over the last place it was sent",
                        () -> RegionTools.release(sel), false);
            Wing.Mission[] ms = java.util.Arrays.stream(Wing.Mission.values()).filter(m -> m != Wing.Mission.AIRDROP).toArray(Wing.Mission[]::new);
            int bw = (pw - 12 - 64) / ms.length - 2;
            for (Wing.Mission m : ms) {
                final Wing.Mission mm = m;
                ArmyMapUi.button(add, bx, by, bw, 14, shortTitle(m), help(m), () -> choose(mm, sel), pending == m);
                bx += bw + 2;
            }
            bx = x0 + 6;
            by += 18;
            ArmyMapUi.button(add, bx, by, 60, 14, "Merge", "Join wings of one type at one airfield (up to " + AirWar.MAX_PLANES + " planes)", () -> send(AirWar.Op.MERGE, sel, List.of(), ""), false);
            bx += 62;
            ArmyMapUi.button(add, bx, by, 60, 14, "Split", "Split each selected wing on the ground in two", () -> send(AirWar.Op.SPLIT, sel, List.of(), ""), false);
            bx += 62;
            ArmyMapUi.button(add, bx, by, 70, 14, "Stand down", "Wings on the ground: the planes go back into the airfield town's stock", () -> send(AirWar.Op.DISBAND, sel, List.of(), ""), false);
        }
    }

    public static boolean mouseClicked(ArmyMapUi.View v, double mx, double my, int button) {
        if (button == 1 && pending != null) {
            pending = null;
            return true;
        }
        if (button != 0) return false;
        if (pending != null) {
            String zone = RegionTools.pick(v, mx, my, List.of(dev.octocraft.war.Region.Kind.AIR));
            if (zone != null) {
                RegionTools.assign(zone, new ArrayList<>(SELECTED), pending.name());
                pending = null;
                return true;
            }
            double[] w = v.world(mx, my);
            if (w != null) send(AirWar.Op.MISSION, new ArrayList<>(SELECTED), List.of(w[0], w[1], radiusNow()), pending.name());
            pending = null;
            return true;
        }
        float sc = v.scale();
        for (CompoundTag f : wings()) {
            if (!f.getBoolean("own")) continue;
            float[] p = v.screen(f.getDouble("x"), f.getDouble("z"));
            if (p == null || Math.abs(mx - p[0]) > 12 * sc || Math.abs(my - p[1]) > 9 * sc) continue;
            if (!Screen.hasShiftDown()) SELECTED.clear();
            String id = f.getString("id");
            if (!SELECTED.remove(id) || !Screen.hasShiftDown()) SELECTED.add(id);
            return true;
        }
        if (!Screen.hasShiftDown() && !SELECTED.isEmpty()) { SELECTED.clear(); return true; }
        return false;
    }

    public static boolean busy() { return pending != null; }

    private static double radiusNow() { return Screen.hasShiftDown() ? 120 : Screen.hasControlDown() ? 500 : 250; }

    private static void choose(Wing.Mission m, List<String> sel) {
        if (m == Wing.Mission.STANDBY) {
            send(AirWar.Op.MISSION, sel, List.of(), m.name());
            pending = null;
            return;
        }
        pending = m;
    }

    private static void send(AirWar.Op op, List<String> ids, List<Double> pts, String arg) {
        ClientArmy.sendIds(OP + op.ordinal(), ids, pts, arg, false);
    }

    private static List<CompoundTag> wings() {
        List<CompoundTag> l = new ArrayList<>();
        for (Tag t : ClientArmy.air) l.add((CompoundTag) t);
        return l;
    }

    private static int colour(String mission) {
        return switch (mission) {
            case "AIR_SUPERIORITY", "INTERCEPT" -> 0xFF60C0FF;
            case "CLOSE_AIR_SUPPORT" -> 0xFFFFB040;
            case "STRATEGIC_BOMBING", "NAVAL_STRIKE" -> 0xFFFF5050;
            case "RECON" -> 0xFF80FF80;
            default -> 0xFFFFFFFF;
        };
    }

    static String title(String e) { return NavyMapUi.title(e); }

    private static String shortTitle(Wing.Mission m) {
        return switch (m) {
            case STANDBY -> "Standby"; case AIR_SUPERIORITY -> "Superiority"; case INTERCEPT -> "Intercept"; case CLOSE_AIR_SUPPORT -> "CAS";
            case STRATEGIC_BOMBING -> "Bombing"; case NAVAL_STRIKE -> "Naval"; case RECON -> "Recon"; case TRANSFER -> "Transfer"; case AIRDROP -> "Airdrop";
        };
    }

    private static String help(Wing.Mission m) {
        return switch (m) {
            case STANDBY -> "Land and stay on the ground at the airfield";
            case AIR_SUPERIORITY -> "Fight enemy aircraft over the area; your own bombers and attack aircraft there do better";
            case INTERCEPT -> "Go after enemy bombers and attack aircraft over the area first";
            case CLOSE_AIR_SUPPORT -> "Attack enemy divisions in battle in the area (their anti-aircraft shoots back)";
            case STRATEGIC_BOMBING -> "Bomb the enemy town nearest the area: knocks back its factories and burns its stock";
            case NAVAL_STRIKE -> "Attack enemy fleets in the area (their AA shoots back)";
            case RECON -> "See enemy divisions and fleets, even submarines, in and around the area";
            case TRANSFER -> "Move to your airfield nearest the point you click";
            case AIRDROP -> "Carrying paratroopers to a drop zone (ordered from the army map)";
        };
    }
}
