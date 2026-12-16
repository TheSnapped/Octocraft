package dev.octocraft.client;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.world.Nation;
import dev.octocraft.world.Seas;
import dev.octocraft.world.TerritoryService;
import dev.octocraft.world.WorldSnapshot;
import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The territory lasso shared by the 3D strategic map and the world map: draw a loop in world x,z; the region is
 * every chunk the stroke passes through plus every chunk whose centre is inside the loop (closed back to its start).
 * The preview ({@link StrategicMapScreen#brush}) shows exactly what the server will accept.
 */
public final class Lasso {
    private static final List<double[]> stroke = new ArrayList<>();
    private static boolean active;

    private Lasso() {}

    public static boolean active() {
        return active;
    }

    public static void begin(double x, double z) {
        active = true;
        stroke.clear();
        StrategicMapScreen.brush.clear();
        extend(x, z, 2);
    }

    /** adds a point; minStep = smallest distance in blocks between points (bigger when zoomed out) */
    public static void extend(double x, double z, double minStep) {
        if (!active) return;
        if (!stroke.isEmpty()) {
            double[] last = stroke.get(stroke.size() - 1);
            if ((last[0] - x) * (last[0] - x) + (last[1] - z) * (last[1] - z) < minStep * minStep) return;
        }
        stroke.add(new double[] {x, z});
        recompute();
    }

    private static void recompute() {
        var brush = StrategicMapScreen.brush;
        brush.clear();
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        // the stroke itself, densified so fast mouse moves leave no gaps
        for (int i = 0; i < stroke.size(); i++) {
            double[] a = stroke.get(i), b = stroke.get(Math.max(0, i - 1));
            int n = (int) Math.ceil(Math.hypot(a[0] - b[0], a[1] - b[1]) / 8) + 1;
            for (int k = 0; k <= n; k++) {
                double f = k / (double) n;
                int cx = (int) Math.floor(b[0] + (a[0] - b[0]) * f) >> 4, cz = (int) Math.floor(b[1] + (a[1] - b[1]) * f) >> 4;
                brush.add(ChunkPos.asLong(cx, cz));
                minZ = Math.min(minZ, cz);
                maxZ = Math.max(maxZ, cz);
            }
        }
        // inside of the loop, one chunk row at a time (scanline through chunk centres)
        if (stroke.size() >= 3) {
            DoubleArrayList xs = new DoubleArrayList();
            for (int cz = minZ; cz <= maxZ; cz++) {
                double z = cz * 16 + 8;
                xs.clear();
                for (int i = 0, j = stroke.size() - 1; i < stroke.size(); j = i++) {
                    double[] a = stroke.get(i), b = stroke.get(j);
                    if ((a[1] > z) != (b[1] > z)) xs.add((b[0] - a[0]) * (z - a[1]) / (b[1] - a[1]) + a[0]);
                }
                xs.sort(null);
                for (int k = 0; k + 1 < xs.size(); k += 2) {
                    int from = (int) Math.ceil((xs.getDouble(k) - 8) / 16), to = (int) Math.floor((xs.getDouble(k + 1) - 8) / 16);
                    for (int cx = from; cx <= to; cx++) brush.add(ChunkPos.asLong(cx, cz));
                }
            }
        }
        // keep only what the server will accept
        StrategicMapScreen.Tool tool = StrategicMapScreen.tool;
        WorldSnapshot s = ClientState.snapshot;
        Nation mine = ClientState.myNation();
        Minecraft mc = Minecraft.getInstance();
        // land in the stroke first: coastal water off it (or off the nation's land) may be claimed too
        var land = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        var seaCache = new it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap();
        if (tool != StrategicMapScreen.Tool.UNCLAIM && tool != StrategicMapScreen.Tool.MARK && mc.level != null)
            for (long k : brush) {
                ChunkPos c = new ChunkPos(k);
                boolean open = Seas.isOpenSea(mc.level, c.x, c.z);
                seaCache.put(k, open);
                if (!open && s.claims.get(k) == null) land.add(k);
            }
        brush.removeIf((long k) -> {
            UUID owner = tool == StrategicMapScreen.Tool.MARK ? s.ownerId(k) : s.claims.get(k);      // (a native people's homeland can be marked too)
            if (tool == StrategicMapScreen.Tool.UNCLAIM) return mine == null || !mine.id.equals(owner);
            if (tool == StrategicMapScreen.Tool.MARK)                 return owner == null && (mine == null || !s.hasSubjects(mine.id) || mc.level == null      // claimed land, and free land for a subject
                        || Seas.isOpenSea(mc.level, ChunkPos.getX(k), ChunkPos.getZ(k)));
            ChunkPos c = new ChunkPos(k);
            if (owner != null || mc.level == null) return true;
            if (!seaCache.computeIfAbsent(k, kk -> Seas.isOpenSea(mc.level, c.x, c.z))) return false;
            return mine == null || !Seas.coastal(mc.level, s.claims, mine.id, land, c.x, c.z, Seas.depth(), seaCache);
        });
    }

    /** ends the stroke: claim / release / mark the region */
    public static void finish() {
        if (!active) return;
        active = false;
        var brush = StrategicMapScreen.brush;
        StrategicMapScreen.Tool tool = StrategicMapScreen.tool;
        if (tool == StrategicMapScreen.Tool.MARK) {
            StrategicMapScreen.marked.clear();
            StrategicMapScreen.marked.addAll(brush);
            ClientState.message(Component.translatable("msg.octocraft.marked", StrategicMapScreen.marked.size()));
        } else if (brush.size() > TerritoryService.MAX_BATCH) {
            ClientState.message(Component.translatable("msg.octocraft.lasso_too_big", TerritoryService.MAX_BATCH));
        } else if (!brush.isEmpty()) {
            PacketDistributor.sendToServer(new OctoNetwork.Claim(tool == StrategicMapScreen.Tool.CLAIM, new LongArrayList(brush)));
        }
        brush.clear();
        stroke.clear();
    }

    public static void cancel() {
        active = false;
        stroke.clear();
        StrategicMapScreen.brush.clear();
    }

    /** the stroke so far (world x,z), for drawing */
    public static List<double[]> stroke() {
        return stroke;
    }
}
