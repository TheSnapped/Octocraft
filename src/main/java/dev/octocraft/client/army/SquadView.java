package dev.octocraft.client.army;

import dev.octocraft.war.Command;
import dev.octocraft.war.SoldierEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Squad micro on the commander's map: when one of your divisions is selected and unpacked near you (its soldiers are
 * in the world), each of its squads of 8 shows as a numbered marker at the men's centre, with a dot per man. Click a
 * marker to pick that squad (shift adds), right-click the map to send the picked squads there to hold it in cover
 * (ctrl + right-click: to assault it); alt + right-click (or "Rejoin") puts them back in the division's formation. With
 * squads picked, F / R / H set their own rules of engagement (fire at will, return fire, hold fire), D gives them back
 * the division's. Orders are kept on the division (saved) until it moves on.
 */
public final class SquadView {
    private SquadView() {}

    public static UUID division;
    public static final Set<Integer> PICKED = new LinkedHashSet<>();

    /** squad -> {x, z, men} of the selected division's soldiers in the client world */
    static Map<Integer, double[]> squads(UUID div) {
        Map<Integer, double[]> out = new TreeMap<>();
        var level = Minecraft.getInstance().level;
        if (level == null || div == null) return out;
        String tag = div.toString();
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof SoldierEntity s) || !s.isAlive() || !tag.equals(s.divisionTag())) continue;
            double[] a = out.computeIfAbsent(s.slotTag() / 8, k -> new double[3]);
            a[0] += s.getX();
            a[1] += s.getZ();
            a[2]++;
        }
        for (double[] a : out.values()) { a[0] /= a[2]; a[1] /= a[2]; }
        return out;
    }

    /** the one own division selected, if any */
    static UUID current() {
        List<ClientArmy.Unit> sel = ClientArmy.selectedUnits();
        return sel.size() == 1 ? sel.getFirst().id : null;
    }

    static void render(GuiGraphics g, Font font, ArmyMapUi.View v) {
        UUID div = current();
        if (div == null || !div.equals(division)) { division = div; PICKED.clear(); }
        if (div == null) return;
        var level = Minecraft.getInstance().level;
        String tag = div.toString();
        float sc = v.scale();
        if (sc >= 0.8f && level != null)
            for (Entity e : level.entitiesForRendering())
                if (e instanceof SoldierEntity s && s.isAlive() && tag.equals(s.divisionTag())) {
                    float[] p = v.screen(s.getX(), s.getZ());
                    if (p != null) Draw.disc(g, p[0], p[1], 1.4f, PICKED.contains(s.slotTag() / 8) ? 0xFFFFE060 : 0xFF3050A0);
                }
        for (var e : squads(div).entrySet()) {
            float[] p = v.screen(e.getValue()[0], e.getValue()[1]);
            if (p == null) continue;
            boolean on = PICKED.contains(e.getKey());
            Draw.rect(g, p[0] - 6, p[1] - 6, p[0] + 6, p[1] + 6, on ? 0xFFFFE060 : 0xFF202020);
            Draw.rect(g, p[0] - 5, p[1] - 5, p[0] + 5, p[1] + 5, on ? 0xFF4060A0 : 0xFFE8E4D8);
            String n = String.valueOf(e.getKey() + 1);
            g.drawString(font, n, (int) (p[0] - font.width(n) / 2f), (int) (p[1] - 3.5f), on ? 0xFFFFFFFF : 0xFF202020, false);
        }
    }

    /** a click on a squad marker picks it; true if one was hit */
    static boolean click(ArmyMapUi.View v, double mx, double my) {
        UUID div = current();
        if (div == null) return false;
        for (var e : squads(div).entrySet()) {
            float[] p = v.screen(e.getValue()[0], e.getValue()[1]);
            if (p == null || Math.abs(mx - p[0]) > 7 || Math.abs(my - p[1]) > 7) continue;
            if (!Screen.hasShiftDown()) PICKED.clear();
            if (!PICKED.remove(e.getKey()) || !Screen.hasShiftDown()) PICKED.add(e.getKey());
            return true;
        }
        return false;
    }

    /** a right-click with squads picked: send them there (alt: back to the formation); true if handled */
    static boolean order(ArmyMapUi.View v, double mx, double my) {
        UUID div = current();
        if (div == null || PICKED.isEmpty()) return false;
        List<String> squads = new ArrayList<>();
        for (int s : PICKED) squads.add(String.valueOf(s));
        if (Screen.hasAltDown()) {
            ClientArmy.sendIds(Command.Op.SQUAD.ordinal(), List.of(div.toString()), List.of(), String.join(",", squads), false);
            return true;
        }
        double[] w = v.world(mx, my);
        if (w == null) return true;
        // a plain right-click: go there and hold it in cover; with ctrl: assault it
        ClientArmy.sendIds(Command.Op.SQUAD.ordinal(), List.of(div.toString()), List.of(w[0], w[1]),
                String.join(",", squads) + (Screen.hasControlDown() ? "|ASSAULT" : ""), false);
        return true;
    }

    /** with squads picked: F fire at will, R return fire, H hold fire, D back to the division's rules; true if taken */
    static boolean key(int key) {
        UUID div = current();
        if (div == null || PICKED.isEmpty()) return false;
        String roe = switch (key) {
            case org.lwjgl.glfw.GLFW.GLFW_KEY_F -> "FIRE_AT_WILL";
            case org.lwjgl.glfw.GLFW.GLFW_KEY_R -> "RETURN_FIRE";
            case org.lwjgl.glfw.GLFW.GLFW_KEY_H -> "HOLD_FIRE";
            case org.lwjgl.glfw.GLFW.GLFW_KEY_D -> "";
            default -> null;
        };
        if (roe == null) return false;
        List<String> squads = new ArrayList<>();
        for (int s : PICKED) squads.add(String.valueOf(s));
        ClientArmy.sendIds(Command.Op.SQUAD.ordinal(), List.of(div.toString()), List.of(), String.join(",", squads) + "|ROE:" + roe, false);
        return true;
    }

    static void rejoinAll() {
        UUID div = current();
        if (div == null) return;
        ClientArmy.sendIds(Command.Op.SQUAD.ordinal(), List.of(div.toString()), List.of(), "all", false);
        PICKED.clear();
    }

    static boolean any() { return current() != null && !squads(current()).isEmpty(); }
}
