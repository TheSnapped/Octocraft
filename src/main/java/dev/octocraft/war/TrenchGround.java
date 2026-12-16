package dev.octocraft.war;

import dev.octocraft.registry.ModBlocks;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.Ground;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.PlacedRoad;
import dev.octocraft.town.TownData;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The trenches in the ground: cuts each stretch as far as it is dug, where its chunks are loaded, and remembers every
 * block it changed so that a line can be filled in again. Natural ground only: it leaves out water, buildings, roads,
 * railways and whatever players built, and the land of nations it has no business on. Overworld only.
 *
 * <p>The section, from the enemy's side: a low bank of thrown earth, the fire step a block down, the ditch two down,
 * and every dozen blocks a way out to the rear. The line jogs to and fro, so a shell sweeps one bay only.
 */
public final class TrenchGround extends SavedData {
    private static final String NAME = "octocraft_trenches";
    /** columns dug in a second, all lines together */
    private static final int COLUMNS = 192;
    private static final int STEP = 1, DITCH = 2, WAY_OUT = 3, BANK = 4, EARTH = 5, WIRE = 6,
            TIER = 7, FLOOR = 8, WALL = 9, PARADOS = 10, DUGOUT = 11, DOOR = 12, WAY = 13, PILL = 14, SLIT = 15, ROOM = 16;

    /** one line: how many columns of each stretch are cut (-1: all), and what stood there before (position: block state id) */
    private static final class Cut {
        int[] columns = new int[0];
        Long2IntLinkedOpenHashMap before = new Long2IntLinkedOpenHashMap();
    }

    private final Map<Integer, Cut> cuts = new HashMap<>();
    /** lines given up, their ground still to be put back as its chunks load */
    private final List<Long2IntLinkedOpenHashMap> filling = new ArrayList<>();
    private static final Map<Long, List<int[]>> PLAN = new HashMap<>();

