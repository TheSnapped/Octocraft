package dev.octocraft.town;

import dev.octocraft.Octocraft;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.TownRecord;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;

/**
 * The blocks a town's builders put up give nothing when they are broken (the user's rule, 2026-12-15): a works costs wood
 * and stone but has bricks in its walls, and players built them to mine the bricks. A block is a building's own where the
 * building's template has that very block; what a player adds to or keeps in a building is theirs and drops as ever. It
 * holds for whoever breaks it, for explosions, for a building still going up and for the ruins of a disbanded town, and
 * pistons can't push such blocks away.
 */
public final class Fabric extends SavedData {
    /** blocks from a town's centre its buildings are looked for (farms and mines lie out on the nation's land) */
    private static final double REACH = 800;
    private static final Factory<Fabric> FACTORY = new Factory<>(Fabric::new, Fabric::load);

    /** buildings of disbanded towns, still standing */
    private final List<PlacedBuilding> ruins = new ArrayList<>();

    private static Fabric get(ServerLevel level) { return level.getDataStorage().computeIfAbsent(FACTORY, "octocraft_ruins"); }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag l = new ListTag();
        for (PlacedBuilding b : ruins) l.add(b.save());
        tag.put("ruins", l);
        return tag;
    }

    private static Fabric load(CompoundTag tag, HolderLookup.Provider registries) {
        Fabric f = new Fabric();
        for (Tag t : tag.getList("ruins", Tag.TAG_COMPOUND)) f.ruins.add(PlacedBuilding.load((CompoundTag) t));
        return f;
    }

    /** a town is disbanded: its buildings stay standing, and still give nothing */
    public static void ruined(ServerLevel level, TownState st) {
        if (level == null || st.buildings.isEmpty()) return;
        Fabric f = get(level);
        f.ruins.addAll(st.buildings);
        f.setDirty();
    }

    /** the buildings whose boxes hold a place within {@code reach} blocks of {@code at} */
    private static List<PlacedBuilding> near(ServerLevel level, BlockPos at, int reach) {
        List<PlacedBuilding> out = new ArrayList<>();
        TownData data = TownData.get(level.getServer());
        for (TownRecord t : OctoWorld.get(level.getServer()).towns())
            if (t.dimension().equals(level.dimension()) && t.centre().distSqr(at) < REACH * REACH) add(out, data.state(t.id()).buildings, at, reach);
        add(out, get(level).ruins, at, reach);
        return out;
    }

    private static void add(List<PlacedBuilding> out, List<PlacedBuilding> from, BlockPos at, int reach) {
        for (PlacedBuilding b : from) {
            if (Math.abs(b.origin.getX() - at.getX()) > 160 + reach || Math.abs(b.origin.getZ() - at.getZ()) > 160 + reach) continue;
            var e = BuildingTypes.get(b.type);
            if (e.isPresent() && b.template(e.get()).box(b.origin, b.rotation).inflatedBy(reach).isInside(at)) out.add(b);
        }
    }

    /** did the builders of one of these put this block here? */
    private static boolean built(List<PlacedBuilding> near, BlockPos p, BlockState state) {
        for (PlacedBuilding b : near) {
            BuildingTemplate tpl = b.template(BuildingTypes.get(b.type).orElseThrow());
            int i = tpl.stepAt(p, b.origin, b.rotation);
            if (i >= 0 && (b.complete || i < b.step) && !state.isAir() && tpl.states[i].is(state.getBlock())) return true;
        }
        return false;
    }

    public static boolean built(ServerLevel level, BlockPos p, BlockState state) { return built(near(level, p, 0), p, state); }

    public static void init(IEventBus bus) {
        bus.addListener(EventPriority.LOW, (BlockDropsEvent e) -> {
            if (!built(e.getLevel(), e.getPos(), e.getState())) return;
            e.setCanceled(true);
            if (e.getBreaker() instanceof ServerPlayer p) p.displayClientMessage(Component.literal("A town building's blocks give nothing when broken"), true);
        });
        // an explosion drops its blocks without that event: the buildings' own go first, leaving nothing to drop
        bus.addListener(EventPriority.LOW, (ExplosionEvent.Detonate e) -> {
            if (!(e.getLevel() instanceof ServerLevel level) || e.getAffectedBlocks().isEmpty() || !e.getExplosion().interactsWithBlocks()) return;
            List<PlacedBuilding> near = near(level, BlockPos.containing(e.getExplosion().center()), 40);
            if (near.isEmpty()) return;
            for (BlockPos p : List.copyOf(e.getAffectedBlocks()))
                if (built(near, p, level.getBlockState(p))) level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        });
        bus.addListener((PistonEvent.Pre e) -> {
            if (!(e.getLevel() instanceof ServerLevel level)) return;
            var moved = e.getStructureHelper();
            if (moved == null || !moved.resolve()) return;
            List<PlacedBuilding> near = near(level, e.getPos(), 16);
            if (near.isEmpty()) return;
            for (List<BlockPos> l : List.of(moved.getToPush(), moved.getToDestroy()))
                for (BlockPos p : l) if (built(near, p, level.getBlockState(p))) { e.setCanceled(true); return; }
        });
        Octocraft.LOGGER.debug("Town buildings give no drops");
    }
}
