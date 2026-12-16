package dev.octocraft.world;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.Defs;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.PlacedRoad;
import dev.octocraft.town.Placement;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Roads and railways drawn on the world map ({@link Route}). The player clicks waypoints; every straight leg is
 * cut into stretches of at most {@link #STRETCH} blocks and each stretch goes to the nation's nearest town able
 * to build that road type. That town's builders lay it (a route's stretches in one town one after another) and
 * its builders fetch the supplies out to the work face, so lines far from any town go slower. Lines may run
 * through the nation's own land and unclaimed land, never through another nation's.
 */
public final class RouteService {
    public static final int STRETCH = 128, MAX_POINTS = 64, MAX_LENGTH = 40_000;

    public enum Op { BUILD, REMOVE }

    public static void handle(ServerPlayer player, Op op, String type, int width, List<Long> points, int id) {
        Component err = switch (op) {
            case BUILD -> build(player, type, width, points);
            case REMOVE -> remove(player, id);
        };
        if (err != null) OctoNetwork.feedback(player, err);
    }

    private record Piece(int ax, int az, int bx, int bz) {}

    /** plans a route; returns a message (an error, or what was planned) */
    public static Component build(ServerPlayer player, String type, int width, List<Long> points) {
        MinecraftServer server = player.server;
        OctoWorldData data = OctoWorldData.get(server);
        WorldSnapshot w = data.state;
        Nation nation = w.nationOf(player.getUUID());
        if (nation == null) return Component.literal("Found or join a nation first.");
        Defs.Road road = Defs.ROADS.server().get(type);
        if (road == null) return Component.literal("Unknown road type " + type);
        String tech = dev.octocraft.world.tech.TechService.refusal(w, nation, "road:" + type, road.name());
        if (tech != null) return Component.literal(tech);
        width = road.widthFor(width);
        if (road.width().isEmpty() && (width < PlacedRoad.MIN_WIDTH || width > PlacedRoad.MAX_WIDTH)) return Component.literal("Width must be 2 to 5");
        if (points.size() < 2) return Component.literal("Click at least two points.");
        if (points.size() > MAX_POINTS) return Component.literal("Too many points (max " + MAX_POINTS + ").");

        List<TownRecord> builders = new ArrayList<>();
        for (TownRecord t : OctoWorld.get(server).towns())
            if (nation.id.equals(t.nation()) && t.dimension() == Level.OVERWORLD && t.tier().ordinal() >= road.minTier().ordinal()) builders.add(t);
        if (builders.isEmpty())
            return Component.literal(road.minTier().ordinal() > 0
                    ? road.name() + " needs a town that is at least a " + road.minTier().displayName().toLowerCase() + " to build it."
                    : "Your nation needs a town to build it.");

        // the legs, cut into stretches of equal length
        List<Piece> pieces = new ArrayList<>();
        long total = 0;
        for (int i = 1; i < points.size(); i++) {
            int ax = Route.x(points.get(i - 1)), az = Route.z(points.get(i - 1)), bx = Route.x(points.get(i)), bz = Route.z(points.get(i));
            double len = Math.sqrt((double) (bx - ax) * (bx - ax) + (double) (bz - az) * (bz - az));
            if (len < 1) continue;
            total += Math.round(len);
            int k = (int) Math.ceil(len / STRETCH);
            for (int j = 0; j < k; j++)
                pieces.add(new Piece((int) Math.round(ax + (bx - ax) * j / (double) k), (int) Math.round(az + (bz - az) * j / (double) k),
                        (int) Math.round(ax + (bx - ax) * (j + 1) / (double) k), (int) Math.round(az + (bz - az) * (j + 1) / (double) k)));
        }
        if (pieces.isEmpty()) return Component.literal("The points are too close together.");
        if (total > MAX_LENGTH) return Component.literal("Too long (" + total + " blocks; max " + MAX_LENGTH + " per line). Draw it in parts.");

        // own or unclaimed land only, around everyone's buildings, and not over mountains
        TownData towns = TownData.get(server);
        var types = BuildingTypes.server();
        Placement.Land terrain = terrain(server.overworld());
        boolean works = dev.octocraft.OctoConfig.ROAD_STRUCTURES.get();
        for (int i = 1; works && i < points.size(); i++) {                // only each leg's ends: hills between are tunnelled
            long a = points.get(i - 1), b = points.get(i);
            String steep = Placement.steep(terrain, Route.x(a), Route.z(a), Route.x(b), Route.z(b), 4);
            if (steep != null) return Component.literal(steep + " (from " + Route.x(a) + ", " + Route.z(a) + " to " + Route.x(b) + ", " + Route.z(b) + ").");
        }
        for (Piece p : pieces) {
            String steep = works ? null : Placement.steep(terrain, p.ax, p.az, p.bx, p.bz, 4);
            if (steep != null) return Component.literal(steep + " near " + (p.ax + p.bx) / 2 + ", " + (p.az + p.bz) / 2 + ".");
            List<PlacedRoad.Column> cols = PlacedRoad.columns(p.ax, p.az, p.bx, p.bz, width);
            Set<Long> chunks = new LinkedHashSet<>();
            for (PlacedRoad.Column c : cols) chunks.add(ChunkPos.asLong(c.x() >> 4, c.z() >> 4));
            for (long c : chunks) {
                UUID owner = w.claims.get(c);
                if (owner != null && !owner.equals(nation.id)) {
                    Nation o = w.nations.get(owner);
                    return Component.literal("It crosses " + (o == null ? "another nation" : o.name) + "'s territory near "
                            + (ChunkPos.getX(c) * 16 + 8) + ", " + (ChunkPos.getZ(c) * 16 + 8) + ".");
                }
            }
            int minX = Math.min(p.ax, p.bx) - width, maxX = Math.max(p.ax, p.bx) + width;
            int minZ = Math.min(p.az, p.bz) - width, maxZ = Math.max(p.az, p.bz) + width;
            for (TownRecord t : OctoWorld.get(server).towns()) {
                if (t.dimension() != Level.OVERWORLD) continue;
                for (PlacedBuilding b : towns.state(t.id()).buildings) {
                    BuildingTypes.Entry e = types.get(b.type);
                    if (e == null) continue;
                    BoundingBox ob = b.template(e).box(b.origin, b.rotation);
                    if (ob.maxX() < minX || ob.minX() > maxX || ob.maxZ() < minZ || ob.minZ() > maxZ) continue;
                    for (PlacedRoad.Column c : cols)
                        if (c.x() >= ob.minX() && c.x() <= ob.maxX() && c.z() >= ob.minZ() && c.z() <= ob.maxZ())
                            return Component.literal("It runs through " + e.type().name() + " in " + t.name() + ".");
                }
            }
        }

        // hand the stretches to the nearest towns
        int id = 1;
        for (Route r : w.routes) id = Math.max(id, r.id() + 1);
        long[] pts = points.stream().mapToLong(Long::longValue).toArray();
        Route route = new Route(id, nation.id, type, width, pts, new ArrayList<>());
        Map<TownRecord, Integer> share = new LinkedHashMap<>();
        for (Piece p : pieces) {
            double mx = (p.ax + p.bx) / 2.0, mz = (p.az + p.bz) / 2.0;
            TownRecord best = null;
            double bestD = Double.MAX_VALUE;
            for (TownRecord t : builders) {
                double d = Math.pow(t.centre().getX() - mx, 2) + Math.pow(t.centre().getZ() - mz, 2);
                if (d < bestD) {
                    bestD = d;
                    best = t;
                }
            }
            TownState st = towns.state(best.id());
            PlacedRoad r = new PlacedRoad(st.nextBuildingId++, type, p.ax, p.az, p.bx, p.bz, width);
            r.route = id;
            r.status = "Queued";
            st.roads.add(r);
            route.stretches().add(new Route.Stretch(best.id(), r.id, p.ax, p.az, p.bx, p.bz, false));
            share.merge(best, 1, Integer::sum);
        }
        for (TownRecord t : share.keySet()) {
            TownState st = towns.state(t.id());
            TownService.recompute(st);
            TownService.sync(server, t, st);
        }
        w.routes.add(route);
        data.setDirty();
        OctoNetwork.syncAll(server);
        StringBuilder by = new StringBuilder();
        share.forEach((t, n) -> by.append(by.length() == 0 ? "" : ", ").append(t.name()).append(" (").append(n).append(")"));
        return Component.literal(road.name() + " planned: " + total + " blocks in " + pieces.size() + " stretches, built by " + by + ".");
    }

