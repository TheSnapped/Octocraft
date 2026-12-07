package dev.octocraft.client.rail;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.octocraft.client.ClientState;
import dev.octocraft.rail.Consist;
import dev.octocraft.town.Defs;
import dev.octocraft.world.Freight;
import dev.octocraft.world.Nation;
import dev.octocraft.world.Route;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws every train on the move near the camera: the owning nation's culture's locomotive (and tender), then
 * the wagons its cargo needs ({@link Consist}), coupled buffer to buffer. Each car is placed by its two ends
 * on the shipment's path, so a train follows corners and slopes; heights come from the ground under the line
 * (the ballast top), the rails {@link TrackRenderer#RAIL_ABOVE} above it.
 */
public final class TrainRenderer {
    static final double DRAW_DISTANCE = 320, CAR_DISTANCE = 224;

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
            if (c == null || !c.mode().equals("rail") || f.path == null || f.path.length < 2) continue;
            Path path = new Path(f.path);
            double frac = f.arrives <= f.departed ? 1
                    : Math.min(1, Math.max(0, (now + partial - f.departed) / (double) (f.arrives - f.departed)));
            double head = frac * path.length;
            double[] hp = path.at(head);
            if (Math.hypot(hp[0] - cam.x, hp[1] - cam.z) > DRAW_DISTANCE + 600) continue;   // a train is up to ~600 m long
            Nation n = s.nations.get(f.nation);
            String culture = !f.culture.isEmpty() ? f.culture : n == null ? "central_european" : n.culture;
            List<String> cars = new ArrayList<>();
            TrainModels.Model loco = TrainModels.get("loco_" + culture);
            if (loco.parts().isEmpty()) loco = TrainModels.get("loco_central_european");
            cars.add(loco.name());
            if (loco.tender() != null) cars.add(loco.tender());
            cars.addAll(Consist.wagons(f.consist, f.returning));
            for (int k = 0; k < Math.max(1, f.vehicles); k++) {   // several trains on one shipment run 200 m apart
                double front = head - k * 200;
                for (String name : cars) {
                    TrainModels.Model m = TrainModels.get(name);
                    double back = front - m.length();
                    if (front <= 0) break;
                    if (back < 0) back = 0;                       // still leaving the station
                    double[] a = path.at(front), b = path.at(back);
                    double mx = (a[0] + b[0]) / 2, mz = (a[1] + b[1]) / 2;
                    if (Math.hypot(mx - cam.x, mz - cam.z) < CAR_DISTANCE) {
                        double ya = railY(level, a[0], a[1]), yb = railY(level, b[0], b[1]);
                        double dx = a[0] - b[0], dz = a[1] - b[1], hl = Math.hypot(dx, dz);
                        if (hl > 1e-3) {
                            pose.pushPose();
                            pose.translate(mx - cam.x, (ya + yb) / 2 - cam.y, mz - cam.z);
                            pose.mulPose(Axis.YP.rotation((float) Math.atan2(-dz, dx)));
                            pose.mulPose(Axis.ZP.rotation((float) Math.atan2(ya - yb, hl)));
                            int light = LevelRenderer.getLightColor(level, BlockPos.containing(mx, (ya + yb) / 2 + 2, mz));
                            TrainModels.render(m, pose, buffers, light);
                            pose.popPose();
                            drew = true;
                        }
                    }
                    front = back;
                }
            }
        }
        if (drew) buffers.endBatch();
    }

    /** the rail top at (x, z): the top of the highest solid block (the ballast), plus the rail height */
    static double railY(Level level, double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz) + TrackRenderer.RAIL_ABOVE;
    }

    /** a shipment's path through block centres, measured along its length */
    static final class Path {
        final double[] xs, zs, at;
        final double length;

        Path(long[] pts) {
            xs = new double[pts.length];
            zs = new double[pts.length];
            at = new double[pts.length];
            for (int i = 0; i < pts.length; i++) {
                xs[i] = Route.x(pts[i]) + 0.5;
                zs[i] = Route.z(pts[i]) + 0.5;
                if (i > 0) at[i] = at[i - 1] + Math.hypot(xs[i] - xs[i - 1], zs[i] - zs[i - 1]);
            }
            length = at[pts.length - 1];
        }

        double[] at(double d) {
            if (d <= 0) return new double[] {xs[0], zs[0]};
            for (int i = 1; i < xs.length; i++)
                if (at[i] >= d) {
                    double l = at[i] - at[i - 1], t = l == 0 ? 1 : (d - at[i - 1]) / l;
                    return new double[] {xs[i - 1] + (xs[i] - xs[i - 1]) * t, zs[i - 1] + (zs[i] - zs[i - 1]) * t};
                }
            return new double[] {xs[xs.length - 1], zs[zs.length - 1]};
        }
    }

    private TrainRenderer() {}
}
