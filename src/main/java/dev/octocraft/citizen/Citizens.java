package dev.octocraft.citizen;

import dev.octocraft.OctoConfig;
import dev.octocraft.registry.ModEntities;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.Defs;
import dev.octocraft.town.Ground;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownState;
import dev.octocraft.world.TownRecord;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * Keeps the walking citizens of a town in line with its population: while a player is near the town,
 * one citizen per person up to the configured cap; none when nobody is around.
 */
public final class Citizens {
    public static void manage(ServerLevel level, TownRecord town, TownState st) {
        BlockPos c = town.centre();
        int radius = (town.tier().claimRadius + 1) * 16;
        AABB area = new AABB(c.getX() - radius, level.getMinBuildHeight(), c.getZ() - radius,
                c.getX() + radius, level.getMaxBuildHeight(), c.getZ() + radius);
        List<CitizenEntity> present = level.getEntitiesOfClass(CitizenEntity.class, area, e -> town.id().equals(e.town()));
        boolean playerNear = level.getNearestPlayer(c.getX(), c.getY(), c.getZ(), radius + 64, false) != null;
        int target = playerNear && level.isLoaded(c) ? Math.min(st.population, OctoConfig.CITIZENS_PER_TOWN.get()) : 0;
        for (int i = present.size() - 1; i >= target; i--) present.get(i).discard();
        if (present.size() >= target) return;
        List<PlacedBuilding> homes = st.buildings.stream().filter(b -> b.complete).toList();
        if (homes.isEmpty()) return;
        Defs.Style style = Defs.STYLES.server().get(st.style);
        int skins = style == null ? 1 : Math.max(1, style.citizenSkins());
        for (int i = present.size(); i < target; i++) {
            PlacedBuilding home = homes.get(level.random.nextInt(homes.size()));
            var e = BuildingTypes.get(home.type);
            if (e.isEmpty()) continue;
            BlockPos door = CitizenEntity.frontDoor(home, home.template(e.get()));
            // spread new arrivals around the doorstep instead of stacking them on one block
            door = door.offset(level.random.nextInt(7) - 3, 0, level.random.nextInt(4));
            if (!level.isLoaded(door)) continue;
            int y = Ground.groundY(level, door.getX(), door.getZ()) + 1;
            CitizenEntity ce = ModEntities.CITIZEN.get().create(level);
            if (ce == null) return;
            ce.setup(town.id(), st.style, level.random.nextInt(skins));
            ce.moveTo(door.getX() + 0.5, y, door.getZ() + 0.5, level.random.nextFloat() * 360f, 0);
            level.addFreshEntity(ce);
        }
    }

    private Citizens() {}
}
