package dev.octocraft.war;

import dev.octocraft.registry.ModEntities;
import dev.octocraft.registry.ModItems;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownData;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Divisions stationed (or training) in a town's barracks, seen by whoever comes near: their men paraded by squads on
 * open ground round the barracks. They keep no line and take no orders (war.Barracks musters the division for that),
 * but shoot at an enemy in sight, and a man killed is a loss to his division.
 */
public final class Parade {
    private Parade() {}

    /** most men on parade in one town */
    public static int TOWN_MEN = 120;

    private static final class Show {
        UUID town;
        Grounds.Ground ground;
        final List<SoldierEntity> men = new ArrayList<>();
        List<dev.octocraft.vehicle.VehicleEntity> guns = new ArrayList<>();
    }

    private static final Map<UUID, Show> LIVE = new HashMap<>();

    public static void clear() { LIVE.clear(); Grounds.clear(); }

    /** its guns on parade now (devtest) */
    public static List<dev.octocraft.vehicle.VehicleEntity> guns(UUID division) {
        Show s = LIVE.get(division);
        return s == null ? List.of() : List.copyOf(s.guns);
    }

    /** the division's men on parade now (devtest) */
    public static List<SoldierEntity> of(UUID division) {
        Show s = LIVE.get(division);
        return s == null ? List.of() : List.copyOf(s.men);
    }

    private static boolean inBarracks(Division d) { return d.stationed() && d.railTo == null && d.embarked.isEmpty() && d.men > 0; }