    /**
     * the ground along a planned line for the slope rule: the real ground where the chunk is loaded, else the world
     * generator's estimate (nothing is loaded or generated for it); water is left out (it's bridged)
     */
    private static Placement.Land terrain(ServerLevel level) {
        var gen = level.getChunkSource().getGenerator();
        var rs = level.getChunkSource().randomState();
        return new Placement.Land() {
            public boolean nationLand(ChunkPos c) { return false; }
            public boolean water(int x, int z) { return false; }
            public int ground(int x, int z) {
                if (level.hasChunk(x >> 4, z >> 4)) {
                    if (TownService.waterY(level, x, z) != TownService.NO_WATER) return Placement.NO_GROUND;
                    return dev.octocraft.town.Ground.groundY(level, x, z);
                }
                // over the Earth map the generator knows nothing of the real ground: the builders survey it when they get there
                if (dev.octocraft.OctoConfig.ROAD_STRUCTURES.get()) return Placement.NO_GROUND;
                int floor = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, rs);
                int surface = gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, rs);
                return surface > floor ? Placement.NO_GROUND : floor - 1;
            }
        };
    }

    /** cancels a route: unbuilt stretches are dropped (supplies refunded), built road stays where it is */
    public static Component remove(ServerPlayer player, int id) {
        MinecraftServer server = player.server;
        OctoWorldData data = OctoWorldData.get(server);
        Route route = data.state.route(id);
        if (route == null) return Component.literal("No such line.");
        Nation nation = data.state.nationOf(player.getUUID());
        if ((nation == null || !nation.id.equals(route.nation())) && !player.hasPermissions(2)) return Component.literal("That isn't your nation's line.");
        TownData towns = TownData.get(server);
        for (Route.Stretch s : route.stretches()) {
            var t = OctoWorld.get(server).town(s.town);
            if (t.isPresent()) TownService.removeRoad(server, t.get(), towns.state(s.town), s.road);
        }
        data.state.routes.remove(route);
        data.setDirty();
        dev.octocraft.logistics.LogisticsService.invalidate();
        OctoNetwork.syncAll(server);
        return Component.literal("Line removed (built parts stay).");
    }

    /** a stretch was finished: mark it on the map */
    public static void stretchDone(MinecraftServer server, int routeId, int roadId) {
        OctoWorldData data = OctoWorldData.get(server);
        Route route = data.state.route(routeId);
        if (route == null) return;
        for (Route.Stretch s : route.stretches()) if (s.road == roadId) s.done = true;
        data.setDirty();
        OctoNetwork.syncAll(server);
    }

    /** a stretch was removed in its town's build mode: drop it from the route (and the route once empty) */
    public static void forget(MinecraftServer server, int routeId, UUID town, int roadId) {
        OctoWorldData data = OctoWorldData.get(server);
        Route route = data.state.route(routeId);
        if (route == null) return;
        route.stretches().removeIf(s -> s.road == roadId && s.town.equals(town));
        if (route.stretches().isEmpty()) data.state.routes.remove(route);
        data.setDirty();
        OctoNetwork.syncAll(server);
    }

    private RouteService() {}
}
