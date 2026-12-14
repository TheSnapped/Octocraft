package dev.octocraft.client;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * The stateless drop-down for screens that rebuild their widgets on every change: a button showing the current
 * choice ("From: Hamburg ▾") that opens the shared list ({@link dev.octocraft.client.ui.Dropdown#openList}). The list
 * itself is drawn and fed input by {@link dev.octocraft.client.ui.UiOverlay}; the forwarding methods below are kept
 * for the screens that call them and do nothing now.
 */
public final class Dropdown {
    /** one choice: its value and what the list shows (greyed and not pickable when not {@code enabled}) */
    public record Choice<T>(T value, String label, boolean enabled, @Nullable String tip) {
        public Choice(T value, String label) { this(value, label, true, null); }

        public Choice(T value, String label, boolean enabled) { this(value, label, enabled, null); }
    }

    private Dropdown() {}

    /**
     * a themed button that opens the list: {@code label} is what it shows now (" ▾" is added), the choices are fetched
     * when it's pressed; {@code current} is marked in the list
     */
    public static <T> Button.Builder button(Component label, Supplier<List<Choice<T>>> choices, @Nullable T current, Consumer<T> pick) {
        return Theme.button(label.copy().append(" ▾"), b -> show(b.getX(), b.getY() + b.getHeight(), b.getWidth(), choices.get(), current, pick));
    }

    public static <T> void show(int x, int y, int minWidth, List<Choice<T>> choices, @Nullable T current, Consumer<T> pick) {
        dev.octocraft.client.ui.Dropdown.openList(x, y, minWidth, y - 18, choices.stream()
                .map(c -> new dev.octocraft.client.ui.Choice<>(c.value(), c.label(), c.enabled(), c.tip())).toList(), current, pick);
    }

    public static boolean isOpen() { return dev.octocraft.client.ui.UiOverlay.isOpen(); }

    public static void close() { dev.octocraft.client.ui.UiOverlay.close(); }

    /** the overlay draws the list now */
    public static void renderOpen(GuiGraphics g, int mouseX, int mouseY) {}

    /** the overlay takes the clicks first now */
    public static boolean clicked(double mx, double my) { return false; }

    public static boolean scrolled(double mx, double my, double sy) { return false; }

    public static boolean keyPressed(int key) { return false; }
}
