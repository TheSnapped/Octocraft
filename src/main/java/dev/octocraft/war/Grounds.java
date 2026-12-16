package dev.octocraft.war;

import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.PlacedRoad;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownState;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Where a division stands by its home town: open, level, dry ground clear of the buildings, the nearest there is to the
 * barracks, facing away from the town, and each division on its own. Used while it is in barracks (the men paraded with
 * their guns, {@link Parade}) and when it takes the field ({@link Barracks#muster}).
 */
public final class Grounds {
    private Grounds() {}

    /** half the width and depth of the ground a division wants, in blocks */
    public static int HALF_WIDTH = 32, HALF_DEPTH = 14;
    /** blocks past the outermost building still searched */
    public static int BEYOND = 120;
    /** how long one search may spend reading land that is not in memory; after that such land goes by the sea chart alone */
    private static final long READ_NANOS = 120_000_000L;

    /** x, z: the middle of the ground; facing: away from the town */
    public record Ground(UUID town, double x, double z, float facing, long found) {}

    private static final Map<UUID, Ground> KEPT = new HashMap<>();

    static void clear() { KEPT.clear(); }

    static void keepOnly(java.util.Set<UUID> divisions) { KEPT.keySet().retainAll(divisions); }

    /** the division's ground at town t: the one it has ({@code fresh}: if it is still clear, now that it can be looked at), or a new one */
    public static Ground of(MinecraftServer server, WorldSnapshot w, Division d, TownRecord t, boolean fresh) {
        Ground g = KEPT.get(d.id);
        long now = server.overworld().getGameTime();
        if (g != null && g.town.equals(t.id()) && (!fresh || Math.abs(now - g.found) < 600 || still(server, w, d, t, g))) return g;
        KEPT.remove(d.id);
        g = find(server, w, d, t, now);
        KEPT.put(d.id, g);
        return g;
    }

    private static boolean still(MinecraftServer server, WorldSnapshot w, Division d, TownRecord t, Ground g) {
        TownState st = TownData.get(server).state(t.id());
        double ox = g.x - t.centre().getX(), oz = g.z - t.centre().getZ(), l = Math.max(1, Math.hypot(ox, oz));
        return clear(server.overworld(), w, d, st, built(st), List.of(), g.x, g.z, ox / l, oz / l, 2, 0);
    }

    private static List<BoundingBox> built(TownState st) {
        List<BoundingBox> built = new ArrayList<>();
        for (PlacedBuilding b : st.buildings) BuildingTypes.get(b.type).ifPresent(e -> built.add(b.template(e).box(b.origin, b.rotation).inflatedBy(4)));
        return built;
    }

    private static Ground find(MinecraftServer server, WorldSnapshot w, Division d, TownRecord t, long now) {
        ServerLevel level = server.overworld();
        TownState st = TownData.get(server).state(t.id());
        BlockPos from = t.centre();
        List<BoundingBox> built = built(st);
        double extent = 24;
        for (PlacedBuilding b : st.buildings) {
            var e = BuildingTypes.get(b.type).orElse(null);
            if (e == null) continue;
            BoundingBox box = b.template(e).box(b.origin, b.rotation);
            if (dev.octocraft.logistics.Sites.remote(t, b)) continue;
            extent = Math.max(extent, Math.hypot(box.getCenter().getX() - t.centre().getX(), box.getCenter().getZ() - t.centre().getZ()));
            if (b.complete && b.type.getPath().contains("barracks")) from = box.getCenter();
        }
        List<double[]> others = new ArrayList<>();
        for (Division o : w.divisions) if (o != d && o.placed && !o.stationed()) others.add(new double[] {o.x, o.z});
        KEPT.forEach((id, g) -> { if (!id.equals(d.id)) others.add(new double[] {g.x, g.z}); });
        double reach = extent + Math.hypot(from.getX() - t.centre().getX(), from.getZ() - t.centre().getZ()) + BEYOND;
        long until = System.nanoTime() + READ_NANOS;
        // first a full ground clear of roads and trees; then on rougher land, smaller, and at last any dry corner
        for (int pass = 0; pass < 4; pass++)
            for (double r = 24; r <= reach; r += 10) {
                int k = Math.max(12, (int) (Math.PI * 2 * r / 16));
                for (int i = 0; i < k; i++) {
                    double a = Math.PI * 2 * i / k, x = from.getX() + 0.5 + Math.cos(a) * r, z = from.getZ() + 0.5 + Math.sin(a) * r;
                    double ox = x - t.centre().getX(), oz = z - t.centre().getZ(), l = Math.max(1, Math.hypot(ox, oz));
                    if (clear(level, w, d, st, built, others, x, z, ox / l, oz / l, pass, until)) return ground(t, x, z, ox, oz, now);
                }
            }
        // nothing anywhere: just outside the last buildings
        double a = (d.id.getLeastSignificantBits() & 0xffff) / 65536.0 * Math.PI * 2, r = extent + 40;
        return ground(t, t.centre().getX() + 0.5 + Math.cos(a) * r, t.centre().getZ() + 0.5 + Math.sin(a) * r, Math.cos(a), Math.sin(a), now);
    }

    private static Ground ground(TownRecord t, double x, double z, double ox, double oz, long now) {
        return new Ground(t.id(), x, z, (float) Math.toDegrees(Math.atan2(-ox, oz)), now);
    }

    /** (ox, oz): away from the town, across the depth of the ground */
    private static boolean clear(ServerLevel level, WorldSnapshot w, Division d, TownState st, List<BoundingBox> built, List<double[]> others,
                                 double x, double z, double ox, double oz, int pass, long until) {
        double apart = pass == 3 ? 14 : pass == 2 ? 30 : HALF_WIDTH * 1.6;
        for (double[] o : others) if (Math.hypot(o[0] - x, o[1] - z) < apart) return false;
        UUID owner = w.claims.get(ChunkPos.asLong((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4));
        if (owner != null && !owner.equals(d.nation)) return false;
        int part = pass == 3 ? 4 : pass == 2 ? 2 : 1, hw = HALF_WIDTH / part, hd = HALF_DEPTH / part;
        List<int[]> at = new ArrayList<>();
        for (int u = -hw; u <= hw; u += 4)
            for (int v = -hd; v <= hd; v += 4) {
                int bx = (int) Math.floor(x - oz * u + ox * v), bz = (int) Math.floor(z + ox * u + oz * v);
                for (BoundingBox b : built) if (bx >= b.minX() && bx <= b.maxX() && bz >= b.minZ() && bz <= b.maxZ()) return false;
                at.add(new int[] {bx, bz});
            }
        if (pass == 0)
            for (PlacedRoad r : st.roads) for (int[] p : at) if (toRoad(r, p[0], p[1]) < r.width / 2.0 + 2) return false;
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, trees = 0;
        for (int[] p : at) {
            if (!level.hasChunkAt(new BlockPos(p[0], 64, p[1]))) {
                if (dev.octocraft.war.navy.Fleets.water(level, p[0], p[1])) return false;
                if (System.nanoTime() > until) continue;                 // looked at again when somebody comes near
                level.getChunk(p[0] >> 4, p[1] >> 4);
            }
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p[0], p[1]);
            if (!level.getFluidState(new BlockPos(p[0], y - 1, p[1])).isEmpty()) return false;
            if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, p[0], p[1]) > y) trees++;
            lo = Math.min(lo, y);
            hi = Math.max(hi, y);
            if (hi - lo > (pass == 0 ? 5 : pass == 3 ? 14 : 9)) return false;
        }
        return pass > 0 || trees * 12 <= at.size();
    }

    private static double toRoad(PlacedRoad r, double x, double z) {
        double dx = r.bx - r.ax, dz = r.bz - r.az, l = dx * dx + dz * dz;
        double k = l < 1 ? 0 : Math.max(0, Math.min(1, ((x - r.ax) * dx + (z - r.az) * dz) / l));
        return Math.hypot(r.ax + dx * k - x, r.az + dz * k - z);
    }
}
