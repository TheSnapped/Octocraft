package dev.octocraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The strategic (RTS) camera. While active, the world is rendered from a client-only {@link Marker} entity that
 * orbits a focus point on the ground: WASD / screen edges pan, scroll zooms, Q/E or right-drag rotates.
 * The player stays where they were; nothing here touches the server.
 */
public final class StrategicCamera {
    // limits
    private static final double MIN_DISTANCE = 12;
    private static final double MAX_DISTANCE = 220;
    private static final float MIN_PITCH = 35, MAX_PITCH = 89;
    private static final int EDGE = 4;                 // px from the window edge that starts edge-panning

    private static boolean active;
    private static Marker eye;
    private static boolean savedHideGui;

    // the camera orbits (focusX, focusZ) on the ground at `distance`, looking down at `pitch`, facing `yaw`
    private static double focusX, focusZ, groundY;
    private static double distance = 60, targetDistance = 60;
    private static float yaw, pitch = 60;
    private static long lastNanos;

    private StrategicCamera() {}

    public static boolean isActive() {
        return active;
    }

    public static void toggle() {
        if (active) deactivate(); else activate();
    }

    public static void activate() {
        Minecraft mc = Minecraft.getInstance();
        if (active || mc.player == null || mc.level == null) return;
        active = true;
        focusX = mc.player.getX();
        focusZ = mc.player.getZ();
        groundY = mc.player.getY();
        yaw = mc.player.getYRot();
        lastNanos = System.nanoTime();
        eye = new Marker(EntityType.MARKER, mc.level);
        place(1);
        eye.xo = eye.getX(); eye.yo = eye.getY(); eye.zo = eye.getZ();
        mc.setCameraEntity(eye);
        savedHideGui = mc.options.hideGui;
        mc.options.hideGui = true;                     // no hotbar / hand while in the strategic view
        mc.setScreen(new StrategicMapScreen());
    }

    public static void deactivate() {
        Minecraft mc = Minecraft.getInstance();
        if (!active) return;
        active = false;
        if (mc.player != null) mc.setCameraEntity(mc.player);
        mc.options.hideGui = savedHideGui;
        eye = null;
        if (mc.screen instanceof StrategicUi) mc.setScreen(null);
    }

    /** Called every frame before rendering: input, smoothing, and moving the eye. */
    public static void frame() {
        if (!active) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || eye == null || !(mc.screen instanceof StrategicUi)) {
            deactivate();          // left the world, died, or another screen opened
            return;
        }
        boolean input = mc.screen instanceof StrategicMapScreen    // no panning while typing a nation name
                && !dev.octocraft.client.ui.UiOverlay.isOpen();   // or picking from a menu
        long now = System.nanoTime();
        double dt = Math.min((now - lastNanos) / 1e9, 0.1);
        lastNanos = now;

        long win = mc.getWindow().getWindow();
        double speed = (12 + distance * 1.6) * dt;    // pan faster when zoomed out
        if (input && down(win, mc.options.keySprint)) speed *= 3;
        double fwd = 0, side = 0;
        if (input && down(win, mc.options.keyUp)) fwd += 1;
        if (input && down(win, mc.options.keyDown)) fwd -= 1;
        if (input && down(win, mc.options.keyLeft)) side -= 1;
        if (input && down(win, mc.options.keyRight)) side += 1;

        // edge panning (only when the window has focus and the cursor is inside it)
        if (input && mc.isWindowActive()) {
            double mx = mc.mouseHandler.xpos(), my = mc.mouseHandler.ypos();
            int w = mc.getWindow().getScreenWidth(), h = mc.getWindow().getScreenHeight();
            if (mx >= 0 && my >= 0 && mx < w && my < h) {
                if (mx < EDGE) side -= 1;
                if (mx > w - EDGE) side += 1;
                if (my < EDGE) fwd += 1;
                if (my > h - EDGE) fwd -= 1;
            }
        }
        // Q/E turn the view, unless the commander's map took the key (square / face with divisions selected)
        if (input && InputConstants.isKeyDown(win, InputConstants.KEY_Q) && !dev.octocraft.client.army.MapKeys.claimed(InputConstants.KEY_Q)) yaw -= 90 * dt;
        if (input && InputConstants.isKeyDown(win, InputConstants.KEY_E) && !dev.octocraft.client.army.MapKeys.claimed(InputConstants.KEY_E)) yaw += 90 * dt;

        double rad = Math.toRadians(yaw);
        double fx = -Math.sin(rad), fz = Math.cos(rad);     // Minecraft yaw: 0 = +Z (south)
        focusX += (fx * fwd - fz * side) * speed;
        focusZ += (fz * fwd + fx * side) * speed;

        // keep the view over terrain the client actually has (the server only sends chunks near the player)
        double limit = Math.max(16, (mc.options.getEffectiveRenderDistance() - 2) * 16);
        double dx = focusX - mc.player.getX(), dz = focusZ - mc.player.getZ();
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len > limit) {
            focusX = mc.player.getX() + dx / len * limit;
            focusZ = mc.player.getZ() + dz / len * limit;
        }

        distance += (targetDistance - distance) * Math.min(1, dt * 10);
        place(dt);
    }

    private static void place(double dt) {
        Minecraft mc = Minecraft.getInstance();
        int bx = Mth.floor(focusX), bz = Mth.floor(focusZ);
        if (mc.level.hasChunk(bx >> 4, bz >> 4)) {
            double g = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
            groundY += (g - groundY) * Math.min(1, dt * 6);
        }
        double p = Math.toRadians(pitch), r = Math.toRadians(yaw);
        double back = Math.cos(p) * distance;
        double x = focusX + Math.sin(r) * back;
        double z = focusZ - Math.cos(r) * back;
        double y = groundY + Math.sin(p) * distance;
        // set both current and previous positions: the camera interpolates between them inside a frame
        eye.setPos(x, y, z);
        eye.xo = x; eye.yo = y; eye.zo = z;
        eye.xOld = x; eye.yOld = y; eye.zOld = z;
        eye.setYRot(yaw); eye.yRotO = yaw;
        eye.setXRot(pitch); eye.xRotO = pitch;
    }

    /** centre the view on a point */
    public static void lookAt(double x, double z) {
        focusX = x;
        focusZ = z;
    }

    public static void zoom(double scroll) {
        targetDistance = Mth.clamp(targetDistance * Math.pow(0.88, scroll), MIN_DISTANCE, MAX_DISTANCE);
    }

    public static void rotate(double dx, double dy) {
        yaw += (float) dx * 0.3f;
        pitch = Mth.clamp(pitch + (float) dy * 0.3f, MIN_PITCH, MAX_PITCH);
    }

    public static float yaw() {
        return yaw;
    }

    public static float pitch() {
        return pitch;
    }

    private static boolean down(long win, KeyMapping k) {
        InputConstants.Key key = k.getKey();
        return key.getType() == InputConstants.Type.KEYSYM && InputConstants.isKeyDown(win, key.getValue())
                && !dev.octocraft.client.army.MapKeys.claimed(key.getValue());   // not a key the commander's map just took (ctrl+A, an order)
    }
}
