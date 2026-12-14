package dev.octocraft.client.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.octocraft.client.Theme;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * A drop-down in the {@link Theme}: a plate showing "Prefix: current ▾"; a click opens the list of choices under it
 * (searchable when long, one hover explanation per choice), a pick sets it and calls {@code onChange}. With the
 * keyboard: Enter or Space opens it, Up and Down step through the choices without opening it. The list is drawn
 * over everything by {@link UiOverlay}. For hand-drawn panels, {@link #openList} opens the same list at any spot.
 */
public class Dropdown<T> extends AbstractWidget {
    private final String prefix;
    private final Supplier<List<Choice<T>>> choices;
    @Nullable private T value;
    private final Consumer<T> onChange;

    public Dropdown(int x, int y, int w, int h, String prefix, Supplier<List<Choice<T>>> choices, @Nullable T value, Consumer<T> onChange) {
        super(x, y, w, h, Component.literal(prefix));
        this.prefix = prefix;
        this.choices = choices;
        this.value = value;
        this.onChange = onChange;
    }

    public Dropdown(int x, int y, int w, int h, String prefix, List<Choice<T>> choices, @Nullable T value, Consumer<T> onChange) {
        this(x, y, w, h, prefix, () -> choices, value, onChange);
    }

    @Nullable
    public T value() { return value; }

    /** sets the value without calling onChange */
    public void setValue(@Nullable T v) { value = v; }

    /** picks a value as the player would (onChange runs when it changed) */
    public void select(T v) {
        boolean changed = !Objects.equals(v, value);
        value = v;
        if (changed) onChange.accept(v);
    }

    public List<Choice<T>> choices() { return choices.get(); }

    /** what the plate shows for the current value */
    public String shownLabel() {
        for (Choice<T> c : choices.get()) if (Objects.equals(c.value(), value)) return c.label();
        return value == null ? "-" : String.valueOf(value);
    }

    /** opens the list under the plate (also for tests); returns it */
    public Menu open() {
        return openList(getX(), getY() + getHeight(), getWidth(), getY(), choices.get(), value, this::select);
    }

    @Override
    public void onClick(double mx, double my) {
        open();
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (!active || !visible || !isFocused()) return false;
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_KP_ENTER) {
            open();
            return true;
        }
        if (key == GLFW.GLFW_KEY_DOWN || key == GLFW.GLFW_KEY_UP) {
            List<Choice<T>> cs = choices.get();
            int at = -1;
            for (int i = 0; i < cs.size(); i++) if (Objects.equals(cs.get(i).value(), value)) at = i;
            int dir = key == GLFW.GLFW_KEY_DOWN ? 1 : -1;
            for (int k = 1; k <= cs.size(); k++) {
                int i = Math.floorMod(at + dir * k, cs.size());
                if (cs.get(i).enabled()) { select(cs.get(i).value()); break; }
            }
            return true;
        }
        return false;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
        Font font = Minecraft.getInstance().font;
        int x0 = getX(), y0 = getY(), x1 = x0 + getWidth(), y1 = y0 + getHeight();
        boolean hot = active && (isHovered() && !UiOverlay.covers(mouseX, mouseY) || isFocused());
        RenderSystem.enableBlend();
        g.fill(x0, y0, x1, y1, !active ? 0xFF3E3024 : hot ? Theme.BRASS : Theme.EDGE);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, !active ? 0xFF2E241B : hot ? 0xFF4A3424 : 0xFF2A1E14);
        String text = (prefix.isEmpty() ? "" : prefix + ": ") + shownLabel();
        int ty = y0 + (getHeight() - 8) / 2;
        g.drawString(font, font.plainSubstrByWidth(text, getWidth() - 16), x0 + 4, ty, !active ? Theme.DIM : hot ? Theme.PAPER : Theme.KHAKI, false);
        g.drawString(font, "▾", x1 - 9, ty, active ? Theme.BRASS : Theme.DIM, false);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        defaultButtonNarrationText(out);
    }

    @Override
    public Component getMessage() {
        return Component.literal((prefix.isEmpty() ? "" : prefix + ": ") + shownLabel());
    }

    // ------------------------------------------------------------------------------------------- the list on its own

    /**
     * opens a list of choices with its top-left at {@code x, y} (at least {@code minWidth} wide; when there's no
     * room below it opens upwards from {@code anchorTop}); {@code current} is marked; long lists get a search line
     */
    public static <T> Menu openList(int x, int y, int minWidth, int anchorTop, List<Choice<T>> choices, @Nullable T current, Consumer<T> pick) {
        List<Menu.Row> rows = new ArrayList<>();
        for (Choice<T> c : choices)
            rows.add(new Menu.Row(Menu.Kind.ITEM, c.label(), c.enabled(), c.tip(), () -> pick.accept(c.value()), Objects.equals(c.value(), current)));
        Menu m = new Menu(rows, x, y, minWidth, anchorTop, choices.size() >= Menu.SEARCH_FROM);
        UiOverlay.open(m);
        return m;
    }

    /** the same under a rectangle (a hand-drawn button) */
    public static <T> Menu openBelow(int x, int y, int w, int h, List<Choice<T>> choices, @Nullable T current, Consumer<T> pick) {
        return openList(x, y + h, w, y, choices, current, pick);
    }
}
