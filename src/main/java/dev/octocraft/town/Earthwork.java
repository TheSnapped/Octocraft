package dev.octocraft.town;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.List;

/**
 * Work on the land itself, ordered over a rectangle in the town view and done by the town's labourers a block at a
 * time (the build job "Clear land", "Level ground", ...): felling the trees, cutting and filling to a level,
 * raising or lowering the ground to a height, digging a trench. Only natural ground and plants are ever dug
 * ({@link TownService#natural}); buildings, roads, the town registry and anything with a block entity are left
 * alone, and columns under a town building are skipped. What's felled or dug (logs, saplings, cobble) the labourers
 * carry to the stockpile themselves, like the woodcutters and quarrymen (dirt is banked on site; with the stockpile
 * full the rest is left lying).
 */
public final class Earthwork {
    public static final int MAX_SIDE = 32, MAX_DEPTH = 24, CREW = 4;

    public enum Kind {
        CLEAR("Clear trees", "Fell every tree in the area (logs and saplings to the stockpile)"),
        LEVEL("Level ground", "Cut and fill the ground to the height shown"),
        RAISE("Raise ground", "Fill hollows up to the height shown; nothing is cut"),
        LOWER("Lower ground", "Cut the ground down to the height shown; nothing is filled"),
        TRENCH("Dig trench", "Dig the area out the depth shown below the ground"),
        STRIP("Clear plants & water", "Clear everything off the ground: crops, grass, flowers, bushes, trees, snow and water. Where water goes on past the"
                + " edge of the area, the edge is banked up with earth to keep it out");

        public final String label, help;

        Kind(String label, String help) {
            this.label = label;
            this.help = help;
        }

        public boolean usesHeight() { return this != CLEAR && this != STRIP; }
    }

    public final int id;
    public final Kind kind;
    public final int x0, z0, x1, z1;
    /** the level (LEVEL, RAISE, LOWER) or the depth (TRENCH) */
    public final int target;
    /** the column being worked (index into the area, row by row) */
    public int step;
    public boolean complete;
    public int moved;
    public String status = "";
    /** construction priority (C19, Labour.HIGH/NORMAL/LOW). Saved. */
    public int priority;

    public Earthwork(int id, Kind kind, int ax, int az, int bx, int bz, int target) {
        this.id = id;
        this.kind = kind;
        this.x0 = Math.min(ax, bx);
        this.z0 = Math.min(az, bz);
        this.x1 = Math.max(ax, bx);
        this.z1 = Math.max(az, bz);
        this.target = target;
    }

    public int columns() { return (x1 - x0 + 1) * (z1 - z0 + 1); }

    public BlockPos column(int i) {
        int w = x1 - x0 + 1, row = i / w, k = i % w;
        return new BlockPos(row % 2 == 0 ? x0 + k : x1 - k, 0, z0 + row);    // back and forth, as a gang works
    }

    public String label() { return kind.label + (kind.usesHeight() ? (kind == Kind.TRENCH ? " (" + target + " deep)" : " (to y " + target + ")") : ""); }

    /** the ground's top at a column: the highest block that isn't air, plant, leaf, log or snow */
    static int groundTop(ServerLevel level, int x, int z) {
        return Ground.groundY(level, x, z);
    }

    /** one block's work, at most. Returns false once the area is finished. */
    public boolean step(ServerLevel level, TownState st, List<BoundingBox> built) {
        while (step < columns()) {
            BlockPos c = column(step);
            if (!level.isLoaded(c)) {
                status = "Working (" + (step * 100 / columns()) + " %)";       // the next stretch is being loaded for them (TownService.works)
                return true;
            }
            if (inside(built, c) || (kind == Kind.STRIP ? strip(level, st, built, c.getX(), c.getZ()) : work(level, st, c.getX(), c.getZ()))) {
                if (inside(built, c)) step++;
                else {
                    moved++;
                    status = "Working (" + (step * 100 / columns()) + " %)";
                    return true;
                }
                continue;
            }
            step++;
        }
        if (kind == Kind.STRIP && sweeps < 3 && wet(level, built)) {       // water that ran back meanwhile: once more over it
            sweeps++;
            step = 0;
            return true;
        }
        complete = true;
        status = "Done";
        return false;
    }

    // ------------------------------------------------------------------ clearing plants and water

    /** quiet changes: the water round about isn't set running while the work is half done */
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private int sweeps;

