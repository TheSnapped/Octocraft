package dev.octocraft.town;

import dev.octocraft.world.TownRecord;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.Map;

/**
 * Placement rules for a new building, shared by the client (green/red ghost) and the server (the real
 * check). Returns null when the placement is allowed, else the reason.
 */
public final class Placement {
    public static String check(TownRecord town, TownState state, Map<ResourceLocation, BuildingTypes.Entry> types,
                               BuildingTypes.Entry entry, BlockPos origin, Rotation rot) {
        BuildingType type = entry.type();
        if (!type.placeable()) return type.name() + " can't be built by hand";
        if (town.tier().ordinal() < type.minTier().ordinal())
            return "Needs a " + type.minTier().displayName().toLowerCase() + " (town is a " + town.tier().displayName().toLowerCase() + ")";
        if (type.unique() && state.buildings.stream().anyMatch(b -> b.type.equals(entry.id())))
            return "Only one " + type.name() + " per town";
        BoundingBox box = entry.template().box(origin, rot);
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++)
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++)
                if (!town.claims(new ChunkPos(cx, cz))) return "Outside the town's land";
        for (PlacedBuilding b : state.buildings) {
            BuildingTypes.Entry other = types.get(b.type);
            if (other == null) continue;
            BoundingBox ob = other.template().box(b.origin, b.rotation);
            // Footprints may not overlap (heights don't matter: no building on a roof).
            if (box.minX() <= ob.maxX() && box.maxX() >= ob.minX() && box.minZ() <= ob.maxZ() && box.maxZ() >= ob.minZ())
                return "Overlaps " + other.type().name();
        }
        return null;
    }

    private Placement() {}
}
