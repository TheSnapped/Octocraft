package dev.octocraft.client.rail;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.octocraft.Octocraft;
import dev.octocraft.rail.TrackBedBlock;
import dev.octocraft.rail.TrackBedBlockEntity;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/**
 * Draws a track block's piece of the line: sleepers (2.6 m x 0.26 m, every 0.65 m) and two rails at
 * standard gauge, 0.31 above the ballast top. The rails slope smoothly from half-way between this block and
 * its neighbours' heights, so a line climbing a block step becomes a ramp, not a stair.
 */
public class TrackRenderer implements BlockEntityRenderer<TrackBedBlockEntity> {
    public static final double GAUGE_HALF = 0.7175, SLEEPER_GAP = 0.65, RAIL_ABOVE = 0.31;
    private static final RenderType SLEEPER = RenderType.entityCutoutNoCull(Octocraft.id("textures/train/sleeper.png"));
    private static final RenderType RAIL = RenderType.entityCutoutNoCull(Octocraft.id("textures/train/rail.png"));
    private static final RenderType RAIL_TOP = RenderType.entityCutoutNoCull(Octocraft.id("textures/train/rail_top.png"));

    public TrackRenderer(BlockEntityRendererProvider.Context ctx) {}

    /** the ballast top (as a y offset from this block's top) of the track block in column (x, z) near y, or 0 */
    private static double neighbour(Level level, BlockPos own, double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        if (bx == own.getX() && bz == own.getZ()) return 0;
        for (int dy = 0; dy <= 2; dy++)
            for (int s : new int[] {1, -1}) {
                BlockPos p = new BlockPos(bx, own.getY() + dy * s, bz);
                if (level.getBlockState(p).getBlock() instanceof TrackBedBlock) return dy * s;
            }
        return 0;
    }

    @Override
    public void render(TrackBedBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int packedLight, int overlay) {
        if (!be.hasLine() || be.getLevel() == null) return;
        Level level = be.getLevel();
        BlockPos pos = be.getBlockPos();
        int light = LevelRenderer.getLightColor(level, pos.above());
        double len = Math.hypot(be.bx - be.ax, be.bz - be.az);
        double ux = (be.bx - be.ax) / len, uz = (be.bz - be.az) / len, vx = -uz, vz = ux;
        double tc = (pos.getX() + 0.5 - be.ax) * ux + (pos.getZ() + 0.5 - be.az) * uz;
        double t0 = be.t0, t1 = be.t1;
        // heights (above this block's bottom): at the ends half-way to the neighbours'
        // rail-top heights: the ballast top (1.0) plus the rail height
        double yc = 1.0 + RAIL_ABOVE;
        double y0 = yc + neighbour(level, pos, be.ax + ux * (t0 - 0.3), be.az + uz * (t0 - 0.3)) / 2;
        double y1 = yc + neighbour(level, pos, be.ax + ux * (t1 + 0.3), be.az + uz * (t1 + 0.3)) / 2;
        java.util.function.DoubleUnaryOperator h = t -> t <= tc
                ? (tc - t0 < 1e-6 ? yc : y0 + (yc - y0) * (t - t0) / (tc - t0))
                : (t1 - tc < 1e-6 ? yc : yc + (y1 - yc) * (t - tc) / (t1 - tc));
        double ox = be.ax - pos.getX(), oz = be.az - pos.getZ();     // line start in block-local coordinates
        PoseStack.Pose p = pose.last();

        VertexConsumer sl = buffers.getBuffer(SLEEPER);
        for (long k = (long) Math.ceil((t0 - SLEEPER_GAP / 2) / SLEEPER_GAP); ; k++) {
            double t = k * SLEEPER_GAP + SLEEPER_GAP / 2;
            if (t >= t1) break;
            if (t < t0) continue;
            double cx = ox + ux * t, cz = oz + uz * t, y = h.applyAsDouble(t);
            box(sl, p, cx, cz, ux, uz, vx, vz, 0.13, 1.3, y - RAIL_ABOVE + 0.005, y - 0.15, light);
        }
        double[][] segs = {{t0, tc}, {tc, t1}};
        for (boolean tops : new boolean[] {true, false})            // one texture at a time: switching ends a batch
        for (double side : new double[] {GAUGE_HALF, -GAUGE_HALF})
            for (double[] sg : segs) {
                if (sg[1] - sg[0] < 1e-4) continue;
                double ax = ox + ux * sg[0] + vx * side, az = oz + uz * sg[0] + vz * side;
                double bx = ox + ux * sg[1] + vx * side, bz = oz + uz * sg[1] + vz * side;
                railSeg(tops ? buffers.getBuffer(RAIL_TOP) : buffers.getBuffer(RAIL), tops, p, ax, az, h.applyAsDouble(sg[0]), bx, bz, h.applyAsDouble(sg[1]), vx, vz, sg[1] - sg[0], light);
            }
    }

