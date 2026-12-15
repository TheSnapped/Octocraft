package dev.octocraft.client.army;

import com.mojang.blaze3d.platform.InputConstants;
import dev.octocraft.client.Theme;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;
import org.lwjgl.glfw.GLFW;

/**
 * The commander's map keys (both maps, the army and the navy layer). The one-key orders are key mappings, so they
 * can be changed under Options, Controls ("Octocraft: commander's map, army" and "... navy"); they only work on the
 * commander's map with their layer showing, so the same key can mean one thing to the army and another to the
 * fleet. The keys with ctrl or shift, Esc, Enter and the number keys are fixed and listed in the keys help
 * ({@link #renderHelp}, F1 or "?" on the map).
 */
public final class MapKeys {
    public static final String CAT_ARMY = "key.categories.octocraft.army", CAT_NAVY = "key.categories.octocraft.navy";

    /** active on a commander's map with the army layer showing (a key may be bound again on the navy layer) */
    public static final IKeyConflictContext ARMY = context(ArmyMapUi.Layer.ARMY);
    public static final IKeyConflictContext NAVY = context(ArmyMapUi.Layer.NAVY);

    /** a key and what it does (for the help) */
    public record Entry(KeyMapping key, String does) {}

    public static final List<Entry> ARMY_KEYS = new ArrayList<>(), NAVY_KEYS = new ArrayList<>();

    // ---- the army layer: orders
    public static final KeyMapping HOLD = army("hold", GLFW.GLFW_KEY_H, "Hold: stand where they are");
    public static final KeyMapping MOVE = army("move", GLFW.GLFW_KEY_V, "Move: then click the place");
    public static final KeyMapping ATTACK = army("attack", GLFW.GLFW_KEY_T, "Attack: then click the place or the enemy");
    public static final KeyMapping FALL_BACK = army("fall_back", GLFW.GLFW_KEY_F, "Fall back: then click the place");
    public static final KeyMapping DEFEND_LINE = army("defend_line", GLFW.GLFW_KEY_B, "Defend a line: click its points, right-click to finish");
    public static final KeyMapping PATROL = army("patrol", GLFW.GLFW_KEY_P, "Patrol: click its points, right-click to finish");
    public static final KeyMapping REDEPLOY = army("redeploy", GLFW.GLFW_KEY_R, "Redeploy: then click the place");
    public static final KeyMapping FIRE_MISSION = army("fire_mission", GLFW.GLFW_KEY_G, "Fire mission: then click the target");
    public static final KeyMapping STOP = army("stop", GLFW.GLFW_KEY_X, "Stop: cancel all orders");
    // ---- the army layer: the drill
    public static final KeyMapping LINE = army("line", GLFW.GLFW_KEY_L, "Form line");
    public static final KeyMapping COLUMN = army("column", GLFW.GLFW_KEY_C, "Form column");
    public static final KeyMapping SQUARE = army("square", GLFW.GLFW_KEY_Q, "Form square");
    public static final KeyMapping SKIRMISH = army("skirmish", GLFW.GLFW_KEY_K, "Skirmish order");
    public static final KeyMapping LIMBER = army("limber", GLFW.GLFW_KEY_U, "Limber or unlimber the guns");
    public static final KeyMapping FIRE_MODE = army("fire_mode", GLFW.GLFW_KEY_Y, "Fire by rank or at will");
    public static final KeyMapping HOLD_FIRE = army("hold_fire", GLFW.GLFW_KEY_O, "Hold fire, or open fire again");
    public static final KeyMapping GUARD = army("guard", GLFW.GLFW_KEY_I, "Guard: hold the ground, never give chase");
    public static final KeyMapping LOOSE = army("loose", GLFW.GLFW_KEY_N, "Loose order, or close order again");
    public static final KeyMapping RUN = army("run", GLFW.GLFW_KEY_J, "At the double, or back to quick time");
    public static final KeyMapping FACE = army("face", GLFW.GLFW_KEY_E, "Face: then click the point to face");
    public static final KeyMapping CHARGE = army("charge", GLFW.GLFW_KEY_Z, "Charge: then click the enemy");
    public static final KeyMapping UNQUEUE = army("unqueue", GLFW.GLFW_KEY_BACKSPACE, "Drop the last queued order");

