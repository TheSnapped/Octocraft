package dev.octocraft.client.fx;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.octocraft.network.OctoNetwork;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Tracer rounds from aircraft guns, drawn flying: a short, glowing streak running out from the muzzle at the
 * bullet's speed (about 800 m/s) until it strikes or burns out: a solid core in the round's colour (it shows against a bright sky) and an
 * additive glow round it.
 */
public final class TracerRenderer {
    private TracerRenderer() {}

    /** blocks a tick a round travels, and the streak's length */
    static final float SPEED = 40, STREAK = 30;     // the eye smears a round at 800 m/s over about 1/20 s

    private record Round(Vec3 from, Vec3 dir, float length, int colour, long born) {}

    private static final List<Round> ROUNDS = new ArrayList<>();

    public static void install() {
        OctoNetwork.clientTracers = p -> Minecraft.getInstance().execute(() -> accept(p.data()));
    }

    static void accept(float[] d) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        long now = level.getGameTime();
        for (int i = 0; i + 7 < d.length; i += 8)
            ROUNDS.add(new Round(new Vec3(d[i], d[i + 1], d[i + 2]), new Vec3(d[i + 3], d[i + 4], d[i + 5]), d[i + 6],
                    Float.floatToRawIntBits(d[i + 7]), now));
        if (ROUNDS.size() > 600) ROUNDS.subList(0, ROUNDS.size() - 600).clear();
    }

    public static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ROUNDS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { ROUNDS.clear(); return; }
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = mc.level.getGameTime() + partial;
        Camera cam = e.getCamera();
        Vec3 eye = cam.getPosition();
        PoseStack pose = e.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        pose.pushPose();
        pose.translate(-eye.x, -eye.y, -eye.z);
        Matrix4f m = pose.last().pose();
        ROUNDS.removeIf(r -> (now - r.born) * SPEED > r.length + STREAK);
        // two passes: a solid burning core (an additive glow alone vanishes against a bright sky), then the glow
        for (int pass = 0; pass < 2; pass++) {
        VertexConsumer vc = buffers.getBuffer(pass == 0 ? RenderType.debugQuads() : RenderType.lightning());
        for (Round r : ROUNDS) {
            double head = Math.min(r.length, (now - r.born) * SPEED), tail = Math.max(0, head - STREAK);
            if (head <= tail) continue;
            Vec3 a = r.from.add(r.dir.scale(tail)), b = r.from.add(r.dir.scale(head));
            // a ribbon turned to face the eye, a little wider far away so it still reads at range
            Vec3 mid = a.add(b).scale(0.5);
            double dist = mid.distanceTo(eye);
            Vec3 side = r.dir.cross(mid.subtract(eye)).normalize().scale(0.09 + dist * 0.004);
            int cr = r.colour >> 16 & 255, cg = r.colour >> 8 & 255, cb = r.colour & 255;
            if (pass == 0) {
                quad(vc, m, a, b, side.scale(0.45), cr, cg, cb, 90, 255);     // the burning core, its own colour
            } else quad(vc, m, a, b, side, cr, cg, cb, 70, 160);              // the glow round it
        }
        buffers.endBatch(pass == 0 ? RenderType.debugQuads() : RenderType.lightning());
        }
        pose.popPose();
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Vec3 a, Vec3 b, Vec3 s, int r, int g, int bl, int aTail, int aHead) {
        vc.addVertex(m, (float) (a.x - s.x), (float) (a.y - s.y), (float) (a.z - s.z)).setColor(r, g, bl, aTail);
        vc.addVertex(m, (float) (a.x + s.x), (float) (a.y + s.y), (float) (a.z + s.z)).setColor(r, g, bl, aTail);
        vc.addVertex(m, (float) (b.x + s.x), (float) (b.y + s.y), (float) (b.z + s.z)).setColor(r, g, bl, aHead);
        vc.addVertex(m, (float) (b.x - s.x), (float) (b.y - s.y), (float) (b.z - s.z)).setColor(r, g, bl, aHead);
        // and the back face, so it shows whichever way round it is seen
        vc.addVertex(m, (float) (b.x - s.x), (float) (b.y - s.y), (float) (b.z - s.z)).setColor(r, g, bl, aHead);
        vc.addVertex(m, (float) (b.x + s.x), (float) (b.y + s.y), (float) (b.z + s.z)).setColor(r, g, bl, aHead);
        vc.addVertex(m, (float) (a.x + s.x), (float) (a.y + s.y), (float) (a.z + s.z)).setColor(r, g, bl, aTail);
        vc.addVertex(m, (float) (a.x - s.x), (float) (a.y - s.y), (float) (a.z - s.z)).setColor(r, g, bl, aTail);
    }

}
