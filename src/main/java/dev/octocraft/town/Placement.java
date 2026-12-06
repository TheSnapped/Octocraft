package dev.octocraft.town;

import dev.octocraft.world.TownRecord;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.List;
import java.util.Map;

/**
 * Placement rules for new buildings and roads, shared by the client (green/red ghost) and the server (the
 * real check). Each check returns null when allowed, else the reason.
 */
public final class Placement {
    public static String check(TownRecord town, TownState state, Map<ResourceLocation, BuildingTypes.Entry> types,
                               BuildingTypes.Entry entry, int variant, BlockPos origin, Rotation rot) {
        BuildingType type = entry.type();
        if (!type.placeable()) return type.name() + " can't be built by hand";
        if (town.tier().ordinal() < type.minTier().ordinal())
            return "Needs the town to be a " + type.minTier().displayName().toLowerCase();
        if (type.unique() && state.buildings.stream().anyMatch(b -> b.type.equals(entry.id())))
            return "Only one " + type.name() + " per town";
        BoundingBox box = entry.template(state.style, variant).box(origin, rot);
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++)
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++)
                if (!town.claims(new ChunkPos(cx, cz))) return "Outside the town's land";
        for (PlacedBuilding b : state.buildings) {
            BuildingTypes.Entry other = types.get(b.type);
            if (other == null) continue;
            BoundingBox ob = b.template(other).box(b.origin, b.rotation);
            // Footprints may not overlap (heights don't matter: no building on a roof).
            if (box.minX() <= ob.maxX() && box.maxX() >= ob.minX() && box.minZ() <= ob.maxZ() && box.maxZ() >= ob.minZ())
                return "Overlaps " + other.type().name();
        }
        for (PlacedRoad r : state.roads)
            for (PlacedRoad.Column c : r.columns())
                if (c.x() >= box.minX() && c.x() <= box.maxX() && c.z() >= box.minZ() && c.z() <= box.maxZ())
                    return "Overlaps a road";
        return null;
    }

    public static String checkRoad(TownRecord town, TownState state, Map<ResourceLocation, BuildingTypes.Entry> types,
                                   Defs.Road road, int ax, int az, int bx, int bz, int width) {
        if (width < PlacedRoad.MIN_WIDTH || width > PlacedRoad.MAX_WIDTH) return "Width must be 2 to 5";
        if (town.tier().ordinal() < road.minTier().ordinal())
            return road.name() + " needs the town to be a " + road.minTier().displayName().toLowerCase();
        double len = Math.sqrt((double) (bx - ax) * (bx - ax) + (double) (bz - az) * (bz - az));
        if (len < 1) return "Drag to set the road's end";
        if (len > PlacedRoad.MAX_LENGTH) return "Too long (max " + PlacedRoad.MAX_LENGTH + " blocks per segment)";
        List<PlacedRoad.Column> cols = PlacedRoad.columns(ax, az, bx, bz, width);
        for (PlacedRoad.Column c : cols)
            if (!town.claims(new ChunkPos(c.x() >> 4, c.z() >> 4))) return "Outside the town's land";
        for (PlacedBuilding b : state.buildings) {
            BuildingTypes.Entry e = types.get(b.type);
            if (e == null) continue;
            BoundingBox ob = b.template(e).box(b.origin, b.rotation);
            for (PlacedRoad.Column c : cols)
                if (c.x() >= ob.minX() && c.x() <= ob.maxX() && c.z() >= ob.minZ() && c.z() <= ob.maxZ())
                    return "Crosses " + e.type().name();
        }
        return null;
    }

    private Placement() {}
}
