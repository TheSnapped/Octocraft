package dev.octocraft.vehicle;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * How ground vehicles meet the land: what they drive on (road, field, sand, mud, snow, ice, water), how steep it is
 * along and across their heading, and what that does to their speed, grip and climbing. Wheels are fast on roads and
 * bog down off them; tracks spread the weight and keep going, but are slower on the road. Everything here is
 * looked up from the blocks, so the same numbers hold on the server and on the driving client.
 */
public final class Terrain {
    private Terrain() {}

    /** what's underfoot: the speed it allows (share of the vehicle's road speed), wheels / tracks, and the grip */
    public enum Surface {
        ROAD(1.0, 1.0, 1.0, 0.99),          // paving, stone, planks, a dirt path
        FIELD(0.62, 0.85, 0.9, 0.97),       // grass, dirt, farmland: across country
        GRAVEL(0.7, 0.85, 0.75, 0.96),      // loose stone
        SAND(0.38, 0.7, 0.6, 0.93),         // sand, soft snow: wheels dig in
        MUD(0.18, 0.5, 0.45, 0.88),         // mud, clay, soul sand, swamp: wheels bog, tracks crawl
        ICE(0.9, 0.8, 0.1, 0.998);          // ice: rolls freely, won't steer or stop

        public final double wheels, tracks, grip, roll;

        Surface(double wheels, double tracks, double grip, double roll) {
            this.wheels = wheels;
            this.tracks = tracks;
            this.grip = grip;
            this.roll = roll;
        }
    }

    /** the ground as one vehicle feels it this tick */
    public record Feel(Surface surface, double speed, double grip, double roll, double pitch, double rollAngle,
                       double ahead, int water, boolean flooded) {}

    /** on tracks (tanks, tank destroyers, half-tracks, self-propelled flak) rather than wheels */
    public static boolean tracks(String model) {
        return model.startsWith("tank_") || model.startsWith("ltank_") || model.startsWith("htank_") || model.startsWith("td_")
                || model.startsWith("spaa_") || Armour.TrainModelsInfo.tracked(model);
    }

    /** the steepest slope (degrees) it can climb: tracks ~30°, a 4x4 nearly as much, a laden lorry far less */
    public static double climb(String model) {
        if (model.startsWith("htank_")) return 28;
        if (tracks(model)) return 31;
        if (model.startsWith("jeep_") || model.startsWith("moto_")) return 27;
        if (model.startsWith("horse_wagon")) return 18;
        if (model.startsWith("truck_") || model.startsWith("lorry_")) return 20;
        return 24;                                               // armoured cars, wheeled carriers
    }

    /** how far it can lean across a slope (degrees) before it starts to slide sideways */
    public static double sideSlope(String model) { return tracks(model) ? 33 : model.startsWith("moto_") ? 22 : 27; }

    /** the water it can wade (blocks): a tank's hull is sealed to a metre or so, a jeep's engine floods sooner */
    public static int ford(String model) {
        return tracks(model) || model.startsWith("truck_") || model.startsWith("apc_") || model.startsWith("horse_wagon") ? 1 : 0;
    }

