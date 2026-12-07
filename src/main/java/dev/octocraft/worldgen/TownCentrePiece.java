package dev.octocraft.worldgen;

import dev.octocraft.registry.ModBlocks;
import dev.octocraft.town.BuildingTemplate;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.TownService;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/** Places the town hall template chunk by chunk, weathered: cracked/mossy stone, some broken windows. */
public class TownCentrePiece extends StructurePiece {
    private final BlockPos origin;
    private final Rotation rotation;
    private final String style;

    public TownCentrePiece(BlockPos origin, Rotation rotation, String style, BoundingBox box) {
        super(ModWorldgen.TOWN_CENTRE_PIECE.get(), 0, box);
        this.origin = origin;
        this.rotation = rotation;
        this.style = style;
    }

    public TownCentrePiece(StructurePieceSerializationContext ctx, CompoundTag tag) {
        super(ModWorldgen.TOWN_CENTRE_PIECE.get(), tag);
        this.origin = BlockPos.of(tag.getLong("origin"));
        this.rotation = Rotation.values()[tag.getInt("rot")];
        this.style = tag.getString("style");
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag tag) {
        tag.putLong("origin", origin.asLong());
        tag.putInt("rot", rotation.ordinal());
        tag.putString("style", style);
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource random,
                            BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        var hall = BuildingTypes.get(BuildingTypes.TOWN_HALL);
        if (hall.isEmpty()) return;
        BuildingTemplate tpl = hall.get().template(style);
        TownService.groundwork(level, tpl, origin, rotation, chunkBox);
        for (int i = 0; i < tpl.steps(); i++) {
            BlockPos p = tpl.worldPos(i, origin, rotation);
            if (!chunkBox.isInside(p)) continue;
            BlockState s = weather(tpl.worldState(i, rotation), RandomSource.create(p.asLong() ^ 0x5EEDL));
            level.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    private static BlockState weather(BlockState s, RandomSource r) {
        if (s.is(ModBlocks.TOWN_REGISTRY.get())) return s;
        if (s.is(Blocks.STONE_BRICKS)) {
            float f = r.nextFloat();
            if (f < 0.15F) return Blocks.CRACKED_STONE_BRICKS.defaultBlockState();
            if (f < 0.30F) return Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
        }
        if (s.is(Blocks.GLASS_PANE) && r.nextFloat() < 0.3F)
            return Blocks.AIR.defaultBlockState();
        if (s.is(Blocks.WHITE_WOOL) || s.is(Blocks.BLUE_WOOL)) return Blocks.AIR.defaultBlockState();   // flags gone
        if (s.is(Blocks.RED_CARPET) && r.nextFloat() < 0.5F) return Blocks.AIR.defaultBlockState();
        if (s.is(Blocks.RED_WOOL)) return Blocks.AIR.defaultBlockState();      // the old flag is gone
        if (s.is(Blocks.LANTERN) && r.nextFloat() < 0.5F) return Blocks.AIR.defaultBlockState();
        return s;
    }
}