    public static TrenchGround get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(TrenchGround::new, TrenchGround::load), NAME);
    }

    /** how far to the rear the line runs here: bays of eight blocks, a step apart */
    static double jog(Trench.Kind kind, double u) { return Math.floorMod((int) Math.floor(u / 8), 2); }

    /** blocks between the fire, the support and the reserve trench */
    static final double LINES = 21;

    /** three lines deep: each with its fire step, a step down, the boarded floor, a lined wall and earth thrown up behind; ways between them */
    private static int system(Trench t, double u, double v, int h) {
        double f = jog(t.kind, u);
        if (v - f < -1.6) {                                                        // before the first line
            double w = v - f;
            if (w >= -3.6) return h < 35 ? EARTH : 0;
            return w >= -15 && w < -8 && Math.floorMod((int) Math.floor(u), 44) > 2 ? h < 80 ? WIRE : 0 : 0;
        }
        for (int k = 0; k < 3; k++) {
            double w = v - k * LINES - f;
            if (w < -1.6 || w >= 9) continue;
            int m = Math.floorMod((int) Math.floor(u) + k * 16, 48);
            boolean gap = k < 2 && way(u, v) || k > 0 && w < 0 && way(u, v);
            if (w < -0.5) return gap ? WAY : BANK;
            if (w < 0.5) return gap ? WAY : STEP;
            if (w < 1.5) return gap ? FLOOR : TIER;
            if (w < 3.5) return FLOOR;
            if (gap) return WAY;
            boolean dugout = m >= 20 && m < 25;
            if (w < 4.5) return dugout && m == 22 ? DOOR : WALL;
            if (dugout && w < 8.5) return DUGOUT;
            if (w < 5.6) return h < 55 ? PARADOS : 0;
        }
        if (way(u, v) && v < 2 * LINES) return WAY;
        if (t.kind == Trench.Kind.DEEP) {                                          // a pillbox between the first two lines
            int m = Math.floorMod((int) Math.floor(u), 56), n = (int) Math.floor(v) - 11;
            if (m >= 6 && m < 11 && n >= 0 && n < 5) {
                if (n == 0) return m == 6 || m == 10 ? PILL : SLIT;
                if (n == 4) return m == 8 ? ROOM : PILL;
                return m == 6 || m == 10 ? n == 2 ? SLIT : PILL : ROOM;
            }
        }
        return 0;
    }

    /** on a way from one line to the next: two wide, zigzagging, one to every 48 blocks */
    private static boolean way(double u, double v) {
        double c = Math.floorMod((int) Math.floor(v / 5), 2) * 2;
        double m = u - Math.floor(u / 48) * 48;
        return v > 3 && m >= 38 + c && m < 41 + c;
    }

    /** what is dug at {@code u} blocks along and {@code v} to the rear of the line */
    private static int role(Trench t, double u, double v, int x, int z) {
        double w = v - jog(t.kind, u);
        int h = Math.floorMod(x * 7349 + z * 9151 + (x ^ z) * 31, 100);
        if (t.kind.system()) return system(t, u, v, h);
        if (w >= -0.6 && w < 0.6) return STEP;
        if (w >= 0.6 && w < 1.7) return DITCH;
        if (w >= 1.7 && w < 2.7) return Math.floorMod((int) Math.floor(u), 12) < 2 ? WAY_OUT : h < 12 ? EARTH : 0;
        if (w >= -1.6 && w < -0.6) return h < 90 ? BANK : 0;
        if (w >= -3.6 && w < -1.6) return h < 35 ? EARTH : 0;
        if (t.kind.wire() && w >= -9.6 && w < -6.6 && Math.floorMod((int) Math.floor(u), 40) > 2) return h < 86 ? WIRE : 0;
        return 0;
    }

    private record Column(int x, int z, int role, double u) {}

    /** the columns of stretch {@code i} in the order they are dug: {x, z, role} */
    private static List<int[]> columns(Trench t, int i) {
        return PLAN.computeIfAbsent((long) t.id << 32 | i, k -> {
            Trench.Stretch s = t.stretches.get(i);
            int r = t.kind.reach();
            List<Column> l = new ArrayList<>();
            for (int x = (int) Math.floor(Math.min(s.ax(), s.bx())) - r; x <= Math.max(s.ax(), s.bx()) + r; x++)
                for (int z = (int) Math.floor(Math.min(s.az(), s.bz())) - r; z <= Math.max(s.az(), s.bz()) + r; z++) {
                    double cx = x + 0.5, cz = z + 0.5, d = s.distance(cx, cz);
                    if (d > r || !nearest(t, i, cx, cz, d)) continue;
                    double side = s.rear(cx, cz), u = s.u() + s.along(cx, cz) * s.length();
                    if (d > Math.abs(side) + 0.8) side = Math.copySign(d, side);               // round a corner, or past the end
                    int role = role(t, u, side, x, z);
                    if (role != 0) l.add(new Column(x, z, role, u));
                }
            l.sort(Comparator.comparingDouble(Column::u).thenComparingInt(Column::x).thenComparingInt(Column::z));
            return l.stream().map(c -> new int[] {c.x, c.z, c.role}).toList();
        });
    }

    /** a column belongs to the nearest stretch of the line, the earlier of two as near */
    private static boolean nearest(Trench t, int i, double x, double z, double d) {
        for (int j = Math.max(0, i - 3); j <= Math.min(t.stretches.size() - 1, i + 3); j++) {
            if (j == i) continue;
            double o = t.stretches.get(j).distance(x, z);
            if (o < d - 1e-6 || o < d + 1e-6 && j < i) return false;
        }
        return true;
    }

    /** once a second (war.Trenches) */
    void tick(MinecraftServer server, WorldSnapshot w) {
        ServerLevel level = server.overworld();
        int left = fill(level, COLUMNS);
        for (Trench t : w.trenches) {
            Cut c = cuts.computeIfAbsent(t.id, k -> new Cut());
            if (c.columns.length != t.dug.length) c.columns = new int[t.dug.length];
            for (int i = 0; i < t.dug.length && left > 0; i++) {
                if (t.dug[i] <= 0 || c.columns[i] < 0) continue;
                Trench.Stretch s = t.stretches.get(i);
                if (!loaded(level, s, t.kind.reach() + 2)) continue;
                List<int[]> cols = columns(t, i);
                int to = t.dug[i] >= 1 ? cols.size() : (int) (cols.size() * t.dug[i]);
                if (c.columns[i] < to) {
                    LongOpenHashSet not = forbidden(server, s, t.kind.reach() + 2);
                    Nation n = w.nations.get(t.nation);
                    BlockState wall = lining(n == null ? "" : n.culture);
                    while (c.columns[i] < to && left > 0) {
                        int[] q = cols.get(c.columns[i]++);
                        left--;
                        if (!not.contains(BlockPos.asLong(q[0], 0, q[1])) && Trenches.barred(w, t.nation, q[0], q[1]) == null) dig(level, c, q[0], q[1], q[2], wall);
                    }
                    setDirty();
                }
                if (t.dug[i] >= 1 && c.columns[i] >= cols.size()) {
                    c.columns[i] = -1;
                    PLAN.remove((long) t.id << 32 | i);
                    setDirty();
                }
            }
        }
    }

    /** puts the ground of lines given up back, as far as {@code left} blocks go; what is left of them */
    private int fill(ServerLevel level, int left) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (var it = filling.iterator(); it.hasNext() && left > 0; ) {
            Long2IntLinkedOpenHashMap m = it.next();
            for (var e = m.long2IntEntrySet().iterator(); e.hasNext() && left > 0; ) {
                var x = e.next();
                p.set(x.getLongKey());
                if (!level.hasChunk(p.getX() >> 4, p.getZ() >> 4)) continue;
                level.setBlock(p, Block.stateById(x.getIntValue()), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                e.remove();
                left--;
                setDirty();
            }
            if (m.isEmpty()) it.remove();
        }
        return left;
    }

    private static boolean loaded(ServerLevel level, Trench.Stretch s, int r) {
        int x0 = (int) Math.floor(Math.min(s.ax(), s.bx()) - r) >> 4, x1 = (int) Math.floor(Math.max(s.ax(), s.bx()) + r) >> 4;
        int z0 = (int) Math.floor(Math.min(s.az(), s.bz()) - r) >> 4, z1 = (int) Math.floor(Math.max(s.az(), s.bz()) + r) >> 4;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) if (!level.hasChunk(x, z)) return false;
        return true;
    }

    /** the columns under buildings, roads and railways round a stretch (x, 0, z packed) */
    private static LongOpenHashSet forbidden(MinecraftServer server, Trench.Stretch s, int r0) {
        LongOpenHashSet out = new LongOpenHashSet();
        int x0 = (int) Math.min(s.ax(), s.bx()) - r0, x1 = (int) Math.max(s.ax(), s.bx()) + r0;
        int z0 = (int) Math.min(s.az(), s.bz()) - r0, z1 = (int) Math.max(s.az(), s.bz()) + r0;
        var types = BuildingTypes.server();
        for (TownRecord t : OctoWorld.get(server).towns()) {
            if (t.dimension() != Level.OVERWORLD) continue;
            var st = TownData.get(server).state(t.id());
            for (PlacedBuilding b : st.buildings) {
                BuildingTypes.Entry e = types.get(b.type);
                if (e == null) continue;
                BoundingBox o = b.template(e).box(b.origin, b.rotation);
                for (int x = Math.max(x0, o.minX() - 1); x <= Math.min(x1, o.maxX() + 1); x++)
                    for (int z = Math.max(z0, o.minZ() - 1); z <= Math.min(z1, o.maxZ() + 1); z++) out.add(BlockPos.asLong(x, 0, z));
            }
            for (PlacedRoad r : st.roads) {
                if (Math.max(r.ax, r.bx) + 6 < x0 || Math.min(r.ax, r.bx) - 6 > x1 || Math.max(r.az, r.bz) + 6 < z0 || Math.min(r.az, r.bz) - 6 > z1) continue;
                for (PlacedRoad.Column c : PlacedRoad.columns(r.ax, r.az, r.bx, r.bz, r.width + 2)) out.add(BlockPos.asLong(c.x(), 0, c.z()));
            }
        }
        return out;
    }

    private static boolean natural(BlockState s) {
        return !s.hasBlockEntity() && (s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.TERRACOTTA)
                || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE) || s.is(Blocks.CALCITE));
    }

    /** what an army held its trench walls up with: German timber, French and Belgian wattle, British and American iron */
    private static BlockState lining(String culture) {
        return (switch (culture) {
            case "british", "american", "japanese" -> ModBlocks.CORRUGATED_IRON.get();
            case "french", "italian", "spanish", "dutch", "south_american" -> ModBlocks.WATTLE.get();
            default -> ModBlocks.TRENCH_PLANKS.get();
        }).defaultBlockState();
    }

    private void dig(ServerLevel level, Cut c, int x, int z, int role, BlockState wall) {
        int g = Ground.groundY(level, x, z);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, g, z);
        if (g - 2 <= level.getMinBuildHeight() || c.before.containsKey(p.asLong()) || !natural(level.getBlockState(p))) return;
        BlockState over = level.getBlockState(p.set(x, g + 1, z));
        if (!over.getFluidState().isEmpty()) return;
        if (role == EARTH) {
            if (level.getBlockState(p.set(x, g, z)).is(BlockTags.DIRT)) set(level, c, p, Blocks.COARSE_DIRT.defaultBlockState());
            return;
        }
        if (role == WIRE || role == BANK) {
            if (over.canBeReplaced()) set(level, c, p, (role == WIRE ? ModBlocks.BARBED_WIRE.get() : ModBlocks.EARTH_BANK.get()).defaultBlockState());
            return;
        }
        if (role == PARADOS) {
            if (over.canBeReplaced()) set(level, c, p, ModBlocks.SANDBAGS.get().defaultBlockState());
            return;
        }
        boolean box = role == PILL || role == SLIT || role == ROOM;
        int deep = switch (role) { case FLOOR, WALL, DOOR, DUGOUT -> 3; case DITCH, TIER, WAY -> 2; default -> box ? 0 : 1; };
        for (int y = g - deep; y <= g; y++) {                                      // never into the water beside it, or down into a build
            if (!natural(level.getBlockState(p.set(x, y, z)))) return;
            for (int k = 0; k < 4; k++)
                if (!level.getFluidState(p.set(x + (k == 0 ? 1 : k == 1 ? -1 : 0), y, z + (k == 2 ? 1 : k == 3 ? -1 : 0))).isEmpty()) return;
        }
        for (int y = g + 1; y <= g + 10; y++) {                                    // a tree that stands on it comes down
            BlockState s = level.getBlockState(p.set(x, y, z));
            if (s.isAir()) { if (y > g + 2) break; continue; }
            if (!s.is(BlockTags.LOGS) && !s.is(BlockTags.LEAVES) && !s.canBeReplaced()) break;
            set(level, c, p, Blocks.AIR.defaultBlockState());
        }
        BlockState air = Blocks.AIR.defaultBlockState();
        if (box) {                                                                 // concrete, half a man's height of slit in it
            BlockState stone = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
            set(level, c, p.set(x, g, z), stone);
            set(level, c, p.set(x, g + 1, z), role == ROOM ? air : stone);
            set(level, c, p.set(x, g + 2, z), role == PILL ? stone : air);
            set(level, c, p.set(x, g + 3, z), stone);
            return;
        }
        if (role == WALL) {                                                        // the lined side of the ditch, sandbags on its lip
            for (int y = g; y > g - 3; y--) set(level, c, p.set(x, y, z), wall);
            if (over.canBeReplaced()) set(level, c, p.set(x, g + 1, z), ModBlocks.SANDBAGS.get().defaultBlockState());
            return;
        }
        if (role == DOOR || role == DUGOUT) {                                      // a timbered room under the ground behind it
            BlockState beam = ModBlocks.TRENCH_PLANKS.get().defaultBlockState();
            set(level, c, p.set(x, g, z), beam);
            set(level, c, p.set(x, g - 1, z), air);
            set(level, c, p.set(x, g - 2, z), air);
            set(level, c, p.set(x, g - 3, z), beam);
            return;
        }
        for (int y = g; y > g - deep; y--) set(level, c, p.set(x, y, z), air);
        set(level, c, p.set(x, g - deep, z), (role == DITCH || role == FLOOR || role == WAY ? Blocks.PACKED_MUD : Blocks.COARSE_DIRT).defaultBlockState());
        if (role == FLOOR) set(level, c, p.set(x, g - deep + 1, z), ModBlocks.DUCKBOARD.get().defaultBlockState());
    }

    private static void set(ServerLevel level, Cut c, BlockPos p, BlockState to) {
        c.before.putIfAbsent(p.asLong(), Block.getId(level.getBlockState(p)));
        level.setBlock(p, to, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /** gives a line up: what was cut is put back as its chunks load */
    void fill(int id) {
        Cut c = cuts.remove(id);
        PLAN.keySet().removeIf(k -> k >> 32 == id);
        if (c != null && !c.before.isEmpty()) filling.add(c.before);
        setDirty();
    }

    /** how many blocks this line has changed (devtest) */
    public int changed(int id) { Cut c = cuts.get(id); return c == null ? 0 : c.before.size(); }

    public boolean filled() { return filling.isEmpty(); }

    static void reset() { PLAN.clear(); Trenches.reset(); }

    // ---- saving ------------------------------------------------------------------------------------------------
    private static CompoundTag blocks(Long2IntLinkedOpenHashMap m) {
        CompoundTag t = new CompoundTag();
        ListTag names = new ListTag();                                             // states by name: their numbers move when mods change
        Map<Integer, Integer> index = new HashMap<>();
        int[] was = new int[m.size()];
        int i = 0;
        for (int s : m.values()) {
            Integer k = index.get(s);
            if (k == null) { index.put(s, k = names.size()); names.add(NbtUtils.writeBlockState(Block.stateById(s))); }
            was[i++] = k;
        }
        t.put("palette", names);
        t.putLongArray("at", m.keySet().toLongArray());
        t.putIntArray("was", was);
        return t;
    }

    private static Long2IntLinkedOpenHashMap blocks(CompoundTag t, HolderLookup.Provider reg) {
        Long2IntLinkedOpenHashMap m = new Long2IntLinkedOpenHashMap();
        var look = reg.lookupOrThrow(net.minecraft.core.registries.Registries.BLOCK);
        ListTag names = t.getList("palette", Tag.TAG_COMPOUND);
        int[] ids = new int[names.size()], was = t.getIntArray("was");
        for (int i = 0; i < ids.length; i++) ids[i] = Block.getId(NbtUtils.readBlockState(look, names.getCompound(i)));
        long[] at = t.getLongArray("at");
        for (int i = 0; i < Math.min(at.length, was.length); i++) if (was[i] >= 0 && was[i] < ids.length) m.put(at[i], ids[was[i]]);
        return m;
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag l = new ListTag(), f = new ListTag();
        cuts.forEach((id, c) -> {
            CompoundTag x = blocks(c.before);
            x.putInt("id", id);
            x.putIntArray("columns", c.columns);
            l.add(x);
        });
        for (var m : filling) f.add(blocks(m));
        t.put("lines", l);
        t.put("filling", f);
        return t;
    }

    public static TrenchGround load(CompoundTag t, HolderLookup.Provider reg) {
        TrenchGround g = new TrenchGround();
        for (Tag x : t.getList("lines", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            Cut k = new Cut();
            k.columns = c.getIntArray("columns");
            k.before = blocks(c, reg);
            g.cuts.put(c.getInt("id"), k);
        }
        for (Tag x : t.getList("filling", Tag.TAG_COMPOUND)) g.filling.add(blocks((CompoundTag) x, reg));
        return g;
    }
}
