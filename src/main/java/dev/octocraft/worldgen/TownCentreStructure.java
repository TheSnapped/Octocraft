package dev.octocraft.worldgen;

import com.mojang.serialization.MapCodec;
import dev.octocraft.OctoConfig;
import dev.octocraft.town.BuildingTemplate;
import dev.octocraft.town.BuildingTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

import java.util.Optional;

/**
 * An abandoned town centre: the town hall, a little weathered, on flat dry land. Take it over with a Town
 * Charter on its registry desk. Turned off by config {@code towns.generateTownCentres}.
 * Placement (spacing, biomes) is in data/octocraft/worldgen/.
 */
public class TownCentreStructure extends Structure {
    public static final MapCodec<TownCentreStructure> CODEC = simpleCodec(TownCentreStructure::new);

    public TownCentreStructure(StructureSettings settings) {
        super(settings);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        if (!OctoConfig.GENERATE_TOWN_CENTRES.get()) return Optional.empty();
        var hall = BuildingTypes.get(BuildingTypes.TOWN_HALL);
        if (hall.isEmpty()) return Optional.empty();
        // A random style among those the town hall has a structure for.
        var styles = new java.util.ArrayList<>(hall.get().templates().keySet());
        String style = styles.get(ctx.random().nextInt(styles.size()));
        BuildingTemplate tpl = hall.get().template(style);
        Rotation rot = Rotation.getRandom(ctx.random());
        ChunkPos cp = ctx.chunkPos();
        BlockPos centre = new BlockPos(cp.getMiddleBlockX(), 0, cp.getMiddleBlockZ());
        BlockPos origin0 = tpl.originCentredOn(centre, rot);
        int w = tpl.width(rot), d = tpl.depth(rot);
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        int sea = ctx.chunkGenerator().getSeaLevel();
        // 3x3 grid over the footprint plus a ring 3 blocks outside it: dry, above sea level, fairly flat.
        for (int ix = 0; ix <= 4; ix++)
            for (int iz = 0; iz <= 4; iz++) {
                int x = origin0.getX() - 3 + ix * (w + 5) / 4, z = origin0.getZ() - 3 + iz * (d + 5) / 4;
                int top = ctx.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, ctx.heightAccessor(), ctx.randomState());
                int floor = ctx.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, ctx.heightAccessor(), ctx.randomState());
                if (top != floor || top < sea) return Optional.empty();   // water, or at/below sea level
                min = Math.min(min, top);
                max = Math.max(max, top);
            }
        if (max - min > 4) return Optional.empty();              // too steep
        BlockPos origin = origin0.atY(min);
        return Optional.of(new GenerationStub(origin, b -> b.addPiece(new TownCentrePiece(origin, rot, style, tpl.box(origin, rot)))));
    }

    @Override
    public StructureType<?> type() {
        return ModWorldgen.TOWN_CENTRE.get();
    }
}
