package dev.octocraft.town;

import dev.octocraft.OctoConfig;
import dev.octocraft.Octocraft;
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
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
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

/** Server-side town logic: founding, taking over, construction, production, growth, sync. */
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

    /** Places a prebuilt town hall centred on {@code ground} (front facing {@code front}) and founds a town. */
    public static Component foundTown(ServerPlayer player, ServerLevel level, BlockPos ground, Direction front, String name) {
        if (!OctoConfig.CHARTER_FOUNDS_TOWNS.get())
            return Component.literal("New towns are disabled here: take over an abandoned town centre instead.");
        var hall = BuildingTypes.get(BuildingTypes.TOWN_HALL);
        if (hall.isEmpty()) return Component.literal("Town hall building is missing (data pack error).");
        OctoWorld world = OctoWorld.get(level.getServer());
        int dist = world.chunksToNearestTown(level.dimension(), ground);
        if (dist < OctoConfig.MIN_CHUNKS_BETWEEN_TOWNS.get())
            return Component.literal("Too close to another town (" + dist + " chunks, need " + OctoConfig.MIN_CHUNKS_BETWEEN_TOWNS.get() + ").");
        Rotation rot = rotationFacing(front);
        BuildingTemplate tpl = hall.get().template();
        BlockPos origin = tpl.originCentredOn(ground, rot);
        placeInstantly(level, tpl, origin, rot);
        int registry = tpl.find(ModBlocks.TOWN_REGISTRY.get());
        BlockPos centre = registry >= 0 ? tpl.worldPos(registry, origin, rot) : ground;
        TownRecord town = world.createTown(level.getServer(), name, player.getUUID(), centre, level.dimension());
        registerHall(level.getServer(), town, origin, rot);
        Octocraft.LOGGER.info("{} founded town {} at {}", player.getGameProfile().getName(), name, centre);
        return null;
    }

    /** Takes over the (unowned) town centre whose registry desk is at {@code registryPos}. */
    public static Component takeOver(ServerPlayer player, ServerLevel level, BlockPos registryPos, String name) {
        OctoWorld world = OctoWorld.get(level.getServer());
        Optional<TownRecord> existing = world.townAt(level.dimension(), registryPos);
        if (existing.isPresent()) {
            TownRecord t = existing.get();
            if (t.nation() != null) return Component.literal(t.name() + " already has an owner.");
            world.setNation(level.getServer(), t, player.getUUID());
            return null;
        }
        int dist = world.chunksToNearestTown(level.dimension(), registryPos);
        if (dist < OctoConfig.MIN_CHUNKS_BETWEEN_TOWNS.get())
            return Component.literal("Too close to another town (" + dist + " chunks).");
        var hall = BuildingTypes.get(BuildingTypes.TOWN_HALL);
        if (hall.isEmpty()) return Component.literal("Town hall building is missing (data pack error).");
        BuildingTemplate tpl = hall.get().template();
        // Work out how the hall was placed from where its registry desk is and which way it faces.
        int idx = tpl.find(ModBlocks.TOWN_REGISTRY.get());
        BlockState here = level.getBlockState(registryPos);
        Rotation rot = Rotation.NONE;
        if (idx >= 0 && here.hasProperty(HorizontalDirectionalBlock.FACING)) {
            Direction tplFacing = tpl.states[idx].getValue(HorizontalDirectionalBlock.FACING);
            for (Rotation r : Rotation.values())
                if (r.rotate(tplFacing) == here.getValue(HorizontalDirectionalBlock.FACING)) rot = r;
        }
        BlockPos origin = idx >= 0 ? registryPos.subtract(tpl.rotate(tpl.stepPos(idx), rot)) : tpl.originCentredOn(registryPos, rot);
        TownRecord town = world.createTown(level.getServer(), name, player.getUUID(), registryPos, level.dimension());
        registerHall(level.getServer(), town, origin, rot);
        return null;
    }

    private static void registerHall(MinecraftServer server, TownRecord town, BlockPos origin, Rotation rot) {
        TownState st = TownData.get(server).state(town.id());
        PlacedBuilding hall = new PlacedBuilding(st.nextBuildingId++, BuildingTypes.TOWN_HALL, origin, rot);
        hall.complete = true;
        hall.status = "Complete";
        var e = BuildingTypes.get(BuildingTypes.TOWN_HALL).orElseThrow();
        hall.step = e.template().steps();
        hall.placed = e.template().solidCount;
        st.buildings.add(hall);
        st.population = (int) e.type().effect(TownStats.HOUSING);   // the founding families
        recompute(st);
    }

    /** Places a whole building at once (town centres), filling gaps under the foundation. */
    public static void placeInstantly(LevelAccessor level, BuildingTemplate tpl, BlockPos origin, Rotation rot) {
        groundwork(level, tpl, origin, rot, null);
        for (int i = 0; i < tpl.steps(); i++)
            level.setBlock(tpl.worldPos(i, origin, rot), tpl.worldState(i, rot), BUILD_FLAGS);
    }

    /** Fills air below the footprint with dirt (up to 8 deep) so buildings don't float on slopes. */
    public static void groundwork(LevelAccessor level, BuildingTemplate tpl, BlockPos origin, Rotation rot, BoundingBox limit) {
        BoundingBox box = tpl.box(origin, rot);
        for (int x = box.minX(); x <= box.maxX(); x++)
            for (int z = box.minZ(); z <= box.maxZ(); z++)
                for (int y = box.minY() - 1; y >= box.minY() - 8; y--) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (limit != null && !limit.isInside(p)) break;
                    BlockState s = level.getBlockState(p);
                    if (!s.isAir() && !s.canBeReplaced()) break;
                    level.setBlock(p, y == box.minY() - 1 ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState(), BUILD_FLAGS);
                }
    }

    private static final String[] NAMES = {"Neuheim", "Brackwater", "Kovalsk", "Saint-Aubin", "Eastmoor", "Valdorf",
            "Grimsby Cross", "Novy Brod", "Hartwell", "Lindenau", "Port Ferris", "Zelenograd", "Ashford", "Marenburg",
            "Crestfield", "Dolny Kamen", "Ravensholm", "Beaumont", "Elmstead", "Oberstein"};

    public static String randomName(RandomSource random) {
        return NAMES[random.nextInt(NAMES.length)];
    }

    // ======== player actions ========

    public static boolean canManage(ServerPlayer player, TownRecord town) {
        return player.getUUID().equals(town.nation()) || player.hasPermissions(2);
    }

    public static Component placeBuilding(ServerPlayer player, UUID townId, ResourceLocation typeId, BlockPos origin, Rotation rot) {
        MinecraftServer server = player.server;
        Optional<TownRecord> town = OctoWorld.get(server).town(townId);
        if (town.isEmpty()) return Component.literal("No such town.");
        if (!canManage(player, town.get())) return Component.literal("That isn't your town.");
        var entry = BuildingTypes.get(typeId);
        if (entry.isEmpty()) return Component.literal("Unknown building " + typeId);
        TownState st = TownData.get(server).state(townId);
        String err = Placement.check(town.get(), st, BuildingTypes.server(), entry.get(), origin, rot);
        if (err != null) return Component.literal(err);
        ServerLevel level = server.getLevel(town.get().dimension());
        if (level == null) return Component.literal("Town dimension is not loaded.");
        groundwork(level, entry.get().template(), origin, rot, null);
        PlacedBuilding b = new PlacedBuilding(st.nextBuildingId++, typeId, origin, rot);
        b.status = "Queued";
        st.buildings.add(b);
        recompute(st);
        sync(server, town.get(), st);
        return null;
    }

    /** Cancels a construction site (refunds what was delivered) or demolishes a finished building. */
    public static Component removeBuilding(ServerPlayer player, UUID townId, int buildingId) {
        MinecraftServer server = player.server;
        Optional<TownRecord> town = OctoWorld.get(server).town(townId);
        if (town.isEmpty() || !canManage(player, town.get())) return Component.literal("That isn't your town.");
        TownState st = TownData.get(server).state(townId);
        Optional<PlacedBuilding> ob = st.building(buildingId);
        if (ob.isEmpty()) return Component.literal("No such building.");
        PlacedBuilding b = ob.get();
        if (b.type.equals(BuildingTypes.TOWN_HALL)) return Component.literal("The town hall can't be removed.");
        ServerLevel level = server.getLevel(town.get().dimension());
        var entry = BuildingTypes.get(b.type);
        if (level != null && entry.isPresent()) {
            BuildingTemplate tpl = entry.get().template();
            // Remove the blocks this building put there (anything changed since then stays).
            for (int i = Math.min(b.step, tpl.steps()) - 1; i >= 0; i--) {
                BlockPos p = tpl.worldPos(i, b.origin, b.rotation);
                BlockState want = tpl.worldState(i, b.rotation);
                if (!want.isAir() && level.getBlockState(p).is(want.getBlock())) level.setBlock(p, Blocks.AIR.defaultBlockState(), BUILD_FLAGS);
            }
        }
        if (!b.complete) b.paid.forEach((k, v) -> st.add(TownState.item(firstItem(k)), v));
        st.buildings.remove(b);
        recompute(st);
        sync(server, town.get(), st);
        return null;
    }

    private static String firstItem(String reqRaw) {
        ItemReq r = ItemReq.parse(reqRaw).result().orElse(null);
        if (r == null) return "minecraft:air";
        ItemStack icon = r.icon();
        return TownState.key(icon.getItem());
    }

    /** Moves items from the stockpile to the player's inventory. */
    public static Component withdraw(ServerPlayer player, UUID townId, Item item, int count) {
        MinecraftServer server = player.server;
        Optional<TownRecord> town = OctoWorld.get(server).town(townId);
        if (town.isEmpty() || !canManage(player, town.get())) return Component.literal("That isn't your town.");
        TownState st = TownData.get(server).state(townId);
        int got = st.take(item, Math.min(count, item.getDefaultMaxStackSize()));
        if (got <= 0) return Component.literal("None in the stockpile.");
        ItemStack stack = new ItemStack(item, got);
        if (!player.getInventory().add(stack)) {
            st.add(item, stack.getCount());   // inventory full: put back what didn't fit
            if (stack.getCount() == got) return Component.literal("Your inventory is full.");
        }
        sync(server, town.get(), st);
        return null;
    }

    /** Puts items into the stockpile of the town that owns {@code pos}; returns how many fit. */
    public static int deposit(Level level, BlockPos pos, ItemStack stack, boolean simulate) {
        if (!(level instanceof ServerLevel sl) || stack.isEmpty()) return 0;
        Optional<TownRecord> town = OctoWorld.get(sl.getServer()).townAt(level.dimension(), pos);
        if (town.isEmpty()) return 0;
        TownState st = TownData.get(sl.getServer()).state(town.get().id());
        int fit = Math.min(stack.getCount(), st.freeSpace());
        if (!simulate && fit > 0) st.add(stack.getItem(), fit);
        return fit;
    }

    // ======== ticking ========

    public static void tick(MinecraftServer server) {
        ticks++;
        OctoWorld world = OctoWorld.get(server);
        TownData data = TownData.get(server);
        boolean buildTick = ticks % OctoConfig.TICKS_PER_BLOCK.get() == 0;
        boolean second = ticks % 20 == 0;
        for (TownRecord town : world.towns()) {
            ServerLevel level = server.getLevel(town.dimension());
            if (level == null) continue;
            TownState st = data.state(town.id());
            if (buildTick) construct(level, st);
            if (second) {
                recompute(st);
                produce(st);
                grow(server, world, town, st);
                sync(server, town, st);
            }
        }
    }

    /** Construction crews: how many sites progress at once. One per 25 citizens, at least one. */
    public static int crews(TownState st) {
        return 1 + st.population / 25;
    }

    private static void construct(ServerLevel level, TownState st) {
        int crews = crews(st);
        for (PlacedBuilding b : st.buildings) {
            if (b.complete) continue;
            if (crews-- <= 0) {
                b.status = "Waiting for a construction crew";
                continue;
            }
            var entry = BuildingTypes.get(b.type);
            if (entry.isEmpty()) continue;
            if (!level.isLoaded(b.origin)) {
                b.status = "Paused (area not loaded)";
                continue;
            }
            buildStep(level, st, b, entry.get());
        }
    }

    /** Clears air steps and places the next solid block, paying for it first. */
    public static void buildStep(ServerLevel level, TownState st, PlacedBuilding b, BuildingTypes.Entry entry) {
        BuildingTemplate tpl = entry.template();
        while (b.step < tpl.steps()) {
            BlockPos p = tpl.worldPos(b.step, b.origin, b.rotation);
            BlockState want = tpl.worldState(b.step, b.rotation);
            if (want.isAir()) {
                if (!level.getBlockState(p).isAir()) level.setBlock(p, want, BUILD_FLAGS);
                b.step++;
                continue;
            }
            if (OctoConfig.REQUIRE_MATERIALS.get()) {
                String missing = pay(st, b, entry);
                if (missing != null) {
                    b.status = "Waiting for " + missing;
                    return;
                }
            }
            level.setBlock(p, want, BUILD_FLAGS);
            b.step++;
            b.placed++;
            b.status = "Building";
            break;
        }
        if (b.step >= tpl.steps()) {
            b.complete = true;
            b.status = "Complete";
        }
    }

    /** Delivers this block's share of the cost from the stockpile. Returns the missing item's name or null. */
    private static String pay(TownState st, PlacedBuilding b, BuildingTypes.Entry entry) {
        int total = Math.max(1, entry.template().solidCount);
        int k = b.placed + 1;
        String missing = null;
        for (Map.Entry<ItemReq, Integer> c : entry.type().cost().entrySet()) {
            int required = (int) Math.ceil(c.getValue() * (double) k / total);
            int paid = b.paid.getOrDefault(c.getKey().raw(), 0);
            if (paid < required) {
                int got = st.take(c.getKey(), required - paid);
                if (got > 0) b.paid.merge(c.getKey().raw(), got, Integer::sum);
                if (paid + got < required && missing == null) missing = c.getKey().label();
            }
        }
        return missing;
    }

    /** Recomputes the derived stats and assigns workers to production lines. */
    public static void recompute(TownState st) {
        TownStats s = new TownStats();
        s.population = st.population;
        double served = 0, bonus = 0;
        int productionJobs = 0, otherJobs = 0;
        for (PlacedBuilding b : st.buildings) {
            if (!b.complete) {
                s.sites++;
                continue;
            }
            var e = BuildingTypes.get(b.type);
            if (e.isEmpty()) continue;
            BuildingType t = e.get().type();
            s.housing += (int) t.effect(TownStats.HOUSING);
            s.storage += (int) t.effect(TownStats.STORAGE);
            otherJobs += (int) t.effect(TownStats.JOBS);
            served += t.effect(TownStats.QUALITY_OF_LIFE);
            bonus += t.effect(TownStats.HAPPINESS);
            if (t.production().isPresent()) productionJobs += t.production().get().workers();
        }
        // Workers fill production lines first (in build order), then other jobs.
        int free = st.population;
        for (PlacedBuilding b : st.buildings) {
            var e = b.complete ? BuildingTypes.get(b.type) : Optional.<BuildingTypes.Entry>empty();
            if (e.isEmpty() || e.get().type().production().isEmpty()) {
                b.staffed = 0;
                continue;
            }
            b.staffed = Math.min(free, e.get().type().production().get().workers());
            free -= b.staffed;
        }
        s.jobs = productionJobs + otherJobs;
        s.employed = Math.min(st.population, s.jobs);
        s.stored = st.total();
        s.qualityOfLife = TownStats.qualityOfLife(st.population, served);
        s.happiness = TownStats.happiness(st.population, s.housing, s.employed, s.jobs, s.qualityOfLife, bonus);
        st.stats = s;
    }

    /** One second of production for every staffed production line. */
    private static void produce(TownState st) {
        for (PlacedBuilding b : st.buildings) {
            if (!b.complete) continue;
            var e = BuildingTypes.get(b.type);
            if (e.isEmpty() || e.get().type().production().isEmpty()) continue;
            BuildingType.Production p = e.get().type().production().get();
            if (b.staffed <= 0) {
                b.status = "No workers";
                continue;
            }
            b.cycle = Math.min(1.0, b.cycle + (b.staffed / (double) p.workers()) / p.cycleSeconds());
            if (b.cycle < 1.0) {
                b.status = b.staffed < p.workers() ? "Producing (" + b.staffed + "/" + p.workers() + " workers)" : "Producing";
                continue;
            }
            String missing = null;
            for (var in : p.inputs().entrySet())
                if (st.count(in.getKey()) < in.getValue()) missing = in.getKey().label();
            if (missing != null) {
                b.status = "Missing " + missing;
                continue;
            }
            int inCount = p.inputs().values().stream().mapToInt(Integer::intValue).sum();
            int outCount = p.outputs().values().stream().mapToInt(Integer::intValue).sum();
            if (outCount - inCount > st.freeSpace()) {
                b.status = "Stockpile full";
                continue;
            }
            for (var in : p.inputs().entrySet()) st.take(in.getKey(), in.getValue());
            for (var out : p.outputs().entrySet()) {
                ItemStack icon = out.getKey().icon();
                if (!icon.isEmpty()) st.stockpile.merge(TownState.key(icon.getItem()), out.getValue(), Integer::sum);
            }
            b.cycle = 0;
            b.status = "Producing";
        }
    }

    /** Population moves toward housing when people are happy, and leaves when they aren't. */
    private static void grow(MinecraftServer server, OctoWorld world, TownRecord town, TownState st) {
        st.growthTimer += 1;
        if (st.growthTimer < OctoConfig.GROWTH_SECONDS.get()) return;
        st.growthTimer = 0;
        TownStats s = st.stats;
        if (st.population > s.housing) st.population = s.housing;                    // homeless leave
        else if (s.happiness >= 50 && st.population < s.housing)
            st.population += Math.max(1, (s.housing - st.population) / 5);           // newcomers
        else if (s.happiness < 30 && st.population > 0) st.population -= 1;          // people leave
        world.setTier(server, town, SettlementTier.forPopulation(st.population));
        recompute(st);
    }

    // ======== sync ========

    public static void sync(MinecraftServer server, TownRecord town, TownState st) {
        TownStatePayload payload = new TownStatePayload(st.toClient());
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (p.getUUID().equals(town.nation())) PacketDistributor.sendToPlayer(p, payload);
    }

    public static void notice(ServerPlayer player, Component msg) {
        PacketDistributor.sendToPlayer(player, new TownNoticePayload(msg.getString()));
    }

    /** Towns a player manages (their nation's towns). */
    public static List<TownRecord> townsOf(MinecraftServer server, UUID player) {
        List<TownRecord> out = new ArrayList<>();
        for (TownRecord t : OctoWorld.get(server).towns()) if (player.equals(t.nation())) out.add(t);
        return out;
    }

    private TownService() {}
}
