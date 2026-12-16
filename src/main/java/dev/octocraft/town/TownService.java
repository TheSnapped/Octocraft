package dev.octocraft.town;

import dev.octocraft.OctoConfig;
import dev.octocraft.Octocraft;
import dev.octocraft.citizen.Citizens;
import dev.octocraft.network.TownNoticePayload;
import dev.octocraft.network.TownStatePayload;
import dev.octocraft.registry.ModBlocks;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.SettlementTier;
import dev.octocraft.world.TownRecord;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Server-side town logic: founding, taking over, construction, roads, levels, production, growth, sync. */
public final class TownService {
    /** setBlock flags for building: send to clients, but no neighbour shape updates (keeps template states exact). */
    private static final int BUILD_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static long ticks;

    // ======== founding and taking over ========

    /** Rotation that turns a south-facing template so its front faces the given direction. */
    public static Rotation rotationFacing(Direction front) {
        return switch (front) {
            case WEST -> Rotation.CLOCKWISE_90;
            case NORTH -> Rotation.CLOCKWISE_180;
            case EAST -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    /** The Town Charter's "found a town here": the nation rules (capital, settler convoys) decide what happens. */
    public static Component foundTown(ServerPlayer player, ServerLevel level, BlockPos ground, Direction front, String name, String style) {
        if (!OctoConfig.CHARTER_FOUNDS_TOWNS.get())
            return Component.literal("New towns are disabled here: take over an abandoned town centre instead.");
        return dev.octocraft.world.SettlementService.found(player, level, ground, front, name, style);
    }

    /** a town that was placed, or why not */
    public record Placed(TownRecord town, Component error) {}

    /** Places a prebuilt town hall in {@code style} centred on {@code ground} and founds a town owned by {@code owner}
     *  (a nation id; a player id for towns without nations). */
    public static Placed placeTown(ServerLevel level, BlockPos ground, Direction front, String name, String style, UUID owner) {
        return placeTown(level, ground, front, name, style, owner, OctoConfig.MIN_CHUNKS_BETWEEN_TOWNS.get());
    }

    /** {@link #placeTown}, at least {@code minChunks} from every other town (a native village checks its own spacing first) */
    public static Placed placeTown(ServerLevel level, BlockPos ground, Direction front, String name, String style, UUID owner, int minChunks) {
        if (!Defs.STYLES.server().containsKey(style)) style = Defs.DEFAULT_STYLE;
        var hall = BuildingTypes.get(BuildingTypes.TOWN_HALL);
        if (hall.isEmpty()) return new Placed(null, Component.literal("Town hall building is missing (data pack error)."));
        OctoWorld world = OctoWorld.get(level.getServer());
        int dist = world.chunksToNearestTown(level.dimension(), ground);
        if (dist < minChunks)
            return new Placed(null, Component.literal("Too close to another town (" + dist + " chunks, need " + minChunks + ")."));
        Rotation rot = rotationFacing(front);
        BuildingTemplate tpl = hall.get().template(style);
        BlockPos origin = tpl.originCentredOn(ground, rot);
        placeInstantly(level, tpl, origin, rot);
        int registry = tpl.find(ModBlocks.TOWN_REGISTRY.get());
        BlockPos centre = registry >= 0 ? tpl.worldPos(registry, origin, rot) : ground;
        TownRecord town = world.createTown(level.getServer(), name, owner, centre, level.dimension());
        registerHall(level.getServer(), town, origin, rot, style);
        Octocraft.LOGGER.info("Town {} ({}) founded at {} for {}", name, style, centre, owner);
        return new Placed(town, null);
    }

    /** Takes over the (unowned) town centre whose registry desk is at {@code registryPos}. */
    public static Component takeOver(ServerPlayer player, ServerLevel level, BlockPos registryPos, String name) {
        OctoWorld world = OctoWorld.get(level.getServer());
        Optional<TownRecord> existing = world.townAt(level.dimension(), registryPos);
        if (existing.isPresent()) {
            TownRecord t = existing.get();
            if (t.nation() != null) return Component.literal(t.name() + " already has an owner.");
            Component bad = dev.octocraft.world.SettlementService.canTakeOver(player, t.centre());
            if (bad != null) return bad;
            world.setNation(level.getServer(), t, dev.octocraft.world.SettlementService.ownerId(player.server, player.getUUID()));
            dev.octocraft.world.SettlementService.tookOver(player, t);
            return null;
        }
        Component bad = dev.octocraft.world.SettlementService.canTakeOver(player, registryPos);
        if (bad != null) return bad;
        int dist = world.chunksToNearestTown(level.dimension(), registryPos);
        if (dist < OctoConfig.MIN_CHUNKS_BETWEEN_TOWNS.get())
            return Component.literal("Too close to another town (" + dist + " chunks).");
        var hall = BuildingTypes.get(BuildingTypes.TOWN_HALL);
        if (hall.isEmpty()) return Component.literal("Town hall building is missing (data pack error).");
        // Find which style's hall this is and how it was rotated: the template that matches the world best.
        BlockState here = level.getBlockState(registryPos);
        String bestStyle = Defs.DEFAULT_STYLE;
        Rotation bestRot = Rotation.NONE;
        BlockPos bestOrigin = registryPos;
        int bestScore = -1;
        for (var e : hall.get().templates().entrySet()) {
            BuildingTemplate tpl = e.getValue();
            int idx = tpl.find(ModBlocks.TOWN_REGISTRY.get());
            if (idx < 0) continue;
            for (Rotation r : Rotation.values()) {
                if (here.hasProperty(HorizontalDirectionalBlock.FACING)
                        && r.rotate(tpl.states[idx].getValue(HorizontalDirectionalBlock.FACING)) != here.getValue(HorizontalDirectionalBlock.FACING))
                    continue;
                BlockPos origin = registryPos.subtract(tpl.rotate(tpl.stepPos(idx), r));
                int score = 0;
                for (int i = 0; i < tpl.steps(); i += 3) {
                    BlockState want = tpl.worldState(i, r);
                    if (!want.isAir() && level.getBlockState(tpl.worldPos(i, origin, r)).is(want.getBlock())) score++;
                }
                if (score > bestScore) {
                    bestScore = score;
                    bestStyle = e.getKey().isEmpty() ? Defs.DEFAULT_STYLE : e.getKey();
                    bestRot = r;
                    bestOrigin = origin;
                }
            }
        }
        TownRecord town = world.createTown(level.getServer(), name,
                dev.octocraft.world.SettlementService.ownerId(player.server, player.getUUID()), registryPos, level.dimension());
        registerHall(level.getServer(), town, bestOrigin, bestRot, bestStyle);
        dev.octocraft.world.SettlementService.tookOver(player, town);
        return null;
    }

    private static void registerHall(MinecraftServer server, TownRecord town, BlockPos origin, Rotation rot, String style) {
        TownState st = TownData.get(server).state(town.id());
        st.style = style;
        PlacedBuilding hall = new PlacedBuilding(st.nextBuildingId++, BuildingTypes.TOWN_HALL, origin, rot, style, 0);
        hall.complete = true;
        hall.status = "Complete";
        hall.pathed = true;                                       // the paths lead to it
        var e = BuildingTypes.get(BuildingTypes.TOWN_HALL).orElseThrow();
        hall.step = hall.template(e).steps();
        hall.placed = hall.template(e).solidCount;
        st.buildings.add(hall);
        st.population = (int) e.type().effect(TownStats.HOUSING);   // the founding families
        recompute(st);
    }

    /** a finished building of {@code e} put up at once round {@code ground} (native villages: world.Tribes) */
    public static PlacedBuilding placeComplete(ServerLevel level, TownRecord town, BuildingTypes.Entry e, BlockPos ground, Rotation rot, String style, int variant) {
        TownState st = TownData.get(level.getServer()).state(town.id());
        PlacedBuilding b = new PlacedBuilding(st.nextBuildingId++, e.id(), BlockPos.ZERO, rot, style, variant);
        BuildingTemplate tpl = b.template(e);
        BlockPos origin = tpl.originCentredOn(ground, rot);
        b = new PlacedBuilding(b.id, e.id(), origin, rot, style, variant);
        placeInstantly(level, tpl, origin, rot);
        b.complete = true;
        b.status = "Complete";
        b.pathed = true;                                          // a native village lays no roads
        b.step = tpl.steps();
        b.placed = tpl.solidCount;
        var bbox = tpl.box(origin, rot);
        double bx = (bbox.minX() + bbox.maxX()) / 2.0, bz = (bbox.minZ() + bbox.maxZ()) / 2.0;
        final PlacedBuilding fb = b;
        e.type().production().ifPresent(p -> Lines.init(fb, p, res -> Deposits.richness(res, bx, bz, false)));
        st.buildings.add(b);
        st.population += (int) e.type().effect(TownStats.HOUSING) / 2;
        recompute(st);
        TownData.get(level.getServer()).setDirty();
        return b;
    }

    /** Places a whole building at once (town centres), filling gaps under the foundation. */
    public static void placeInstantly(LevelAccessor level, BuildingTemplate tpl, BlockPos origin, Rotation rot) {
        groundwork(level, tpl, origin, rot, null, 24);
        clearAbove(level, tpl.box(origin, rot), 12);
        for (int i = 0; i < tpl.steps(); i++)
            level.setBlock(tpl.worldPos(i, origin, rot), dry(tpl.worldState(i, rot)), BUILD_FLAGS);
        fillWater(level, tpl, origin, rot);
    }

    /**
     * A template block without its water: a pond's water as air, a waterlogged stair dry. Water goes in only once
     * the whole building stands ({@link #fillWater}): poured in while its basin was half built (one block a tick,
     * layer by layer) it ran out through the gaps, and the flowing water left behind spread into the country.
     */
    public static BlockState dry(BlockState s) {
        if (s.getFluidState().isEmpty()) return s;
        if (s.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) return Blocks.AIR.defaultBlockState();
        if (s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED))
            return s.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, false);
        return s;
    }

    /** the finished building's water: still source blocks, into the basins its walls now close */
    public static void fillWater(LevelAccessor level, BuildingTemplate tpl, BlockPos origin, Rotation rot) {
        for (int i = 0; i < tpl.steps(); i++) {
            BlockState want = tpl.worldState(i, rot);
            if (want.getFluidState().isEmpty()) continue;
            if (want.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock)
                want = want.getFluidState().getType() instanceof net.minecraft.world.level.material.FlowingFluid ff
                        ? ff.getSource(false).createLegacyBlock() : want;
            level.setBlock(tpl.worldPos(i, origin, rot), want, BUILD_FLAGS);
        }
    }

    /** Clears trees and natural terrain standing over a building's box (a hillside or a tree through the roof). */
    public static void clearAbove(LevelAccessor level, BoundingBox box, int height) {
        for (int x = box.minX(); x <= box.maxX(); x++)
            for (int z = box.minZ(); z <= box.maxZ(); z++)
                for (int y = box.maxY() + 1; y <= box.maxY() + height; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    BlockState st = level.getBlockState(p);
                    if (st.isAir() || st.hasBlockEntity()) continue;
                    if (natural(st)) level.setBlock(p, Blocks.AIR.defaultBlockState(), BUILD_FLAGS);
                }
    }