    // ---- the navy layer: ships in a sea battle
    public static final KeyMapping ROUND = navy("round", GLFW.GLFW_KEY_1, "Load round shot");
    public static final KeyMapping CHAIN = navy("chain", GLFW.GLFW_KEY_2, "Load chain shot");
    public static final KeyMapping GRAPE = navy("grape", GLFW.GLFW_KEY_3, "Load grape and canister");
    public static final KeyMapping SHELL = navy("shell", GLFW.GLFW_KEY_4, "Load shell");
    public static final KeyMapping SHIP_FIRE = navy("fire", GLFW.GLFW_KEY_F, "Fire at will, or hold fire");
    public static final KeyMapping LINE_AHEAD = navy("line_ahead", GLFW.GLFW_KEY_L, "Line ahead");
    public static final KeyMapping LINE_ABREAST = navy("line_abreast", GLFW.GLFW_KEY_K, "Line abreast");
    public static final KeyMapping SCREEN = navy("screen", GLFW.GLFW_KEY_J, "Screen ahead of the first ship");
    public static final KeyMapping HEAVE_TO = navy("hold", GLFW.GLFW_KEY_H, "Heave to");
    public static final KeyMapping CLOSE = navy("close", GLFW.GLFW_KEY_C, "Close with: then click an enemy ship");
    public static final KeyMapping KEEP_OFF = navy("keep_off", GLFW.GLFW_KEY_G, "Keep off at long range: then click an enemy ship");
    public static final KeyMapping BOARD = navy("board", GLFW.GLFW_KEY_B, "Board: then click an enemy ship");
    public static final KeyMapping FOLLOW = navy("follow", GLFW.GLFW_KEY_T, "Follow: then click one of your ships");
    public static final KeyMapping FLEE = navy("flee", GLFW.GLFW_KEY_R, "Break off and run");
    public static final KeyMapping PROPULSION = navy("propulsion", GLFW.GLFW_KEY_E, "Sail, steam, or both");
    public static final KeyMapping SPEED = navy("speed", GLFW.GLFW_KEY_Z, "Full or half ahead");
    public static final KeyMapping ADMIRAL = navy("admiral", GLFW.GLFW_KEY_X, "Hand her back to the admiral");
    public static final KeyMapping SCUTTLE = navy("scuttle", GLFW.GLFW_KEY_DELETE, "Scuttle her");

    /** the keys help on the commander's map */
    public static final KeyMapping HELP = new KeyMapping("key.octocraft.map.help", context(null), InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_F1, CAT_ARMY);

    /** is the keys help open */
    public static boolean helpOpen;

    /** keys the map layer took while they're held (the map doesn't also pan with them) */
    private static final Set<Integer> HELD = new HashSet<>();

    private MapKeys() {}

    public static void register(RegisterKeyMappingsEvent e) {
        for (Entry x : ARMY_KEYS) e.register(x.key());
        for (Entry x : NAVY_KEYS) e.register(x.key());
        e.register(HELP);
    }

    private static IKeyConflictContext context(ArmyMapUi.Layer layer) {
        return new IKeyConflictContext() {
            @Override
            public boolean isActive() {
                var s = Minecraft.getInstance().screen;
                return (s instanceof dev.octocraft.client.StrategicMapScreen || s instanceof dev.octocraft.client.worldmap.WorldMapScreen || BattleView.isOpen())
                        && (layer == null || ArmyMapUi.layer == layer);
            }

            @Override
            public boolean conflicts(IKeyConflictContext other) {
                return other == this;
            }
        };
    }

    private static KeyMapping army(String id, int key, String does) {
        KeyMapping k = new KeyMapping("key.octocraft.map." + id, ARMY, InputConstants.Type.KEYSYM, key, CAT_ARMY);
        ARMY_KEYS.add(new Entry(k, does));
        return k;
    }

    private static KeyMapping navy(String id, int key, String does) {
        KeyMapping k = new KeyMapping("key.octocraft.map.ship_" + id, NAVY, InputConstants.Type.KEYSYM, key, CAT_NAVY);
        NAVY_KEYS.add(new Entry(k, does));
        return k;
    }

    /** is {@code key} (a GLFW key code from a key press) the key bound to {@code k} */
    public static boolean is(KeyMapping k, int key) {
        InputConstants.Key b = k.getKey();
        return b.getType() == InputConstants.Type.KEYSYM && b.getValue() == key;
    }

    /** the bound key's name, for tooltips: "L", "Backspace" */
    public static String name(KeyMapping k) {
        return k.getTranslatedKeyMessage().getString();
    }

    /** the layer took {@code key}: until it is let go, the map doesn't pan with it */
    static void held(int key) { HELD.add(key); }

    /** is {@code key} held after the commander's map took it (the camera and the world map leave it alone) */
    public static boolean claimed(int key) {
        if (HELD.isEmpty()) return false;
        long win = Minecraft.getInstance().getWindow().getWindow();
        HELD.removeIf(k -> GLFW.glfwGetKey(win, k) != GLFW.GLFW_PRESS);
        return HELD.contains(key);
    }

    // ------------------------------------------------------------------------------------------- the keys help

