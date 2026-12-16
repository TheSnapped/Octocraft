package dev.octocraft.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * Keeps the player's body where it was left while a camera (eagle view, strategic map) looks far away. The server then
 * sends the chunks around the camera instead of the body's ({@link dev.octocraft.world.EagleView}), so the client has
 * no ground under the body: unheld, it fell through the empty chunks and out of the world. The body is held from
 * when the camera is away and the ground under it is gone until that ground is loaded again.
 */
public final class BodyHold {
    private static Vec3 held;

    private BodyHold() {}

    /** after the player's own tick */
    public static void tick(Minecraft mc) {
        var p = mc.player;
        // once held, kept until the ground is back (the body's chunks arrive a moment after the view closes)
        if (p == null || mc.level == null || (held == null && mc.getCameraEntity() == p) || p.isPassenger()
                || mc.level.getChunkSource().hasChunk(p.getBlockX() >> 4, p.getBlockZ() >> 4)) {     // (a client Level#hasChunk always says yes)
            held = null;
            return;
        }
        if (held == null) held = new Vec3(p.xo, p.yo, p.zo);             // before this tick's fall
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0;
        p.setPos(held);
        p.xo = p.xOld = held.x; p.yo = p.yOld = held.y; p.zo = p.zOld = held.z;
    }
}