    /** terrain and plants that may be dug away for a building: never anything built */
    public static boolean natural(BlockState st) {
        return st.is(net.minecraft.tags.BlockTags.LOGS) || st.is(net.minecraft.tags.BlockTags.LEAVES)
                || st.is(net.minecraft.tags.BlockTags.DIRT) || st.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD)
                || st.is(net.minecraft.tags.BlockTags.SAND) || st.is(Blocks.GRAVEL) || st.is(Blocks.SNOW) || st.is(Blocks.SNOW_BLOCK)
                || st.is(Blocks.CLAY) || st.is(net.minecraft.tags.BlockTags.TERRACOTTA) || st.is(Blocks.SANDSTONE)
                || st.is(Blocks.RED_SANDSTONE) || st.is(Blocks.ICE) || st.is(Blocks.PACKED_ICE) || st.is(Blocks.VINE)
                || st.is(Blocks.MOSS_BLOCK) || (st.canBeReplaced() && st.getFluidState().isEmpty());
    }

    /**
     * A new building site's pad, made when it is placed: foundations filled down to the ground (as deep as the
     * roughest site allowed) and trees and natural ground over the building's box cleared away. Inside the box the
     * builders dig out what's in the way as they go.
     */
    public static void prepareSite(LevelAccessor level, BuildingTemplate tpl, BlockPos origin, Rotation rot) {
        int depth = Math.max(8, OctoConfig.BUILDING_MAX_RELIEF.get() + 4);
        groundwork(level, tpl, origin, rot, null, depth);
        clearAbove(level, tpl.box(origin, rot), depth);
    }

    /** Fills air below the footprint with dirt/stone (up to 8 deep) so buildings don't float on slopes. */
    public static void groundwork(LevelAccessor level, BuildingTemplate tpl, BlockPos origin, Rotation rot, BoundingBox limit) {
        groundwork(level, tpl, origin, rot, limit, 8);
    }

    /** the same, to {@code depth} blocks down */
    public static void groundwork(LevelAccessor level, BuildingTemplate tpl, BlockPos origin, Rotation rot, BoundingBox limit, int depth) {
        BoundingBox box = tpl.box(origin, rot);
        for (int i = 0; i < tpl.sizeX * tpl.sizeZ; i++) {            // foundation layer (y = 0) steps
            if (tpl.states[i].isAir()) continue;                     // open foundation (water between piers): leave
            BlockPos top = tpl.worldPos(i, origin, rot);
            int x = top.getX(), z = top.getZ();
            for (int y = box.minY() - 1; y >= box.minY() - depth; y--) {
                BlockPos p = new BlockPos(x, y, z);
                if (limit != null && !limit.isInside(p)) break;
                BlockState s = level.getBlockState(p);
                if (!s.isAir() && !s.canBeReplaced()) break;
                level.setBlock(p, y == box.minY() - 1 ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState(), BUILD_FLAGS);
            }
        }
    }

    private static final String[] NAMES = {"Neuheim", "Brackwater", "Kovalsk", "Saint-Aubin", "Eastmoor", "Valdorf",
            "Grimsby Cross", "Novy Brod", "Hartwell", "Lindenau", "Port Ferris", "Zelenograd", "Ashford", "Marenburg",
            "Crestfield", "Dolny Kamen", "Ravensholm", "Beaumont", "Elmstead", "Oberstein", "Takamura", "Kirishima"};

    public static String randomName(RandomSource random) {
        return NAMES[random.nextInt(NAMES.length)];
    }

    // ======== player actions ========

    public static boolean canManage(ServerPlayer player, TownRecord town) {
        if (player.hasPermissions(2)) return true;
        return dev.octocraft.world.SettlementService.manages(player.server, player.getUUID(), town) && !occupied(player.server, town.id());
    }

    /** held by an enemy: out of its own nation's hands (world.Occupation) */
    public static boolean occupied(MinecraftServer server, UUID town) {
        return dev.octocraft.world.OctoWorldData.get(server).state.occupations.containsKey(town);
    }

    private static Component refused(ServerPlayer player, UUID town) {
        return Component.literal(occupied(player.server, town) ? "The town is under enemy occupation." : "That isn't your town.");
    }

    private record Managed(TownRecord town, TownState state, ServerLevel level) {}

    /** the placement rules' view of the world for a town: its nation's territory and the real terrain */
    private static Placement.Land land(Managed m, MinecraftServer server) {
        var claims = dev.octocraft.world.OctoWorldData.get(server).state.claims;
        UUID nation = m.town.nation();
        return Placement.land(m.level, c -> nation != null && nation.equals(claims.get(c.toLong())));
    }

    private static Managed managed(ServerPlayer player, UUID townId) {
        Optional<TownRecord> town = OctoWorld.get(player.server).town(townId);
        if (town.isEmpty() || !canManage(player, town.get())) return null;
        return new Managed(town.get(), TownData.get(player.server).state(townId), player.server.getLevel(town.get().dimension()));
    }

    /**
     * The server's culture and landmark rules for building {@code e} in a town (null = allowed): those the build menu
     * shows too (Placement.nationRules), plus a landmark already under way in another of the nation's towns (the
     * client only knows the town it plans).
     */
    public static String buildRules(MinecraftServer server, TownRecord town, TownState st, BuildingTypes.Entry e) {
        var w = dev.octocraft.world.OctoWorldData.get(server).state;
        String err = Placement.nationRules(town, st, BuildingTypes.server(), e, w);
        if (err != null || !e.type().landmark()) return err;
        for (TownRecord other : OctoWorld.get(server).towns()) {
            if (other == town || other.nation() == null || !other.nation().equals(town.nation())) continue;
            for (PlacedBuilding b : TownData.get(server).state(other.id()).buildings) {
                var oe = BuildingTypes.get(b.type);
                if (oe.isPresent() && oe.get().type().landmark())
                    return "The " + oe.get().type().name() + " in " + other.name() + " is the nation's landmark: one per nation";
            }
        }
        return null;
    }

    public static Component placeBuilding(ServerPlayer player, UUID townId, ResourceLocation typeId, int variant, BlockPos origin, Rotation rot) {
        Managed m = managed(player, townId);
        if (m == null || m.level == null) return refused(player, townId);
        return place(player.server, m, typeId, variant, origin, rot);
    }

    /** orders a building for a town the same way, by its AI governor (world.StateAi) */
    public static Component placeBuilding(MinecraftServer server, TownRecord town, ResourceLocation typeId, int variant, BlockPos origin, Rotation rot) {
        return place(server, ruled(server, town), typeId, variant, origin, rot);
    }

    private static Managed ruled(MinecraftServer server, TownRecord town) {
        return new Managed(town, TownData.get(server).state(town.id()), server.getLevel(town.dimension()));
    }

    private static Component place(MinecraftServer server, Managed m, ResourceLocation typeId, int variant, BlockPos origin, Rotation rot) {
        var entry = BuildingTypes.get(typeId);
        if (entry.isEmpty()) return Component.literal("Unknown building " + typeId);
        variant = Math.floorMod(variant, entry.get().variantCount(m.state.style));
        String err = buildRules(server, m.town, m.state, entry.get());
        if (err != null) return Component.literal(err);
        err = Placement.check(m.town, m.state, BuildingTypes.server(), entry.get(), variant, origin, rot, land(m, server),
                dev.octocraft.world.OctoWorldData.get(server).state);
        if (err != null) return Component.literal(err);
        err = ruralRange(m.town, entry.get(), origin);
        if (err != null) return Component.literal(err);
        err = onAnother(server, m.town, entry.get().template(m.state.style, variant).box(origin, rot));
        if (err != null) return Component.literal(err);
        prepareSite(m.level, entry.get().template(m.state.style, variant), origin, rot);
        PlacedBuilding b = new PlacedBuilding(m.state.nextBuildingId++, typeId, origin, rot, m.state.style, variant);
        b.status = "Queued";
        var bbox = entry.get().template(m.state.style, variant).box(origin, rot);
        double bx = (bbox.minX() + bbox.maxX()) / 2.0, bz = (bbox.minZ() + bbox.maxZ()) / 2.0;
        var ws = dev.octocraft.world.OctoWorldData.get(server).state;
        var own = m.town.nation() == null ? null : ws.nations.get(m.town.nation());
        entry.get().type().production().ifPresent(p -> Lines.init(b, p, res -> Deposits.richness(res, bx, bz, false),
                r -> dev.octocraft.world.tech.TechService.allowed(ws, own, "recipe:" + r)));
        m.state.buildings.add(b);
        recompute(m.state);
        sync(server, m.town, m.state);
        return null;
    }

    /** a site out in the country may lie by another town: not on its buildings or roads (the client only knows its own town's) */
    private static String onAnother(MinecraftServer server, TownRecord town, BoundingBox box) {
        for (TownRecord t : OctoWorld.get(server).towns()) {
            if (t.id().equals(town.id()) || !t.dimension().equals(town.dimension())) continue;
            TownState st = TownData.get(server).state(t.id());
            for (PlacedBuilding b : st.buildings) {
                if (Math.abs(b.origin.getX() - box.minX()) > 300 || Math.abs(b.origin.getZ() - box.minZ()) > 300) continue;
                var e = BuildingTypes.get(b.type);
                if (e.isEmpty()) continue;
                BoundingBox o = b.template(e.get()).box(b.origin, b.rotation);
                if (box.minX() <= o.maxX() && box.maxX() >= o.minX() && box.minZ() <= o.maxZ() && box.maxZ() >= o.minZ())
                    return "Overlaps the " + e.get().type().name() + " of " + t.name();
            }
            for (PlacedRoad r : st.roads) {
                if (Math.max(r.ax, r.bx) + 8 < box.minX() || Math.min(r.ax, r.bx) - 8 > box.maxX()
                        || Math.max(r.az, r.bz) + 8 < box.minZ() || Math.min(r.az, r.bz) - 8 > box.maxZ()) continue;
                for (PlacedRoad.Column c : r.columns())
                    if (c.x() >= box.minX() && c.x() <= box.maxX() && c.z() >= box.minZ() && c.z() <= box.maxZ())
                        return "Overlaps a road of " + t.name();
            }
        }
        return null;
    }

    /**
     * Farms, mills, works and mines may stand anywhere on the nation's land, worked and hauled for by the town that
     * places them; off the town's own land they must be within ruralBuildRange blocks of its centre (so its workers
     * walk a sane distance). Ports, depots and stations, which aren't worked like that, have no limit.
     */
    public static String ruralRange(TownRecord town, BuildingTypes.Entry e, BlockPos origin) {
        if (!e.type().national() || e.type().production().isEmpty() || town.claims(new net.minecraft.world.level.ChunkPos(origin))) return null;
        int max = dev.octocraft.OctoConfig.RURAL_BUILD_RANGE.get();
        double d = Math.hypot(origin.getX() - town.centre().getX(), origin.getZ() - town.centre().getZ());
        return d > max ? "Too far from " + town.name() + " to work it (" + (int) d + " of at most " + max + " blocks)" : null;
    }

    /** {@link #setSiteLevel}'s level that instead switches the item on or off the depot's allow-list */
    public static final int SITE_TOGGLE_HELD = -1;

    /** Sets the standing level of one item at a remote supply depot (0 - the site's capacity). */
    public static Component setSiteLevel(ServerPlayer player, UUID townId, int buildingId, String item, int level) {
        Managed m = managed(player, townId);
        if (m == null) return refused(player, townId);
        PlacedBuilding b = m.state.building(buildingId).orElse(null);
        if (b == null || !dev.octocraft.logistics.Sites.kind(b)) return Component.literal("Only supply depots and airfields keep stock levels.");
        Integer def = dev.octocraft.logistics.Sites.defaults(b).get(item);
        if (def == null) return Component.literal("This site doesn't stock that.");
        if (level == SITE_TOGGLE_HELD) {                         // hold this item or not (the depot's allow-list)
            var all = dev.octocraft.logistics.Sites.defaults(b).keySet();
            java.util.Set<String> held = new java.util.LinkedHashSet<>();
            for (String k : all) if (dev.octocraft.logistics.Sites.holds(b, k)) held.add(k);
            if (!held.remove(item)) held.add(item);
            if (held.isEmpty()) return Component.literal("A depot has to hold something.");
            b.only.clear();
            if (held.size() < all.size()) b.only.addAll(held);
            sync(player.server, m.town, m.state);
            return null;
        }
        int v = Math.max(0, Math.min(dev.octocraft.logistics.Sites.CAPACITY, level));
        if (v == def) b.levels.remove(item); else b.levels.put(item, v);
        sync(player.server, m.town, m.state);
        return null;
    }

    /** Sets what production line {@code line} of a factory makes ({@code recipe} "" = idle). */
    public static Component setLine(ServerPlayer player, UUID townId, int buildingId, int line, String recipe) {
        Managed m = managed(player, townId);
        if (m == null) return refused(player, townId);
        m.state.tier = m.town.tier();
        PlacedBuilding b = m.state.building(buildingId).orElse(null);
        if (b == null) return Component.literal("No such building.");
        var p = BuildingTypes.get(b.type).flatMap(e -> e.type().production()).orElse(null);
        if (p == null) return Component.literal("That building has no production lines.");
        var nation = m.town.nation() == null ? null : dev.octocraft.world.OctoWorldData.get(player.server).state.nations.get(m.town.nation());
        var want = p.recipe(recipe);
        if (want != null && want.deposit().isPresent()) {
            var e = BuildingTypes.get(b.type).orElseThrow();
            var box = b.template(e).box(b.origin, b.rotation);
            if (Deposits.richness(want.deposit().get(), (box.minX() + box.maxX()) / 2.0, (box.minZ() + box.maxZ()) / 2.0, false) <= 0)
                return Component.literal(want.label() + " needs its own deposit under the building.");
        }
        if (want != null) {
            String tech = dev.octocraft.world.tech.TechService.refusal(dev.octocraft.world.OctoWorldData.get(player.server).state, nation, "recipe:" + recipe, want.label());
            if (tech != null) return Component.literal(tech);
        }
        String err = Lines.set(b, p, line, recipe, m.state.tier, nation == null ? null : nation.culture);
        if (err != null) return Component.literal(err);
        PlacedBuilding.Line set = b.line(line);                     // the owner's own choice from here on
        if (set.auto) {
            set.auto = false;
            set.cap = set.ownCap;
            set.own = set.why = "";
        }
        recompute(m.state);
        sync(player.server, m.town, m.state);
        return null;
    }

    /** Fixes the number of villagers on a job ({@code count} &lt; 0: back to automatic). */
    public static Component setJob(ServerPlayer player, UUID townId, String job, int count) {
        Managed m = managed(player, townId);
        if (m == null) return refused(player, townId);
        if (m.state.jobs.stream().noneMatch(j -> j.key().equals(job))) return Component.literal("No such job.");
        if (count < 0) m.state.assigned.remove(job);
        else m.state.assigned.put(job, Math.min(count, 999));
        recompute(m.state);
        sync(player.server, m.town, m.state);
        return null;
    }

    public static Component placeRoad(ServerPlayer player, UUID townId, String roadType, int ax, int az, int bx, int bz, int width) {
        Managed m = managed(player, townId);
        if (m == null || m.level == null) return refused(player, townId);
        return road(player.server, m, roadType, ax, az, bx, bz, width);
    }

    /** the same, by the town's AI governor */
    public static Component placeRoad(MinecraftServer server, TownRecord town, String roadType, int ax, int az, int bx, int bz, int width) {
        return road(server, ruled(server, town), roadType, ax, az, bx, bz, width);
    }

    private static Component road(MinecraftServer server, Managed m, String roadType, int ax, int az, int bx, int bz, int width) {
        Defs.Road road = Defs.ROADS.server().get(roadType);
        if (road == null) return Component.literal("Unknown road type " + roadType);
        var ws = dev.octocraft.world.OctoWorldData.get(server).state;
        String tech = dev.octocraft.world.tech.TechService.refusal(ws, m.town.nation() == null ? null : ws.nations.get(m.town.nation()), "road:" + roadType, road.name());
        if (tech != null) return Component.literal(tech);
        String err = Placement.checkRoad(m.town, m.state, BuildingTypes.server(), road, ax, az, bx, bz, width, land(m, server));
        if (err != null) return Component.literal(err);
        PlacedRoad r = new PlacedRoad(m.state.nextBuildingId++, roadType, ax, az, bx, bz, road.widthFor(width));
        r.status = "Queued";
        m.state.roads.add(r);
        recompute(m.state);
        sync(server, m.town, m.state);
        return null;
    }

    /** Orders work on the land over a rectangle (see {@link Earthwork}); {@code target}: the level or trench depth. */
    public static Component placeEarthwork(ServerPlayer player, UUID townId, int kind, int ax, int az, int bx, int bz, int target) {
        Managed m = managed(player, townId);
        if (m == null || m.level == null) return refused(player, townId);
        if (kind < 0 || kind >= Earthwork.Kind.values().length) return Component.literal("Unknown kind of work.");
        Earthwork.Kind k = Earthwork.Kind.values()[kind];
        if (Math.abs(bx - ax) >= Earthwork.MAX_SIDE || Math.abs(bz - az) >= Earthwork.MAX_SIDE)
            return Component.literal("Too big: at most " + Earthwork.MAX_SIDE + " by " + Earthwork.MAX_SIDE + " blocks at a time.");
        if (m.state.works.stream().filter(w -> !w.complete).count() >= 8)
            return Component.literal("Eight works are under way already: finish or cancel one first.");
        var land = land(m, player.server);
        for (int x = Math.min(ax, bx) >> 4; x <= Math.max(ax, bx) >> 4; x++)
            for (int z = Math.min(az, bz) >> 4; z <= Math.max(az, bz) >> 4; z++) {
                var c = new net.minecraft.world.level.ChunkPos(x, z);
                if (!m.town.claims(c) && !land.nationLand(c))
                    return Component.literal("The whole area must be on the nation's own land.");
            }
        if (k == Earthwork.Kind.TRENCH) target = Math.max(1, Math.min(Earthwork.MAX_DEPTH, target));
        else if (k.usesHeight()) {
            int g = Ground.groundY(m.level, (ax + bx) / 2, (az + bz) / 2);
            if (Math.abs(target - g) > Earthwork.MAX_DEPTH)
                return Component.literal("At most " + Earthwork.MAX_DEPTH + " blocks above or below the ground there.");
        }
        if (k == Earthwork.Kind.STRIP)
            for (int x = Math.min(ax, bx); x <= Math.max(ax, bx); x++)
                for (int z = Math.min(az, bz); z <= Math.max(az, bz); z++)
                    if (Earthwork.depth(m.level, x, z) > Earthwork.MAX_DEPTH)
                        return Component.literal("The water is too deep there to drain: at most " + Earthwork.MAX_DEPTH + " blocks.");
        Earthwork w = new Earthwork(m.state.nextBuildingId++, k, ax, az, bx, bz, target);
        w.status = "Queued";
        m.state.works.add(w);
        recompute(m.state);
        sync(player.server, m.town, m.state);
        return null;
    }

    /** the land works: each crew's steps, a block at a time; finished works are dropped after a while */
    private static void works(ServerLevel level, TownState st) {
        if (st.works.isEmpty()) return;
        while (st.works.stream().filter(w -> w.complete).count() > 4)        // keep the last few finished ones listed
            st.works.remove(st.works.stream().filter(w -> w.complete).findFirst().get());
        java.util.List<net.minecraft.world.level.levelgen.structure.BoundingBox> built = new java.util.ArrayList<>();
        for (PlacedBuilding b : st.buildings) {
            var e = BuildingTypes.get(b.type);
            if (e.isPresent()) built.add(b.template(e.get()).box(b.origin, b.rotation));
        }
        boolean done = false;
        for (Earthwork w : st.works) {
            if (w.complete) continue;
            int steps = builderSteps(st, w.id, Earthwork.CREW);
            if (steps < 0) {
                w.status = "No labourers assigned";
                continue;
            }
            if (steps > 0 && w.step < w.columns()) {                    // the ground they dig is loaded for them, player or no player
                BlockPos c = w.column(w.step);
                if (!crewThere(level, c.getX() - 8, c.getZ() - 8, c.getX() + 8, c.getZ() + 8)) continue;
            }
            for (int i = 0; i < steps && !w.complete; i++) w.step(level, st, built);
            done |= w.complete;
        }
        if (done) recompute(st);
    }

    /** Cancels a construction site (refunds what was delivered) or demolishes a finished building/road. */
    public static Component removeBuilding(ServerPlayer player, UUID townId, int id) {
        Managed m = managed(player, townId);
        if (m == null) return refused(player, townId);
        TownState st = m.state;
        if (st.work(id).isPresent()) {                     // stop a land work (what's done stays done)
            st.works.remove(st.work(id).get());
            recompute(st);
            sync(player.server, m.town, st);
            return null;
        }
        if (st.road(id).isPresent()) {
            int route = st.road(id).get().route;
            removeRoad(player.server, m.town, st, id);
            if (route != 0) dev.octocraft.world.RouteService.forget(player.server, route, m.town.id(), id);
            return null;
        }
        Optional<PlacedBuilding> ob = st.building(id);
        if (ob.isEmpty()) return Component.literal("No such building.");
        PlacedBuilding b = ob.get();
        if (b.type.equals(BuildingTypes.TOWN_HALL)) return Component.literal("The town hall can't be removed.");
        var entry = BuildingTypes.get(b.type);
        if (m.level != null && entry.isPresent()) {
            BuildingTemplate tpl = b.template(entry.get());
            // Remove the blocks this building put there (anything changed since then stays).
            for (int i = Math.min(b.step, tpl.steps()) - 1; i >= 0; i--) {
                BlockPos p = tpl.worldPos(i, b.origin, b.rotation);
                BlockState want = tpl.worldState(i, b.rotation);
                if (!want.isAir() && m.level.getBlockState(p).is(want.getBlock())) m.level.setBlock(p, Blocks.AIR.defaultBlockState(), BUILD_FLAGS);
            }
        }
        if (m.level != null && b.complete) dev.octocraft.vehicle.Garrisons.demolished(m.level, m.town, st, b);
        if (!b.complete) refund(st, b.paid);
        refund(st, b.onSite);                              // a site's or a repair's supplies not yet used
        st.buildings.remove(b);
        recompute(st);
        sync(player.server, m.town, st);
        return null;
    }

    /** Cancels a road site (refunds what was delivered) or drops a finished road from the town's list. */
    public static void removeRoad(MinecraftServer server, TownRecord town, TownState st, int id) {
        Optional<PlacedRoad> road = st.road(id);
        if (road.isEmpty()) return;
        PlacedRoad r = road.get();
        if (!r.complete) {
            refund(st, r.paid);
            refund(st, r.onSite);
        }
        st.roads.remove(r);   // the road blocks stay: it's just no longer a town road
        RoadSurvey.changed();
        dev.octocraft.logistics.LogisticsService.invalidate();
        recompute(st);
        sync(server, town, st);
    }

    /** Gives delivered supplies back as the supply's icon item (e.g. planks for wood). */
    static void refund(TownState st, Map<String, Integer> paid) {
        paid.forEach((supplyId, units) -> {
            Defs.Supply s = Defs.SUPPLIES.server().get(supplyId);
            if (s != null && units > 0) st.stockpile.merge(TownState.key(s.icon()), units / Math.max(1, s.value(s.icon())), Integer::sum);
        });
    }

    /** Raises the town one level if the requirements are met, paying the level's supplies. */
    public static Component develop(ServerPlayer player, UUID townId) {
        Managed m = managed(player, townId);
        if (m == null) return refused(player, townId);
        Component err = develop(player.server, m);
        if (err == null) notice(player, Component.literal(m.town.name() + " is now a " + m.town.tier().displayName().toLowerCase() + "!"));
        return err;
    }

    /** the same, by the town's AI governor */
    public static Component develop(MinecraftServer server, TownRecord town) { return develop(server, ruled(server, town)); }

    private static Component develop(MinecraftServer server, Managed m) {
        SettlementTier next = m.town.tier().next();
        if (next == null) return Component.literal(m.town.name() + " is already a metropolis.");
        Defs.Level req = Defs.LEVELS.server().get(next.getSerializedName());
        if (req == null) return Component.literal("No requirements defined for " + next.displayName() + ".");
        String missing = missingForLevel(m.state, req, BuildingTypes.server(), Defs.SUPPLIES.server());
        if (missing != null) return Component.literal("Can't develop yet: " + missing);
        for (var c : req.cost().entrySet()) {
            Defs.Supply s = Defs.SUPPLIES.server().get(c.getKey());
            if (s != null) m.state.takeSupply(s, c.getValue());
        }
        OctoWorld.get(server).setTier(server, m.town, next);
        recompute(m.state);
        sync(server, m.town, m.state);
        return null;
    }

    /** First unmet requirement for a level (null = all met). Shared with the client UI. */
    public static String missingForLevel(TownState st, Defs.Level req, Map<ResourceLocation, BuildingTypes.Entry> types, Map<String, Defs.Supply> supplies) {
        if (st.population < req.population()) return "population " + st.population + "/" + req.population();
        for (var b : req.buildings().entrySet()) {
            long have = st.buildings.stream().filter(x -> x.complete && x.type.equals(b.getKey())).count();
            if (have < b.getValue()) {
                var e = types.get(b.getKey());
                return (e == null ? b.getKey().toString() : e.type().name()) + " " + have + "/" + b.getValue();
            }
        }
        for (var c : req.cost().entrySet()) {
            Defs.Supply s = supplies.get(c.getKey());
            int have = s == null ? 0 : st.supply(s);
            if (have < c.getValue()) return (s == null ? c.getKey() : s.name()) + " " + have + "/" + c.getValue();
        }
        return null;
    }

    /** Moves items from the stockpile to the player's inventory. */
    public static Component withdraw(ServerPlayer player, UUID townId, Item item, int count) {
        Managed m = managed(player, townId);
        if (m == null) return refused(player, townId);
        if (count < 0) {                                       // -1 - i: the i-th kept stack, whole as it came in
            int i = -1 - count;
            if (i >= m.state.kept.size() || m.state.kept.get(i).getItem() != item) return Component.literal("It's gone already.");
            ItemStack stack = m.state.kept.remove(i);
            if (!player.getInventory().add(stack)) {
                if (!stack.isEmpty()) m.state.kept.add(i, stack);
                return Component.literal("Your inventory is full.");
            }
            sync(player.server, m.town, m.state);
            return null;
        }
        int got = m.state.take(item, Math.min(count, item.getDefaultMaxStackSize()));
        if (got <= 0) return Component.literal("None in the stockpile.");
        ItemStack stack = new ItemStack(item, got);
        if (!player.getInventory().add(stack)) {
            m.state.stockpile.merge(TownState.key(item), stack.getCount(), Integer::sum);   // didn't fit: put it back
            if (stack.getCount() == got) return Component.literal("Your inventory is full.");
        }
        sync(player.server, m.town, m.state);
        return null;
    }

    /** Throws {@code count} of an item out of the stockpile (C9: rubbish and goods nothing uses). */
    public static Component discard(ServerPlayer player, UUID townId, String key, int count) {
        Managed m = managed(player, townId);
        if (m == null) return refused(player, townId);
        int have = m.state.stockpile.getOrDefault(key, 0);
        if (have <= 0) return Component.literal("None in the stockpile.");
        int n = count <= 0 ? have : Math.min(have, count);
        if (n == have) m.state.stockpile.remove(key);
        else m.state.stockpile.put(key, have - n);
        recompute(m.state);
        sync(player.server, m.town, m.state);
        return null;
    }

    /** Stops or restarts a building's production: paused, its workers go to other jobs (C17). */
    public static Component setPaused(ServerPlayer player, UUID townId, int buildingId, boolean paused) {
        Managed m = managed(player, townId);
        if (m == null) return refused(player, townId);
        PlacedBuilding b = m.state.building(buildingId).orElse(null);
        if (b == null) return Component.literal("No such building.");
        if (BuildingTypes.get(b.type).flatMap(e -> e.type().production()).isEmpty())
            return Component.literal("Only a building that makes something can be paused.");
        b.paused = paused;
        recompute(m.state);
        sync(player.server, m.town, m.state);
        return null;
    }

    /** Sets a production line's "stop at N in stock" (0 = no cap) (C15). */
    public static Component setCap(ServerPlayer player, UUID townId, int buildingId, int line, int cap) {
        Managed m = managed(player, townId);
        if (m == null) return refused(player, townId);
        PlacedBuilding b = m.state.building(buildingId).orElse(null);
        var p = b == null ? null : BuildingTypes.get(b.type).flatMap(e -> e.type().production()).orElse(null);
        if (p == null) return Component.literal("That building has no production lines.");
        if (line < 0 || line >= Math.max(1, p.lineCount())) return Component.literal("No such production line.");
        b.line(line).cap = Math.max(0, Math.min(1_000_000, cap));
        sync(player.server, m.town, m.state);
        return null;
    }

    /** most characters in a building's own name */
    public static final int BUILDING_NAME_MAX = 32;

    /** Gives a building its own name, shown instead of its type (C8); a blank name clears it. */
    public static Component renameBuilding(ServerPlayer player, UUID townId, int buildingId, String raw) {
        Managed m = managed(player, townId);
        if (m == null) return refused(player, townId);
        PlacedBuilding b = m.state.building(buildingId).orElse(null);
        if (b == null) return Component.literal("No such building.");
        String name = raw == null ? "" : raw.strip().replaceAll("\\s+", " ");
        if (name.length() > BUILDING_NAME_MAX) return Component.literal("A name is at most " + BUILDING_NAME_MAX + " letters.");
        if (!name.isEmpty() && !name.matches("[\\p{L}\\p{N} '\\-.,&()#]+")) return Component.literal("Letters, numbers and simple punctuation only.");
        b.name = name;
        recompute(m.state);
        sync(player.server, m.town, m.state);
        return null;
    }

    /** Sets the construction priority of a site, road or earthwork (C19): 1 high, 0 normal, -1 low. */
    public static Component setPriority(ServerPlayer player, UUID townId, int id, int priority) {
        Managed m = managed(player, townId);
        if (m == null) return refused(player, townId);
        int p = Math.max(Labour.LOW, Math.min(Labour.HIGH, priority));
        boolean found = false;
        for (PlacedBuilding b : m.state.buildings) if (b.id == id) { b.priority = p; found = true; }
        for (PlacedRoad r : m.state.roads) if (r.id == id) { r.priority = p; found = true; }
        for (Earthwork w : m.state.works) if (w.id == id) { w.priority = p; found = true; }
        if (!found) return Component.literal("No such site.");
        recompute(m.state);
        sync(player.server, m.town, m.state);
        return null;
    }

    /** Puts an item on (or takes it off) the town's never-spend list for generic supplies (C21). */
    public static Component setNeverSpend(ServerPlayer player, UUID townId, String key, boolean never) {
        Managed m = managed(player, townId);
        if (m == null) return refused(player, townId);
        ResourceLocation id = ResourceLocation.tryParse(key == null ? "" : key);
        if (id == null || !net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id)) return Component.literal("Unknown item.");
        if (never) {
            if (m.state.neverSpend.size() >= 64) return Component.literal("The never-spend list is full (64 items).");
            m.state.neverSpend.add(id.toString());
        } else m.state.neverSpend.remove(id.toString());
        recompute(m.state);
        sync(player.server, m.town, m.state);
        return null;
    }

    /** Keeps a food or a luxury from the people, or lets them use it again. */
    public static Component setKept(ServerPlayer player, UUID townId, String key, boolean keep) {
        Managed m = managed(player, townId);
        if (m == null) return refused(player, townId);
        ResourceLocation id = ResourceLocation.tryParse(key == null ? "" : key);
        if (id == null || !net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id)) return Component.literal("Unknown item.");
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id);
        if (keep) {
            Defs.Supply food = Defs.SUPPLIES.server().get(Food.SUPPLY), lux = Defs.SUPPLIES.server().get(Luxuries.SUPPLY);
            if ((food == null || food.value(item) <= 0) && (lux == null || lux.value(item) <= 0)) return Component.literal("The people don't use that.");
            m.state.keptFromPeople.add(id.toString());
        } else {
            m.state.keptFromPeople.remove(id.toString());
            m.state.neverSpend.remove(id.toString());              // (that list keeps it from them too)
        }
        recompute(m.state);
        sync(player.server, m.town, m.state);
        return null;
    }

    /** The stock ledger: what is always left of a good ({@code limit} false), or the stock at which no more is made (true); 0 = none. */
    public static Component setStock(ServerPlayer player, UUID townId, String key, boolean limit, int value) {
        Managed m = managed(player, townId);
        if (m == null) return refused(player, townId);
        ResourceLocation id = ResourceLocation.tryParse(key == null ? "" : key);
        if (id == null || !net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id)) return Component.literal("Unknown item.");
        var map = limit ? m.state.limit : m.state.reserve;
        if (value <= 0) map.remove(id.toString());
        else if (map.size() >= 512 && !map.containsKey(id.toString())) return Component.literal("The ledger is full.");
        else map.put(id.toString(), Math.min(1_000_000, value));
        recompute(m.state);
        sync(player.server, m.town, m.state);
        return null;
    }

    /** The town's automation on or off ({@code buildingId} 0), or one building left out of it ({@link Automation}). */
    public static Component setAutomate(ServerPlayer player, UUID townId, int buildingId, boolean on) {
        Managed m = managed(player, townId);
        if (m == null) return refused(player, townId);
        if (buildingId != 0) {
            PlacedBuilding b = m.state.building(buildingId).orElse(null);
            if (b == null) return Component.literal("No such building.");
            b.noAuto = !on;
            m.state.tier = m.town.tier();
            if (!on) Automation.release(m.state, b);
        } else {
            m.state.automate = on;
            m.state.tier = m.town.tier();
            if (on) {
                var w = dev.octocraft.world.OctoWorldData.get(player.server).state;
                var n = m.town.nation() == null ? null : w.nations.get(m.town.nation());
                Automation.run(m.state, r -> dev.octocraft.world.tech.TechService.allowed(w, n, "recipe:" + r));
            } else Automation.stop(m.state);
        }
        recompute(m.state);
        sync(player.server, m.town, m.state);
        return null;
    }

    /** Turns the town's automatic pathways on or off (C35). */
    public static Component setAutoPaths(ServerPlayer player, UUID townId, boolean on) {
        Managed m = managed(player, townId);
        if (m == null) return refused(player, townId);
        m.state.autoPaths = on;
        sync(player.server, m.town, m.state);
        return null;
    }

    /**
     * Once after loading: stockpile keys that aren't items (a repair's leftover supply ids such as "wood", before
     * 0.3; items of a mod no longer installed) are turned back into the supply's item where they can be, else dropped.
     */
    public static void cleanStockpile(TownState st) {
        st.cleaned = true;
        Map<String, Integer> back = new java.util.HashMap<>(), rekey = new java.util.HashMap<>();
        for (var it = st.stockpile.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            String key = e.getKey();
            ResourceLocation id = ResourceLocation.tryParse(key);
            boolean item = id != null && net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id)
                    && net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id) != net.minecraft.world.item.Items.AIR;
            Defs.Supply s = key.indexOf(':') < 0 ? Defs.SUPPLIES.server().get(key) : null;   // "stone": the supply, not minecraft:stone
            if (item && s == null && key.equals(id.toString())) continue;
            it.remove();
            if (e.getValue() <= 0) continue;
            if (s != null) back.merge(key, e.getValue(), Integer::sum);
            else if (item) rekey.merge(id.toString(), e.getValue(), Integer::sum);           // "oak_log" -> "minecraft:oak_log"
            else Octocraft.LOGGER.info("Town {}: dropped {} x '{}' from the stockpile (not an item)", st.town, e.getValue(), key);
        }
        rekey.forEach((k, n) -> st.stockpile.merge(k, n, Integer::sum));
        refund(st, back);
    }

    /** Puts items into the stockpile of the town that owns {@code pos}; returns how many fit. */
    public static int deposit(Level level, BlockPos pos, ItemStack stack, boolean simulate) {
        if (!(level instanceof ServerLevel sl) || stack.isEmpty()) return 0;
        var site = dev.octocraft.logistics.Sites.near(sl.getServer(), pos, 32);      // a crate at a remote depot: its own store
        boolean plain = TownState.plain(stack);
        if (site != null) {
            if (!plain) return 0;                              // a depot keeps plain stores only (a worn tool would come back new)
            int fit = Math.min(stack.getCount(), dev.octocraft.logistics.Sites.CAPACITY - dev.octocraft.logistics.Sites.total(site.b()));
            if (!simulate && fit > 0) dev.octocraft.logistics.Sites.add(site.b(), TownState.key(stack.getItem()), fit);
            return fit;
        }
        Optional<TownRecord> town = OctoWorld.get(sl.getServer()).townAt(level.dimension(), pos);
        if (town.isEmpty()) return 0;
        TownState st = TownData.get(sl.getServer()).state(town.get().id());
        int fit = Math.min(stack.getCount(), st.freeSpace());
        if (!simulate && fit > 0) {
            if (plain) st.add(stack.getItem(), fit);
            else st.keep(stack.copyWithCount(fit));            // worn, enchanted, named: kept whole
        }
        return fit;
    }

    // ======== ticking ========

    public static void tick(MinecraftServer server) {
        ticks++;
        OctoWorld world = OctoWorld.get(server);
        TownData data = TownData.get(server);
        boolean buildTick = ticks % OctoConfig.TICKS_PER_BLOCK.get() == 0;
        boolean second = ticks % 20 == 0;
        if (second) dev.octocraft.world.Landmarks.validate(server);     // landmarks still standing, still the nation's
        for (TownRecord town : world.towns()) {
            ServerLevel level = server.getLevel(town.dimension());
            if (level == null) continue;
            TownState st = data.state(town.id());
            if (!st.cleaned) cleanStockpile(st);
            if (second || ticks == 1) lawsOf(server, town, st);
            if (buildTick) construct(level, st);
            if (second) inspect(level, st);
            if (second) {
                st.tier = town.tier();
                st.clock++;
                st.day = server.overworld().getDayTime() / 24000L;
                int reach = (town.tier().claimRadius + 1) * 16;
                TownPaths.tick(level, town, st);                    // C35: pathways to newly finished buildings
                if (st.automate && (st.clock + (town.id().hashCode() & 0xFF)) % Automation.EVERY == 0) {
                    var w = dev.octocraft.world.OctoWorldData.get(server).state;
                    var n = town.nation() == null ? null : w.nations.get(town.nation());
                    Automation.run(st, r -> dev.octocraft.world.tech.TechService.allowed(w, n, "recipe:" + r));
                }
                recompute(st);
                produce(st, town.centre());
                Labour.gather(st, town.centre(), reach);
                Food.eat(st);
                Luxuries.use(st);
                Hauling.supplySites(st, town.centre());
                grow(st);
                sync(server, town, st, st.clock % TownState.LEDGER_SYNC == 0);
            }
            if (ticks % 100 == 0) Citizens.manage(level, town, st);
            // survey the land now and then (sooner for towns never surveyed)
            if (ticks % 6000 == 0 || st.richness.isEmpty() && ticks % 200 == 0) Labour.survey(level, town, st);
        }
    }

    /** copies the owning nation's (and its faction's) law modifiers into the town state */
    public static void lawsOf(MinecraftServer server, TownRecord town, TownState st) {
        java.util.Arrays.fill(st.law, 0);
        java.util.Arrays.fill(st.needBonus, 0);
        st.expectScale = 1;
        st.gloom = 0;
        st.now = server.overworld().getGameTime();
        st.landmark.clear();
        st.shopLevel = st.mineLevel = 1;
        st.tractors = st.tall = false;
        if (town.nation() == null) return;
        var w = dev.octocraft.world.OctoWorldData.get(server).state;
        var n = w.nations.get(town.nation());
        if (n == null) return;
        for (var m : dev.octocraft.world.law.Mod.values()) st.law[m.ordinal()] = dev.octocraft.world.law.LawService.modifier(w, n, m);
        st.unpaid = n.unpaid;
        st.shopLevel = Levels.allowed("works", k -> w.techOn && dev.octocraft.world.tech.TechService.allowed(w, n, k));
        st.mineLevel = Levels.allowed("mine", k -> w.techOn && dev.octocraft.world.tech.TechService.allowed(w, n, k));
        st.tractors = dev.octocraft.world.tech.TechService.allowed(w, n, "machine:tractor");
        st.tall = dev.octocraft.world.tech.TechService.allowed(w, n, "machine:steel_frame");
        st.gloom = dev.octocraft.world.Occupation.gloom(w, town.id());
        dev.octocraft.world.Landmarks.townBonus(w, n, st);              // order, leisure, luxuries... from the landmarks
    }

    /**
     * Construction: each site advances by its builders (Labour.BUILDERS_PER_SITE builders = one block per build
     * tick). Sites with nobody assigned wait. Returns the steps due now, or -1 with no builders.
     */
    private static int builderSteps(TownState st, int siteId, int fullCrew) {
        int n = st.workers(Labour.build(siteId));
        if (n <= 0) return -1;
        double acc = st.buildAcc.getOrDefault(siteId, 0.0) + n / (double) fullCrew * Food.workFactor(st)
                * Math.max(0.2, 1 + st.law(dev.octocraft.world.law.Mod.CONSTRUCTION))
                * (st.overtime > st.now ? 1 + dev.octocraft.world.Market.OVERTIME_SPEED : 1)
                * (Hauling.fetching(st, siteId) ? 0.5 : 1);           // half the crew is out fetching supplies
        int steps = (int) acc;
        st.buildAcc.put(siteId, acc - steps);
        return steps;
    }

    /** a townsperson was killed in the street: the town has one person fewer */
    public static void citizenKilled(MinecraftServer server, UUID town) {
        var rec = OctoWorld.get(server).town(town);
        if (rec.isEmpty()) return;
        TownState st = TownData.get(server).state(town);
        if (st.population <= 0) return;
        st.population--;
        recompute(st);
        sync(server, rec.get(), st);
    }

    // ======== damage and repair ========

    /** seconds between the slow sweep's looks at one building of a town (explosions get a look at once) */
    public static int SWEEP_SECONDS = 20;

    /** a template block counts as knocked out when air, water or fire stands where it was */
    private static boolean gone(BlockState have) {
        return have.isAir() || !have.getFluidState().isEmpty() || have.is(BlockTags.FIRE);
    }

    /**
     * Template blocks the damage check leaves alone: water and anything holding it (a park's pond read as
     * "knocked out" every sweep, so parks and paddies sat in endless repair), plants and crops that are picked,
     * trampled or pop off, ice that melts and snow that blows away. Only the building's fabric counts.
     */
    public static boolean fragile(BlockState want) {
        return want.isAir() || !want.getFluidState().isEmpty() || want.canBeReplaced()
                || want.is(BlockTags.CROPS) || want.is(BlockTags.FLOWERS) || want.is(BlockTags.SAPLINGS)
                || want.is(BlockTags.LEAVES) || want.is(BlockTags.ICE) || want.is(BlockTags.SNOW)
                || want.is(BlockTags.CANDLES) || want.is(BlockTags.WOOL_CARPETS)
                || want.is(Blocks.FARMLAND) || want.is(Blocks.DIRT_PATH) || want.is(Blocks.SUGAR_CANE)
                || want.is(Blocks.CACTUS) || want.is(Blocks.SWEET_BERRY_BUSH) || want.is(Blocks.COCOA)
                || want.is(Blocks.BAMBOO) || want.is(Blocks.COBWEB) || want.is(Blocks.VINE)
                || want.is(Blocks.FIRE) || want.is(Blocks.CAMPFIRE) || want.getBlock() instanceof net.minecraft.world.level.block.ConcretePowderBlock
                || want.getBlock() instanceof net.minecraft.world.level.block.FallingBlock;
    }

    /** a building's template block knocked out: its fabric gone to air, fire or water */
    private static boolean knockedOut(BlockState want, BlockState have) {
        return !fragile(want) && gone(have);
    }

    /** the whole building's area is loaded (a read in an unloaded chunk would load it, or see nothing) */
    private static boolean areaLoaded(ServerLevel level, PlacedBuilding b, BuildingTemplate tpl) {
        var box = tpl.box(b.origin, b.rotation);
        return level.hasChunksAt(box.minX(), box.minZ(), box.maxX(), box.maxZ());
    }

    /** the building's blocks knocked out now (0 if its area isn't loaded) */
    public static int missing(ServerLevel level, PlacedBuilding b, BuildingTypes.Entry entry) {
        BuildingTemplate tpl = b.template(entry);
        if (!areaLoaded(level, b, tpl)) return 0;
        int n = 0;
        for (int i = 0; i < tpl.steps(); i++) {
            BlockState want = tpl.worldState(i, b.rotation);
            if (knockedOut(want, level.getBlockState(tpl.worldPos(i, b.origin, b.rotation)))) n++;
        }
        return n;
    }

    /** an explosion: the finished buildings within reach are looked over at the next second */
    public static void exploded(MinecraftServer server, ServerLevel level, net.minecraft.world.phys.Vec3 at, double reach) {
        TownData data = TownData.get(server);
        for (TownRecord town : OctoWorld.get(server).towns()) {
            if (server.getLevel(town.dimension()) != level) continue;
            if (town.centre().distSqr(BlockPos.containing(at)) > 400.0 * 400.0) continue;
            for (PlacedBuilding b : data.state(town.id()).buildings)
                if (b.complete && b.origin.distToCenterSqr(at) < (reach + 32) * (reach + 32)) b.checkDamage = true;
        }
    }

    /** once a second: buildings an explosion went off by, and one building of the slow sweep, are looked over */
    private static void inspect(ServerLevel level, TownState st) {
        if (st.buildings.isEmpty()) return;
        long sweep = ticks / 20 / SWEEP_SECONDS;
        PlacedBuilding swept = (ticks / 20) % SWEEP_SECONDS == 0 ? st.buildings.get((int) (sweep % st.buildings.size())) : null;
        for (PlacedBuilding b : st.buildings) {
            if (!b.complete || !(b.checkDamage || b == swept)) continue;
            b.checkDamage = false;
            var entry = BuildingTypes.get(b.type);
            if (entry.isEmpty() || !areaLoaded(level, b, b.template(entry.get()))) continue;
            int gone = missing(level, b, entry.get());
            if (gone > 0 && b.damage == 0) {                  // fresh damage: a repair is opened
                b.damage = gone;
                b.repairStep = 0;
                b.repaired = 0;
                b.repairPaid.clear();
                repairNote(b, "Damaged: " + gone + " blocks knocked out");
            } else if (b.damage > 0 && gone == 0) {           // nothing knocked out after all (or put back by hand)
                repaired(st, b);
            } else if (b.damage > 0) {
                b.damage = Math.max(b.damage, b.repaired + gone);   // hit again while being repaired
            }
        }
    }

    /** the repair's state: shown in front of a factory's own status (see produce), as the status of anything else */
    private static void repairNote(PlacedBuilding b, String note) {
        b.repairNote = note;
        boolean makes = BuildingTypes.get(b.type).map(e -> e.type().production().isPresent()).orElse(false);
        if (!makes) b.status = note;
    }

    /** a builder's step on a damaged building: the next knocked-out block put back, paid for from the site */
    public static void repairStep(ServerLevel level, TownState st, PlacedBuilding b, BuildingTypes.Entry entry) {
        BuildingTemplate tpl = b.template(entry);
        while (b.repairStep < tpl.steps()) {
            BlockPos p = tpl.worldPos(b.repairStep, b.origin, b.rotation);
            BlockState want = tpl.worldState(b.repairStep, b.rotation);
            if (!knockedOut(want, level.getBlockState(p))) {
                b.repairStep++;
                continue;
            }
            if (OctoConfig.REQUIRE_MATERIALS.get()) {
                String missing = pay(b.onSite, b.repairPaid, b.repairCost(entry.type().cost(), tpl.solidCount),
                        Math.min(b.repaired + 1, b.damage), b.damage);
                if (missing != null) {
                    repairNote(b, "Repair waiting for " + missing + waitingWhy(st, b.id));
                    b.waitedWith = onHand(b.onSite);
                    return;
                }
            }
            level.setBlock(p, want, BUILD_FLAGS);
            b.repairStep++;
            b.repaired++;
            repairNote(b, "Repairing (" + b.repaired + " of " + b.damage + " blocks)");
            return;
        }
        int still = missing(level, b, entry);                   // the end of the plan: anything knocked out since?
        if (still > 0) {
            b.damage = b.repaired + still;
            b.repairStep = 0;
            return;
        }
        repaired(st, b);
    }

    /** a builder's step on a building that goes up a level: its machines are brought in and set up, and it works on meanwhile */
    static void raiseStep(TownState st, PlacedBuilding b, BuildingType type) {
        if (OctoConfig.REQUIRE_MATERIALS.get()) {
            String missing = pay(b.onSite, b.levelPaid, Levels.cost(type, b.levelTo), b.levelStep + 1, Levels.STEPS);
            if (missing != null) {
                b.repairNote = "Level " + Levels.name(b.levelTo) + " waiting for " + missing + waitingWhy(st, b.id);
                return;
            }
        }
        b.levelStep++;
        b.repairNote = "Being raised to level " + Levels.name(b.levelTo) + " (" + b.levelStep * 100 / Levels.STEPS + "%)";
        if (b.levelStep < Levels.STEPS) return;
        b.level = b.levelTo;
        endRaise(st, b);
        recompute(st);
    }

    private static void endRaise(TownState st, PlacedBuilding b) {
        refund(st, b.onSite);
        b.onSite.clear();
        b.levelPaid.clear();
        b.levelTo = b.levelStep = 0;
        b.repairNote = null;
    }

    /** why this building can't go up a level now; null: it can. {@code w}, {@code n}: the owner's world and nation */
    public static String levelRefusal(dev.octocraft.world.WorldSnapshot w, dev.octocraft.world.Nation n, PlacedBuilding b) {
        String type = b.type.getPath();
        if (!Levels.has(type)) return "This building has no levels.";
        if (!b.complete) return "It must be finished first.";
        if (b.levelTo > b.level) return "It is being raised already.";
        if (b.level >= Levels.MAX) return "It is at the highest level.";
        if (w != null && !w.techOn) return "Levels rest while the tech tree is off.";
        return dev.octocraft.world.tech.TechService.refusal(w, n, Levels.key(type, b.level + 1), "Level " + Levels.name(b.level + 1));
    }

    /** Orders a building raised to its next level, or calls it off (the supplies not fitted yet go back). */
    public static Component setLevel(ServerPlayer player, UUID townId, int buildingId, boolean raise) {
        Managed m = managed(player, townId);
        if (m == null) return refused(player, townId);
        PlacedBuilding b = m.state.building(buildingId).orElse(null);
        if (b == null) return Component.literal("No such building.");
        if (raise) {
            var w = dev.octocraft.world.OctoWorldData.get(player.server).state;
            String no = levelRefusal(w, m.town.nation() == null ? null : w.nations.get(m.town.nation()), b);
            if (no != null) return Component.literal(no);
            raise(b);
        } else if (b.levelTo > 0) endRaise(m.state, b);
        recompute(m.state);
        sync(player.server, m.town, m.state);
        return null;
    }

    public static void raise(PlacedBuilding b) {
        b.levelTo = b.level + 1;
        b.levelStep = 0;
        b.levelPaid.clear();
    }

    /** the repair is over: what's left on site goes back to the stockpile */
    private static void repaired(TownState st, PlacedBuilding b) {
        refund(st, b.onSite);                                 // what's left over goes back, as items (not supply ids)
        b.onSite.clear();
        b.repairPaid.clear();
        b.damage = 0;
        b.repaired = 0;
        b.repairStep = 0;
        b.repairNote = null;
        b.status = "Complete";
    }

    /** keeps a work site far from any player loaded for 20 seconds after the last work on it */
    private static final net.minecraft.server.level.TicketType<net.minecraft.world.level.ChunkPos> WORK = net.minecraft.server.level.TicketType.create("octocraft_work",
            java.util.Comparator.comparingLong(net.minecraft.world.level.ChunkPos::toLong), 400);

    /** Has a site out in the country loaded, without holding the server up for it: false until all of it (block coordinates) is there. */
    private static boolean crewThere(ServerLevel level, int x0, int z0, int x1, int z1) {
        boolean there = true;
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++)
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                var c = new net.minecraft.world.level.ChunkPos(cx, cz);
                level.getChunkSource().addRegionTicket(WORK, c, 0, c);
                if (level.getChunkSource().getChunkNow(cx, cz) == null) there = false;
            }
        return there;
    }

    private static int onHand(java.util.Map<String, Integer> onSite) { return onSite.values().stream().mapToInt(Integer::intValue).sum(); }

    /**
     * The builders work whether a player is near or not: their site is loaded for them. One waiting for supplies is left
     * alone until something new is delivered to it, so stalled sites don't keep land loaded for nothing.
     */
    private static boolean siteReady(ServerLevel level, PlacedBuilding b, BuildingTypes.Entry entry) {
        BuildingTemplate tpl = b.template(entry);
        if (b.waitedWith >= 0 && onHand(b.onSite) == b.waitedWith && !areaLoaded(level, b, tpl)) return false;
        b.waitedWith = -1;
        var box = tpl.box(b.origin, b.rotation);
        return crewThere(level, box.minX(), box.minZ(), box.maxX(), box.maxZ());
    }

    private static void construct(ServerLevel level, TownState st) {
        for (PlacedBuilding b : st.buildings) {
            if (b.damaged()) {
                int steps = builderSteps(st, b.id, Labour.BUILDERS_PER_SITE);
                if (steps < 0) {
                    repairNote(b, "Damaged: " + (b.damage - b.repaired) + " blocks knocked out, no builders assigned");
                    continue;
                }
                var entry = BuildingTypes.get(b.type);
                if (steps == 0 || entry.isEmpty() || !siteReady(level, b, entry.get())) continue;
                for (int i = 0; i < steps && b.damaged(); i++) repairStep(level, st, b, entry.get());
                continue;
            }
            if (b.raising()) {
                int steps = builderSteps(st, b.id, Labour.BUILDERS_PER_SITE);
                var entry = BuildingTypes.get(b.type);
                if (steps < 0) b.repairNote = "To be raised to level " + Levels.name(b.levelTo) + ": no builders assigned";
                else for (int i = 0; i < steps && b.raising() && entry.isPresent(); i++) raiseStep(st, b, entry.get().type());
                continue;
            }
            if (b.complete) continue;
            int steps = builderSteps(st, b.id, Labour.BUILDERS_PER_SITE);
            if (steps < 0) {
                b.status = "No builders assigned";
                continue;
            }
            if (steps == 0) continue;
            var entry = BuildingTypes.get(b.type);
            if (entry.isEmpty()) continue;
            if (!siteReady(level, b, entry.get())) {
                if (b.waitedWith < 0) b.status = "The crew is on its way";
                continue;
            }
            for (int i = 0; i < steps && !b.complete; i++) buildStep(level, st, b, entry.get());
        }
        works(level, st);
        for (PlacedRoad r : st.roads) {
            if (r.complete) continue;
            if (st.queuedBehind(r)) {
                r.status = "Queued (the stretch before it comes first)";
                continue;
            }
            int steps = builderSteps(st, r.id, Labour.BUILDERS_PER_ROAD);
            if (steps < 0) {
                r.status = "No builders assigned";
                continue;
            }
            if (Labour.railway(r)) steps *= Labour.TRACK_PACE;
            for (int i = 0; i < steps && !r.complete; i++) roadStep(level, st, r);
        }
    }

    /** Clears air steps and places the next solid block, paying for it first. */
    public static void buildStep(ServerLevel level, TownState st, PlacedBuilding b, BuildingTypes.Entry entry) {
        BuildingTemplate tpl = b.template(entry);
        while (b.step < tpl.steps()) {
            BlockPos p = tpl.worldPos(b.step, b.origin, b.rotation);
            BlockState want = tpl.worldState(b.step, b.rotation);
            if (want.isAir()) {
                BlockState have = level.getBlockState(p);
                // clear terrain and any stray flowing water (a lake's own still water stays)
                if (!have.isAir() && (have.getFluidState().isEmpty() || !have.getFluidState().isSource()))
                    level.setBlock(p, want, BUILD_FLAGS);
                b.step++;
                continue;
            }
            if (OctoConfig.REQUIRE_MATERIALS.get()) {
                String missing = pay(b.onSite, b.paid, entry.type().cost(), b.placed + 1, tpl.solidCount);
                if (missing != null) {
                    b.status = "Waiting for " + missing + waitingWhy(st, b.id);
                    b.waitedWith = onHand(b.onSite);
                    return;
                }
            }
            level.setBlock(p, dry(want), BUILD_FLAGS);
            b.step++;
            b.placed++;
            b.status = "Building";
            break;
        }
        if (b.step >= tpl.steps()) {
            fillWater(level, tpl, b.origin, b.rotation);
            b.complete = true;
            b.status = "Complete";
            if (entry.type().landmark()) dev.octocraft.world.Landmarks.completed(level.getServer(), st, b);
        }
    }

    /** Debug: places every remaining block of a site at once, without using supplies. */
    public static void finishSite(ServerLevel level, PlacedBuilding b, BuildingTypes.Entry entry) {
        BuildingTemplate tpl = b.template(entry);
        for (; b.step < tpl.steps(); b.step++) {
            BlockPos p = tpl.worldPos(b.step, b.origin, b.rotation);
            BlockState want = tpl.worldState(b.step, b.rotation);
            if (want.isAir() && (level.getBlockState(p).isAir() || !level.getFluidState(p).isEmpty())) continue;
            level.setBlock(p, dry(want), BUILD_FLAGS);
            if (!want.isAir()) b.placed++;
        }
        fillWater(level, tpl, b.origin, b.rotation);
        b.complete = true;
        b.status = "Complete";
        if (entry.type().landmark()) dev.octocraft.world.Landmarks.completed(level.getServer(), null, b);
    }

    /** Debug: lays a whole road at once, without using supplies. */
    public static void finishRoad(ServerLevel level, PlacedRoad r) {
        Defs.Road road = Defs.ROADS.server().get(r.type);
        if (road == null) return;
        List<PlacedRoad.Column> cols = r.columns();
        for (PlacedRoad.Column c : cols) level.getChunk(c.x() >> 4, c.z() >> 4);
        if (r.profile == null) RoadSurvey.survey(level, road, r);
        for (; r.step < cols.size(); r.step++) layRoadColumn(level, road, r, cols.get(r.step));
        roadDone(level, r);
    }

    private static void roadDone(ServerLevel level, PlacedRoad r) {
        RoadSurvey.changed();
        dev.octocraft.logistics.LogisticsService.invalidate();
        r.complete = true;
        r.status = "Complete";
        if (r.route != 0) dev.octocraft.world.RouteService.stretchDone(level.getServer(), r.route, r.id);
    }

    /** Lays the next road column at the road's height line, filling below and clearing above. */
    public static void roadStep(ServerLevel level, TownState st, PlacedRoad r) {
        Defs.Road road = Defs.ROADS.server().get(r.type);
        List<PlacedRoad.Column> cols = r.columns();
        if (road == null) {
            r.status = "Unknown road type";
            return;
        }
        if (r.step >= cols.size()) {
            roadDone(level, r);
            return;
        }
        PlacedRoad.Column c = cols.get(r.step);
        if (r.waitedWith >= 0 && onHand(r.onSite) == r.waitedWith && !level.isLoaded(new BlockPos(c.x(), 0, c.z()))) return;   // nothing new came
        r.waitedWith = -1;
        if (!crewThere(level, c.x() - 8, c.z() - 8, c.x() + 8, c.z() + 8)) {   // load the work face, player or no player
            r.status = "The crew is on its way";
            return;
        }
        // the height line and the bridges and tunnels on it first, so the builders fetch their supplies with the rest
        // (roads begun in older versions are surveyed when work resumes)
        if (!r.surveyed || r.profile == null) RoadSurvey.survey(level, road, r);
        if (OctoConfig.REQUIRE_MATERIALS.get()) {
            String missing = pay(r.onSite, r.paid, road.cost(r), r.step + 1, cols.size());
            if (missing != null) {
                r.status = "Waiting for " + missing + waitingWhy(st, r.id);
                r.waitedWith = onHand(r.onSite);
                return;
            }
        }
        layRoadColumn(level, road, r, c);
        r.step++;
        r.status = "Building";
        if (r.step >= cols.size()) roadDone(level, r);
    }

    public static final int NO_WATER = Integer.MIN_VALUE;

    /** the y of the water surface if the column is open water (river, lake, sea), else {@link #NO_WATER} */
    public static int waterY(Level level, int x, int z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
        return level.getFluidState(new BlockPos(x, y, z)).is(FluidTags.WATER) ? y : NO_WATER;
    }

    /**
     * a block a road may be laid in place of: open air, water, natural ground and plants. Anything built (a
     * player's blocks, a building, a road already there where two cross) stays as it is.
     */
    private static boolean roadMayReplace(BlockState s) {
        if (s.isAir()) return true;
        if (s.hasBlockEntity()) return false;
        return !s.getFluidState().isEmpty() && s.canBeReplaced() || natural(s);
    }

    /** what a road cuts through underground: natural ground, ore and whatever water or lava is in the way */
    private static boolean diggable(BlockState s) {
        if (s.isAir()) return true;
        if (s.hasBlockEntity()) return false;
        return natural(s) || !s.getFluidState().isEmpty() && s.canBeReplaced() || s.is(net.neoforged.neoforge.common.Tags.Blocks.ORES)
                || s.is(Blocks.CALCITE) || s.is(Blocks.DRIPSTONE_BLOCK) || s.is(Blocks.POINTED_DRIPSTONE) || s.is(Blocks.SMOOTH_BASALT)
                || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.OBSIDIAN) || s.is(Blocks.AMETHYST_BLOCK);
    }

    /** would run or fall into a tunnel: lined off */
    private static boolean loose(BlockState s) {
        return !s.getFluidState().isEmpty() || s.getBlock() instanceof net.minecraft.world.level.block.FallingBlock;
    }

    /** a tunnel's slice at a road column: lined roof, walls where the rock is loose, a lantern now and then, then dug out */
    private static void bore(ServerLevel level, PlacedRoad r, PlacedRoad.Column c, int y, int high) {
        BlockState brick = Blocks.STONE_BRICKS.defaultBlockState();
        BlockPos roof = new BlockPos(c.x(), y + high + 1, c.z()), bed = new BlockPos(c.x(), y - 1, c.z());
        BlockState over = level.getBlockState(roof);
        boolean roofed = !over.isAir() && diggable(over) && !over.is(BlockTags.LEAVES) && !over.is(BlockTags.LOGS)
                && (!over.canBeReplaced() || !over.getFluidState().isEmpty());
        if (roofed) level.setBlock(roof, brick, Block.UPDATE_ALL);
        BlockState under = level.getBlockState(bed);
        if (under.isAir() || under.canBeReplaced() || loose(under)) level.setBlock(bed, brick, Block.UPDATE_ALL);
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            int wx = c.x() + d.getStepX(), wz = c.z() + d.getStepZ();
            if (r.has(wx, wz)) continue;
            for (int h = 0; h <= high; h++) {
                BlockPos w = new BlockPos(wx, y + h, wz);
                BlockState s = level.getBlockState(w);
                if (loose(s) && diggable(s)) level.setBlock(w, brick, Block.UPDATE_ALL);
            }
        }
        for (int h = high; h >= 1; h--) {
            BlockPos p = new BlockPos(c.x(), y + h, c.z());
            BlockState s = level.getBlockState(p);
            if (!s.isAir() && diggable(s)) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        int i = r.sampleOf(c.x(), c.z());
        int[] mid = r.sample(i);
        if (i % 12 == 6 && mid[0] == c.x() && mid[1] == c.z() && level.getBlockState(roof).isSolidRender(level, roof) && level.isEmptyBlock(roof.below()))
            level.setBlock(roof.below(), Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true), Block.UPDATE_ALL);
    }

    private static void layRoadColumn(ServerLevel level, Defs.Road road, PlacedRoad r, PlacedRoad.Column c) {
        int water = waterY(level, c.x(), c.z()), kind = r.kindAt(c.x(), c.z());
        boolean tunnel = kind == RoadSurvey.TUNNEL;
        boolean wet = water != NO_WATER && !tunnel;                   // a tunnel runs under whatever lies on the hill
        boolean bridge = wet || kind == RoadSurvey.VIADUCT;
        int sample = r.sampleOf(c.x(), c.z());
        int y = r.profile != null ? r.profile[Math.min(r.profile.length - 1, sample)]
                : wet ? water + 1 : Ground.groundY(level, c.x(), c.z());
        if (wet) y = Math.max(y, water + 1);
        BlockState here = level.getBlockState(new BlockPos(c.x(), y, c.z()));
        if (!roadMayReplace(here) && !diggable(here)) return;         // something built stands here
        boolean rail = road.track().isPresent();
        if (tunnel) bore(level, r, c, y, RoadSurvey.clear(rail));
        else if (!bridge) {                                     // an embankment where the line runs above the ground
            for (int fy = y - 1; fy > Math.max(level.getMinBuildHeight(), y - 12); fy--) {
                BlockPos p = new BlockPos(c.x(), fy, c.z());
                BlockState s = level.getBlockState(p);
                if (!s.isAir() && !s.canBeReplaced() || s.hasBlockEntity()) break;
                level.setBlock(p, Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
        if (bridge) {
            // a deck above the water or the valley, piers down to the bed along the centre line every 8 blocks,
            // railings on the outer lanes of wide roads and on both sides of the track
            level.setBlock(new BlockPos(c.x(), y, c.z()), road.deck().defaultBlockState(), Block.UPDATE_ALL);
            if (r.onTrack(c.x(), c.z()) && (sample & 7) == 4) {
                for (int py = y - 1; py > Math.max(level.getMinBuildHeight(), y - 128); py--) {
                    BlockPos p = new BlockPos(c.x(), py, c.z());
                    BlockState s = level.getBlockState(p);
                    boolean tree = s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS);
                    if (!s.isAir() && s.getFluidState().isEmpty() && !s.canBeReplaced() && !tree) break;
                    level.setBlock(p, road.pier().defaultBlockState(), Block.UPDATE_ALL);
                }
            }
        } else {
            level.setBlock(new BlockPos(c.x(), y, c.z()), road.blockFor(c.edge(), r.width).defaultBlockState(), Block.UPDATE_ALL);
        }
        // clear the way: natural ground, plants, trunks and leaves for four blocks up (five over a railway), then on up
        // while it's still solid ground or a trunk (a cutting through a rise); nothing built is touched
        int clear = RoadSurvey.clear(rail);
        for (int dy = 1; dy <= 24 && !tunnel; dy++) {
            BlockPos above = new BlockPos(c.x(), y + dy, c.z());
            BlockState s = level.getBlockState(above);
            if (s.isAir() || !diggable(s) || !s.getFluidState().isEmpty()) {
                if (dy > clear) break;
                continue;
            }
            if (dy > clear && (s.is(BlockTags.LEAVES) || s.canBeReplaced())) break;   // the open air (or a tree's crown) above
            level.setBlock(above, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        if (rail && r.onTrack(c.x(), c.z())) {
            Block track = road.track().get();
            if (track instanceof dev.octocraft.rail.TrackBedBlock) {
                // real-scale track: the centre block knows its piece of the true line and draws sleepers and rails
                BlockPos p = new BlockPos(c.x(), y, c.z());
                level.setBlock(p, track.defaultBlockState(), Block.UPDATE_ALL);
                double[] span = r.trackSpan(c.x(), c.z());
                if (span != null && level.getBlockEntity(p) instanceof dev.octocraft.rail.TrackBedBlockEntity be) be.set(span);
            } else {                                                // a plain block rail on top (older data packs)
                level.setBlock(new BlockPos(c.x(), y + 1, c.z()), track.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
        else if (bridge && c.edge() && sample > 0 && sample < r.samples() - 1 && r.width >= (rail || kind == RoadSurvey.VIADUCT ? 3 : 4))
            level.setBlock(new BlockPos(c.x(), y + 1, c.z()), road.railing().defaultBlockState(), Block.UPDATE_ALL);
    }

    /** why a site waits: its builders are out fetching, or the stockpile has none */
    private static String waitingWhy(TownState st, int siteId) {
        return Hauling.fetching(st, siteId) ? " (builders fetching it from the stockpile)" : " (none in the stockpile)";
    }

    /**
     * Uses the share of a site's supply cost due for its {@code k}-th of {@code total} steps, from what the builders
     * fetched to the site ({@code onSite}). Returns the missing supply's name, or null when paid.
     */
    private static String pay(Map<String, Integer> onSite, Map<String, Integer> paid, Map<String, Integer> cost, int k, int total) {
        Map<String, Integer> required = new java.util.HashMap<>();
        cost.forEach((key, v) -> required.put(key, (int) Math.ceil(v * (double) k / Math.max(1, total))));
        return payRequired(onSite, paid, required);
    }

    /** Uses supplies from the site until {@code paid} reaches {@code need}; returns the missing supply's name, or null. */
    private static String payRequired(Map<String, Integer> onSite, Map<String, Integer> paid, Map<String, Integer> need) {
        String missing = null;
        for (var c : need.entrySet()) {
            Defs.Supply s = Defs.SUPPLIES.server().get(c.getKey());
            if (s == null) continue;                              // unknown supply: free (logged at load)
            int required = c.getValue();
            int have = paid.getOrDefault(c.getKey(), 0);
            if (have < required) {
                int there = onSite.getOrDefault(c.getKey(), 0);
                int use = Math.min(required - have, there);
                if (use > 0) {
                    paid.merge(c.getKey(), use, Integer::sum);
                    if (use == there) onSite.remove(c.getKey());
                    else onSite.put(c.getKey(), there - use);
                }
                if (have + use < required && missing == null) missing = s.name();
            }
        }
        return missing;
    }

    /** Recomputes the derived stats and assigns workers to production lines. */
    public static void recompute(TownState st) {
        TownStats s = new TownStats();
        s.population = st.population;
        s.enslaved = st.enslaved;
        double bonus = 0;
        double[] served = new double[TownStats.NEEDS.size()];
        int productionJobs = 0, otherJobs = 0;
        for (PlacedBuilding b : st.buildings) {
            if (!b.complete) {
                s.sites++;
                continue;
            }
            var e = BuildingTypes.get(b.type);
            if (e.isEmpty()) continue;
            BuildingType t = e.get().type();
            s.housing += (int) (t.effect(TownStats.HOUSING) * (st.tall && !b.type.getPath().equals("timber_cottages") ? 1.4 : 1));   // steel frames and lifts
            if (!dev.octocraft.logistics.Sites.remote(st.town, b)) s.storage += (int) t.effect(TownStats.STORAGE);   // a depot out in the country stores for itself
            s.barracks += (int) t.effect(TownStats.SOLDIERS);
            otherJobs += (int) t.effect(TownStats.JOBS);
            for (int i = 0; i < served.length; i++)                     // people its service covers for a need
                if (t.serves(b.type.getPath(), TownStats.NEEDS.get(i).types())) served[i] += t.effect(TownStats.SERVES);
            bonus += t.effect(TownStats.HAPPINESS);
            if (t.production().isPresent()) productionJobs += Lines.capacity(b, t.production().get(), st.tier);
        }
        for (PlacedRoad r : st.roads) if (!r.complete) s.sites++;
        // Who works where: the player's fixed jobs first, everyone else spread over the rest (see Labour).
        st.jobs = Labour.jobs(st);
        Labour.allocate(st, st.jobs);
        for (PlacedBuilding b : st.buildings) b.staffed = b.complete ? st.workers(Labour.work(b.id)) : 0;
        // homes: everyone lives in a house with room, in building order (the founders in the town hall)
        int toHouse = st.population;
        for (PlacedBuilding b : st.buildings) {
            int room = 0;
            if (b.complete) room = BuildingTypes.get(b.type).map(e -> (int) e.type().effect(TownStats.HOUSING)).orElse(0);
            b.residents = Math.min(room, toHouse);
            toHouse -= b.residents;
        }
        s.jobs = 0;
        for (Labour.Job j : st.jobs) if (!Labour.EXPLORE.equals(j.key())) s.jobs += j.capacity();
        s.employed = 0;
        for (int n : st.workers.values()) s.employed += n;
        s.bondedWorking = st.bondedWorking;
        s.stored = st.total();
        // happiness: the named needs (TownStats.NEEDS), then work, room, laws and the buildings' own effects
        double laws = 100 * st.law(dev.octocraft.world.law.Mod.HAPPINESS);           // laws: services, taxes, government
        if (st.festival > st.now) laws += dev.octocraft.world.Market.FESTIVAL_JOY;
        laws -= st.gloom;                                                            // under enemy occupation
        if (st.unpaid) laws -= 10;                                                   // the state can't pay its bills
        s.laws = (int) Math.round(laws);
        s.buildings = (int) Math.round(bonus);
        s.variety = Food.variety(st);
        double[] cover = new double[TownStats.NEEDS.size()];
        for (int i = 0; i < cover.length; i++) {
            cover[i] = switch (TownStats.NEEDS.get(i).key()) {
                case "food" -> 1 - st.hunger;
                case "variety" -> (s.variety - 1) / (double) (TownStats.VARIETY_FULL - 1);
                case "luxuries" -> st.luxury;
                default -> st.population <= 0 ? 1 : served[i] / st.population;
            };
            cover[i] += st.needBonus[i];                                // the nation's landmarks (world/Landmarks)
        }
        s.happiness(cover, laws + bonus, st.expectScale);
        Defs.Supply food = Defs.SUPPLIES.server().get(Food.SUPPLY);
        s.food = food == null ? 0 : st.peopleSupply(food);
        s.foodPerMinute = (int) Math.ceil(Food.perMinute(st));
        s.hunger = (int) Math.round(st.hunger * 100);
        st.stats = s;
    }

    /** seconds a farm's tractor runs on a can of petrol, and a sack of fertiliser lasts its fields */
    private static final int TRACTOR_SECONDS = 180, DRESSED_SECONDS = 120;

    /** one of the item used up by a building, if the town has any */
    private static int spend(TownState st, net.minecraft.world.item.Item item) {
        int got = st.take(item, 1);
        if (got > 0) st.consumed(TownState.key(item), got);
        return got;
    }

    private static final net.minecraft.world.item.Item COAL = net.minecraft.world.item.Items.COAL;

    /** One second of production for every staffed production line. */
    private static void produce(TownState st, BlockPos centre) {
        // power: plants without a production line (hydro) always supply; fuelled plants only while running
        int power = 0;
        for (PlacedBuilding b : st.buildings) {
            if (!b.complete) continue;
            var e = BuildingTypes.get(b.type);
            if (e.isEmpty()) continue;
            int mw = (int) e.get().type().effect("power");
            if (mw <= 0) continue;
            boolean fuelled = e.get().type().production().map(p -> p.inputs().isEmpty() || b.running && b.staffed > 0).orElse(true);
            if (fuelled) power += mw;
        }
        int free = power;
        for (PlacedBuilding b : st.buildings) {
            if (!b.complete) continue;
            var e = BuildingTypes.get(b.type);
            if (e.isEmpty() || e.get().type().production().isEmpty()) continue;
            BuildingType.Production p = e.get().type().production().get();
            List<Lines.Active> act = Lines.active(b, p, st.tier);
            int hands = Levels.hands(b, p);
            for (Lines.Active a : act) a.line().held = enough(st, a) != null;
            Lines.staff(st, b, act, hands);
            if (b.paused) {
                b.status = "Paused by the owner";
                b.running = false;
                for (PlacedBuilding.Line l : b.lines) {
                    l.status = "Paused";
                    l.running = false;
                }
                continue;
            }
            if (p.selectable() && act.isEmpty()) {
                b.status = "Idle: click the building and choose what its lines make";
                b.running = false;
                continue;
            }
            if (b.staffed <= 0) {
                b.status = "No workers";
                b.running = false;
                for (Lines.Active a : act) a.line().status = "No workers";
                continue;
            }
            double rich = 1;
            if (e.get().type().deposit().isPresent()) {
                var box = b.template(e.get()).box(b.origin, b.rotation);
                rich = Deposits.richness(e.get().type().deposit().get(), (box.minX() + box.maxX()) / 2.0,
                        (box.minZ() + box.maxZ()) / 2.0, false) * dev.octocraft.OctoConfig.DEPOSIT_OUTPUT.get();
                if (rich <= 0) {
                    b.status = "Not on a deposit";
                    continue;
                }
            }
            if (p.noRecipe()) {
                b.status = "Staffed " + b.staffed + "/" + p.workers() + ", awaiting production orders (no recipe yet)";
                continue;
            }
            // knocked-out blocks cost output in proportion: a plant with a fifth of it gone runs at four fifths
            double intact = b.damage <= 0 ? 1
                    : Math.max(0, 1 - (b.damage - b.repaired) / (double) Math.max(1, b.template(e.get()).solidCount));
            int producing = 0;
            String problem = null;
            int level = Math.min(b.level, st.levelCap(b.type.getPath())), draw = level >= 3 ? Levels.POWER * act.size() : 0;
            if (draw > free) { level = 2; draw = 0; }
            if (level == 2 && b.coal <= 0) {                          // the engine is stoked: a lump a line each minute
                int got = st.take(COAL, act.size());
                if (got > 0) st.consumed(TownState.key(COAL), got);
                else level = 1;
                b.coal += (double) Levels.COAL_SECONDS * got / act.size();
            }
            b.working = level;
            double field = 1;                                         // a farm: petrol in the tractor, fertiliser on the fields
            boolean farm = b.type.getPath().equals("farm") || b.type.getPath().equals("plantation");
            if (farm && st.tractors) {
                if (b.coal <= 0) b.coal += TRACTOR_SECONDS * spend(st, dev.octocraft.registry.ModItems.PETROL.get());
                if (b.coal > 0) field += 0.25;
            }
            if (farm) {
                if (b.dressed <= 0) b.dressed += DRESSED_SECONDS * spend(st, dev.octocraft.registry.ModItems.FERTILISER.get());
                if (b.dressed > 0) field += 0.3;
            }
            for (Lines.Active a : act) {
                double lineRich = rich;
                if (a.recipe().deposit().isPresent()) {             // this product works its own deposit
                    var box = b.template(e.get()).box(b.origin, b.rotation);
                    lineRich = Deposits.richness(a.recipe().deposit().get(), (box.minX() + box.maxX()) / 2.0,
                            (box.minZ() + box.maxZ()) / 2.0, false) * dev.octocraft.OctoConfig.DEPOSIT_OUTPUT.get();
                    if (lineRich <= 0) {
                        a.line().status = a.recipe().label() + ": not on a deposit for it";
                        a.line().running = false;
                        if (problem == null) problem = a.line().status;
                        continue;
                    }
                }
                String why = runLine(st, b, hands, p, a, lineRich * Levels.output(level) * field, lineRich, intact, free - draw, centre);
                if (why == null) {
                    producing++;
                    free -= a.recipe().power();
                } else if (problem == null) problem = why;
            }
            if (producing > 0) {
                free -= draw;
                if (level == 2 || farm && b.coal > 0) b.coal--;
                if (b.dressed > 0) b.dressed--;
            }
            b.running = act.stream().anyMatch(a -> a.line().running);
            if (act.size() == 1) b.status = act.getFirst().line().status;
            else b.status = producing + " of " + act.size() + " lines producing" + (problem == null ? "" : "; " + problem);
        }
        for (PlacedBuilding b : st.buildings)                  // a repair under way stays in sight over the factory's own status
            if ((b.damaged() || b.raising()) && b.repairNote != null && !b.status.startsWith(b.repairNote)) b.status = b.repairNote + "; " + b.status;
        st.stats.power = power;
        st.stats.powerUsed = power - free;
    }

    /**
     * One second of one production line. Returns null while the line works (it then uses its power), else the
     * reason it is stopped (also its status). The line's workers take its inputs from the stockpile and put its
     * outputs there themselves: each cycle costs the walk to the nearest store and back on top of the work
     * ({@link Hauling#carrySeconds}). The productionRate config scales every line; a line with a cap stands while the
     * stockpile holds that many of its product.
     */
    private static String runLine(TownState st, PlacedBuilding b, int hands, BuildingType.Production p, Lines.Active a, double pace, double rich, double intact,
                                  int freePower, BlockPos centre) {
        PlacedBuilding.Line l = a.line();
        BuildingType.Recipe r = a.recipe();
        String name = p.selectable() ? r.label() + ": " : "";
        String enough = enough(st, a);
        if (enough != null) {
            l.status = name + enough;
            l.running = false;
            return l.status;
        }
        if (l.staffed <= 0) {
            l.status = name + "no workers";
            l.running = false;
            return l.status;
        }
        if (r.power() > 0 && freePower < r.power()) {
            l.status = name + "not enough power (needs " + r.power() + ", " + Math.max(0, freePower) + " free): build a power station";
            return l.status;
        }
        double share = l.staffed / (double) hands;
        double eff = p.selectable() ? l.efficiency : 1;
        if (l.cycle < 1.0) {
            double speed = pace * intact * Food.workFactor(st) * share * eff * lawOutput(st, b, p)
                    * OctoConfig.PRODUCTION_RATE.get();
            int items = r.inputs().values().stream().mapToInt(Integer::intValue).sum()
                    + r.outputs().values().stream().mapToInt(Integer::intValue).sum();
            double seconds = r.cycleSeconds() / Math.max(1e-6, speed)
                    + Hauling.carrySeconds(st, b, centre, items, l.staffed) / Math.max(0.1, Food.workFactor(st));
            l.cycle = Math.min(1.0, l.cycle + 1 / seconds);
            if (p.selectable()) Lines.retool(l, share, st.law(dev.octocraft.world.law.Mod.CONVERSION));
        }
        if (l.cycle < 1.0) {
            String how = "Producing";
            if (l.staffed < hands) how += " (" + l.staffed + "/" + hands + " workers)";
            if (eff < 1) how += String.format(" - retooling %d%%", (int) Math.round(eff * 100));
            if (rich != 1) how += String.format(" - deposit %.1fx", rich);
            if (intact < 1) how += String.format(" - damaged, %d%% output", (int) Math.round(intact * 100));
            l.status = how;
            return null;
        }
        // the cycle's work is done: its inputs from the stockpile, its outputs into it
        for (var in : r.inputs().entrySet())
            if (st.spare(in.getKey()) < in.getValue()) {
                l.status = name + "missing " + in.getKey().label() + (st.count(in.getKey()) < in.getValue() ? " (none in the stockpile)" : " (kept back by the stock ledger)");
                l.running = false;
                return l.status;
            }
        int inCount = r.inputs().values().stream().mapToInt(Integer::intValue).sum();
        int outCount = r.outputs().values().stream().mapToInt(Integer::intValue).sum();
        if (outCount > 0 && st.freeSpace() + inCount < outCount) {
            l.status = name + "stockpile full: build a depot or warehouse";
            l.running = false;
            return l.status;
        }
        for (var in : r.inputs().entrySet()) takeLogged(st, in.getKey(), in.getValue());
        for (var out : r.outputs().entrySet()) {
            ItemStack icon = out.getKey().icon();
            if (icon.isEmpty()) continue;
            int n = out.getValue();
            st.stockpile.merge(TownState.key(icon.getItem()), n, Integer::sum);   // room was checked above
            st.produced(TownState.key(icon.getItem()), n);
        }
        l.cycle = 0;
        l.running = true;
        l.status = "Producing";
        return null;
    }

    /** takes {@code n} items matching {@code req} from the stockpile (most plentiful kind first), writing them in the ledger */
    private static void takeLogged(TownState st, ItemReq req, int n) {
        while (n > 0) {
            String best = null;
            int bn = 0;
            for (var e : st.stockpile.entrySet())
                if (st.spare(e.getKey()) > bn && req.matches(TownState.item(e.getKey()))) {
                    best = e.getKey();
                    bn = st.spare(e.getKey());
                }
            if (best == null) return;
            int t = st.take(TownState.item(best), Math.min(n, bn));
            if (t <= 0) return;
            st.consumed(best, t);
            n -= t;
        }
    }

    /** industrial policy: military plants, civilian plants and mines/wells/farms each answer to their own modifier */
    public static double lawOutput(TownState st, PlacedBuilding b, BuildingType.Production p) {
        var e = BuildingTypes.get(b.type);
        if (e.isEmpty()) return 1;
        BuildingType t = e.get().type();
        double m;
        if (t.usesDeposits() || t.category().equals("resources") || t.category().equals("food"))
            m = st.law(dev.octocraft.world.law.Mod.RESOURCE_OUTPUT);                 // mines, wells, farms, fisheries
        else if (t.category().equals("military") || t.category().equals("defence")) m = st.law(dev.octocraft.world.law.Mod.MIL_OUTPUT);
        else m = st.law(dev.octocraft.world.law.Mod.CIV_OUTPUT);
        m += dev.octocraft.world.Landmarks.outputBonus(st, b.type.getPath());   // a landmark's mines, timber, farms, ranches
        return Math.max(0.2, 1 + m);
    }

    /** why a line can stand: enough of its product is in stock (its own cap, or the ledger's limit for all it makes); null = it can't */
    private static String enough(TownState st, Lines.Active a) {
        var outs = a.recipe().outputs().keySet();
        if (outs.isEmpty()) return null;
        PlacedBuilding.Line l = a.line();
        if (l.cap > 0 && st.count(outs.iterator().next()) >= l.cap) return "stopped: " + l.cap + " in stock (its cap)";
        int most = 0;
        boolean all = true;
        for (ItemReq o : outs) {
            ItemStack icon = o.icon();
            if (icon.isEmpty() || !st.full(TownState.key(icon.getItem()))) all = false;
            else most = Math.max(most, st.limit.getOrDefault(TownState.key(icon.getItem()), 0));
        }
        return all ? "stopped: " + most + " in stock (its cap in the ledger)" : null;
    }

    /** Population moves toward housing when people are happy, and leaves when they aren't. */
    private static void grow(TownState st) {
        st.growthTimer += 1;
        if (st.growthTimer < OctoConfig.GROWTH_SECONDS.get()) return;
        st.growthTimer = 0;
        TownStats s = st.stats;
        if (st.population > s.housing)                                                // homeless leave, a few at a time,
            st.population -= Math.max(1, (st.population - s.housing + 4) / 5);         // so new settlers have time to build
        else if (st.hunger > 0.1) { /* hungry towns don't attract newcomers */ }
        else if (s.happiness >= 50 && st.population < s.housing)
            st.population += Math.max(1, (int) Math.round((s.housing - st.population) / 5.0
                    * Math.max(0.2, 1 + st.law(dev.octocraft.world.law.Mod.GROWTH))));    // newcomers
        else if (s.happiness < 30 && st.population > 0) st.population -= 1;          // people leave
        recompute(st);
    }

    // ======== sync ========

    public static void sync(MinecraftServer server, TownRecord town, TownState st) {
        sync(server, town, st, true);
    }

    /** {@code withLedger}: send the per-day ledger too (the every-second sync sends it every few seconds only) */
    public static void sync(MinecraftServer server, TownRecord town, TownState st, boolean withLedger) {
        TownStatePayload payload = new TownStatePayload(st.toClient(withLedger));
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (dev.octocraft.world.SettlementService.manages(server, p.getUUID(), town)) PacketDistributor.sendToPlayer(p, payload);
    }

    public static void notice(ServerPlayer player, Component msg) {
        PacketDistributor.sendToPlayer(player, new TownNoticePayload(msg.getString()));
    }

    /** Towns a player manages (their nation's towns). */
    public static List<TownRecord> townsOf(MinecraftServer server, UUID player) {
        List<TownRecord> out = new ArrayList<>();
        for (TownRecord t : OctoWorld.get(server).towns())
            if (dev.octocraft.world.SettlementService.manages(server, player, t)) out.add(t);
        return out;
    }

    private TownService() {}
}