    public static Surface surface(BlockState s) {
        if (s.is(Blocks.ICE) || s.is(Blocks.PACKED_ICE) || s.is(Blocks.BLUE_ICE) || s.is(Blocks.FROSTED_ICE)) return Surface.ICE;
        if (s.is(Blocks.MUD) || s.is(Blocks.SOUL_SAND) || s.is(Blocks.SOUL_SOIL) || s.is(Blocks.CLAY) || s.is(Blocks.MUDDY_MANGROVE_ROOTS)
                || s.is(Blocks.MOSS_BLOCK)) return Surface.MUD;
        if (s.is(BlockTags.SAND) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.SNOW) || s.is(Blocks.POWDER_SNOW)) return Surface.SAND;
        if (s.is(Blocks.GRAVEL) || s.is(Blocks.SUSPICIOUS_GRAVEL)) return Surface.GRAVEL;
        if (s.is(Blocks.DIRT_PATH)) return Surface.ROAD;
        if (s.is(BlockTags.DIRT) || s.is(Blocks.FARMLAND) || s.is(BlockTags.LEAVES)) return Surface.FIELD;
        return Surface.ROAD;                                     // stone, concrete, planks, bricks: anything hard
    }

    /** the top of the ground at (x, z), looking from a little above y down; NaN if there's none near */
    public static double ground(Level level, double x, double y, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z), top = (int) Math.floor(y + 1.6);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int by = top; by >= top - 4; by--) {
            p.set(bx, by, bz);
            BlockState s = level.getBlockState(p);
            if (s.isAir()) continue;
            VoxelShape sh = s.getCollisionShape(level, p);
            if (!sh.isEmpty()) return by + sh.max(net.minecraft.core.Direction.Axis.Y);
        }
        return Double.NaN;
    }

    /** the vehicle's feel of the ground: surface, water, and the slope along its heading and across it */
    public static Feel feel(Level level, VehicleEntity v, String model) {
        double x = v.getX(), y = v.getY(), z = v.getZ();
        double[] f = v.forward();
        VehicleSizes.Size sz = VehicleSizes.get(model);
        double half = Math.max(1.0, sz.length() * 0.4), side = Math.max(0.6, Math.min(sz.width(), 3.4) * 0.4);
        // the slope along: the ground under the front and back of the hull; across: under its two sides
        double yf = ground(level, x + f[0] * half, y, z + f[1] * half), yb = ground(level, x - f[0] * half, y, z - f[1] * half);
        double yl = ground(level, x - f[1] * side, y, z + f[0] * side), yr = ground(level, x + f[1] * side, y, z - f[0] * side);
        // the hull rests on what it can stand on: a wall or fence it has run into doesn't tip it up
        if (yf - y > 1.1) yf = y;
        if (yb - y > 1.1) yb = y;
        if (yl - y > 1.1) yl = y;
        if (yr - y > 1.1) yr = y;
        double pitch = Double.isNaN(yf) || Double.isNaN(yb) ? 0 : Math.toDegrees(Math.atan2(yf - yb, half * 2));
        double roll = Double.isNaN(yl) || Double.isNaN(yr) ? 0 : Math.toDegrees(Math.atan2(yl - yr, side * 2));
        // what's just ahead of the front: the ground a block past the nose, against the back (a wall shows steep)
        double reach = half + 1.2;
        double ya = ground(level, x + f[0] * reach, y + 1, z + f[1] * reach);
        double ahead = Double.isNaN(ya) || Double.isNaN(yb) ? pitch : Math.toDegrees(Math.atan2(ya - yb, reach + half));
        // the surface under the middle (a snow layer or path counts, the block under it if not)
        BlockPos at = BlockPos.containing(x, y - 0.05, z);
        BlockState under = level.getBlockState(at);
        BlockState on = level.getBlockState(at.above());
        Surface s = on.is(Blocks.SNOW) ? Surface.SAND : surface(under);
        // water: how many blocks of it stand at the hull
        int water = 0;
        for (int i = 0; i < 4; i++) {
            if (level.getFluidState(BlockPos.containing(x, y + 0.2 + i, z)).is(FluidTags.WATER)) water++;
            else break;
        }
        boolean tr = tracks(model);
        double speed = tr ? s.tracks : s.wheels;
        double grip = s.grip * (tr && s != Surface.ICE ? 1.1 : 1.0);
        double rolling = s.roll;
        if (water > 0) {                                        // wading: the water drags
            speed = Math.min(speed, 0.35);
            grip *= 0.7;
            rolling = Math.min(rolling, 0.9);
        }
        boolean flooded = water > ford(model);
        return new Feel(s, speed, Math.min(1, grip), rolling, pitch, roll, ahead, water, flooded);
    }

    // ---------------------------------------------------------------------------------------------- crushing

    /** what a tank simply drives through: plants, crops, fences, glass, leaves, a garden wall of planks */
    public static boolean crushable(BlockState s, boolean heavy) {
        if (s.isAir() || s.getDestroySpeed(null, null) < 0) return false;
        if (s.is(BlockTags.LEAVES) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.CROPS) || s.is(BlockTags.SAPLINGS)
                || s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS) || s.is(Blocks.FERN) || s.is(Blocks.LARGE_FERN) || s.is(Blocks.DEAD_BUSH)
                || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.CACTUS) || s.is(Blocks.BAMBOO) || s.is(Blocks.SUGAR_CANE) || s.is(Blocks.COBWEB)
                || s.is(Blocks.VINE) || s.is(Blocks.SNOW))
            return true;
        if (!heavy) return false;
        return s.is(BlockTags.FENCES) || s.is(BlockTags.FENCE_GATES) || s.is(Blocks.GLASS) || s.is(Blocks.GLASS_PANE)
                || s.is(BlockTags.IMPERMEABLE) || s.is(Tags.GLASS_PANES) || s.is(BlockTags.WOODEN_DOORS) || s.is(BlockTags.WOODEN_TRAPDOORS)
                || s.is(Blocks.HAY_BLOCK) || s.is(BlockTags.WOOL) || s.is(BlockTags.BEDS) || s.is(Blocks.MELON) || s.is(Blocks.PUMPKIN)
                || s.is(Blocks.IRON_BARS) || s.is(BlockTags.WALL_SIGNS) || s.is(BlockTags.STANDING_SIGNS)
                || s.is(Blocks.LANTERN) || s.is(Blocks.TORCH) || s.is(Blocks.WALL_TORCH) || s.is(Blocks.LADDER) || s.is(BlockTags.BANNERS);
    }

    private static final class Tags {
        static final net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> GLASS_PANES =
                net.neoforged.neoforge.common.Tags.Blocks.GLASS_PANES;
    }
}
