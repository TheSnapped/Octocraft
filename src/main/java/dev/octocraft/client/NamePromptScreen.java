package dev.octocraft.client;

import dev.octocraft.world.TerritoryService;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Small "enter a name" dialog over the strategic map (used for founding a faction). */
public class NamePromptScreen extends Screen implements StrategicUi {
    private final Screen parent;
    private final Component hint;
    private final Consumer<String> done;
    private EditBox box;
    private final String initial;
    private final int min, max;

    public NamePromptScreen(Screen parent, Component title, Component hint, Consumer<String> done) {
        this(parent, title, hint, "", TerritoryService.NAME_MIN, TerritoryService.NAME_MAX, done);
    }

    /** a prompt starting at {@code initial}, accepting {@code min}..{@code max} characters (min 0: blank clears) */
    public NamePromptScreen(Screen parent, Component title, Component hint, String initial, int min, int max, Consumer<String> done) {
        super(title);
        this.parent = parent;
        this.hint = hint;
        this.done = done;
        this.initial = initial;
        this.min = min;
        this.max = max;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        int x = width / 2 - 110, y = height / 2 - 40;
        box = addRenderableWidget(new EditBox(font, x + 10, y + 24, 200, 18, title));
        box.setMaxLength(max);
        box.setValue(initial);
        box.setHint(hint);
        setInitialFocus(box);
        Button ok = addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("gui.done"), b -> confirm())
                .bounds(x + 114, y + 52, 96, 20).build());
        ok.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Enter: done · Esc: back")));
        box.setResponder(v -> ok.active = v.strip().length() >= min);
        ok.active = box.getValue().strip().length() >= min;
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("gui.back"), b -> onClose()).bounds(x + 10, y + 52, 96, 20).build());
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x50000000);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        int x = width / 2 - 110, y = height / 2 - 40;
        dev.octocraft.client.Theme.panel(g, x, y, x + 220, y + 80);
        g.renderOutline(x, y, 220, 80, 0xFF6B5A3A);
        g.drawString(font, title, x + 10, y + 9, 0xFFE0C060);
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
    }

    private void confirm() {
        String v = box.getValue().strip();
        if (v.length() >= min) {
            done.accept(v);
            onClose();
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
            confirm();                                         // Enter confirms, Esc (the screen's default) goes back
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