    /** one rail from a to b (y = rail top): head on top, web and foot down to the sleepers */
    private static void railSeg(VertexConsumer vc, boolean tops, PoseStack.Pose p, double ax, double az, double ya,
                                double bx, double bz, double yb, double vx, double vz, double len, int light) {
        double hw = 0.035, fw = 0.07;
        if (tops) {
            quad(vc, p, ax - vx * hw, ya, az - vz * hw, bx - vx * hw, yb, bz - vz * hw, bx + vx * hw, yb, bz + vz * hw,
                ax + vx * hw, ya, az + vz * hw, 0, 0, len, 0.07, light, 0, 1, 0);
            return;
        }
        for (double s : new double[] {hw, -hw}) {
            quad(vc, p, ax + vx * s, ya, az + vz * s, bx + vx * s, yb, bz + vz * s, bx + vx * s, yb - 0.15, bz + vz * s,
                    ax + vx * s, ya - 0.15, az + vz * s, 0, 0, len, 0.15, light, (float) (vx * Math.signum(s)), 0, (float) (vz * Math.signum(s)));
        }
        quad(vc, p, ax - vx * fw, ya - 0.15, az - vz * fw, bx - vx * fw, yb - 0.15, bz - vz * fw, bx + vx * fw, yb - 0.15,
                bz + vz * fw, ax + vx * fw, ya - 0.15, az + vz * fw, 0, 0, len, 0.14, light, 0, 1, 0);
    }

    /** a box centred on (cx, cz), half-sizes hu along u and hv along v, from y0 to y1 */
    private static void box(VertexConsumer vc, PoseStack.Pose p, double cx, double cz, double ux, double uz, double vx, double vz,
                            double hu, double hv, double y0, double y1, int light) {
        double[][] c = new double[4][];
        int i = 0;
        for (double su : new double[] {-1, 1})
            for (double sv : new double[] {-1, 1})
                c[i++] = new double[] {cx + ux * hu * su + vx * hv * sv, cz + uz * hu * su + vz * hv * sv};
        // corners: 0 (-u,-v) 1 (-u,+v) 2 (+u,-v) 3 (+u,+v)
        float u = (float) (hv * 2), w = (float) (hu * 2), hgt = (float) (y1 - y0);
        quad(vc, p, c[0][0], y1, c[0][1], c[2][0], y1, c[2][1], c[3][0], y1, c[3][1], c[1][0], y1, c[1][1], 0, 0, w, u, light, 0, 1, 0);
        quad(vc, p, c[0][0], y1, c[0][1], c[1][0], y1, c[1][1], c[1][0], y0, c[1][1], c[0][0], y0, c[0][1], 0, 0, u, hgt, light, (float) -ux, 0, (float) -uz);
        quad(vc, p, c[2][0], y1, c[2][1], c[3][0], y1, c[3][1], c[3][0], y0, c[3][1], c[2][0], y0, c[2][1], 0, 0, u, hgt, light, (float) ux, 0, (float) uz);
        quad(vc, p, c[0][0], y1, c[0][1], c[2][0], y1, c[2][1], c[2][0], y0, c[2][1], c[0][0], y0, c[0][1], 0, 0, w, hgt, light, (float) -vx, 0, (float) -vz);
        quad(vc, p, c[1][0], y1, c[1][1], c[3][0], y1, c[3][1], c[3][0], y0, c[3][1], c[1][0], y0, c[1][1], 0, 0, w, hgt, light, (float) vx, 0, (float) vz);
    }

    private static void quad(VertexConsumer vc, PoseStack.Pose p, double x0, double y0, double z0, double x1, double y1, double z1,
                             double x2, double y2, double z2, double x3, double y3, double z3, double u0, double v0, double u1, double v1,
                             int light, float nx, float ny, float nz) {
        vert(vc, p, x0, y0, z0, u0, v0, light, nx, ny, nz);
        vert(vc, p, x1, y1, z1, u1, v0, light, nx, ny, nz);
        vert(vc, p, x2, y2, z2, u1, v1, light, nx, ny, nz);
        vert(vc, p, x3, y3, z3, u0, v1, light, nx, ny, nz);
    }

    private static void vert(VertexConsumer vc, PoseStack.Pose p, double x, double y, double z, double u, double v, int light,
                             float nx, float ny, float nz) {
        vc.addVertex(p, (float) x, (float) y, (float) z).setColor(255, 255, 255, 255).setUv((float) u, (float) v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, nx, ny, nz);
    }

    @Override
    public AABB getRenderBoundingBox(TrackBedBlockEntity be) { return new AABB(be.getBlockPos()).inflate(2); }

    @Override
    public int getViewDistance() { return 160; }
}