    public static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        if (level.getGameTime() % 20 != 11) return;
        WorldSnapshot w = OctoWorldData.get(server).state;
        Map<UUID, Division> byId = new HashMap<>();
        for (Division d : w.divisions) byId.put(d.id, d);
        List<double[]> eyes = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.level() != level) continue;
            eyes.add(new double[] {p.getX(), p.getZ()});
            var eye = dev.octocraft.world.EagleView.centre(p);
            if (eye != null) eyes.add(new double[] {eye.getMiddleBlockX(), eye.getMiddleBlockZ()});
        }
        Map<UUID, Integer> shown = new HashMap<>();
        for (Iterator<Map.Entry<UUID, Show>> it = LIVE.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Division d = byId.get(e.getKey());
            Show s = e.getValue();
            s.men.removeIf(m -> !m.isAlive() || m.isRemoved());
            if (d == null || !inBarracks(d) || !s.town.equals(d.station) || near(eyes, s.ground.x(), s.ground.z()) > Soldiers.PACK) {
                DivisionVehicles.clearPark(server, s.guns);
                for (SoldierEntity m : s.men) m.discard();
                it.remove();
            } else shown.merge(s.town, s.men.size(), Integer::sum);
        }
        if (level.getGameTime() % 1200 == 11) Grounds.keepOnly(byId.keySet());
        for (Division d : w.divisions) {
            if (!inBarracks(d) || LIVE.containsKey(d.id) || near(eyes, d.x, d.z) > Soldiers.UNPACK + 400) continue;
            int room = TOWN_MEN - shown.getOrDefault(d.station, 0);
            if (room < Soldiers.SQUAD) {
                if (DivisionVehicles.guns(d) == 0) continue;
                room = Soldiers.SQUAD;                                    // a battery is always seen with its guns and a crew
            }
            TownRecord t = OctoWorld.get(server).town(d.station).orElse(null);
            if (t == null) continue;
            Grounds.Ground g = Grounds.of(server, w, d, t, false);
            if (near(eyes, g.x(), g.z()) > Soldiers.UNPACK) continue;
            g = Grounds.of(server, w, d, t, true);                        // (a building may have gone up on it since)
            if (!level.isLoaded(BlockPos.containing(g.x(), 64, g.z()))) continue;
            Show s = new Show();
            s.town = d.station;
            s.ground = g;
            s.guns = DivisionVehicles.park(level, w, d, g);
            LIVE.put(d.id, s);
            parade(level, w, d, t, s, Math.min(room, Soldiers.count(d)));
            shown.merge(s.town, s.men.size(), Integer::sum);
        }
    }

    private static double near(List<double[]> eyes, double x, double z) {
        double best = Double.MAX_VALUE;
        for (double[] p : eyes) best = Math.min(best, Math.hypot(p[0] - x, p[1] - z));
        return best;
    }

    /** the squads, each on the nearest free stretch of the division's ground */
    private static void parade(ServerLevel level, WorldSnapshot w, Division d, TownRecord t, Show s, int n) {
        List<BoundingBox> built = new ArrayList<>();
        BlockPos from = new BlockPos((int) Math.floor(s.ground.x()), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(s.ground.x()), (int) Math.floor(s.ground.z())), (int) Math.floor(s.ground.z()));
        for (PlacedBuilding b : TownData.get(level.getServer()).state(t.id()).buildings) {
            var e = BuildingTypes.get(b.type).orElse(null);
            if (e == null) continue;
            BoundingBox box = b.template(e).box(b.origin, b.rotation);
            built.add(box.inflatedBy(1));
        }
        List<double[]> taken = new ArrayList<>();
        for (Show o : LIVE.values()) for (SoldierEntity m : o.men) taken.add(new double[] {m.getX(), m.getZ()});
        for (Show o : LIVE.values()) for (var g : o.guns) taken.add(new double[] {g.getX(), g.getZ()});
        Nation nation = w.nations.get(d.nation);
        String culture = nation == null ? "german" : nation.culture;
        List<GunItem.Spec> arms = Soldiers.arms(d, n);
        List<UnitType> roster = Soldiers.roster(d, n);
        int done = 0;
        for (int rough = 1; rough <= 4 && done < n; rough += 3)         // on level ground, else on a slope
        for (int r = 0; r <= 72 && done < n; r += 3) {
            int k = r == 0 ? 1 : Math.max(8, (int) (Math.PI * 2 * r / 5));
            for (int i = 0; i < k && done < n; i++) {
                double a = Math.PI * 2 * i / k;
                int cx = from.getX() + (int) Math.round(Math.cos(a) * r), cz = from.getZ() + (int) Math.round(Math.sin(a) * r);
                if (!open(level, cx, cz, from.getY(), rough, built, taken)) continue;
                for (int q = 0; q < Soldiers.SQUAD && done < n; q++, done++) {
                    double x = cx + 0.5 + (q % 4 - 1.5) * 1.5, z = cz + 0.5 + (q / 4 - 0.5) * 1.8;
                    SoldierEntity m = ModEntities.SOLDIER.get().create(level);
                    if (m == null) continue;
                    GunItem.Spec spec = arms.get(done);
                    UnitType unit = roster.get(done);
                    Vec3 at = new Vec3(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)), z);
                    m.garrison(d.nation, d.id + ":barracks:" + done, at, s.ground.facing(), culture, spec,
                            new ItemStack(spec == GunItem.Spec.MUSKET ? ModItems.MUSKET.get() : ModItems.RIFLE.get()));
                    m.garrisonXp = Math.max(0.2, d.xp);
                    m.setDress(done == 0 && n > 1 ? "officer" : unit == null ? "" : unit.id());
                    m.moveTo(at.x, at.y, at.z, s.ground.facing(), 0);
                    level.addFreshEntity(m);
                    s.men.add(m);
                    taken.add(new double[] {x, z});
                }
            }
        }
    }

    /** a squad can stand round (cx, cz): level, dry, loaded and not built on */
    private static boolean open(ServerLevel level, int cx, int cz, int ground, int rough, List<BoundingBox> built, List<double[]> taken) {
        for (double[] t : taken) if (Math.abs(t[0] - cx) < 6 && Math.abs(t[1] - cz) < 4) return false;
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int x = cx - 3; x <= cx + 3; x++)
            for (int z = cz - 2; z <= cz + 2; z++) {
                if (!level.hasChunkAt(new BlockPos(x, 64, z))) return false;
                for (BoundingBox b : built) if (x >= b.minX() && x <= b.maxX() && z >= b.minZ() && z <= b.maxZ()) return false;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                if (!level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty()) return false;
                lo = Math.min(lo, y);
                hi = Math.max(hi, y);
                if (hi - lo > rough || Math.abs(y - ground) > 5 + rough) return false;
            }
        return true;
    }

    /** a man on parade killed: his share of the division is lost */
    static void fallen(ServerLevel level, String key) {
        OctoWorldData data = OctoWorldData.get(level.getServer());
        for (Division d : data.state.divisions) {
            if (!key.startsWith(d.id.toString())) continue;
            Show s = LIVE.get(d.id);
            int shown = 1;
            if (s != null) for (SoldierEntity m : s.men) if (m.isAlive()) shown++;
            d.men = Math.max(1, d.men - Math.max(1, Math.round(d.men / (float) shown)));
            data.setDirty();
            return;
        }
    }
}
