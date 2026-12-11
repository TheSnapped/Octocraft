package dev.octocraft.world;

import dev.octocraft.OctoConfig;
import dev.octocraft.registry.ModBlocks;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Vein mining: break an ore or a log while sneaking and the touching blocks of the same kind come with it, up to
 * {@code veinMinerMax}. Each block is broken by the player's own game mode, so it goes through every check a
 * hand-broken block does (claims and protection mods cancel it through BlockEvent.BreakEvent), drops by the tool's
 * enchantments (fortune, silk touch), wears the tool a point and costs the player hunger. The chain stops when the
 * tool breaks. Blocks of a town's buildings are never taken (the timber of a house is not a tree).
 */
public final class VeinMiner {
    private static boolean busy;

    public static void onBreak(BlockEvent.BreakEvent e) {
        if (busy || e.isCanceled() || !OctoConfig.VEIN_MINER.get()) return;
        if (!(e.getPlayer() instanceof ServerPlayer player) || !player.isShiftKeyDown()) return;
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        BlockState start = e.getState();
        boolean ore = start.is(Tags.Blocks.ORES), log = start.is(BlockTags.LOGS);
        if (!ore && !log) return;
        if (start.is(ModBlocks.TOWN_REGISTRY.get())) return;
        if (ore && !player.hasCorrectToolForDrops(start)) return;
        List<BoundingBox> built = buildings(level, e.getPos());
        if (inside(built, e.getPos())) return;                  // a building's own log: leave the house standing
        Block block = start.getBlock();
        List<BlockPos> vein = vein(level, e.getPos(), block, OctoConfig.VEIN_MINER_MAX.get(), built);
        if (vein.isEmpty()) return;
        // after this block has gone: the rest follow on the server thread once the break is done
        var server = level.getServer();                        // (execute() would run it at once on this thread)
        server.tell(new net.minecraft.server.TickTask(server.getTickCount() + 1, () -> mine(player, level, vein, block)));
    }

    private static void mine(ServerPlayer player, ServerLevel level, List<BlockPos> vein, Block block) {
        if (player.isRemoved() || player.level() != level) return;
        ItemStack tool = player.getMainHandItem();
        boolean hadTool = !tool.isEmpty();
        busy = true;
        try {
            for (BlockPos p : vein) {
                if (hadTool && (player.getMainHandItem() != tool || tool.isEmpty())) break;   // the tool broke
                if (!level.isLoaded(p) || !level.getBlockState(p).is(block)) continue;
                if (player.distanceToSqr(p.getCenter()) > 64 * 64) continue;
                player.gameMode.destroyBlock(p);                // event, drops, durability, hunger, stats
            }
        } finally {
            busy = false;
        }
    }

    /** the touching blocks (faces, edges and corners) of the same kind, nearest first, the start excluded */
    static List<BlockPos> vein(ServerLevel level, BlockPos start, Block block, int max, List<BoundingBox> built) {
        List<BlockPos> out = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> q = new ArrayDeque<>();
        seen.add(start);
        q.add(start);
        while (!q.isEmpty() && out.size() < max - 1) {
            BlockPos c = q.poll();
            for (int dx = -1; dx <= 1; dx++)
                for (int dy = -1; dy <= 1; dy++)
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        BlockPos n = c.offset(dx, dy, dz);
                        if (!seen.add(n) || !level.isLoaded(n)) continue;
                        if (!level.getBlockState(n).is(block) || inside(built, n)) continue;
                        if (out.size() >= max - 1) return out;
                        out.add(n);
                        q.add(n);
                    }
        }
        return out;
    }

    /** the boxes of the town buildings near a place */
    private static List<BoundingBox> buildings(ServerLevel level, BlockPos at) {
        List<BoundingBox> out = new ArrayList<>();
        var server = level.getServer();
        TownData data = TownData.get(server);
        for (var town : OctoWorld.get(server).towns()) {
            if (server.getLevel(town.dimension()) != level || town.centre().distSqr(at) > 600.0 * 600.0) continue;
            for (PlacedBuilding b : data.state(town.id()).buildings) {
                var entry = BuildingTypes.get(b.type);
                if (entry.isEmpty()) continue;
                BoundingBox box = b.template(entry.get()).box(b.origin, b.rotation);
                if (box.inflatedBy(80).isInside(at)) out.add(box);
            }
        }
        return out;
    }

    private static boolean inside(List<BoundingBox> boxes, BlockPos p) {
        for (BoundingBox b : boxes) if (b.isInside(p)) return true;
        return false;
    }

    private VeinMiner() {}
}
