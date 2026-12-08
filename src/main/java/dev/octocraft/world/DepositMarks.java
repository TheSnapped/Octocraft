package dev.octocraft.world;

import dev.octocraft.registry.ModBlocks;
import dev.octocraft.town.Deposits;
import dev.octocraft.town.Ground;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Surface signs of the strategic deposits, so a field can be spotted on the ground and not only on the
 * Resources map. The first time a chunk inside a deposit loads, a few patches are painted onto its natural
 * ground (more toward the rich middle of the deposit, fewer toward its edge):
 * <ul>
 *   <li>oil: tar seeps (oil seep block) ringed with stained ground and dead bushes</li>
 *   <li>bauxite: patches of red bauxite earth</li>
 *   <li>coal: bare-rock exposures with coal seams, an outcrop standing proud of the turf</li>
 *   <li>rubber: extra jungle trees (wild rubber)</li>
 *   <li>iron: rust-red ground around outcrops of iron ore; copper: outcrops of copper ore; tungsten: wolframite in white quartz</li>
 * </ul>
 * Only natural ground with open air above is touched, never player builds. Chunks are done once (remembered in
 * the world's saved data), a few per tick, never inside the chunk-load event itself. Overworld only.
 */
public final class DepositMarks extends SavedData {
    private static final int CHUNKS_PER_TICK = 4;
    private static final LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
    private static final LongOpenHashSet queued = new LongOpenHashSet();

    private final LongOpenHashSet done = new LongOpenHashSet();

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ChunkEvent.Load.class, e -> {
            if (e.getLevel() instanceof ServerLevel l && l.dimension() == Level.OVERWORLD) {
                long k = e.getChunk().getPos().toLong();
                if (queued.add(k)) queue.enqueue(k);
            }
        });
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, e -> tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.server.ServerStoppedEvent.class, e -> {
            queue.clear();
            queued.clear();
        });
    }

    private static void tick(MinecraftServer server) {
        if (queue.isEmpty()) return;
        ServerLevel level = server.overworld();
        DepositMarks data = get(server);
        for (int i = 0; i < CHUNKS_PER_TICK && !queue.isEmpty(); i++) {
            long k = queue.dequeueLong();
            queued.remove(k);
            if (data.done.contains(k)) continue;
            ChunkPos c = new ChunkPos(k);
            double cx = c.getMiddleBlockX(), cz = c.getMiddleBlockZ();
            double oil = Deposits.richness("oil", cx, cz, false), baux = Deposits.richness("bauxite", cx, cz, false),
                    coal = Deposits.richness("coal", cx, cz, false), rubber = Deposits.richness("rubber", cx, cz, false),
                    iron = Deposits.richness("iron", cx, cz, false), copper = Deposits.richness("copper", cx, cz, false),
                    tungsten = Deposits.richness("tungsten", cx, cz, false);
            if (oil + baux + coal + rubber + iron + copper + tungsten <= 0) continue;   // not in a deposit: never needs marks
            LevelChunk chunk = level.getChunkSource().getChunkNow(c.x, c.z);
            if (chunk == null) continue;                                // unloaded again: done when it next loads
            RandomSource r = RandomSource.create(k * 0x9E3779B97F4A7C15L);
            if (oil > 0) oil(level, c, r, count(r, oil));
            if (baux > 0) bauxite(level, c, r, count(r, baux));
            if (coal > 0) outcrop(level, c, r, count(r, coal), Blocks.COAL_ORE, Blocks.STONE, Blocks.GRAVEL);
            if (iron > 0) outcrop(level, c, r, count(r, iron), Blocks.IRON_ORE, Blocks.STONE, Blocks.RED_SAND);
            if (copper > 0) outcrop(level, c, r, count(r, copper), Blocks.COPPER_ORE, Blocks.STONE, Blocks.GRAVEL);
            if (tungsten > 0) outcrop(level, c, r, count(r, tungsten), dev.octocraft.registry.ModBlocks.WOLFRAMITE_ORE.get(), Blocks.CALCITE, Blocks.GRAVEL);
            if (rubber > 0) rubber(level, c, r, count(r, rubber));
            data.done.add(k);
            data.setDirty();
        }
    }

    /** patches in a chunk: about 0.6 per unit of richness, so the rich middle of a field shows most */
    private static int count(RandomSource r, double richness) {
        return (int) Math.floor(r.nextDouble() + 0.6 * richness);
    }

    // ---- painting ---------------------------------------------------------------------------------------
    /** natural ground that may be repainted */
    private static boolean natural(BlockState s) {
        return s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.PODZOL)
                || s.is(Blocks.MYCELIUM) || s.is(BlockTags.SAND) || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY)
                || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.TERRACOTTA) || s.is(Blocks.SNOW_BLOCK);
    }

    /** the ground block at a column if it may be painted (natural, open sky-side above), else null */
    private static BlockPos ground(ServerLevel level, int x, int z) {
        int y = Ground.groundY(level, x, z);
        BlockPos p = new BlockPos(x, y, z);
        if (!natural(level.getBlockState(p))) return null;
        BlockState above = level.getBlockState(p.above());
        if (!above.isAir() && !above.canBeReplaced()) return null;   // something built on it
        if (!level.getFluidState(p.above()).isEmpty()) return null;  // under water
        return p;
    }

    private static void paint(ServerLevel level, BlockPos p, BlockState s) {
        BlockState above = level.getBlockState(p.above());
        if (!above.isAir() && above.canBeReplaced()) level.setBlock(p.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(p, s, Block.UPDATE_CLIENTS);
    }

    private static void disc(ServerLevel level, ChunkPos c, RandomSource r, int rad, int ring, java.util.function.BiConsumer<BlockPos, Double> fn) {
        int cx = c.getMinBlockX() + 2 + r.nextInt(12), cz = c.getMinBlockZ() + 2 + r.nextInt(12);
        for (int x = cx - rad - ring; x <= cx + rad + ring; x++)
            for (int z = cz - rad - ring; z <= cz + rad + ring; z++) {
                double d = Math.hypot(x - cx, z - cz);
                if (d > rad + ring + 0.4 || !level.hasChunk(x >> 4, z >> 4)) continue;
                BlockPos p = ground(level, x, z);
                if (p != null) fn.accept(p, d);
            }
    }

    private static void oil(ServerLevel level, ChunkPos c, RandomSource r, int n) {
        for (int i = 0; i < n; i++) {
            int rad = 1 + r.nextInt(2);
            disc(level, c, r, rad, 1, (p, d) -> {
                if (d <= rad + 0.4) paint(level, p, ModBlocks.OIL_SEEP.get().defaultBlockState());
                else if (r.nextFloat() < 0.6f) {
                    paint(level, p, Blocks.COARSE_DIRT.defaultBlockState());
                    if (r.nextFloat() < 0.25f) level.setBlock(p.above(), Blocks.DEAD_BUSH.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            });
        }
    }

    private static void bauxite(ServerLevel level, ChunkPos c, RandomSource r, int n) {
        for (int i = 0; i < n; i++) {
            int rad = 2 + r.nextInt(3);
            disc(level, c, r, rad, 0, (p, d) -> {
                if (d <= rad - 0.5 || r.nextFloat() < 0.5f)
                    paint(level, p, (r.nextFloat() < 0.82f ? ModBlocks.BAUXITE_EARTH.get() : Blocks.COARSE_DIRT).defaultBlockState());
            });
        }
    }

    /** bare-rock exposure with ore, a loose ring (rust-red for iron), an outcrop standing proud of the turf */
    private static void outcrop(ServerLevel level, ChunkPos c, RandomSource r, int n, Block ore, Block rock, Block ring) {
        for (int i = 0; i < n; i++) {
            int rad = 1 + r.nextInt(2);
            LongArrayList centre = new LongArrayList(1);
            disc(level, c, r, rad, 1, (p, d) -> {
                if (d <= rad + 0.4) {
                    paint(level, p, (r.nextFloat() < 0.55f ? ore : rock).defaultBlockState());
                    if (d < 0.5) centre.add(p.asLong());
                } else if (r.nextFloat() < 0.5f) paint(level, p, ring.defaultBlockState());
            });
            if (!centre.isEmpty()) {                                     // the outcrop
                BlockPos p = BlockPos.of(centre.getLong(0));
                int h = 1 + r.nextInt(2);
                for (int y = 1; y <= h; y++)
                    level.setBlock(p.above(y), (y == 1 ? ore : rock).defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    private static void rubber(ServerLevel level, ChunkPos c, RandomSource r, int n) {
        BlockState log = Blocks.JUNGLE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, net.minecraft.core.Direction.Axis.Y);
        BlockState leaves = Blocks.JUNGLE_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
        for (int i = 0; i < n; i++) {
            int x = c.getMinBlockX() + 2 + r.nextInt(12), z = c.getMinBlockZ() + 2 + r.nextInt(12);
            BlockPos g = ground(level, x, z);
            if (g == null || !(level.getBlockState(g).is(Blocks.GRASS_BLOCK) || level.getBlockState(g).is(Blocks.DIRT)
                    || level.getBlockState(g).is(Blocks.PODZOL))) continue;
            int top = 5 + r.nextInt(3);
            boolean clear = true;
            for (int y = 1; y <= top + 2 && clear; y++) clear = level.getBlockState(g.above(y)).canBeReplaced() || level.getBlockState(g.above(y)).is(BlockTags.LEAVES);
            if (!clear) continue;
            for (int y = 1; y <= top; y++) level.setBlock(g.above(y), log, Block.UPDATE_CLIENTS);
            for (int dx = -2; dx <= 2; dx++)
                for (int dz = -2; dz <= 2; dz++)
                    for (int dy = 0; dy <= 1; dy++) {
                        if (Math.abs(dx) + Math.abs(dz) > (dy == 0 ? 3 : 2) || dx == 0 && dz == 0 && dy == 0) continue;
                        BlockPos p = g.offset(dx, top + dy, dz);
                        if (level.getBlockState(p).canBeReplaced()) level.setBlock(p, leaves, Block.UPDATE_CLIENTS);
                    }
        }
    }

    // ---- saved data -------------------------------------------------------------------------------------
    private static final SavedData.Factory<DepositMarks> FACTORY = new SavedData.Factory<>(DepositMarks::new, DepositMarks::load);

    public static DepositMarks get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "octocraft_deposit_marks");
    }

    private static DepositMarks load(CompoundTag tag, HolderLookup.Provider registries) {
        DepositMarks d = new DepositMarks();
        for (long k : tag.getLongArray("done")) d.done.add(k);
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLongArray("done", done.toLongArray());
        return tag;
    }
}
