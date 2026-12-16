package dev.octocraft.client.camera;

import dev.octocraft.client.OctocraftClient;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * Invisible screen that holds the mouse cursor and input while the top-down camera is active. The world
 * keeps rendering behind it (no blur, no pause); the active mode draws its UI on top.
 */
public class TopDownScreen extends Screen {
    private static final int EDGE = 3;
    private final TopDownCamera cam;
    private double lastX, lastY;

    public TopDownScreen(TopDownCamera cam) {
        super(Component.literal("Eagle view"));
        this.cam = cam;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // no background: the world stays visible
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        lastX = mouseX;
        lastY = mouseY;
        if (cam.mode() != null) cam.mode().renderHud(g, mouseX, mouseY, partialTick, cam);
    }

    @Override
    public void tick() {
        if (!cam.active()) {                              // the view was left while another window lay over it
            minecraft.setScreen(null);
            return;
        }
        // Edge panning, unless the cursor rests on the mode's UI.
        if (cam.mode() == null || cam.mode().isOverUi(lastX, lastY) || dev.octocraft.client.ui.UiOverlay.isOpen()) return;
        double speed = 0.8 + cam.zoom() * 0.03;
        if (lastX <= EDGE) cam.pan(0, -speed);
        if (lastX >= width - 1 - EDGE) cam.pan(0, speed);
        if (lastY <= EDGE) cam.pan(speed, 0);
        if (lastY >= height - 1 - EDGE) cam.pan(-speed, 0);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return cam.mode() != null && cam.mode().mouseClicked(mouseX, mouseY, button, cam);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (cam.mode() != null && cam.mode().mouseDragged(mouseX, mouseY, button, cam)) return true;
        if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE || button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && cam.mode() != null && cam.mode().rightDragTurns()) {
            cam.rotate((float) dx * 0.6f, (float) dy * 0.4f);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (cam.mode() != null) cam.mode().mouseReleased(mouseX, mouseY, button, cam);
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (cam.mode() != null && cam.mode().mouseScrolled(mouseX, mouseY, scrollY, cam)) return true;
        cam.zoomBy(scrollY);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE || OctocraftClient.EAGLE_VIEW.matches(key, scanCode)) {
            if (cam.mode() != null && (key == GLFW.GLFW_KEY_ESCAPE || !(cam.mode() instanceof dev.octocraft.client.town.TownBuildMode)) && cam.mode().keyPressed(key, scanCode, modifiers, cam)) return true;
            cam.exit();
            return true;
        }
        if (cam.mode() != null && cam.mode().keyPressed(key, scanCode, modifiers, cam)) return true;
        return true;   // swallow everything else so WASD etc. don't reach the game
    }

    @Override
    public boolean shouldCloseOnEsc() { return false; }

    @Override
    public void removed() {
        // Closed by something else (death screen, disconnect): leave the camera too.
        if (cam.active() && minecraft != null && !(minecraft.screen instanceof TopDownScreen)) {
            minecraft.execute(() -> {
                if (!(minecraft.screen instanceof TopDownScreen) && !(cam.mode() != null && minecraft.screen != null && cam.mode().keepsUnder(minecraft.screen))) cam.exit();
            });
        }
    }
}
