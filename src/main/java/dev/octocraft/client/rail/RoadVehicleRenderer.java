package dev.octocraft.client.rail;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.octocraft.client.ClientState;
import dev.octocraft.town.Defs;
import dev.octocraft.world.Freight;
import dev.octocraft.world.Nation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Draws road convoys near the camera: horse wagons (carrier "wagon") and each culture's army truck (any other
 * road carrier), one model per vehicle in the shipment, nose to tail with a gap, each with its driver in the
 * nation's uniform. Open-bed models have a loaded variant for the outbound trip.
 */
public final class RoadVehicleRenderer {
    static final double DRAW_DISTANCE = 192, GAP = 5;

    public static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null) return;
        var s = ClientState.snapshot;
        if (s.freight.isEmpty()) return;
        Vec3 cam = e.getCamera().getPosition();
        long now = level.getGameTime();
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        PoseStack pose = e.getPoseStack();
        boolean drew = false;
        for (Freight f : s.freight) {
            Defs.Carrier c = Defs.CARRIERS.client().get(f.carrier);
            if (c == null || !c.mode().equals("road") || f.path == null || f.path.length < 2) continue;
            TrainRenderer.Path path = new TrainRenderer.Path(f.path);
            double frac = f.arrives <= f.departed ? 1
                    : Math.min(1, Math.max(0, (now + partial - f.departed) / (double) (f.arrives - f.departed)));
            double head = frac * path.length;
            double[] hp = path.at(head);
            if (Math.hypot(hp[0] - cam.x, hp[1] - cam.z) > DRAW_DISTANCE + 120) continue;
            Nation n = s.nations.get(f.nation);
            String culture = !f.culture.isEmpty() ? f.culture : n == null ? "central_european" : n.culture;
            boolean loaded = !f.returning && !f.cargo.isEmpty();
            String base = f.carrier.equals("wagon") ? "horse_wagon" : "truck_" + culture;
            TrainModels.Model m = model(base, loaded);
            if (m.parts().isEmpty()) m = model(f.carrier.equals("wagon") ? "horse_wagon" : "truck_central_european", loaded);
            TrainModels.Model driver = TrainModels.get("driver_" + culture);
            if (driver.parts().isEmpty()) driver = TrainModels.get("driver_central_european");
            double front = head;
            for (int k = 0; k < Math.max(1, f.vehicles); k++) {
                double back = front - m.length();
                if (front <= 0) break;
                double[] a = path.at(front), b = path.at(Math.max(0, back));
                double mx = (a[0] + b[0]) / 2, mz = (a[1] + b[1]) / 2;
                double dx = a[0] - b[0], dz = a[1] - b[1], hl = Math.hypot(dx, dz);
                if (Math.hypot(mx - cam.x, mz - cam.z) < DRAW_DISTANCE && hl > 1e-3) {
                    double ya = groundY(level, a[0], a[1]), yb = groundY(level, b[0], b[1]);
                    pose.pushPose();
                    pose.translate(mx - cam.x, (ya + yb) / 2 - cam.y, mz - cam.z);
                    pose.mulPose(Axis.YP.rotation((float) Math.atan2(-dz, dx)));
                    pose.mulPose(Axis.ZP.rotation((float) Math.atan2(ya - yb, hl)));
                    int light = LevelRenderer.getLightColor(level, BlockPos.containing(mx, (ya + yb) / 2 + 1.5, mz));
                    TrainModels.render(m, pose, buffers, light);
                    if (m.seat() != null) {
                        pose.translate(m.seat()[0], m.seat()[1], m.seat()[2]);
                        TrainModels.render(driver, pose, buffers, light);
                    }
                    pose.popPose();
                    drew = true;
                }
                front = back - GAP;
            }
        }
        if (drew) buffers.endBatch();
    }

    private static TrainModels.Model model(String base, boolean loaded) {
        if (loaded) {
            TrainModels.Model l = TrainModels.get(base + "_loaded");
            if (!l.parts().isEmpty()) return l;
        }
        return TrainModels.get(base);
    }

    /** the road surface at (x, z): the top of the highest solid block */
    static double groundY(Level level, double x, double z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
    }

    private RoadVehicleRenderer() {}
}
