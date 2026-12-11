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
        List<CitizenEntity> present = level.getEntitiesOfClass(CitizenEntity.class, area, e -> town.id().equals(e.town()) && !e.isCrew());
        boolean playerNear = level.getNearestPlayer(c.getX(), c.getY(), c.getZ(), radius + 64, false) != null;
        int target = playerNear && level.isLoaded(c) ? Math.min(st.population, OctoConfig.CITIZENS_PER_TOWN.get()) : 0;
        // night: most people are at home; a night shift of haulers and workers stays out
        if (target > 0 && level.isNight()) target = Math.max(1, target / 8);
        present = new java.util.ArrayList<>(present);
        present.removeIf(CitizenEntity::goingHome);              // on their way in: not counted any more
        if (target == 0) {
            for (CitizenEntity ce : present) ce.discard();
            return;
        }
        for (int i = present.size() - 1; i >= target; i--) {
            present.get(i).sendHome();
            present.remove(i);
        }
        assignPosts(level, town, st, present);                 // new arrivals get theirs next time
        if (present.size() >= target) return;
        // people come out of the houses they live in (the town hall's founders before there are houses)
        List<PlacedBuilding> homes = new java.util.ArrayList<>();
        for (PlacedBuilding b : st.buildings) for (int k = 0; k < b.residents; k++) homes.add(b);
        if (homes.isEmpty()) homes = st.buildings.stream().filter(b -> b.complete).toList();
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
            ce.setHome(new BlockPos(door.getX(), y, door.getZ()));
            ce.moveTo(door.getX() + 0.5, y, door.getZ() + 0.5, level.random.nextFloat() * 360f, 0);
            level.addFreshEntity(ce);
        }
    }

    /**
     * Sends the walking citizens to work: each job's share of them goes to its post (the site, the factory door,
     * a stand of trees or a stone outcrop on the town's land). With fewer walkers than workers each walker stands
     * for several. Jobs far outside the town (national sites) are worked by crews you don't see here.
     */
    private static void assignPosts(ServerLevel level, TownRecord town, TownState st, List<CitizenEntity> present) {
        List<String> slots = new java.util.ArrayList<>();
        java.util.Map<String, BlockPos> posts = new java.util.HashMap<>();
        for (var e : st.workers.entrySet()) {
            if (e.getValue() <= 0 || dev.octocraft.town.Labour.SERVICES.equals(e.getKey())) continue;
            BlockPos p = dev.octocraft.town.Hauling.JOB.equals(e.getKey()) ? town.centre() : post(level, town, st, e.getKey());
            if (p == null) continue;
            posts.put(e.getKey(), p);
            for (int i = 0; i < e.getValue(); i++) slots.add(e.getKey());
        }
        List<CitizenEntity> walkers = new java.util.ArrayList<>(present);
        walkers.removeIf(c -> c.isRemoved());
        walkers.sort(java.util.Comparator.comparing(c -> c.getUUID()));     // stable: the same walker keeps its job
        int employed = Math.min(st.stats.employed, st.population);
        int hauler = 0;
        for (int i = 0; i < walkers.size(); i++) {
            CitizenEntity c = walkers.get(i);
            // walker i stands for the villagers around i * population / walkers; past the employed ones: no job
            int who = st.population <= 0 ? 0 : (int) ((long) i * st.population / walkers.size());
            if (slots.isEmpty() || who >= employed) {
                c.assign(null, null);
                continue;
            }
            String job = slots.get(Math.min(slots.size() - 1, (int) ((long) who * slots.size() / Math.max(1, employed))));
            if (dev.octocraft.town.Hauling.JOB.equals(job)) {
                haul(level, town, st, c, hauler++);
                continue;
            }
            c.assign(job, posts.get(job));                       // the post moves with the work (road step, new stand)
        }
    }

    /** shows the n-th hauler walker one of the trips under way (or waiting at the depot when there are none) */
    private static void haul(ServerLevel level, TownRecord town, TownState st, CitizenEntity c, int n) {
        BlockPos centre = town.centre();
        if (st.trips.isEmpty()) {
            BlockPos d = dev.octocraft.town.Hauling.depot(st, centre, centre);
            c.assign(dev.octocraft.town.Hauling.JOB, ground(level, d));
            return;
        }
        var t = st.trips.get(n % st.trips.size());
        BlockPos far = dev.octocraft.town.Hauling.farEnd(st, t);
        if (far == null) {                                         // gathered goods: from where the gatherers work
            String key = null;
            for (var r : dev.octocraft.town.Labour.RESOURCES) if (TownState.key(r.item()).equals(t.what)) key = r.key();
            far = key == null ? null : post(level, town, st, key);
        }
        BlockPos depot = dev.octocraft.town.Hauling.depot(st, far == null ? centre : far, centre);
        if (far == null || !level.isLoaded(far) || !level.isLoaded(depot)) {
            c.assign(dev.octocraft.town.Hauling.JOB, ground(level, depot));
            return;
        }
        net.minecraft.world.item.Item item = TownState.item(t.what);
        if (t.kind == dev.octocraft.town.Hauling.Kind.SITE) {
            var sup = dev.octocraft.town.Defs.SUPPLIES.server().get(t.what);
            item = sup == null ? net.minecraft.world.item.Items.CHEST : sup.icon();
        }
        boolean out = t.kind == dev.octocraft.town.Hauling.Kind.SITE || t.kind == dev.octocraft.town.Hauling.Kind.INPUT;
        c.haul(ground(level, depot), ground(level, far), new net.minecraft.world.item.ItemStack(item), out);
    }

    private static BlockPos ground(ServerLevel level, BlockPos p) {
        return new BlockPos(p.getX(), Ground.groundY(level, p.getX(), p.getZ()), p.getZ());
    }

    private static final java.util.Map<String, BlockPos> gatherSpots = new java.util.HashMap<>();

    private static BlockPos post(ServerLevel level, TownRecord town, TownState st, String job) {
        BlockPos c = town.centre();
        int reach = (town.tier().claimRadius + 1) * 16;
        BlockPos p = null;
        try {
            if (job.startsWith("build:") || job.startsWith("work:")) {
                int id = Integer.parseInt(job.substring(job.indexOf(':') + 1));
                var b = st.building(id);
                if (b.isPresent()) {
                    var e = BuildingTypes.get(b.get().type);
                    if (e.isEmpty()) return null;
                    var tpl = b.get().template(e.get());
                    p = b.get().complete ? CitizenEntity.frontDoor(b.get(), tpl)
                            : tpl.box(b.get().origin, b.get().rotation).getCenter();
                } else if (st.work(id).isPresent()) {
                    var w = st.work(id).get();
                    p = w.column(Math.min(w.step, w.columns() - 1));
                } else {
                    var r = st.road(id);
                    if (r.isEmpty() || r.get().columns().isEmpty()) return null;
                    var col = r.get().columns().get(Math.min(r.get().step, r.get().columns().size() - 1));
                    p = new BlockPos(col.x(), 0, col.z());
                }
            } else if (job.startsWith("gather:")) {
                String key = town.id() + job;
                p = gatherSpots.get(key);
                if (p == null || level.random.nextInt(30) == 0) {           // look for a new stand now and then
                    p = findSpot(level, c, reach, job.endsWith("wood"));
                    gatherSpots.put(key, p);
                }
            }
        } catch (NumberFormatException e) {
            return null;
        }
        if (p == null || Math.abs(p.getX() - c.getX()) > reach + 32 || Math.abs(p.getZ() - c.getZ()) > reach + 32) return null;
        if (!level.isLoaded(p)) return null;
        return new BlockPos(p.getX(), Ground.groundY(level, p.getX(), p.getZ()), p.getZ());
    }

    /** a column on the town's land with trees (wood) or bare stone (stone); else any spot at the town's edge */
    private static BlockPos findSpot(ServerLevel level, BlockPos c, int reach, boolean wood) {
        for (int i = 0; i < 40; i++) {
            int x = c.getX() + level.random.nextInt(reach * 2) - reach, z = c.getZ() + level.random.nextInt(reach * 2) - reach;
            if (!level.isLoaded(new BlockPos(x, 0, z))) continue;
            int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
            var s = level.getBlockState(new BlockPos(x, top, z));
            if (wood && (s.is(net.minecraft.tags.BlockTags.LOGS) || s.is(net.minecraft.tags.BlockTags.LEAVES))) return new BlockPos(x, top, z);
            if (!wood && s.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD)) return new BlockPos(x, top, z);
        }
        double a = level.random.nextDouble() * Math.PI * 2;
        return new BlockPos(c.getX() + (int) (Math.cos(a) * reach * 0.8), 0, c.getZ() + (int) (Math.sin(a) * reach * 0.8));
    }

    private Citizens() {}
}
