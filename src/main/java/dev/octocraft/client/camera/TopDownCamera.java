package dev.octocraft.client.camera;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Vector3f;
import dev.octocraft.network.EagleViewPayload;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Shared top-down ("eagle view") camera. While active, the game renders from an invisible marker entity
 * that orbits a focus point on the ground; the player stays where they were. A {@link CameraMode} decides
 * what the view is for. Controls: WASD / screen edges pan, Q/E or middle-drag rotate, scroll zooms.
 */
public final class TopDownCamera {
    public static final TopDownCamera INSTANCE = new TopDownCamera();
    /** Fixed vertical field of view while active (also used for cursor picking). */
    public static final float FOV = 50f;
    public static final double MIN_DIST = 8, MAX_DIST = 140;

    private CameraMode mode;
    private Marker eye;
    // targets (set by input) and smoothed current values
    private double tx, tz, x, z, y;
    private float tYaw, yaw, tPitch = 55f, pitch = 55f;
    private double tDist = 45, dist = 45;

    public boolean active() { return mode != null; }

    public CameraMode mode() { return mode; }

    /** Switches into top-down view with the given mode, looking at (x, z). */
    public void enter(CameraMode newMode, double focusX, double focusZ) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (active()) exit();
        mode = newMode;
        tx = x = focusX;
        tz = z = focusZ;
        y = groundY(mc.level, Mth.floor(x), Mth.floor(z)) + 1;
        tYaw = yaw = Mth.wrapDegrees(mc.player.getYRot());
        eye = new Marker(EntityType.MARKER, mc.level);
        place(true);
        mc.setCameraEntity(eye);
        mc.setScreen(new TopDownScreen(this));
        mode.onEnter(this);
    }

    public void exit() {
        if (!active()) return;
        Minecraft mc = Minecraft.getInstance();
        if (far && mc.getConnection() != null) PacketDistributor.sendToServer(new EagleViewPayload(false, 0, 0));
        far = false;
        okSet = false;
        CameraMode m = mode;
        mode = null;
        m.onExit(this);
        if (mc.player != null) mc.setCameraEntity(mc.player);
        if (mc.screen instanceof TopDownScreen) mc.setScreen(null);
        eye = null;
    }

    public void focusOn(double fx, double fz) {
        tx = fx;
        tz = fz;
    }

    /** looks at a place at once, however far: a flight half round the world would take in nothing but sea */
    public void jumpTo(double fx, double fz) {
        if (Math.hypot(fx - x, fz - z) > 200) { x = fx; z = fz; }
        tx = fx;
        tz = fz;
    }

    public double focusX() { return tx; }

    public double focusZ() { return tz; }

    /** the ground the camera is looking at */
    public double focusY() { return y; }

    public void setZoom(double d) { tDist = Mth.clamp(d, mode == null ? MIN_DIST : mode.minDistance(), mode == null ? MAX_DIST : mode.maxDistance()); }

    public double zoom() { return tDist; }

    public void rotate(float dYaw, float dPitch) {
        tYaw += dYaw;
        tPitch = Mth.clamp(tPitch + dPitch, mode == null ? 25f : mode.minPitch(), 89f);
    }

    public void zoomBy(double scroll) {
        setZoom(tDist * Math.pow(0.88, scroll));
    }

    /** Pans relative to the view: forward/right in blocks. */
    public void pan(double forward, double right) {
        double r = Math.toRadians(tYaw);
        double fX = -Math.sin(r), fZ = Math.cos(r);
        double rX = -Math.cos(r), rZ = -Math.sin(r);
        tx += fX * forward + rX * right;
        tz += fZ * forward + rZ * right;
    }

    /** Client tick: keyboard panning, limits, smoothing, moving the camera entity. */
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (!active()) return;
        if (mc.level == null || mc.player == null || eye == null || eye.level() != mc.level) {
            exit();
            return;
        }
        if (!(mc.screen instanceof TopDownScreen)) {               // a prompt over the view (see CameraMode.keepsUnder)
            if (mc.screen == null || !mode.keepsUnder(mc.screen)) exit();
            return;
        }
        double speed = 0.6 + dist * 0.035;
        if (down(mc.options.keySprint)) speed *= 2.5;
        if (down(mc.options.keyUp)) pan(speed, 0);
        if (down(mc.options.keyDown)) pan(-speed, 0);
        if (down(mc.options.keyLeft)) pan(0, -speed);
        if (down(mc.options.keyRight)) pan(0, speed);
        if (isKey(InputConstants.KEY_Q)) rotate(-4f, 0);
        if (isKey(InputConstants.KEY_E)) rotate(4f, 0);
        // Stay near the player, or anywhere over the nation's land (the server then sends the chunks around the camera).
        double max = Math.max(32, mc.options.getEffectiveRenderDistance() * 16 - 24);
        double dx = tx - mc.player.getX(), dz = tz - mc.player.getZ();
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len > max && !mode.mayLook(tx, tz) && !NationLand.near(mc, Mth.floor(tx) >> 4, Mth.floor(tz) >> 4)) {
            if (okSet) {                                   // back to the last place it could look
                tx = okX;
                tz = okZ;
            } else {
                tx = mc.player.getX() + dx / len * max;
                tz = mc.player.getZ() + dz / len * max;
            }
        } else {
            okX = tx;
            okZ = tz;
            okSet = true;
        }
        farView(mc, len);
        float k = 0.45f;
        x += (tx - x) * k;
        z += (tz - z) * k;
        dist += (tDist - dist) * k;
        yaw += (tYaw - yaw) * k;
        pitch += (tPitch - pitch) * k;
        if (mc.level.hasChunk(Mth.floor(x) >> 4, Mth.floor(z) >> 4))     // not yet sent: keep the height it had
            y += (groundY(mc.level, Mth.floor(x), Mth.floor(z)) + 1 - y) * 0.25;
        mode.tick(this);
        place(false);
    }

    /** the camera's last allowed target */
    private double okX, okZ;
    private boolean okSet;
    /** the server is sending the chunks around the camera (not the player): where, and when last told */
    private boolean far;
    private int farX, farZ;
    private long farSent;

    /**
     * Out past what the client has loaded around the player, the server is asked to send the chunks around the
     * camera instead (and to go back to the player's when the camera returns). Told again every few seconds.
     */
    private void farView(Minecraft mc, double len) {
        double reach = mc.options.getEffectiveRenderDistance() * 16;
        int cx = Mth.floor(tx) >> 4, cz = Mth.floor(tz) >> 4;
        long now = mc.level.getGameTime();
        if (!far && len > reach - 48) {
            far = true;
            send(cx, cz, now);
        } else if (far && len < reach - 80) {
            far = false;
            PacketDistributor.sendToServer(new EagleViewPayload(false, 0, 0));
        } else if (far && (Math.max(Math.abs(cx - farX), Math.abs(cz - farZ)) >= 2 || now - farSent > 100)) {
            send(cx, cz, now);
        }
    }

    private void send(int cx, int cz, long now) {
        farX = cx;
        farZ = cz;
        farSent = now;
        PacketDistributor.sendToServer(new EagleViewPayload(true, cx, cz));
    }

    /** the camera is looking from far off the player (test driver) */
    public boolean farView() { return far; }

    private void place(boolean snap) {
        double p = Math.toRadians(pitch), r = Math.toRadians(yaw);
        double lx = -Math.sin(r) * Math.cos(p), ly = -Math.sin(p), lz = Math.cos(r) * Math.cos(p);
        double cx = x - lx * dist, cy = y - ly * dist, cz = z - lz * dist;
        int bx = Mth.floor(cx), bz = Mth.floor(cz);                 // looking flat: never under the ground behind
        if (pitch < 25 && eye.level().hasChunk(bx >> 4, bz >> 4)) cy = Math.max(cy, groundY(eye.level(), bx, bz) + 2.2);
        if (snap) {
            eye.setPos(cx, cy, cz);
            eye.setYRot(yaw);
            eye.setXRot(pitch);
        }
        eye.setOldPosAndRot();
        eye.setPos(cx, cy, cz);
        eye.setYRot(yaw);
        eye.setXRot(pitch);
    }

    private static boolean down(KeyMapping key) {
        return key.getKey().getType() == InputConstants.Type.KEYSYM && isKey(key.getKey().getValue());
    }

    private static boolean isKey(int glfwKey) {
        return InputConstants.isKeyDown(Minecraft.getInstance().getWindow().getWindow(), glfwKey)
                && !dev.octocraft.client.army.MapKeys.claimed(glfwKey);       // not a key an order just used (ctrl+A)
    }

    /** Ray from the camera through a point on screen (GUI-scaled coordinates). */
    public Vec3[] ray(double mouseX, double mouseY) {
        Minecraft mc = Minecraft.getInstance();
        Camera c = mc.gameRenderer.getMainCamera();
        double w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
        double nx = 2 * mouseX / w - 1, ny = 1 - 2 * mouseY / h;
        double t = Math.tan(Math.toRadians(FOV) / 2);
        double aspect = (double) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
        Vector3f look = c.getLookVector(), up = c.getUpVector(), left = c.getLeftVector();
        Vec3 dir = new Vec3(
                look.x() + up.x() * ny * t - left.x() * nx * t * aspect,
                look.y() + up.y() * ny * t - left.y() * nx * t * aspect,
                look.z() + up.z() * ny * t - left.z() * nx * t * aspect).normalize();
        return new Vec3[]{c.getPosition(), dir};
    }

    /** The block under the cursor, or null. */
    public BlockHitResult pick(double mouseX, double mouseY) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        Vec3[] r = ray(mouseX, mouseY);
        Vec3 to = r[0].add(r[1].scale(MAX_DIST * 3));
        BlockHitResult hit = mc.level.clip(new ClipContext(r[0], to, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.BLOCK ? hit : null;
    }

    /** Top of the actual ground (skips leaves, logs and plants) at a column. */
    public static int groundY(Level level, int bx, int bz) {
        return dev.octocraft.town.Ground.groundY(level, bx, bz);
    }

    private TopDownCamera() {}
}