    /** the help's rows for the layer showing: key, what it does ("" key: a heading) */
    static List<String[]> rows() {
        List<String[]> r = new ArrayList<>();
        boolean navy = ArmyMapUi.layer == ArmyMapUi.Layer.NAVY;
        if (!navy) {
            r.add(new String[] {"", "Orders (divisions selected)"});
            for (int i = 0; i < 9; i++) r.add(row(ARMY_KEYS.get(i)));
            r.add(new String[] {"", "Drill (divisions selected)"});
            for (int i = 9; i < ARMY_KEYS.size(); i++) r.add(row(ARMY_KEYS.get(i)));
            r.add(new String[] {"", "Selection"});
            r.add(new String[] {"Ctrl+1-9", "Make a control group of the selection"});
            r.add(new String[] {"Shift+1-9", "Select a control group"});
            r.add(new String[] {"Ctrl+A", "Select all your divisions"});
            r.add(new String[] {"Ctrl+G", "Put the selection in a new army group"});
            r.add(new String[] {"Ctrl+U", "Take the selection out of its army group"});
            r.add(new String[] {"Shift", "With an order or a formation: after the queued orders"});
            r.add(new String[] {"", "Squads picked (numbered markers)"});
            r.add(new String[] {"F / R / H / D", "Fire at will / return fire / hold fire / the division's rules"});
        } else {
            r.add(new String[] {"", "Ships in battle selected"});
            for (Entry e : NAVY_KEYS) r.add(row(e));
            r.add(new String[] {"Ctrl+A", "Select all your ships in battle"});
        }
        r.add(new String[] {"", "On the map"});
        r.add(new String[] {"W A S D", "Pan (a key just used for an order doesn't pan)"});
        if (BattleView.isOpen()) {
            r.add(new String[] {"Q / E", "Turn the view (square and face: Alt+" + name(SQUARE) + ", Alt+" + name(FACE) + ")"});
            r.add(new String[] {"Space", "Go to the selected divisions"});
        } else r.add(new String[] {"Q / E", "Turn the view (strategic map; not while used for an order)"});
        r.add(new String[] {"Esc", "Cancel the order waiting for its place"});
        r.add(new String[] {"Enter", "Finish a line, a patrol or an area being drawn"});
        r.add(new String[] {"R / Delete", "Over a drawn area: rename it / remove it (nothing selected)"});
        r.add(new String[] {"1-5", "Map mode (with nothing selected on the navy layer)"});
        r.add(new String[] {name(HELP) + " or ?", "Show or hide these keys"});
        return r;
    }

    private static String[] row(Entry e) {
        return new String[] {name(e.key()), e.does()};
    }

    /** the keys help: a panel in the middle of the map listing the layer's keys (click or a key closes it) */
    static void renderHelp(GuiGraphics g, Font font, int width, int height) {
        List<String[]> rows = rows();
        int keyW = 0, textW = 0;
        for (String[] r : rows) {
            if (r[0].isEmpty()) continue;
            keyW = Math.max(keyW, font.width(r[0]));
            textW = Math.max(textW, font.width(r[1]));
        }
        int colW = keyW + 8 + textW, perCol = rows.size();
        int maxH = height - 40;
        int cols = 1;
        while (cols < 3 && 30 + perCol * 10 > maxH) { cols++; perCol = (rows.size() + cols - 1) / cols; }
        int avail = (width - 16 - 2 * Theme.PAD - (cols - 1) * 12) / cols;
        if (colW > avail) { textW = Math.max(40, avail - keyW - 8); colW = keyW + 8 + textW; }
        int w = cols * colW + (cols - 1) * 12 + 2 * Theme.PAD, h = 22 + perCol * 10 + 14;
        h = Math.min(h, height - 8);
        int x0 = (width - w) / 2, y0 = Math.max(4, (height - h) / 2);
        Theme.panel(g, x0, y0, x0 + w, y0 + h);
        Theme.header(g, x0, y0, x0 + w, ArmyMapUi.layer == ArmyMapUi.Layer.NAVY ? "Keys: the navy" : "Keys: the army");
        for (int i = 0; i < rows.size(); i++) {
            int c = i / perCol, k = i % perCol;
            int x = x0 + Theme.PAD + c * (colW + 12), y = y0 + 20 + k * 10;
            if (y + 9 > y0 + h - 12) continue;
            String[] r = rows.get(i);
            if (r[0].isEmpty()) g.drawString(font, font.plainSubstrByWidth(r[1], colW), x, y, Theme.BRASS, false);
            else {
                g.drawString(font, r[0], x + keyW - font.width(r[0]), y, Theme.PAPER, false);
                g.drawString(font, ellipsis(font, r[1], textW), x + keyW + 8, y, Theme.KHAKI, false);
            }
        }
        String foot = "Change the one-key orders under Options, Controls. Click or press any key to close.";
        g.drawString(font, ellipsis(font, foot, w - 2 * Theme.PAD), x0 + Theme.PAD, y0 + h - 11, Theme.DIM, false);
    }

    /** {@code s} cut to {@code w} pixels with "…" when it doesn't fit */
    public static String ellipsis(Font font, String s, int w) {
        if (font.width(s) <= w) return s;
        return font.plainSubstrByWidth(s, Math.max(0, w - font.width("…"))) + "…";
    }
}
