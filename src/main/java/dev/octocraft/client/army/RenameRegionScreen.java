package dev.octocraft.client.army;

import dev.octocraft.war.Fronts;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/** a small box over the map for renaming a front line, air zone or sea area (hover it and press R) */
public final class RenameRegionScreen extends Screen {
    private final Screen parent;
    private final String id;
    private final String old;
    private EditBox box;

    RenameRegionScreen(Screen parent, String id, String old) {
        super(Component.literal("Rename"));
        this.parent = parent;
        this.id = id;
        this.old = old;
    }

    @Override
    protected void init() {
        int x = width / 2 - 100, y = height / 2 - 10;
        box = new EditBox(font, x, y, 200, 20, Component.literal("Name"));
        box.setMaxLength(32);
        box.setValue(old);
        addRenderableWidget(box);
        setInitialFocus(box);
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Rename"), b -> done()).bounds(x, y + 26, 98, 20).build());
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Cancel"), b -> onClose()).bounds(x + 102, y + 26, 98, 20).build());
    }

    private void done() {
        String name = box.getValue().strip();
        if (!name.isEmpty() && !name.equals(old))
            ClientArmy.sendIds(Fronts.OP + Fronts.Op.RENAME.ordinal(), List.of(id), List.of(), name, false);
        onClose();
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { done(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        g.drawCenteredString(font, "Rename \"" + old + "\"", width / 2, height / 2 - 26, 0xFFFFFF);
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }
}
