package dev.octocraft.town;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * The blocks of a building, read from a vanilla structure .nbt file. Positions are stored in build order:
 * layer by layer from the bottom (y, then z, then x), air included, so construction clears terrain inside
 * the footprint as it goes. Server and client build the same order, so a site's progress is one number.
 */
public final class BuildingTemplate {
    public final int sizeX, sizeY, sizeZ;
    /** Block state per step, index = y * sizeX * sizeZ + z * sizeX + x. */
    public final BlockState[] states;
    /** Number of non-air steps (what "progress" counts). */
    public final int solidCount;

    public BuildingTemplate(int sx, int sy, int sz, BlockState[] states) {
        this.sizeX = sx;
        this.sizeY = sy;
        this.sizeZ = sz;
        this.states = states;
        int n = 0;
        for (BlockState s : states) if (!s.isAir()) n++;
        this.solidCount = n;
    }

    public int steps() { return states.length; }

    /** Template-space position of a step. */
    public BlockPos stepPos(int i) {
        int layer = sizeX * sizeZ;
        int y = i / layer, r = i % layer;
        return new BlockPos(r % sizeX, y, r / sizeX);
    }

    /** World position of a step for a building placed at {@code origin} (min corner) with {@code rot}. */
    public BlockPos worldPos(int i, BlockPos origin, Rotation rot) {
        return origin.offset(rotate(stepPos(i), rot));
    }

    public BlockState worldState(int i, Rotation rot) {
        return states[i].rotate(rot);
    }

    /** Rotates a template position in place so the footprint's min corner stays at (0, 0). */
    public BlockPos rotate(BlockPos p, Rotation rot) {
        return switch (rot) {
            case NONE -> p;
            case CLOCKWISE_90 -> new BlockPos(sizeZ - 1 - p.getZ(), p.getY(), p.getX());
            case CLOCKWISE_180 -> new BlockPos(sizeX - 1 - p.getX(), p.getY(), sizeZ - 1 - p.getZ());
            case COUNTERCLOCKWISE_90 -> new BlockPos(p.getZ(), p.getY(), sizeX - 1 - p.getX());
        };
    }

    /** the step that puts a block at this world place, or -1 outside the building (the inverse of {@link #worldPos}) */
    public int stepAt(BlockPos world, BlockPos origin, Rotation rot) {
        int ox = world.getX() - origin.getX(), y = world.getY() - origin.getY(), oz = world.getZ() - origin.getZ();
        int x = switch (rot) { case NONE -> ox; case CLOCKWISE_90 -> oz; case CLOCKWISE_180 -> sizeX - 1 - ox; case COUNTERCLOCKWISE_90 -> sizeX - 1 - oz; };
        int z = switch (rot) { case NONE -> oz; case CLOCKWISE_90 -> sizeZ - 1 - ox; case CLOCKWISE_180 -> sizeZ - 1 - oz; case COUNTERCLOCKWISE_90 -> ox; };
        return x < 0 || y < 0 || z < 0 || x >= sizeX || y >= sizeY || z >= sizeZ ? -1 : y * sizeX * sizeZ + z * sizeX + x;
    }

    public int width(Rotation rot) { return rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90 ? sizeZ : sizeX; }

    public int depth(Rotation rot) { return rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90 ? sizeX : sizeZ; }

    public BoundingBox box(BlockPos origin, Rotation rot) {
        return new BoundingBox(origin.getX(), origin.getY(), origin.getZ(),
                origin.getX() + width(rot) - 1, origin.getY() + sizeY - 1, origin.getZ() + depth(rot) - 1);
    }

    /** Origin (min corner) that centres the footprint on {@code centre}, foundation at centre's y. */
    public BlockPos originCentredOn(BlockPos centre, Rotation rot) {
        return centre.offset(-width(rot) / 2, 0, -depth(rot) / 2);
    }

    /** First step index whose template block is {@code block}, or -1. */
    public int find(Block block) {
        for (int i = 0; i < states.length; i++) if (states[i].is(block)) return i;
        return -1;
    }

    /** Reads a vanilla structure file (palette + blocks). Missing positions count as air. */
    public static BuildingTemplate fromNbt(CompoundTag root) {
        ListTag size = root.getList("size", Tag.TAG_INT);
        int sx = size.getInt(0), sy = size.getInt(1), sz = size.getInt(2);
        BlockState[] states = new BlockState[sx * sy * sz];
        java.util.Arrays.fill(states, Blocks.AIR.defaultBlockState());
        ListTag paletteTag = root.contains("palette") ? root.getList("palette", Tag.TAG_COMPOUND)
                : root.getList("palettes", Tag.TAG_LIST).getList(0);
        BlockState[] palette = new BlockState[paletteTag.size()];
        for (int i = 0; i < palette.length; i++)
            palette[i] = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), paletteTag.getCompound(i));
        for (Tag t : root.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) t;
            ListTag pos = b.getList("pos", Tag.TAG_INT);
            int x = pos.getInt(0), y = pos.getInt(1), z = pos.getInt(2);
            BlockState s = palette[b.getInt("state")];
            // Structure voids mean "leave the world as it is"; we treat them as air.
            if (s.is(Blocks.STRUCTURE_VOID)) s = Blocks.AIR.defaultBlockState();
            states[y * sx * sz + z * sx + x] = s;
        }
        return new BuildingTemplate(sx, sy, sz, states);
    }
}