    /** water, what grows in it, and the ice on it (never a built block that happens to be waterlogged) */
    static boolean water(BlockState s) {
        if (s.is(Blocks.ICE) || s.is(Blocks.FROSTED_ICE)) return true;
        return s.getFluidState().is(net.minecraft.tags.FluidTags.WATER) && !s.hasBlockEntity()
                && (s.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock || plant(s) || s.is(Blocks.BUBBLE_COLUMN));
    }

    /** anything that grows, and snow lying */
    static boolean plant(BlockState s) {
        if (s.hasBlockEntity()) return false;
        Block b = s.getBlock();
        return s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || s.is(BlockTags.CROPS) || s.is(BlockTags.SAPLINGS) || s.is(BlockTags.FLOWERS)
                || b instanceof net.minecraft.world.level.block.BushBlock || b instanceof net.minecraft.world.level.block.GrowingPlantBlock
                || b instanceof net.minecraft.world.level.block.VineBlock || b instanceof net.minecraft.world.level.block.SugarCaneBlock
                || b instanceof net.minecraft.world.level.block.CactusBlock || b instanceof net.minecraft.world.level.block.BambooStalkBlock
                || b instanceof net.minecraft.world.level.block.HugeMushroomBlock || b instanceof net.minecraft.world.level.block.CocoaBlock
                || s.is(Blocks.BAMBOO_SAPLING) || s.is(Blocks.PUMPKIN) || s.is(Blocks.MELON) || s.is(Blocks.MOSS_CARPET) || s.is(Blocks.SNOW);
    }

