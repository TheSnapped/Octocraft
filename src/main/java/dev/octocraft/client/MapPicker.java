package dev.octocraft.client;

import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Finds the ground block under the mouse in the strategic view (ray from the camera through the cursor). */
public final class MapPicker {
    private static final Matrix4f inverse = new Matrix4f();
    private static Vec3 camera = Vec3.ZERO;
    private static boolean ready;

    @Nullable public static Vec3 hit;
    public static long hoveredChunk;
    public static boolean hasHover;

    private MapPicker() {}

    /** Called from the world render with this frame's matrices (modelView is rotation only; camera at origin). */
    public static void capture(Matrix4f projection, Matrix4f modelView, Vec3 cameraPos) {
        inverse.set(projection).mul(modelView).invert();
        camera = cameraPos;
        ready = true;
    }

    /** mouse in GUI coordinates; gw/gh = GUI size */
    public static void update(double mouseX, double mouseY, int gw, int gh) {
        hit = null;
        hasHover = false;
        Minecraft mc = Minecraft.getInstance();
        if (!ready || mc.level == null) return;
        float nx = (float) (2 * mouseX / gw - 1), ny = (float) (1 - 2 * mouseY / gh);
        Vector4f a = inverse.transform(new Vector4f(nx, ny, -1, 1));
        Vector4f b = inverse.transform(new Vector4f(nx, ny, 1, 1));
        a.div(a.w);
        b.div(b.w);
        Vec3 dir = new Vec3(b.x - a.x, b.y - a.y, b.z - a.z).normalize();
        Vec3 p = camera.add(a.x, a.y, a.z);
        for (double t = 0; t < 900; t += 0.5) {
            double x = p.x + dir.x * t, y = p.y + dir.y * t, z = p.z + dir.z * t;
            int bx = Mth.floor(x), bz = Mth.floor(z);
            if (!mc.level.hasChunk(bx >> 4, bz >> 4)) {
                if (y < mc.level.getMinBuildHeight()) return;
                continue;
            }
            int g = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
            if (y <= g) {
                hit = new Vec3(x, g, z);
                hoveredChunk = ChunkPos.asLong(bx >> 4, bz >> 4);
                hasHover = true;
                return;
            }
        }
    }
}
