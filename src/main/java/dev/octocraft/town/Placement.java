package dev.octocraft.town;

import dev.octocraft.world.Nation;
import dev.octocraft.world.SettlementTier;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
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
    /** most of a site that may be open water for a building that doesn't need water (C12) */
    public static final double MAX_WATER = 0.5;
    /**
     * What the rules need to know about the world. {@code nationLand}: the chunk belongs to the town's nation
     * (national infrastructure may go anywhere there). {@code water}: the column's surface is water.
     */
    public interface Land {
        boolean nationLand(ChunkPos chunk);
        boolean water(int x, int z);
        /** richness of a resource deposit at a column (0 = none) */
        default double deposit(String resource, int x, int z) { return 0; }
        /** the ground's height at a column for the slope rules, or {@link #NO_GROUND} (water, not loaded, unknown) */
        default int ground(int x, int z) { return NO_GROUND; }
    }

    public static final int NO_GROUND = Integer.MIN_VALUE;

    /** town land only (no nation data) */
    public static final Land TOWN_ONLY = new Land() {
        public boolean nationLand(ChunkPos c) { return false; }
        public boolean water(int x, int z) { return false; }
    };

    /** the rules' view of a real level; {@code nationLand} says which chunks are the town's nation's */
    public static Land land(net.minecraft.world.level.Level level, java.util.function.Predicate<ChunkPos> nationLand) {
        return new Land() {
            public boolean nationLand(ChunkPos c) { return nationLand.test(c); }
            public boolean water(int x, int z) {
                int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z) - 1;
                return level.getFluidState(new BlockPos(x, y, z)).is(net.minecraft.tags.FluidTags.WATER);
            }
            public double deposit(String resource, int x, int z) {
                return Deposits.richness(resource, x, z, level.isClientSide);
            }
            public int ground(int x, int z) {
                if (!level.hasChunk(x >> 4, z >> 4) || water(x, z)) return NO_GROUND;
                return Ground.groundY(level, x, z);
            }
        };
    }

    /** with viaducts, cuttings and tunnels only the ends matter: the line between them must not need a steeper grade */
    private static String steepEnds(Land land, int ax, int az, int bx, int bz) {
        int a = land.ground(ax, az), b = land.ground(bx, bz);
        if (a == NO_GROUND || b == NO_GROUND) return null;
        double len = Math.hypot(bx - ax, bz - az);
        int rise = Math.abs(a - b), allowed = (int) (dev.octocraft.OctoConfig.ROAD_MAX_BUMP.get() + dev.octocraft.OctoConfig.ROAD_MAX_GRADE.get() * len);
        return rise <= allowed ? null : "Too steep: its ends are " + rise + " blocks apart in height over " + Math.round(len)
                + " (at most " + allowed + "). Make it longer or end it lower; it can tunnel through the hill";
    }

    /**
     * Refuses a road that climbs a mountain: between any two points of the line from a to b (sampled every
     * {@code step} blocks) the ground may rise {@code roadMaxBump} plus {@code roadMaxGrade} per block apart. Gentler
     * ground is levelled by the road's height profile. Null if fine, else "Too steep: ...".
     */
    public static String steep(Land land, int ax, int az, int bx, int bz, int step) {
        if (dev.octocraft.OctoConfig.ROAD_STRUCTURES.get()) return steepEnds(land, ax, az, bx, bz);
        double len = Math.hypot(bx - ax, bz - az);
        int n = Math.max(1, (int) Math.ceil(len / Math.max(1, step)));
        int[] h = new int[n + 1];
        for (int i = 0; i <= n; i++)
            h[i] = land.ground((int) Math.round(ax + (bx - ax) * (double) i / n), (int) Math.round(az + (bz - az) * (double) i / n));
        double grade = dev.octocraft.OctoConfig.ROAD_MAX_GRADE.get();
        int bump = dev.octocraft.OctoConfig.ROAD_MAX_BUMP.get();
        double worst = 0;
        String why = null;
        for (int i = 0; i < n; i++) {
            if (h[i] == NO_GROUND) continue;
            for (int j = i + 1; j <= n; j++) {
                if (h[j] == NO_GROUND) continue;
                double d = (j - i) * len / n, allowed = bump + grade * d;
                int rise = Math.abs(h[j] - h[i]);
                if (rise - allowed > worst) {
                    worst = rise - allowed;
                    why = "Too steep: the ground rises " + rise + " blocks over " + Math.round(d) + " (at most " + (int) allowed + ")";
                }
            }
        }
        return why;
    }

    /** Refuses a building site whose ground varies by more than {@code buildingMaxRelief} (water columns aside). */
    public static String rough(Land land, BoundingBox box) {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int x = box.minX(); x <= box.maxX(); x++)
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                int g = land.ground(x, z);
                if (g == NO_GROUND) continue;
                lo = Math.min(lo, g);
                hi = Math.max(hi, g);
            }
        int max = dev.octocraft.OctoConfig.BUILDING_MAX_RELIEF.get();
        return hi - lo > max ? "Too rough: the ground under the site varies by " + (hi - lo) + " blocks (at most " + max + ")" : null;
    }

    private static boolean allowed(TownRecord town, Land land, boolean national, ChunkPos c) {
        return town.claims(c) || national && land.nationLand(c);
    }

    /** the culture a town builds as: its nation's culture, or its own style when it has no nation */
    public static String culture(TownRecord town, TownState state, WorldSnapshot world) {
        Nation n = world == null || town.nation() == null ? null : world.nations.get(town.nation());
        return n != null ? n.culture : state.style;
    }

    /** "south_american" -> "South American" */
    public static String cultureName(String id) {
        StringBuilder b = new StringBuilder();
        for (String w : id.split("_")) {
            if (w.isEmpty()) continue;
            if (!b.isEmpty()) b.append(' ');
            b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return b.toString();
    }

    /**
     * The culture and landmark rules (null = allowed): a culture building only for its cultures; a landmark only in the
     * nation's capital, once it is a city, and only one per nation (completed, or being built in the capital).
     * {@code world}: the nations (the server's state or the client's copy); null skips the rules that need it.
     */
    public static String nationRules(TownRecord town, TownState state, Map<ResourceLocation, BuildingTypes.Entry> types,
                                     BuildingTypes.Entry entry, WorldSnapshot world) {
        BuildingType type = entry.type();
        if (!type.allowedFor(culture(town, state, world)))
            return "Only " + String.join(" or ", type.cultures().stream().map(Placement::cultureName).toList())
                    + " towns can build the " + type.name();
        if (world != null) {
            Nation own = town.nation() == null ? null : world.nations.get(town.nation());
            String tech = dev.octocraft.world.tech.TechService.refusal(world, own, "building:" + entry.id().getPath(), type.name());
            if (tech == null && type.deposit().isPresent()) tech = dev.octocraft.world.tech.TechService.refusal(world, own, "resource:" + type.deposit().get(), type.name());
            if (tech != null) return tech;
        }
        if (!type.landmark()) return null;
        Nation n = world == null || town.nation() == null ? null : world.nations.get(town.nation());
        if (n == null) return "Only a nation can raise a landmark";
        if (!town.id().equals(n.capital)) return "A landmark can only be built in the nation's capital";
        if (town.tier().ordinal() < SettlementTier.CITY.ordinal()) return "The capital must be a city before it can raise a landmark";
        if (!n.landmarks.isEmpty()) {
            String has = n.landmarks.keySet().iterator().next();
            BuildingTypes.Entry e = types.get(ResourceLocation.tryParse(has));
            return n.name + " already has its landmark (" + (e == null ? has : e.type().name()) + ")";
        }
        for (PlacedBuilding b : state.buildings) {
            BuildingTypes.Entry e = types.get(b.type);
            if (e != null && e.type().landmark()) return "The " + e.type().name() + " is already being built here: one landmark per nation";
        }
        return null;
    }

    public static String check(TownRecord town, TownState state, Map<ResourceLocation, BuildingTypes.Entry> types,
                               BuildingTypes.Entry entry, int variant, BlockPos origin, Rotation rot, Land land, WorldSnapshot world) {
        BuildingType type = entry.type();
        if (!type.placeable()) return type.name() + " can't be built by hand";
        if (town.tier().ordinal() < type.minTier().ordinal())
            return "Needs the town to be a " + type.minTier().displayName().toLowerCase();
        if (type.unique() && state.buildings.stream().anyMatch(b -> b.type.equals(entry.id())))
            return "Only one " + type.name() + " per town";
        String rules = nationRules(town, state, types, entry, world);
        if (rules != null) return rules;
        return site(town, state, types, entry, variant, origin, rot, land);
    }

    /**
     * The ground rules alone (null = the site is fine): on the town's land (or the nation's, for national buildings),
     * on its deposit, the water share, the ground's relief, and clear of the other buildings and roads. The rules of
     * who may build it ({@link #check}) aside: a native village's own buildings go up by these (world.Tribes).
     */
    public static String site(TownRecord town, TownState state, Map<ResourceLocation, BuildingTypes.Entry> types,
                              BuildingTypes.Entry entry, int variant, BlockPos origin, Rotation rot, Land land) {
        BuildingType type = entry.type();
        BoundingBox box = entry.template(state.style, variant).box(origin, rot);
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++)
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++)
                if (!allowed(town, land, type.national(), new ChunkPos(cx, cz)))
                    return type.national() ? "Outside your nation's territory" : "Outside the town's land";
        if (type.deposit().isPresent()) {
            String res = type.deposit().get();
            if (land.deposit(res, (box.minX() + box.maxX()) / 2, (box.minZ() + box.maxZ()) / 2) <= 0) {
                var set = Deposits.DEFS.client().isEmpty() ? Deposits.DEFS.server().get(res) : Deposits.DEFS.client().get(res);
                return "Must stand on a " + (set == null ? res : set.name().toLowerCase()) + " deposit (world map: Resources)";
            }
        }
        if (type.deposit().isEmpty() && type.production().map(BuildingType.Production::depositBound).orElse(false)) {
            int cx = (box.minX() + box.maxX()) / 2, cz = (box.minZ() + box.maxZ()) / 2;
            var deps = type.production().get().recipeDeposits();
            if (deps.stream().noneMatch(res -> land.deposit(res, cx, cz) > 0))
                return "Must stand on a deposit it can work (world map: Resources)";
        }
        {
            // the same sample both ways: water buildings (port, fishery, dockyard) need their share of open water;
            // everything else may stand on at most MAX_WATER of it (no towns built out over a lake)
            int wet = 0, all = 0;
            for (int x = box.minX(); x <= box.maxX(); x += 2)
                for (int z = box.minZ(); z <= box.maxZ(); z += 2) {
                    all++;
                    if (land.water(x, z)) wet++;
                }
            if (type.needsWater() > 0 && wet < type.needsWater() * all)
                return "Needs open water under " + Math.round(type.needsWater() * 100) + "% of the site (turn it so the front faces the sea)";
            if (type.needsWater() <= 0 && wet > MAX_WATER * all)
                return "Too much water under the site (" + Math.round(100.0 * wet / Math.max(1, all)) + "%, at most "
                        + Math.round(MAX_WATER * 100) + "%): only ports, fisheries and dockyards stand in the water";
        }
        String rough = rough(land, box);
        if (rough != null) return rough;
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
                                   Defs.Road road, int ax, int az, int bx, int bz, int width, Land land) {
        width = road.widthFor(width);
        if (road.width().isEmpty() && (width < PlacedRoad.MIN_WIDTH || width > PlacedRoad.MAX_WIDTH)) return "Width must be 2 to 5";
        if (town.tier().ordinal() < road.minTier().ordinal())
            return road.name() + " needs the town to be a " + road.minTier().displayName().toLowerCase();
        double len = Math.sqrt((double) (bx - ax) * (bx - ax) + (double) (bz - az) * (bz - az));
        if (len < 1) return "Drag to set the road's end";
        if (len > road.maxLength()) return "Too long (max " + road.maxLength() + " blocks per segment)";
        List<PlacedRoad.Column> cols = PlacedRoad.columns(ax, az, bx, bz, width);
        for (PlacedRoad.Column c : cols)
            if (!allowed(town, land, road.national(), new ChunkPos(c.x() >> 4, c.z() >> 4)))
                return road.national() ? "Outside your nation's territory" : "Outside the town's land";
        for (PlacedBuilding b : state.buildings) {
            BuildingTypes.Entry e = types.get(b.type);
            if (e == null) continue;
            BoundingBox ob = b.template(e).box(b.origin, b.rotation);
            for (PlacedRoad.Column c : cols)
                if (c.x() >= ob.minX() && c.x() <= ob.maxX() && c.z() >= ob.minZ() && c.z() <= ob.maxZ())
                    return "Crosses " + e.type().name();
        }
        return steep(land, ax, az, bx, bz, 1);
    }

    private Placement() {}
}
