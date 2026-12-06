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
    private static final int PANEL = 0xE0262B1A, EDGE = 0xFF6B6F3A, PAPER = 0xFFEDE3C4, KHAKI = 0xFFD9CBA0, DIM = 0xFF8A8670;
    private final BlockPos ground;
    private final Direction facing;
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
        styles.sort((a, b) -> a.getValue().order() - b.getValue().order());
        if (!styles.isEmpty() && styles.stream().noneMatch(e -> e.getKey().equals(selected))) selected = styles.getFirst().getKey();
    }

    @Override
    protected void init() {
        int cx = width / 2, top = height / 2 - 90;
        name = new EditBox(font, cx - 100, top + 26, 200, 18, Component.literal("Town name"));
        name.setMaxLength(32);
        name.setValue(presetName);
        name.setHint(Component.literal("Town name (empty = random)"));
        addRenderableWidget(name);
        int y = top + 58;
        for (var e : styles) {
            String id = e.getKey();
            addRenderableWidget(Button.builder(Component.literal(e.getValue().name()), b -> selected = id)
                    .bounds(cx - 100, y, 200, 20).build());
            y += 24;
        }
        addRenderableWidget(Button.builder(Component.literal("Found town"), b -> {
            PacketDistributor.sendToServer(new FoundTownPayload(ground, facing.get2DDataValue(), selected, name.getValue()));
            onClose();
        }).bounds(cx - 100, y + 30, 98, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose()).bounds(cx + 2, y + 30, 98, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        int cx = width / 2, top = height / 2 - 90;
        g.drawCenteredString(font, "FOUND A TOWN", cx, top + 8, PAPER);
        int y = top + 58;
        for (var e : styles) {
            if (e.getKey().equals(selected)) g.renderOutline(cx - 102, y - 2, 204, 24, 0xFFE0A040);
            y += 24;
        }
        Defs.Style s = Defs.STYLES.client().get(selected);
        if (s != null) {
            int ty = y + 2;
            for (var line : font.split(Component.literal(s.description()), 260)) {
                g.drawCenteredString(font, line, cx, ty, KHAKI);
                ty += 10;
            }
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        super.renderBackground(g, mx, my, pt);
        int cx = width / 2, top = height / 2 - 90;
        g.fill(cx - 140, top, cx + 140, top + 260, PANEL);
        g.renderOutline(cx - 140, top, 280, 260, EDGE);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
