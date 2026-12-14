package dev.octocraft.client;

import dev.octocraft.network.FoundTownPayload;
import dev.octocraft.town.Defs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Opened by the Town Charter: name the town and pick its architectural style. */
public class StylePickerScreen extends Screen {
    private static final int PANEL = 0xE02A1F16, EDGE = Theme.EDGE, PAPER = Theme.PAPER, KHAKI = Theme.KHAKI, DIM = Theme.DIM;
    private final BlockPos ground;
    private Direction facing;
    private final String presetName;
    private EditBox name;
    private String selected = Defs.DEFAULT_STYLE;
    private final List<Map.Entry<String, Defs.Style>> styles = new ArrayList<>();

    public static void open(BlockPos ground, Direction facing, String name) {
        Minecraft.getInstance().setScreen(new StylePickerScreen(ground, facing, name));
    }

    private StylePickerScreen(BlockPos ground, Direction facing, String name) {
        super(Component.literal("Found a town"));
        this.ground = ground;
        this.facing = facing;
        this.presetName = name;
        styles.addAll(Defs.STYLES.client().entrySet());
        styles.removeIf(e -> e.getValue().isNative() || e.getValue().hidden());   // the native peoples' styles are the game's own
        styles.sort((a, b) -> a.getValue().order() - b.getValue().order());
        // a nation's towns are always built in its culture's style (the server enforces it): no choice to make
        var nation = ClientState.myNation();
        if (nation != null) {
            String culture = styles.stream().anyMatch(e -> e.getKey().equals(nation.culture)) ? nation.culture : Defs.DEFAULT_STYLE;
            styles.removeIf(e -> !e.getKey().equals(culture));
            selected = culture;
        }
        if (!styles.isEmpty() && styles.stream().noneMatch(e -> e.getKey().equals(selected))) selected = styles.getFirst().getKey();
    }

    // Layout: styles in two columns so six or more fit at small GUI sizes; the panel is sized to its content.
    private static final int PW = 290, BW = 132, ROWH = 24, DESC_LINES = 4;

    /** one style: shown as a line, not as buttons */
    private boolean fixed() { return styles.size() <= 1; }

    private int rows() { return fixed() ? 1 : (styles.size() + 1) / 2; }

    private int panelH() { return 58 + rows() * ROWH + 6 + DESC_LINES * 10 + 8 + 20 + 10; }

    private int top() { return Math.max(2, (height - panelH()) / 2); }

    private int bx(int i) { return width / 2 - BW - 2 + (i % 2) * (BW + 4); }

    private int by(int i) { return top() + 58 + (i / 2) * ROWH; }

    @Override
    protected void init() {
        int cx = width / 2, top = top();
        name = new EditBox(font, cx - 120, top + 26, 240, 18, Component.literal("Town name"));
        name.setMaxLength(32);
        name.setValue(presetName);
        name.setHint(Component.literal("Town name (empty = random)"));
        addRenderableWidget(name);
        for (int i = 0; i < styles.size() && !fixed(); i++) {
            String id = styles.get(i).getKey();
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal(styles.get(i).getValue().name()), b -> {
                        if (id.equals(selected) && dev.octocraft.client.ui.DoubleClick.check("style:" + id)) found();   // double-click: found
                        else { selected = id; dev.octocraft.client.ui.DoubleClick.check("style:" + id); }
                    })
                    .bounds(bx(i), by(i), BW, 20).build());
        }
        int y = top + panelH() - 30;
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Found town"), b -> found()).bounds(cx - 141, y, 92, 20)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Enter: found the town · Esc: cancel"))).build());
        turn = dev.octocraft.client.Theme.button(facingLabel(), b -> turn()).bounds(cx - 46, y, 92, 20)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("The way the town hall's front faces. Click or press R to turn it.")))
                .build();
        addRenderableWidget(turn);
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Cancel"), b -> onClose()).bounds(cx + 49, y, 92, 20).build());
    }

    private Button turn;

    private void found() {
        PacketDistributor.sendToServer(new FoundTownPayload(ground, facing.get2DDataValue(), selected, name.getValue()));
        onClose();
    }

    private Component facingLabel() {
        String d = facing.getName();
        return Component.literal("Faces " + Character.toUpperCase(d.charAt(0)) + d.substring(1));
    }

    /** a quarter turn clockwise */
    private void turn() {
        facing = facing.getClockWise();
        if (turn != null) turn.setMessage(facingLabel());
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_R && (name == null || !name.isFocused())) { turn(); return true; }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) { found(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        int cx = width / 2, top = top();
        g.drawCenteredString(font, "FOUND A TOWN", cx, top + 8, PAPER);
        for (int i = 0; i < styles.size() && !fixed(); i++)
            if (styles.get(i).getKey().equals(selected)) g.renderOutline(bx(i) - 2, by(i) - 2, BW + 4, 24, 0xFFE0A040);
        Defs.Style s = Defs.STYLES.client().get(selected);
        if (fixed() && s != null)
            g.drawCenteredString(font, "Built in the " + s.name() + " style (your nation's culture)", cx, by(0) + 6, PAPER);
        if (s != null) {
            int ty = top + 58 + rows() * ROWH + 6;
            var lines = font.split(Component.literal(s.description()), PW - 24);
            for (int i = 0; i < Math.min(DESC_LINES, lines.size()); i++, ty += 10)
                g.drawCenteredString(font, lines.get(i), cx, ty, KHAKI);
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        super.renderBackground(g, mx, my, pt);
        int cx = width / 2, top = top();
        g.fill(cx - PW / 2, top, cx + PW / 2, top + panelH(), PANEL);
        g.renderOutline(cx - PW / 2, top, PW, panelH(), EDGE);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
