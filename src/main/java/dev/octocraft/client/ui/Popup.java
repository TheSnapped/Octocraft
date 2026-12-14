package dev.octocraft.client.ui;

import net.minecraft.client.gui.GuiGraphics;

/** Something drawn over a whole screen that takes the input first while it is open (a drop-down list, a context menu). */
public interface Popup {
    void render(GuiGraphics g, int mouseX, int mouseY);

    /** a press anywhere: true if it was inside (handled); false closes the popup */
    boolean mouseClicked(double mx, double my, int button);

    default void mouseScrolled(double mx, double my, double dy) {}

    /** a key while open (Esc is handled by the overlay) */
    default void keyPressed(int key, int mods) {}

    default void charTyped(char c) {}

    boolean contains(double mx, double my);
}
