package dev.octocraft.client.camera;

import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * A mode of the shared top-down camera. The camera owns movement (pan, zoom, rotate, cursor picking);
 * a mode owns what the player can do and see in it. Town building is one mode; the strategic map
 * (Mayo19x) is meant to be another. Every method has a do-nothing default.
 */
public interface CameraMode {
    /** Shown in the top bar. */
    String title();

    default void onEnter(TopDownCamera cam) {}

    default void onExit(TopDownCamera cam) {}

    /** Once per client tick while active. */
    default void tick(TopDownCamera cam) {}

    /** World-space drawing (ghosts, outlines, borders). Called at RenderLevelStageEvent AFTER_PARTICLES. */
    default void renderWorld(RenderLevelStageEvent event, TopDownCamera cam) {}

    /** Screen-space UI, in GUI-scaled coordinates. */
    default void renderHud(GuiGraphics g, int mouseX, int mouseY, float partialTick, TopDownCamera cam) {}

    /** True if the point is over this mode's UI (no world picking or edge panning there). */
    default boolean isOverUi(double mouseX, double mouseY) { return false; }

    /** Return true to consume the click. button: 0 left, 1 right, 2 middle. */
    default boolean mouseClicked(double mouseX, double mouseY, int button, TopDownCamera cam) { return false; }

    /** Return true to consume the scroll (otherwise the camera zooms). */
    default boolean mouseScrolled(double mouseX, double mouseY, double delta, TopDownCamera cam) { return false; }

    /** a drag with a button held (e.g. a scroll slider); true if the mode took it */
    default boolean mouseDragged(double mouseX, double mouseY, int button, TopDownCamera cam) { return false; }

    default void mouseReleased(double mouseX, double mouseY, int button, TopDownCamera cam) {}

    /** Return true to consume the key. */
    default boolean keyPressed(int key, int scanCode, int modifiers, TopDownCamera cam) { return false; }

    /** how flat the camera may look, in degrees below the horizon */
    default float minPitch() { return 25; }

    default double minDistance() { return TopDownCamera.MIN_DIST; }

    default double maxDistance() { return TopDownCamera.MAX_DIST; }

    /** somewhere this mode may look besides near the player and the nation's land (the server has the last word: EagleView) */
    default boolean mayLook(double x, double z) { return false; }

    /** a right drag the mode doesn't take turns the camera, as a middle drag does */
    default boolean rightDragTurns() { return false; }

    /** a small screen opened over the view (a name prompt) that goes back to it: don't leave the camera */
    default boolean keepsUnder(net.minecraft.client.gui.screens.Screen s) { return false; }

    /** One-line control help shown at the bottom right. */
    default String help() { return ""; }
}
