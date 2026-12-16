package dev.octocraft.vehicle;

import dev.octocraft.citizen.CitizenEntity;
import dev.octocraft.logistics.LogisticsService;
import dev.octocraft.logistics.PathWalk;
import dev.octocraft.rail.Consist;
import dev.octocraft.registry.ModEntities;
import dev.octocraft.town.Defs;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
import dev.octocraft.world.Freight;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Real vehicles for shipments near players. A shipment ({@link Freight}) is simulated along its path; wherever a
 * player is within {@link #NEAR} blocks of one of its vehicles, that vehicle exists as a {@link VehicleEntity}
 * with its crew (town citizens) riding in it, placed on the path every tick.
 *
 * Layout along the path (distance from its start): on the way out vehicle i's front is {@code s - off(i)} (the
 * convoy leaves the depot one after another, the leader first); at the destination they stand while the cargo is
 * unloaded and road vehicles turn round in place; on the way back (the path reversed) vehicle i occupies
 * {@code s + off(i)} .. {@code + length}, so nothing jumps when the trip turns round, and they disappear into the
 * home depot as they reach it. Trains don't turn: the engine propels its train home.
 *
 * Attacks: killing a crew member stops the vehicle (the town loses the person); enough damage wrecks it and half
 * its load is lost. A stopped vehicle of a road convoy is left behind as its own shipment (line
 * {@link Freight#ABANDONED}); a stopped train stops whole. Stopped vehicles can be looted by anyone and are
 * written off after two days. The owner's members are warned of attacks.
 */
public final class Convoys {
    public static final double NEAR = 128, FAR = 160, ROAD_GAP = 5, TURN_TICKS = 60, SEA_GAP = 40, SEA_TURN_TICKS = 400;
    /** ships are seen from further off */
    private static final double SEA_NEAR = 256, SEA_FAR = 300;
    private static final Map<UUID, Map<Integer, VehicleEntity>> live = new HashMap<>();
    private static final Map<UUID, PathWalk> walks = new HashMap<>();
    private static final Map<UUID, long[]> walkOf = new HashMap<>();
    private static int ticks;

    public static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        WorldSnapshot w = OctoWorldData.get(server).state;
        long now = level.getGameTime();
        Map<UUID, Freight> byId = new HashMap<>();
        for (Freight f : w.freight) byId.put(f.id, f);
        // vehicles of shipments that are gone
        for (Iterator<Map.Entry<UUID, Map<Integer, VehicleEntity>>> it = live.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (!byId.containsKey(e.getKey())) {
                for (VehicleEntity v : e.getValue().values()) remove(v);
                walks.remove(e.getKey());
                boardingSince.remove(e.getKey());
                walkedIn.remove(e.getKey());
                walkOf.remove(e.getKey());
                it.remove();
            }
        }
        boolean check = ++ticks % 10 == 0;
        for (Freight f : new ArrayList<>(w.freight)) {
            Defs.Carrier c = Defs.CARRIERS.server().get(f.carrier);
            if (c == null || f.path == null || f.path.length < 2) continue;
            boolean rail = c.mode().equals("rail");
            if (!rail && (f.driven() || standalone(f))) continue;   // a player's truck or wagon (or its wreck) is its own entity
            if (f.driven()) drive(level, f, c);
            Map<Integer, VehicleEntity> mine = live.get(f.id);
            if (!check && mine == null) continue;
            place(level, f, rail, now, check);
            if (f.halt.equals("boarding") && (check || boardingSince.containsKey(f.id))) boarding(level, f, now);
            if (f.returning && f.dwellUntil > 0 && !f.driven()) walkIn(level, f);
        }
    }

    /** petrol to fill up a lorry a player drives out */
    private static final int TANK = 5;

    /** the models of a shipment's vehicles or cars, front first */
    public static List<String> units(Freight f, Nation n) {
        if (f.carrier.startsWith(UNIT)) return List.of(f.carrier.substring(UNIT.length()));   // a combat vehicle: its own model
        String culture = !f.culture.isEmpty() ? f.culture : n == null ? "german" : n.culture;
        List<String> out = new ArrayList<>();
        Defs.Carrier c = Defs.CARRIERS.server().get(f.carrier);
        boolean loaded = !f.returning && f.dwellUntil == 0 && !f.cargo.isEmpty();
        if (c != null && c.mode().equals("rail")) {
            String loco = VehicleSizes.has("loco_" + culture) ? "loco_" + culture : "loco_british";
            out.add(loco);
            if (VehicleSizes.has(loco + "_tender")) out.add(loco + "_tender");
            out.addAll(Consist.wagons(f.consist, !loaded));
        } else if (c != null && c.mode().equals("sea")) {
            String base = shipModel(f.carrier);
            String model = loaded && VehicleSizes.has(base + "_loaded") ? base + "_loaded" : base;
            for (int i = 0; i < Math.max(1, f.vehicles); i++) out.add(model);
        } else {
            String base = c != null && !c.vehicle().isEmpty() ? lorry(f.carrier, culture) : "horse_wagon";   // carts, until the lorry
            String model = loaded && VehicleSizes.has(base + "_loaded") ? base + "_loaded" : base;
            for (int i = 0; i < Math.max(1, f.vehicles); i++) out.add(model);
        }
        return out;
    }

    /** the first lorries are the same everywhere; the five-tonners are each army's own */
    public static String lorry(String carrier, String culture) {
        if (!carrier.equals("heavy_lorry")) return "lorry_1898";
        return switch (culture) {
            case "german", "austrian", "ottoman", "swedish", "dutch" -> "lorry_german";
            case "french", "italian", "russian", "spanish", "south_american" -> "lorry_french";
            default -> "lorry_british";
        };
    }

    /** a sea carrier's model: the coal-burning steamer ("ship") is the steam clipper, the sailing merchant the clipper */
    public static String shipModel(String carrier) {
        return carrier.equals("oil_steamer") ? "ship_steel_steamer" : carrier.equals("ship") ? "ship_steam_clipper" : "ship_clipper";
    }

    private static PathWalk walk(Freight f) {
        if (walkOf.get(f.id) != f.path) {
            walks.put(f.id, new PathWalk(f.path));
            walkOf.put(f.id, f.path);
        }
        return walks.get(f.id);
    }

    /** where the leading vehicle's front is: lined up at the yard at the start, at the terminal at the end */
    private static double lead(double L, double s, double s0) {
        if (L <= s0 + 1) return s;
        return s0 + s * (L - s0) / L;
    }

    private static void place(ServerLevel level, Freight f, boolean rail, long now, boolean check) {
        WorldSnapshot w = OctoWorldData.get(level.getServer()).state;
        Nation n = w.nations.get(f.nation);
        List<String> models = units(f, n);
        PathWalk pw = walk(f);
        boolean sea = isSea(f);
        double L = pw.length, gap = rail ? 0 : sea ? SEA_GAP : ROAD_GAP;
        int k = models.size();
        double[] len = new double[k];
        double total = 0;
        for (int i = 0; i < k; i++) {
            len[i] = VehicleSizes.get(models.get(i)).length();
            total += len[i] + (i > 0 ? gap : 0);
        }
        boolean loop = rail && f.loop != 0 && !f.driven();
        // the order front to back in the direction of travel, and where the front is
        int[] order = new int[k];
        double F;
        boolean facingBack = false;
        if (f.driven() || !f.returning) {
            for (int i = 0; i < k; i++) order[i] = i;
            F = f.driven() ? f.drivePos : lead(L, f.progress(now) * L, total);
        } else if (loop) {                                       // ran round: tender, engine, then the train reversed
            boolean tender = k > 1 && models.get(1).endsWith("_tender");
            int j = 0;
            if (tender) order[j++] = 1;
            order[j++] = 0;
            for (int i = k - 1; i >= (tender ? 2 : 1); i--) order[j++] = i;
            double group = len[0] + (tender ? len[1] : 0);
            F = lead(L, f.progress(now) * L, total + group);
            facingBack = true;
        } else {                                                 // road: turned round; rail: propelled home
            for (int i = 0; i < k; i++) order[i] = k - 1 - i;
            F = lead(L, f.progress(now) * L, total);
            facingBack = rail;
        }
        Map<Integer, double[]> pose = new HashMap<>();           // unit -> d nose, q nose, d tail, q tail
        double c = F;
        for (int idx : order) {
            pose.put(idx, facingBack ? new double[] {c - len[idx], 0, c, 0} : new double[] {c, 0, c - len[idx], 0});
            c -= len[idx] + gap;
        }
        if (loop && !f.returning && f.dwellUntil > 0) RunAround.pose(f, models, L, now, pose);
        Map<Integer, VehicleEntity> mine = live.computeIfAbsent(f.id, x -> new HashMap<>());
        for (int i = 0; i < k; i++) {
            String model = models.get(i);
            double[] ps = pose.get(i);
            double[] a = pw.at(ps[0], ps[1]), b = pw.at(ps[2], ps[3]);
            double cx = (a[0] + b[0]) / 2, cz = (a[1] + b[1]) / 2;
            VehicleEntity v = mine.get(i);
            if (f.gone.contains(i)) {                            // dropped out of the convoy: not ours to place
                if (v != null) mine.remove(i);
                continue;
            }
            if (check) {
                boolean near = level.hasChunkAt(BlockPos.containing(cx, 64, cz))
                        && nearestPlayer(level, cx, cz) < (v == null ? (sea ? SEA_NEAR : NEAR) : (sea ? SEA_FAR : FAR));
                if (!near) {
                    if (v != null) {
                        remove(v);
                        mine.remove(i);
                    }
                    continue;
                }
                if (v == null) {
                    v = spawn(level, f, i, model, rail, cx, cz);
                    if (v == null) continue;
                    mine.put(i, v);
                }
            }
            if (v == null) continue;
            if (!v.model().equals(model)) v.setModel(model);
            double hint = v.getY();
            double ya = sea ? afloat(level, a[0], a[1]) : ground(level, a[0], a[1], rail, hint);
            double yb = sea ? afloat(level, b[0], b[1]) : ground(level, b[0], b[1], rail, hint);
            if (sea) ya = yb = Math.max(ya, yb);
            double dx = a[0] - b[0], dz = a[1] - b[1], hl = Math.hypot(dx, dz);
            float yaw = hl < 1e-4 ? v.getYRot() : (float) Math.toDegrees(Math.atan2(-dx, dz));
            float pitch = hl < 1e-4 ? 0 : (float) -Math.toDegrees(Math.atan2(ya - yb, hl));
            // road vehicles at the destination turn round in place before the trip back
            if (!rail && !f.returning && f.dwellUntil > 0) {
                double turn = sea ? SEA_TURN_TICKS : TURN_TICKS;
                double t = Math.min(1, Math.max(0, (now - (f.dwellUntil - turn)) / turn));
                yaw += (float) (180 * (t * t * (3 - 2 * t)));
            }
            float roll = 0;
            if (!rail && !sea && hl > 1e-4) {                    // lean with the ground across the road
                double half = VehicleSizes.get(model).width() * 0.4, rx = -dz / hl * half, rz = dx / hl * half;
                double yl = ground(level, cx + rx, cz + rz, false, hint), yr = ground(level, cx - rx, cz - rz, false, hint);
                roll = (float) Math.toDegrees(Math.atan2(yl - yr, half * 2));
                roll = Math.max(-12, Math.min(12, roll));
            }
            double y = (ya + yb) / 2;
            if (!rail && !sea && Math.abs(y - v.getY()) < 1.2 && v.tickCount > 2) y = v.getY() + (y - v.getY()) * 0.35;   // ease over block steps
            if (sea && f.wrecked.contains(i)) y -= 4;            // a wrecked ship settles low in the water
            v.setPos(cx, y, cz);
            v.setYRot(yaw);
            v.setXRot(pitch);
            v.setRoll(v.getRoll() + (roll - v.getRoll()) * 0.3f);
            v.setStopped(f.stopped() || f.dwellUntil > 0);
            v.setWrecked(f.wrecked.contains(i));
        }
        // units beyond the list (the convoy got shorter)
        mine.entrySet().removeIf(e -> {
            if (e.getKey() < k) return false;
            remove(e.getValue());
            return true;
        });
    }

    private static double nearestPlayer(ServerLevel level, double x, double z) {
        double best = Double.MAX_VALUE;
        for (ServerPlayer p : level.players()) best = Math.min(best, Math.hypot(p.getX() - x, p.getZ() - z));
        return best;
    }

    /** a ship's waterline: the water's surface, or the sea level where the lane crosses land on the map */
    static double afloat(ServerLevel level, double[] a, double[] b) {          // bow and stern; one may be over the shore
        int ya = dev.octocraft.logistics.Harbour.water(level, (int) Math.floor(a[0]), (int) Math.floor(a[1]));
        int yb = dev.octocraft.logistics.Harbour.water(level, (int) Math.floor(b[0]), (int) Math.floor(b[1]));
        int y = Math.max(ya, yb);
        return y != Integer.MIN_VALUE ? y + 0.88 : level.getSeaLevel() - 0.12;
    }

    static double afloat(ServerLevel level, double x, double z) {
        int y = dev.octocraft.logistics.Harbour.water(level, (int) Math.floor(x), (int) Math.floor(z));
        return y != Integer.MIN_VALUE ? y + 0.88 : level.getSeaLevel() - 0.12;
    }

    /**
     * the height a wheel stands at: the top of the first solid block below (scanning down from a little above
     * {@code hint}, the vehicle's height now, so tree tops, bridges and overhangs above don't lift it; a trunk in
     * the way is ground, water is its surface); rail: the rail top
     */
    static double ground(ServerLevel level, double x, double z, boolean rail, double hint) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
        int from = hint > level.getMinBuildHeight() + 1 && Math.abs(hint - top) < 24 ? (int) Math.floor(hint) + 2 : top;
        int road = dev.octocraft.town.RoadSurvey.structureY(level, bx, bz);      // on a viaduct or in a tunnel: the hill's top is no guide
        if (road != dev.octocraft.town.RoadSurvey.NONE) from = road + 2;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = Math.min(from, top); y > from - 8; y--) {
            p.set(bx, y, bz);
            var st = level.getBlockState(p);
            if (st.isAir() || st.is(net.minecraft.tags.BlockTags.LEAVES)) continue;
            if (rail && st.getBlock() instanceof dev.octocraft.rail.TrackBedBlock) return y + 1 + 0.31;
            var shape = st.getCollisionShape(level, p);
            if (shape.isEmpty() && !rail && !st.getFluidState().isEmpty()) return y + 0.9;   // on the water, never on a river bed
            if (shape.isEmpty()) continue;
            return y + shape.max(net.minecraft.core.Direction.Axis.Y) + (rail ? 0.31 : 0);
        }
        return top + (rail ? 0.31 : 0);
    }

    private static VehicleEntity spawn(ServerLevel level, Freight f, int unit, String model, boolean rail, double x, double z) {
        VehicleEntity v = ModEntities.VEHICLE.get().create(level);
        if (v == null) return null;
        v.setModel(model);
        if (NAVY_DESIGNS.contains(model)) {                     // a merchant in her own nation's design, like the navy's
            Nation n = OctoWorldData.get(level.getServer()).state.nations.get(f.nation);
            String cul = !f.culture.isEmpty() ? f.culture : n == null ? "" : n.culture;
            if (!cul.isEmpty()) v.setSkin(cul);
        }
        v.link(f.id, unit);
        v.setPos(x, isSea(f) ? afloat(level, x, z) : ground(level, x, z, rail, Double.NaN), z);
        level.addFreshEntity(v);
        // the crew: a driver in each road vehicle, driver and fireman on the engine; none if wrecked or left behind;
        // while the shipment is boarding they walk out from the yard instead
        if (!f.halt.equals("boarding")) seatCrew(level, f, unit, v);
        return v;
    }

    /** the crew seats a unit needs: their keys (road: the unit; rail: the engine's seats) */
    private static List<Integer> crewKeys(Freight f, int unit, String model) {
        List<Integer> out = new ArrayList<>();
        if (f.line == Freight.ABANDONED || f.driven() || f.wrecked.contains(unit) || f.gone.contains(unit)) return out;
        boolean rail = isRail(f);
        if (rail && unit != 0) return out;
        int seats = VehicleSizes.get(model).seats().length;
        for (int seat = 0; seat < seats; seat++) {
            int key = rail ? seat : unit;
            if (!f.crewLost.contains(key)) out.add(key);
            if (!rail) break;                                    // one driver per road vehicle
        }
        return out;
    }

    private static CitizenEntity crewman(ServerLevel level, Freight f, int key) {
        TownState st = TownData.get(level.getServer()).state(f.from);
        Defs.Style style = st == null ? null : Defs.STYLES.server().get(st.style);
        String styleId = st != null && st.style != null ? st.style : "german";
        int skins = style == null ? 1 : Math.max(1, style.citizenSkins());
        CitizenEntity ce = ModEntities.CITIZEN.get().create(level);
        if (ce == null) return null;
        ce.setup(f.from, styleId, level.random.nextInt(skins));
        ce.setCrew(f.id, key);
        return ce;
    }

    /** seats whichever of the unit's crew aren't aboard yet */
    private static void seatCrew(ServerLevel level, Freight f, int unit, VehicleEntity v) {
        java.util.Set<Integer> aboard = new java.util.HashSet<>();
        for (Entity p : v.getPassengers()) if (p instanceof CitizenEntity ce && ce.isCrew()) aboard.add(ce.crewSeat());
        for (int key : crewKeys(f, unit, v.model())) {
            if (aboard.contains(key)) continue;
            CitizenEntity ce = crewman(level, f, key);
            if (ce == null) return;
            ce.moveTo(v.getX(), v.getY() + 1, v.getZ(), v.getYRot(), 0);
            level.addFreshEntity(ce);
            ce.startRiding(v, true);
        }
    }

    /** the door of the town's yard for this carrier (where crews come out and go in) */
    private static BlockPos yardDoor(ServerLevel level, Freight f, UUID town) {
        Defs.Carrier c = Defs.CARRIERS.server().get(f.carrier);
        TownState st = TownData.get(level.getServer()).state(town);
        if (c == null || st == null) return null;
        for (var b : st.buildings) {
            if (!b.complete || !b.type.equals(c.terminal()) || (f.depot >= 0 && b.id != f.depot && st.building(f.depot).isPresent())) continue;
            var e = dev.octocraft.town.BuildingTypes.get(b.type);
            return e.isEmpty() ? dev.octocraft.town.Hauling.door(st, b) : CitizenEntity.frontDoor(b, b.template(e.get()));
        }
        return null;
    }

    private static final Map<UUID, Long> boardingSince = new HashMap<>();
    private static final java.util.Set<UUID> walkedIn = new java.util.HashSet<>();
    private static final int BOARD_TICKS = 600;

    /**
     * a shipment about to leave: with someone watching, its crew walk out of the yard to the lined-up vehicles
     * and climb aboard before it moves off (at most 30 s); with nobody near it just goes
     */
    private static void boarding(ServerLevel level, Freight f, long now) {
        Map<Integer, VehicleEntity> mine = live.get(f.id);
        if (mine == null || mine.isEmpty()) {
            boardingSince.remove(f.id);
            f.go(now);
            LogisticsService.changed();
            return;
        }
        Long since = boardingSince.get(f.id);
        if (since == null) {
            boardingSince.put(f.id, now);
            BlockPos door = yardDoor(level, f, f.from);
            for (var e : mine.entrySet()) {
                VehicleEntity v = e.getValue();
                List<Integer> keys = crewKeys(f, e.getKey(), v.model());
                for (int key : keys) {
                    CitizenEntity ce = crewman(level, f, key);
                    if (ce == null) continue;
                    BlockPos from = door != null ? door : v.blockPosition();
                    ce.moveTo(from.getX() + 0.5 + level.random.nextDouble() - 0.5, from.getY(), from.getZ() + 0.5, 0, 0);
                    level.addFreshEntity(ce);
                    ce.board(v);
                }
            }
            return;
        }
        boolean all = true;
        for (var e : mine.entrySet()) {
            java.util.Set<Integer> aboard = new java.util.HashSet<>();
            for (Entity p : e.getValue().getPassengers()) if (p instanceof CitizenEntity ce) aboard.add(ce.crewSeat());
            for (int key : crewKeys(f, e.getKey(), e.getValue().model())) if (!aboard.contains(key)) all = false;
        }
        if (!all && now - since < BOARD_TICKS) return;
        // time's up: whoever is still walking gets aboard where they are (seatCrew fills any gaps)
        for (var e : mine.entrySet()) {
            for (CitizenEntity ce : level.getEntitiesOfClass(CitizenEntity.class, e.getValue().getBoundingBox().inflate(64),
                    x -> f.id.equals(x.crewOf()) && !x.isPassenger())) ce.discard();
            seatCrew(level, f, e.getKey(), e.getValue());
        }
        boardingSince.remove(f.id);
        f.go(now);
        LogisticsService.changed();
    }

    /** home again: the crews get down and walk into the yard */
    private static void walkIn(ServerLevel level, Freight f) {
        Map<Integer, VehicleEntity> mine = live.get(f.id);
        if (mine == null || mine.isEmpty() || !walkedIn.add(f.id)) return;
        BlockPos door = yardDoor(level, f, f.from);
        for (VehicleEntity v : mine.values())
            for (Entity p : new ArrayList<>(v.getPassengers()))
                if (p instanceof CitizenEntity ce) {
                    ce.stopRiding();
                    if (door != null) ce.leave(door);
                    else ce.discard();
                }
    }

    static void remove(VehicleEntity v) {
        v.setDownRiders();                                       // players riding along get off on firm ground
        for (Entity p : new ArrayList<>(v.getPassengers())) {
            if (p instanceof CitizenEntity) p.discard();
            else p.stopRiding();
        }
        v.discard();
    }

    public static Freight freight(MinecraftServer server, UUID id) {
        if (id == null) return null;
        for (Freight f : OctoWorldData.get(server).state.freight) if (f.id.equals(id)) return f;
        return null;
    }

    // ======== attacks ========

    /** destroy it outright (devtest) */
    public static void destroy(ServerLevel level, VehicleEntity v) {
        hurt(level, v, level.damageSources().explosion(null, null), VehicleSizes.health(v.model()) * 10);
    }

    /** damage a vehicle has taken so far (0 if none or unknown) */
    public static float damageOf(ServerLevel level, VehicleEntity v) {
        Freight f = freight(level.getServer(), v.freight);
        return f == null ? 0 : f.damage.getOrDefault(v.unit, 0f);
    }

    /** the nation a vehicle belongs to, or null */
    @javax.annotation.Nullable
    public static java.util.UUID nationOf(ServerLevel level, VehicleEntity v) {
        Freight f = freight(level.getServer(), v.freight);
        return f == null ? null : f.nation;
    }

    static boolean hurt(ServerLevel level, VehicleEntity v, DamageSource source, float amount) {
        if (dev.octocraft.world.Truce.shielded(level, v, source.getEntity())) return false;
        if (SettlerShips.owns(v.freight)) return SettlerShips.hurt(level, v, source, amount);
        if (FleetShips.owns(v.freight)) return FleetShips.hurt(level, v, source, amount);
        Freight f = freight(level.getServer(), v.freight);
        if (v.wrecked()) return salvage(level, v, f, source, amount);
        if (f == null || f.wrecked.contains(v.unit)) return false;
        warn(level.getServer(), f, source, v.getX(), v.getZ());
        float d = f.damage.merge(v.unit, amount, Float::sum);
        if (d >= VehicleSizes.health(v.model())) {
            f.wrecked.add(v.unit);
            v.markDestroyed(level.getGameTime());
            v.setWrecked(true);
            f.shown = false;                                     // a stand-in's wreck stays on the field like any other
            Wrecks.destroyed(level, v);
            for (Entity p : new ArrayList<>(v.getPassengers())) p.stopRiding();    // the crew bail out
            LogisticsService.lost(level.getServer(), f);
            if (f.driven()) wreckDriven(level, f, v);
            // half the load is lost with the vehicle
            double share = isRail(f) ? 1.0 / Math.max(1, units(f, null).size()) : 1.0 / Math.max(1, f.vehicles);
            f.cargo.replaceAll((k, n) -> n - (int) Math.round(n * share * 0.5));
            f.cargo.values().removeIf(n -> n <= 0);
            disable(level, f, v.unit, "wrecked");
        }
        LogisticsService.changed();
        return true;
    }

    /**
     * a wreck being broken up: players with tools (or charges) clear the field of them. Each blow counts, heavier
     * ones more; a wagon goes in a few, a gun in fewer. It leaves some steel for the scrap.
     */
    private static boolean salvage(ServerLevel level, VehicleEntity v, Freight f, DamageSource source, float amount) {
        if (v.ship() || v.rail()) return false;
        boolean blast = source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION);
        Player by = source.getEntity() instanceof Player p ? p : null;
        if (by == null && !blast) return false;
        if (blast && level.getGameTime() - v.wreckedAt() < 100) return false;          // the blast that wrecked it
        String m = v.model();
        boolean gun = VehicleSizes.emplaced(m);
        double need = gun ? 4 : 6;
        double blow = blast ? amount / Math.max(1, VehicleSizes.health(m)) * 20 : Math.max(1, amount / 4);
        if (by != null && by.isCreative()) blow = need;
        double done = v.getPersistentData().getDouble("oc_salvage") + blow;
        v.getPersistentData().putDouble("oc_salvage", done);
        level.playSound(null, v.getX(), v.getY(), v.getZ(), net.minecraft.sounds.SoundEvents.ANVIL_PLACE,
                net.minecraft.sounds.SoundSource.BLOCKS, 0.6f, 0.7f + level.random.nextFloat() * 0.3f);
        if (done < need) {
            if (by != null) by.displayClientMessage(Component.literal("Breaking up the wreck: " + Math.min(99, (int) (done / need * 100)) + "%"), true);
            return true;
        }
        // broken up: a cloud of dust and smoke, some steel to carry off, and it's gone
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.CAMPFIRE_COSY_SMOKE, v.getX(), v.getY() + 1, v.getZ(), 20, 1.2, 0.6, 1.2, 0.02);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, v.getX(), v.getY() + 0.8, v.getZ(), 30, 1.5, 0.5, 1.5, 0.05);
        level.playSound(null, v.getX(), v.getY(), v.getZ(), net.minecraft.sounds.SoundEvents.ANVIL_DESTROY,
                net.minecraft.sounds.SoundSource.BLOCKS, 1f, 0.6f);
        int steel = gun ? 1 : 2;
        net.minecraft.world.entity.item.ItemEntity it = new net.minecraft.world.entity.item.ItemEntity(level, v.getX(), v.getY() + 0.5, v.getZ(),
                new net.minecraft.world.item.ItemStack(dev.octocraft.registry.ModItems.STEEL_INGOT.get(), steel));
        level.addFreshEntity(it);
        if (f != null) {
            WorldSnapshot w = OctoWorldData.get(level.getServer()).state;
            boolean others = false;
            for (Entity e : level.getAllEntities())
                if (e instanceof VehicleEntity o && o != v && f.id.equals(o.freightId()) && !o.isRemoved()) { others = true; break; }
            if (others) f.gone.add(v.unit);                      // the rest of its column is still about
            else w.freight.remove(f);
            LogisticsService.changed();
        }
        for (Entity p : new ArrayList<>(v.getPassengers())) p.stopRiding();
        v.discard();
        if (by != null) by.displayClientMessage(Component.literal("Wreck cleared"), true);
        return true;
    }

    static boolean isSea(Freight f) {
        Defs.Carrier c = Defs.CARRIERS.server().get(f.carrier);
        return c != null && c.mode().equals("sea");
    }

    /** where a town's vehicles of this carrier stand: the quay for ships, else the terminal */
    static BlockPos stand(ServerLevel level, TownState st, Defs.Carrier c) {
        BlockPos t = LogisticsService.terminal(st, c.terminal());
        return c.mode().equals("sea") ? dev.octocraft.logistics.Harbour.quay(level, t) : t;
    }

    private static boolean isRail(Freight f) {
        Defs.Carrier c = Defs.CARRIERS.server().get(f.carrier);
        return c != null && c.mode().equals("rail");
    }

    /** a crew member killed: the town loses the person, the vehicle (or train, when both are dead) stops */
    public static void crewDied(ServerLevel level, CitizenEntity ce, DamageSource source) {
        if (SettlerShips.owns(ce.crewOf())) { SettlerShips.settlerDied(level, ce.crewOf(), source); return; }
        Freight f = freight(level.getServer(), ce.crewOf());
        if (f == null) return;
        f.crewLost.add(ce.crewSeat());
        TownState st = TownData.get(level.getServer()).state(f.from);
        var town = OctoWorld.get(level.getServer()).town(f.from);
        if (st != null && town.isPresent()) {
            st.population = Math.max(0, st.population - 1);
            TownService.sync(level.getServer(), town.get(), st);
        }
        warn(level.getServer(), f, source, ce.getX(), ce.getZ());
        if (isRail(f)) {
            if (f.crewLost.size() >= 2) f.stop(level.getGameTime(), "crew killed");
        } else {
            disable(level, f, ce.crewSeat(), "crew killed");
        }
        LogisticsService.changed();
    }

    /** a crew member hurt: warn the owner */
    public static void crewHurt(ServerLevel level, CitizenEntity ce, DamageSource source) {
        if (SettlerShips.owns(ce.crewOf())) { SettlerShips.settlerHurt(level, ce.crewOf(), source); return; }
        Freight f = freight(level.getServer(), ce.crewOf());
        if (f != null) warn(level.getServer(), f, source, ce.getX(), ce.getZ());
    }

    /**
     * stops a vehicle: a train stops whole; a road vehicle is left behind as a shipment of its own with its share
     * of the load, and the rest of the convoy drives on
     */
    private static void disable(ServerLevel level, Freight f, int unit, String why) {
        long now = level.getGameTime();
        if (isRail(f) || f.running() <= 1) {
            f.stop(now, why);
            return;
        }
        WorldSnapshot w = OctoWorldData.get(level.getServer()).state;
        int running = f.running();
        Map<String, Integer> share = new LinkedHashMap<>();
        for (var e : f.cargo.entrySet()) {
            int n = e.getValue() / Math.max(1, running);
            if (n > 0) share.put(e.getKey(), n);
        }
        share.forEach((k, n) -> f.cargo.merge(k, -n, Integer::sum));
        f.cargo.values().removeIf(n -> n <= 0);
        // the vehicle stays where it stopped, as a shipment of its own; the rest drive on, keeping their places
        Map<Integer, VehicleEntity> mine = live.get(f.id);
        VehicleEntity v = mine == null ? null : mine.remove(unit);
        long p = v != null ? dev.octocraft.world.Route.pack((int) Math.floor(v.getX()), (int) Math.floor(v.getZ())) : f.path[0];
        Freight left = new Freight(UUID.randomUUID(), f.nation, f.from, f.to, f.carrier, 1, Freight.ABANDONED, share,
                new long[] {p, p}, f.departed, f.arrives, f.returning);
        left.culture = f.culture;
        left.boarded = true;
        left.frozen = 0;
        left.halt = why;
        left.haltedAt = now;
        if (f.wrecked.remove(unit)) left.wrecked.add(0);
        if (f.crewLost.remove(unit)) left.crewLost.add(0);
        Float dmg = f.damage.remove(unit);
        if (dmg != null) left.damage.put(0, dmg);
        f.gone.add(unit);
        w.freight.add(left);
        if (v != null) {
            v.setDownRiders();                                   // a rider gets off: it's not going on
            v.link(left.id, 0);
            v.setDriven(true);                                   // a free vehicle now: settles on the ground, saved
            v.setStopped(true);
            v.setWrecked(left.wrecked.contains(0));
            for (Entity e : v.getPassengers()) if (e instanceof CitizenEntity ce) ce.setCrew(left.id, 0);
        }
    }

    /** harm that counts as an attack: a player, a soldier or a vehicle, or an explosion someone set off */
    static boolean attack(DamageSource source) {
        Entity e = source.getEntity();
        if (e == null) return false;
        return e instanceof Player || e instanceof dev.octocraft.war.SoldierEntity || e instanceof VehicleEntity
                || source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION);
    }

    private static void warn(MinecraftServer server, Freight f, DamageSource source, double x, double z) {
        if (!attack(source)) return;                            // falls, mobs, cactus: no alarm
        Entity attacker = source.getEntity();
        long now = server.overworld().getGameTime();
        if (now - f.warned < 600 || f.shown) return;            // a division's own vehicles: its battle report says it
        f.warned = now;
        WorldSnapshot w = OctoWorldData.get(server).state;
        Nation n = w.nations.get(f.nation);
        if (n == null) return;
        String from = OctoWorld.get(server).town(f.from).map(TownRecord::name).orElse("?");
        String to = OctoWorld.get(server).town(f.to).map(TownRecord::name).orElse("?");
        Defs.Carrier c = Defs.CARRIERS.server().get(f.carrier);
        String what = c == null ? f.carrier : c.name().toLowerCase();
        String by = attacker == null ? "" : " by " + attacker.getName().getString();
        Component msg = Component.literal("Your " + what + (isRail(f) ? "" : " convoy") + " from " + from + " to " + to
                + " is under attack" + by + " near " + (int) x + ", " + (int) z + "!").withStyle(ChatFormatting.RED);
        for (UUID m : n.members) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p != null && p != attacker) p.sendSystemMessage(msg);
        }
    }

    // ======== looting ========

    static InteractionResult interact(ServerLevel level, VehicleEntity v, Player player) {
        if (SettlerShips.owns(v.freight)) { SettlerShips.describe(level, v.freight, player); return InteractionResult.CONSUME; }
        if (FleetShips.owns(v.freight)) return FleetShips.interact(level, v, player);
        Freight f = freight(level.getServer(), v.freight);
        if (f == null || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        WorldSnapshot w = OctoWorldData.get(level.getServer()).state;
        Nation mine = w.nationOf(player.getUUID());
        if (f.driven()) {
            if (!player.isShiftKeyDown() && mayRide(w, f, mine, player)
                    && Supply.pour(sp, v, f, player.getMainHandItem())) return InteractionResult.CONSUME;   // coal, shells
            if (player.isShiftKeyDown()) {                       // load, unload, park
                if (mine == null || !mine.id.equals(f.nation)) {
                    player.displayClientMessage(Component.literal("Not yours: climb in and drive it off to take it."), true);
                    return InteractionResult.CONSUME;
                }
                if (VehicleSizes.emplaced(v.model()) && player.getMainHandItem().isEmpty())   // pack up, or hitch to a tow
                    return Emplacements.sneakUse(level, v, f, sp);
                TownRecord t = terminalTown(level, f, v);
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(sp,
                        new dev.octocraft.network.OctoNetwork.OpenVehicle(v.getId(), t == null ? "" : t.id().toString()));
                return InteractionResult.CONSUME;
            }
            if (v.rail() && v.unit != 0) {                       // the cars: passengers
                if (!mayRide(w, f, mine, player)) player.displayClientMessage(Component.literal("They won't let you aboard."), true);
                else if (player.getVehicle() != v && v.board(player)) player.displayClientMessage(Component.literal("Aboard the train: sneak to get off. (It is driven from the engine.)"), true);
                else player.displayClientMessage(Component.literal("No room here: try another wagon. The train is driven from the engine."), true);
                return InteractionResult.CONSUME;
            }
            if (!player.isShiftKeyDown() && v.shipUnder() != null) {   // deck cargo: lashed down until hoisted ashore
                player.displayClientMessage(Component.literal("Lashed down on deck: sneak + right click it to hoist it ashore when she's alongside land."), true);
                return InteractionResult.CONSUME;
            }
            if (!v.getPassengers().isEmpty()) {                  // someone's driving: climb aboard as a passenger
                boolean helm = v.ship() && !v.beachCraft();
                if (!helm || v.getControllingPassenger() != null) {
                    if (player.getVehicle() == v) return InteractionResult.PASS;
                    if (!mayRide(w, f, mine, player)) player.displayClientMessage(Component.literal("They won't let you aboard."), true);
                    else if (!(helm ? v.ride(player) : v.board(player))) player.displayClientMessage(Component.literal("No room aboard."), true);
                    else if (helm) player.displayClientMessage(Component.literal("Aboard as a passenger: sneak to get off."), true);
                    return InteractionResult.CONSUME;
                }                                                // (passengers but nobody at the helm: he takes it)
            }
            Component no = refuseCapture(w, f, mine, player);
            if (no != null) { player.displayClientMessage(no, true); return InteractionResult.CONSUME; }
            if (mine != null && !mine.id.equals(f.nation)) capture(level, f, mine, player);
            v.board(player);
            return InteractionResult.CONSUME;
        }
        boolean stopped = v.wrecked() || (f.stopped() && !f.halt.equals("boarding"));
        if (!stopped) {
            // ride along: the owner's people (and allies) may take a free seat on a convoy's wagon, train or ship
            if (!player.isShiftKeyDown() && player.getVehicle() != v && f.line != Freight.TEST && mayRide(w, f, mine, player)) {
                long riding = v.getPassengers().stream().filter(p -> p instanceof Player).count();
                boolean room = riding < v.places().length - crewKeys(f, v.unit, v.model()).size();   // the crew's places stay theirs
                if (room && v.board(player)) {
                    player.displayClientMessage(Component.literal("Riding along" + (isRail(f) ? " on the train" : "")
                            + ": sneak to get off. You'll be set down when the trip ends."), true);
                    return InteractionResult.CONSUME;
                }
                player.displayClientMessage(Component.literal(v.ship() ? "No room aboard: stand on her deck instead."
                        : isRail(f) ? "No room here: try a wagon, or the guard's van at the back." : "No room aboard."), true);
                return InteractionResult.CONSUME;
            }
            player.displayClientMessage(Component.literal(f.dwellUntil > 0 ? "Unloading."
                    : "The crew won't stop for you: kill them or wreck it to get at the load."), true);
            return InteractionResult.CONSUME;
        }
        // a truck or wagon left on the road (crew killed): climb in and it's yours, load and all
        if (!player.isShiftKeyDown() && !v.wrecked() && !isRail(f) && f.line == Freight.ABANDONED && v.getPassengers().isEmpty()) {
            Component no = refuseCapture(w, f, mine, player);
            if (no != null) { player.displayClientMessage(no, true); return InteractionResult.CONSUME; }
            capture(level, f, mine, player);
            v.board(player);
            return InteractionResult.CONSUME;
        }
        if (f.cargo.isEmpty()) {
            player.displayClientMessage(Component.literal("Empty."), true);
            return InteractionResult.CONSUME;
        }
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> ChestMenu.sixRows(id, inv, new Load(f)),
                Component.literal("Load")));
        return InteractionResult.CONSUME;
    }

    /** a view of up to 54 stacks of a shipment's load; what is left goes back when it's closed */
    static final class Load extends SimpleContainer {
        private final Freight f;

        Load(Freight f) {
            super(54);
            this.f = f;
            int slot = 0;
            for (var it = f.cargo.entrySet().iterator(); it.hasNext() && slot < 54; ) {
                var e = it.next();
                Item item = TownState.item(e.getKey());
                int max = Math.max(1, item.getDefaultMaxStackSize());
                int n = e.getValue();
                while (n > 0 && slot < 54) {
                    int k = Math.min(max, n);
                    setItem(slot++, new ItemStack(item, k));
                    n -= k;
                }
                if (n > 0) e.setValue(n);
                else it.remove();
            }
        }

        @Override
        public void stopOpen(Player player) {
            super.stopOpen(player);
            for (int i = 0; i < getContainerSize(); i++) {
                ItemStack st = getItem(i);
                if (!st.isEmpty()) f.cargo.merge(TownState.key(st.getItem()), st.getCount(), Integer::sum);
            }
            clearContent();
            LogisticsService.changed();
        }
    }

    // ======== players' vehicles ========

    public enum Op { TAKE, LOAD, UNLOAD, PARK, CHEST, THROTTLE, FIRE, AIM, SHELL, HUB, STORE, SHIP }

    public static boolean exists(MinecraftServer server, UUID id) { return server != null && (freight(server, id) != null || SettlerShips.owns(id)); }

    /** a player's truck or wagon: remember where it is (the map shows it there) */
    static void drivenAt(MinecraftServer server, VehicleEntity v) {
        Freight f = freight(server, v.freight);
        if (f == null || !f.driven() || FleetShips.owns(f.id)) return;         // a fleet's ship: the fleet is on the map
        long p = dev.octocraft.world.Route.pack((int) Math.floor(v.getX()), (int) Math.floor(v.getZ()));
        if (f.path.length == 2 && f.path[0] == p) return;
        f.path = new long[] {p, p};
        f.frozen = 0;
        LogisticsService.changed();
    }

    /** a single road vehicle with no route (a player's, or the wreck of one) */
    private static boolean standalone(Freight f) {
        return f.path.length == 2 && f.path[0] == f.path[1] && f.line != Freight.TEST;
    }

    /** a player's train: throttle (W) and brake / reverse (S) from the engine, along its route */
    private static void drive(ServerLevel level, Freight f, Defs.Carrier c) {
        Map<Integer, VehicleEntity> mine = live.get(f.id);
        VehicleEntity engine = mine == null ? null : mine.get(0);
        boolean manned = engine != null && engine.getFirstPassenger() instanceof Player;
        int th = manned ? f.throttle : -2;                       // nobody at the controls: the brakes go on
        double max = c.speed() / 20.0, v = f.driveSpeed;
        if (th == 1) v = Math.min(max, v + 0.0025);
        else if (th == -1) v = v > 0 ? Math.max(0, v - 0.008) : Math.max(-max * 0.25, v - 0.0015);
        else if (th == -2) v = v > 0 ? Math.max(0, v - 0.01) : Math.min(0, v + 0.01);
        else v *= 0.998;                                          // coasting
        PathWalk pw = walk(f);
        double minPos = 0, len = 0;
        for (String m : units(f, null)) len += VehicleSizes.get(m).length();
        minPos = Math.min(pw.length, len);
        double pos = f.drivePos + v;
        if (pos > pw.length) { pos = pw.length; v = 0; }          // the end of the line
        if (pos < minPos) { pos = minPos; v = 0; }
        f.drivePos = pos;
        f.driveSpeed = v;
        f.frozen = pw.length <= 0 ? 0 : pos / pw.length;         // for the map
        if (level.getGameTime() % 20 == 0) LogisticsService.changed();
    }

    /** the own town whose terminal for this vehicle's carrier is close by (where it can load, unload and park) */
    static TownRecord terminalTown(ServerLevel level, Freight f, VehicleEntity v) {
        Defs.Carrier c = Defs.CARRIERS.server().get(f.carrier);
        if (c == null) return null;
        double reach = c.mode().equals("rail") ? 48 : c.mode().equals("sea") ? 48 : 16;
        TownData td = TownData.get(level.getServer());
        for (TownRecord t : OctoWorld.get(level.getServer()).towns()) {
            if (!f.nation.equals(t.nation())) continue;
            var p = stand(level, td.state(t.id()), c);
            if (p != null && Math.hypot(p.getX() + 0.5 - v.getX(), p.getZ() + 0.5 - v.getZ()) <= reach) return t;
        }
        return null;
    }

    /**
     * why this player may not take the vehicle, or null: your own nation's are yours to drive; another nation's
     * only at war with it (or once that nation is gone), never from friends, and never without a nation
     */
    static Component refuseCapture(WorldSnapshot w, Freight f, Nation mine, Player player) {
        Nation owner = w.nations.get(f.nation);
        if (f.nation.equals(player.getUUID()) || (mine != null && mine.id.equals(f.nation))) return null;   // a personal one, or the nation's
        if (mine == null) return Component.literal(owner == null ? "Found or join a nation to take vehicles." : "That belongs to " + owner.name + ".");
        if (owner == null) return null;
        if (!w.fights(mine.id, owner.id))
            return Component.literal("That belongs to " + owner.name + ": you can only seize it at war.");
        return null;
    }

    /** passengers: the owner's people, its allies and faction mates (a personal vehicle: anyone the owner is with) */
    static boolean mayRide(WorldSnapshot w, Freight f, Nation mine, Player player) {
        if (f.nation.equals(player.getUUID()) || (mine != null && mine.id.equals(f.nation))) return true;
        Nation owner = w.nations.get(f.nation);
        if (owner == null) return true;                                  // a personal vehicle or a fallen nation's
        if (mine == null) return false;
        if (w.relation(mine.id, owner.id) == dev.octocraft.world.Relation.ALLIANCE) return true;
        var fa = w.factionOf(mine.id);
        return fa != null && fa.members.contains(owner.id);
    }

    private static void capture(ServerLevel level, Freight f, Nation by, Player player) {
        Nation was = OctoWorldData.get(level.getServer()).state.nations.get(f.nation);
        if (!f.driven()) {                                       // from a convoy: the vehicle drives itself no more
            Map<Integer, VehicleEntity> mine = live.remove(f.id);
            if (mine != null)
                for (VehicleEntity v : mine.values()) {
                    v.setDriven(true);
                    v.setStopped(false);
                }
            long p = dev.octocraft.world.Route.pack((int) Math.floor(player.getX()), (int) Math.floor(player.getZ()));
            f.path = new long[] {p, p};
            f.line = Freight.PLAYER;
            f.halt = "";
            f.frozen = 0;
        }
        if (was != null && !was.id.equals(by.id)) {
            Component msg = Component.literal(player.getName().getString() + " of " + by.name + " has taken one of your vehicles!")
                    .withStyle(ChatFormatting.RED);
            for (UUID m : was.members) {
                ServerPlayer sp = level.getServer().getPlayerList().getPlayer(m);
                if (sp != null) sp.sendSystemMessage(msg);
            }
        }
        f.nation = by.id;
        LogisticsService.changed();
    }

    /** a player's vehicle wrecked: it becomes an ordinary wreck on the road, lootable, written off in time */
    private static void wreckDriven(ServerLevel level, Freight f, VehicleEntity v) {
        f.line = Freight.ABANDONED;
        if (!isRail(f)) {
            long p = dev.octocraft.world.Route.pack((int) Math.floor(v.getX()), (int) Math.floor(v.getZ()));
            f.path = new long[] {p, p};
            f.frozen = 0;                                        // stays a free (saved) entity where it lies
        }
    }

    /** the vehicle screen and the logistics screen's Drive button */
    public static void handle(ServerPlayer player, Op op, int entity, String a, String b, int amount) {
        ServerLevel level = player.serverLevel();
        MinecraftServer server = level.getServer();
        WorldSnapshot w = OctoWorldData.get(server).state;
        Nation mine = w.nationOf(player.getUUID());
        if (op == Op.FIRE) {                                     // whoever is at the controls may shoot
            if (level.getEntity(entity) instanceof VehicleEntity v) Gunnery.trigger(level, v, player, amount);
            return;
        }
        if (op == Op.SHELL) {                                    // the loader's next round: armour-piercing or high-explosive
            if (level.getEntity(entity) instanceof VehicleEntity v) {
                if (amount >= 10) Gunnery.charge(v, player, amount - 11);   // 10: direct fire, 11+: charges
                else Gunnery.select(level, v, player, amount);
            }
            return;
        }
        if (op == Op.AIM) {                                      // where the gunner's sight is laid (world yaw, pitch)
            if (level.getEntity(entity) instanceof VehicleEntity v && v.getControllingPassenger() == player)
                v.layOn(VehicleEntity.unpackAim(amount), level.getGameTime());
            return;
        }
        if (mine == null) return;
        if (op == Op.TAKE) {
            if (b.startsWith("eq:")) {                           // a vehicle out of the stockpile (airfield, supply depot)
                try { Supply.deploy(player, mine, UUID.fromString(a), b.substring(3)); } catch (IllegalArgumentException ignored) {}
            } else take(player, mine, a, b);
            return;
        }
        if (!(level.getEntity(entity) instanceof VehicleEntity v)) return;
        Freight f = freight(server, v.freight);
        if (f == null || !f.driven() || !f.nation.equals(mine.id)) return;
        if (op == Op.THROTTLE) {
            if (v.unit == 0 && v.getFirstPassenger() == player) f.throttle = Math.max(-1, Math.min(1, amount));
            return;
        }
        if (player.distanceTo(v) > 12) return;
        if (FleetShips.owns(f.id)) {                             // her stores are the fleet's, not a wagon's load
            player.displayClientMessage(Component.literal("She belongs to a fleet: her stores and laying up are in the Navy panel of the map."), true);
            return;
        }
        if (op == Op.HUB) { player.displayClientMessage(Supply.toggleHub(player, v, f), true); return; }
        if (op == Op.STORE) { player.displayClientMessage(Supply.store(player, v, f), true); return; }
        if (op == Op.SHIP) { player.displayClientMessage(Supply.hoist(player, v), true); return; }
        TownRecord t = terminalTown(level, f, v);
        Defs.Carrier c = Defs.CARRIERS.server().get(f.carrier);
        boolean standing = isRail(f) ? Math.abs(f.driveSpeed) < 1e-3 : v.getDeltaMovement().horizontalDistance() < 0.05;
        switch (op) {
            case CHEST -> player.openMenu(new SimpleMenuProvider((id, inv, p) -> ChestMenu.sixRows(id, inv, new Load(f)),
                    Component.literal("Load")));
            case LOAD -> {
                if (t == null || c == null || !standing) return;
                TownState st = TownData.get(server).state(t.id());
                int room = c.capacity() - f.cargo.values().stream().mapToInt(Integer::intValue).sum();
                int took = st.take(TownState.item(a), Math.min(room, Math.max(0, amount)));
                if (took > 0) {
                    f.cargo.merge(a, took, Integer::sum);
                    if (isRail(f)) f.consist = Consist.of(f.cargo);
                    else v.setModel(units(f, mine).get(0));      // the load shows
                    TownService.sync(server, t, st);
                    player.displayClientMessage(Component.literal("Loaded " + took + " " + TownState.item(a).getDescription().getString()), true);
                }
            }
            case UNLOAD -> {
                if (t == null || !standing) return;
                TownState st = TownData.get(server).state(t.id());
                int moved = 0;
                for (var it = f.cargo.entrySet().iterator(); it.hasNext(); ) {
                    var e = it.next();
                    int added = st.add(TownState.item(e.getKey()), e.getValue());
                    moved += added;
                    if (added >= e.getValue()) it.remove();
                    else e.setValue(e.getValue() - added);
                }
                if (isRail(f)) f.consist = Consist.of(f.cargo);
                else v.setModel(units(f, mine).get(0));
                TownService.sync(server, t, st);
                player.displayClientMessage(Component.literal("Unloaded " + moved + " items into " + t.name()), true);
            }
            case PARK -> {
                if (t == null || !standing) return;
                TownState st = TownData.get(server).state(t.id());
                f.cargo.forEach((k, n) -> st.stockpile.merge(k, n, Integer::sum));
                TownService.sync(server, t, st);
                w.freight.remove(f);
                for (Entity p : new ArrayList<>(v.getPassengers())) p.stopRiding();
                if (!isRail(f)) v.discard();                     // trains: Convoys clears the cars
                player.displayClientMessage(Component.literal("Parked at " + t.name()), true);
            }
            default -> {}
        }
        LogisticsService.changed();
    }

    /** /octocraft ship drive: a ship for the player at a quay, outside any town's fleet */
    /** the carrier of a combat vehicle's record: "unit:" + its model */
    public static final String UNIT = "unit:";

    /** a combat vehicle of the given model, parked beside the player, theirs to climb into and drive */
    public static boolean testUnit(ServerPlayer player, String model) {
        if (!VehicleSizes.has(model)) return false;
        ServerLevel level = player.serverLevel();
        WorldSnapshot w = OctoWorldData.get(level.getServer()).state;
        Nation mine = w.nationOf(player.getUUID());
        double[] look = {-Math.sin(Math.toRadians(player.getYRot())), Math.cos(Math.toRadians(player.getYRot()))};
        float L = VehicleSizes.get(model).length();
        double dist = L / 2 + 3;
        double x = player.getX() + look[0] * dist, z = player.getZ() + look[1] * dist;
        Supply.Tank tank = Supply.tank(model);
        return spawnUnit(level, mine == null ? player.getUUID() : mine.id, UUID.randomUUID(), model, x, z, player.getYRot() + 90,
                new LinkedHashMap<>(Gunnery.issue(model)), tank == null ? -1 : tank.cans()) != null;   // side-on to the player
    }

    /**
     * a single vehicle for a player to drive (a "unit": a field gun, a wagon, a warship) standing on the ground at
     * (x, z), its load and coal (-1 none) as given; owned by {@code owner} (a nation, or a player without one)
     */
    /** the warship classes drawn in each culture's own design (tools/blender_warships.py CULTURES) */
    private static final java.util.Set<String> NAVY_DESIGNS =
            java.util.Set.of("ship_clipper", "ship_steam_clipper", "ship_man_of_war", "ship_ironclad", "ship_frigate", "ship_monitor", "ship_steam_corvette",
                    "ship_steel_steamer", "ship_torpedo_cruiser", "ship_battleship", "ship_submarine", "ship_dreadnought", "ship_destroyer", "ship_troopship");

    public static VehicleEntity spawnUnit(ServerLevel level, UUID owner, UUID home, String model, double x, double z, float yaw,
                                   Map<String, Integer> cargo, double fuel) {
        long now = level.getGameTime(), p = dev.octocraft.world.Route.pack((int) Math.floor(x), (int) Math.floor(z));
        Freight f = new Freight(UUID.randomUUID(), owner, home, home, UNIT + model, 1, Freight.PLAYER, new LinkedHashMap<>(cargo),
                new long[] {p, p}, now, now + 1, false);
        f.frozen = 0;
        f.boarded = true;
        f.fuel = fuel;
        VehicleEntity v = ModEntities.VEHICLE.get().create(level);
        if (v == null) return null;
        WorldSnapshot ws = OctoWorldData.get(level.getServer()).state;
        ws.freight.add(f);
        v.setModel(model);
        if (NAVY_DESIGNS.contains(model)) {                     // a warship in her own navy's design
            Nation n = ws.nations.containsKey(owner) ? ws.nations.get(owner) : ws.nationOf(owner);
            if (n != null) v.setSkin(n.culture);
            var cls = dev.octocraft.war.navy.ShipClass.byItem(model.substring(5));
            if (cls != null) {                                  // her name on a tag over her, in her navy's style
                v.setCustomName(net.minecraft.network.chat.Component.literal(n == null
                        ? dev.octocraft.war.navy.ShipNames.pick(null, cls, java.util.Set.of(), new java.util.Random())
                        : dev.octocraft.war.navy.ShipNames.next(ws, n.id, cls, new java.util.Random())));
                v.setCustomNameVisible(true);
            }
        }
        v.link(f.id, 0);
        v.setDriven(true);
        v.refreshAmmo(f);
        level.getChunk((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);     // the height of ground not loaded is the bottom of the world
        int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
        v.moveTo(x, top, z, yaw, 0);
        level.addFreshEntity(v);
        LogisticsService.changed();
        return v;
    }

    public static void testShip(ServerPlayer player, BlockPos quay, String culture) {
        ServerLevel level = player.serverLevel();
        WorldSnapshot w = OctoWorldData.get(level.getServer()).state;
        Nation mine = w.nationOf(player.getUUID());
        long now = level.getGameTime(), p = dev.octocraft.world.Route.pack(quay.getX(), quay.getZ());
        Freight f = new Freight(UUID.randomUUID(), mine == null ? player.getUUID() : mine.id, UUID.randomUUID(), UUID.randomUUID(), "ship", 1,
                Freight.PLAYER, new LinkedHashMap<>(), new long[] {p, p}, now, now + 1, false);
        if (culture != null) f.culture = culture;
        f.frozen = 0;
        f.boarded = true;
        w.freight.add(f);
        VehicleEntity v = ModEntities.VEHICLE.get().create(level);
        if (v == null) return;
        v.setModel(units(f, mine).get(0));
        v.link(f.id, 0);
        v.setDriven(true);
        float yaw = 0;
        long[] ch = dev.octocraft.logistics.Harbour.channel(level, quay);
        if (ch != null && ch.length > 1) yaw = (float) Math.toDegrees(Math.atan2(-(dev.octocraft.world.Route.x(ch[1]) - quay.getX()),
                dev.octocraft.world.Route.z(ch[1]) - quay.getZ()));
        v.moveTo(quay.getX() + 0.5, afloat(level, quay.getX() + 0.5, quay.getZ() + 0.5), quay.getZ() + 0.5, yaw, 0);
        level.addFreshEntity(v);
        LogisticsService.changed();
    }

    /** takes a vehicle out of a town's fleet: b = carrier, or "train|destination town" */
    private static void take(ServerPlayer player, Nation mine, String townId, String b) {
        ServerLevel level = player.serverLevel();
        MinecraftServer server = level.getServer();
        WorldSnapshot w = OctoWorldData.get(server).state;
        UUID tid;
        try { tid = UUID.fromString(townId); } catch (IllegalArgumentException e) { return; }
        var town = OctoWorld.get(server).town(tid);
        if (town.isEmpty() || !mine.id.equals(town.get().nation())) return;
        String[] parts = b.split("\\|");
        Defs.Carrier c = Defs.CARRIERS.server().get(parts[0]);
        if (c == null) return;
        TownState st = TownData.get(server).state(tid);
        var stop = stand(level, st, c);
        if (stop == null && c.mode().equals("sea") && LogisticsService.terminal(st, c.terminal()) != null) {
            player.displayClientMessage(Component.literal("The port in " + town.get().name() + " isn't by deep water"), true);
            return;
        }
        if (stop == null) { player.displayClientMessage(Component.literal("No terminal for " + c.name().toLowerCase() + "s here"), true); return; }
        if (Math.hypot(stop.getX() - player.getX(), stop.getZ() - player.getZ()) > (c.mode().equals("sea") ? 80 : 48)) {
            player.displayClientMessage(Component.literal("Go to the " + c.name().toLowerCase() + " terminal in " + town.get().name() + " first"), true);
            return;
        }
        if (!LogisticsService.known(w, mine.id, parts[0], c)) return;
        if (!c.vehicle().isEmpty() && LogisticsService.fleet(st, c) == 0) {
            player.displayClientMessage(Component.literal(town.get().name() + " has no " + c.name().toLowerCase() + "s: the foundry builds them"), true);
            return;
        }
        if (LogisticsService.fleet(st, c) - LogisticsService.busy(w, tid, parts[0]) <= 0) {
            player.displayClientMessage(Component.literal("All of " + town.get().name() + "'s " + c.name().toLowerCase() + "s are out"), true);
            return;
        }
        long now = level.getGameTime();
        if (c.mode().equals("rail")) {
            if (parts.length < 2) return;
            UUID dest;
            try { dest = UUID.fromString(parts[1]); } catch (IllegalArgumentException e) { return; }
            long[] path = LogisticsService.trainRoute(server, mine.id, st, TownData.get(server).state(dest));
            if (path == null) { player.displayClientMessage(Component.literal("The stations aren't connected by railway"), true); return; }
            Freight f = new Freight(UUID.randomUUID(), mine.id, tid, dest, parts[0], 1, Freight.PLAYER, new LinkedHashMap<>(), path, now, now + 1, false);
            f.boarded = true;
            double len = 0;
            for (String m : units(f, mine)) len += VehicleSizes.get(m).length();
            f.drivePos = Math.min(new PathWalk(path).length, len + 1);
            f.frozen = 0;
            w.freight.add(f);
            player.displayClientMessage(Component.literal("Your train is waiting at the station: climb onto the engine. W: throttle, S: brake / reverse."), false);
        } else {
            long p = dev.octocraft.world.Route.pack(stop.getX(), stop.getZ());
            if (!c.vehicle().isEmpty() && c.fuel().isPresent()) {       // filled up at the yard
                if (st.count(c.fuel().get()) < TANK) {
                    player.displayClientMessage(Component.literal("Filling its tank takes " + TANK + " petrol: " + town.get().name() + " hasn't that much"), true);
                    return;
                }
                st.take(c.fuel().get(), TANK);
            }
            Freight f = new Freight(UUID.randomUUID(), mine.id, tid, tid, parts[0], 1, Freight.PLAYER, new LinkedHashMap<>(), new long[] {p, p}, now, now + 1, false);
            f.frozen = 0;
            f.boarded = true;
            w.freight.add(f);
            VehicleEntity v = ModEntities.VEHICLE.get().create(level);
            if (v == null) return;
            v.setModel(units(f, mine).get(0));
            v.link(f.id, 0);
            v.setDriven(true);
            boolean ship = c.mode().equals("sea");
            double y = ship ? afloat(level, stop.getX() + 0.5, stop.getZ() + 0.5)
                    : level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, stop.getX(), stop.getZ());
            // facing away from the building, towards the road (ships: along the channel out to sea)
            BlockPos mid = null;
            for (var bld : st.buildings) if (bld.complete && bld.type.equals(c.terminal())) { mid = dev.octocraft.town.Hauling.door(st, bld); break; }
            float yaw = mid == null ? 0 : (float) Math.toDegrees(Math.atan2(-(stop.getX() - mid.getX()), stop.getZ() - mid.getZ()));
            if (ship) {
                long[] ch = dev.octocraft.logistics.Harbour.channel(level, stop);
                if (ch != null && ch.length > 1) {
                    double dx = dev.octocraft.world.Route.x(ch[1]) - stop.getX(), dz = dev.octocraft.world.Route.z(ch[1]) - stop.getZ();
                    yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
                }
            }
            v.moveTo(stop.getX() + 0.5, y, stop.getZ() + 0.5, yaw, 0);
            level.addFreshEntity(v);
            player.displayClientMessage(Component.literal(ship ? "Your ship lies at the quay. Board her and right-click to take the helm; "
                    + "sneak + right-click to load." : "Your " + c.name().toLowerCase() + " is at the " + c.name().toLowerCase()
                    + " terminal. Right-click to drive, sneak + right-click to load."), false);
        }
        LogisticsService.changed();
    }

    private Convoys() {}
}