    private static int surface(ServerLevel level, int x, int z) {
        return level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z) - 1;
    }

    /** how deep the water stands at a column */
    static int depth(ServerLevel level, int x, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, surface(level, x, z), z);
        while (p.getY() > level.getMinBuildHeight() && !water(level.getBlockState(p)) && (level.getBlockState(p).isAir() || plant(level.getBlockState(p)))) p.move(0, -1, 0);
        int n = 0;
        while (p.getY() > level.getMinBuildHeight() && water(level.getBlockState(p))) { n++; p.move(0, -1, 0); }
        return n;
    }

    /** the topmost plant of a column, or all its water at once; false when the ground (or anything built) is bare */
    private boolean strip(ServerLevel level, TownState st, List<BoundingBox> built, int x, int z) {
        int min = level.getMinBuildHeight();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, surface(level, x, z), z);
        for (; p.getY() > min; p.move(0, -1, 0)) {
            BlockState s = level.getBlockState(p);
            if (s.isAir()) continue;
            if (water(s)) {
                int top = p.getY(), bottom = top;
                while (bottom - 1 > min && water(level.getBlockState(p.set(x, bottom - 1, z)))) bottom--;
                boolean bank = false;
                for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                    int nx = x + d.getStepX(), nz = z + d.getStepZ();
                    if (nx >= x0 && nx <= x1 && nz >= z0 && nz <= z1 && !inside(built, new BlockPos(nx, 0, nz))) continue;
                    for (int y = bottom; y <= top && !bank; y++)
                        bank = level.isLoaded(p.set(nx, y, nz)) && !level.getFluidState(p).isEmpty() || level.isLoaded(p) && water(level.getBlockState(p));
                }
                for (int y = top; y >= bottom; y--)
                    level.setBlock(new BlockPos(x, y, z), !bank ? Blocks.AIR.defaultBlockState()
                            : (y == top ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), QUIET);
                return true;
            }
            if (!plant(s)) return false;
            take(level, st, p.immutable(), s);
            return true;
        }
        return false;
    }

    private boolean wet(ServerLevel level, List<BoundingBox> built) {
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++) {
                BlockPos c = new BlockPos(x, 0, z);
                if (level.isLoaded(c) && !inside(built, c) && depth(level, x, z) > 0) return true;
            }
        return false;
    }

    /** does the next bit of work on a column; false when the column needs nothing more */
    private boolean work(ServerLevel level, TownState st, int x, int z) {
        // trees and plants first (any kind of work clears them off its ground)
        int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
        int ground = groundTop(level, x, z);
        for (int y = top; y > ground; y--) {
            BlockPos p = new BlockPos(x, y, z);
            BlockState s = level.getBlockState(p);
            if (s.isAir() || !s.getFluidState().isEmpty()) continue;
            if (!s.is(BlockTags.LOGS) && !s.is(BlockTags.LEAVES) && !(s.canBeReplaced() || s.is(BlockTags.SAPLINGS)
                    || s.is(BlockTags.FLOWERS) || s.is(Blocks.SNOW) || s.is(Blocks.VINE))) return false;   // something built: stop here
            if (!s.is(BlockTags.LOGS) && !s.is(BlockTags.LEAVES) && kind == Kind.CLEAR) continue;   // grass can stay
            take(level, st, p, s);
            return true;
        }
        if (kind == Kind.CLEAR) return false;
        int want = kind == Kind.TRENCH ? trenchFloor(level, x, z) : target;
        BlockPos g = new BlockPos(x, ground, z);
        BlockState gs = level.getBlockState(g);
        if (ground > want && kind != Kind.RAISE) {                     // cut
            if (!diggable(gs)) return false;
            take(level, st, g, gs);
            return true;
        }
        if (ground < want && kind != Kind.LOWER && kind != Kind.TRENCH) {   // fill
            BlockPos up = g.above();
            BlockState us = level.getBlockState(up);
            if (!us.isAir() && !us.canBeReplaced()) return false;
            if (!us.getFluidState().isEmpty() && !us.getFluidState().isSource() && !us.isAir()) return false;
            level.setBlock(up, (ground + 1 == want ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), Block.UPDATE_ALL);
            if (gs.is(Blocks.GRASS_BLOCK)) level.setBlock(g, Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
            return true;
        }
        return false;
    }

    /** a trench: {@code target} blocks below where the ground was when the gang reached the column (a column is
     *  finished before the next is begun, so the one being dug is all that needs remembering) */
    private int trenchFloor(ServerLevel level, int x, int z) {
        if (floorStep != step) {
            floorStep = step;
            floorY = groundTop(level, x, z) - target;
        }
        return floorY;
    }

    private int floorStep = -1, floorY;

    /** natural ground the gang may dig: never anything built, a block entity or bedrock */
    static boolean diggable(BlockState s) {
        return !s.hasBlockEntity() && !s.is(Blocks.BEDROCK) && s.getFluidState().isEmpty() && TownService.natural(s)
                && !s.is(dev.octocraft.registry.ModBlocks.TOWN_REGISTRY.get());
    }

    /** breaks a block, its drops carried to the stockpile */
    private static void take(ServerLevel level, TownState st, BlockPos p, BlockState s) {
        List<ItemStack> drops = Block.getDrops(s, level, p, null);
        level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        if (s.is(BlockTags.DIRT) || s.is(Blocks.SNOW) || s.canBeReplaced()) return;   // spoil: banked on site
        for (ItemStack d : drops) {
            if (d.isEmpty()) continue;
            st.produced(TownState.key(d.getItem()), st.add(d.getItem(), d.getCount()));
        }
    }

    private static boolean inside(List<BoundingBox> boxes, BlockPos c) {
        for (BoundingBox b : boxes)
            if (c.getX() >= b.minX() && c.getX() <= b.maxX() && c.getZ() >= b.minZ() && c.getZ() <= b.maxZ()) return true;
        return false;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("id", id);
        t.putString("kind", kind.name());
        t.putIntArray("area", new int[]{x0, z0, x1, z1, target});
        t.putInt("step", step);
        t.putBoolean("complete", complete);
        t.putInt("moved", moved);
        t.putString("status", status);
        t.putIntArray("floor", new int[]{floorStep, floorY});
        if (priority != 0) t.putInt("prio", priority);
        return t;
    }

    public static Earthwork load(CompoundTag t) {
        int[] a = t.getIntArray("area");
        Kind k;
        try {
            k = Kind.valueOf(t.getString("kind"));
        } catch (IllegalArgumentException e) {
            k = Kind.CLEAR;
        }
        Earthwork w = new Earthwork(t.getInt("id"), k, a[0], a[1], a[2], a[3], a[4]);
        w.step = t.getInt("step");
        w.complete = t.getBoolean("complete");
        w.moved = t.getInt("moved");
        w.status = t.getString("status");
        w.priority = Math.max(-1, Math.min(1, t.getInt("prio")));
        int[] f = t.getIntArray("floor");
        if (f.length == 2) {
            w.floorStep = f[0];
            w.floorY = f[1];
        }
        return w;
    }
}
