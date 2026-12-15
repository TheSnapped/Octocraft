package dev.octocraft.war;

import dev.octocraft.vehicle.Convoys;
import dev.octocraft.vehicle.Emplacements;
import dev.octocraft.vehicle.Gunnery;
import dev.octocraft.vehicle.Supply;
import dev.octocraft.vehicle.VehicleEntity;
import dev.octocraft.vehicle.VehicleSizes;
import dev.octocraft.world.Freight;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Relation;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * A division's armour and guns, shown near a player along with its soldiers ({@link Soldiers}): real vehicles with
 * AI crews. They keep station behind the soldiers' line, lay their guns on the nearest enemy they can see (armour-
 * piercing at vehicles, high explosive and the coaxial machine gun at men) and fire from their own load. A vehicle
 * wrecked costs the division its share of equipment. They go when the soldiers pack up; a player of the nation may
 * climb in and take one over (its crew stops while he does).
 */
public final class DivisionVehicles {
    /** most vehicles a division shows */
    public static int MAX_VEHICLES = 6;
    /** blocks: how far the crews look for targets */
    public static double RANGE = 220;
    /** blocks a second a vehicle keeps station at */
    public static double STATION_SPEED = 5;

    /** equipment items a division can show as a vehicle */
    private static final List<String> SHOWN = List.of("field_gun");
    /** most landing boats a division shows to carry its soldiers ashore */
    public static int MAX_TRANSPORTS = 4;
    /** blocks between vehicles in a march column */
    public static double COLUMN_GAP = 14;

    /**
     * transport: a boat the soldiers ride in to the beach (slot counts the transports alone); load: for the supply
     * company's wagon, the ammunition, shells and bread it set out with (0 for the rest)
     */
    private record Live(VehicleEntity v, UUID freight, int slot, double share, boolean transport, int load, VehicleEntity tows) {
        Live(VehicleEntity v, UUID freight, int slot, double share, boolean transport) { this(v, freight, slot, share, transport, 0, null); }
        Live(VehicleEntity v, UUID freight, int slot, double share, boolean transport, int load) { this(v, freight, slot, share, transport, load, null); }
        boolean hub() { return load > 0; }
        boolean tractor() { return tows != null; }
    }

    /** blocks a gun's crew manhandles it; further than this it waits for its lorry to hitch up and tow it */
    public static double MANHANDLE = 16;
    /** blocks a second the crew shifts a gun by hand */
    public static double HAND_SPEED = 1.5;

    /** what a supply hub hands out from the division's load */
    private static final List<String> HUB_ITEMS = List.of("octocraft:small_arms_ammo", "octocraft:artillery_shells", "minecraft:bread");

    private static final Map<UUID, List<Live>> LIVE = new HashMap<>();
    private static final Map<Integer, Entity> TARGET = new HashMap<>();

    private DivisionVehicles() {}

    static void unpack(ServerLevel level, WorldSnapshot w, Division d) {
        if (LIVE.containsKey(d.id)) return;
        Nation n = w.nations.get(d.nation);
        String culture = n == null ? "german" : n.culture;
        List<String> kinds = new ArrayList<>();
        int total = 0;
        for (String slot : d.slots) {
            UnitType u = UnitType.get(slot.startsWith("+") ? slot.substring(1) : slot);
            if (u == null) continue;
            for (var e : u.equipment().entrySet()) {
                total += e.getValue();
                String item = e.getKey().replaceFirst("^octocraft:", "");
                if (!SHOWN.contains(item)) continue;
                for (int i = 0; i < e.getValue(); i++) kinds.add(item);
            }
        }
        kinds.sort(Comparator.comparingInt(SHOWN::indexOf));
        List<Live> out = new ArrayList<>();
        LIVE.put(d.id, out);
        int show = Math.min(MAX_VEHICLES, (int) Math.round(kinds.size() * Math.max(0, d.equipment)));
        // each shown vehicle stands for this share of the division's whole equipment (rifles, horses and all)
        double share = show <= 0 ? 1.0 / Math.max(1, total) : (double) kinds.size() / show / Math.max(1, total);
        if (d.afloat()) { unpackAfloat(level, d, culture, kinds, show, share, out); return; }
        for (int i = 0; i < show; i++) {
            String item = kinds.get(i);
            String model = Supply.modelFor(Supply.VEHICLE_ITEMS.get(item), culture);
            if (model == null || !VehicleSizes.has(model)) continue;
            double[] at = station(d, i, show);
            Supply.Tank tank = Supply.tank(model);
            VehicleEntity v = Convoys.spawnUnit(level, d.nation, d.home, model, at[0], at[1], d.facing,
                    new LinkedHashMap<>(Gunnery.issue(model)), tank == null ? -1 : tank.cans());
            if (v == null) continue;
            Freight f = Convoys.freight(level.getServer(), v.freightId());
            if (f != null) f.shown = true;
            out.add(new Live(v, v.freightId(), i, share, false));
            if (Emplacements.towed(model)) tractor(level, d, culture, v, i, out);
        }
        // the infantry marches; the supply company's wagon carries what the division has left of its load and, halted,
        // serves as a hub
        if (has(d, "supply_company")) {
            String model = "horse_wagon_loaded";                           // the supply company's wagon
            Map<String, Integer> cargo = new LinkedHashMap<>();
            int load = 0;
            for (var e : Logistics.fullLoad(d).entrySet()) {
                if (!HUB_ITEMS.contains(e.getKey())) continue;
                int k = (int) Math.floor(e.getValue() * Math.max(0, d.supply));
                if (k <= 0) continue;
                cargo.put(e.getKey(), k);
                load += k;
            }
            if (load > 0 && VehicleSizes.has(model)) {
                double[] at = hubStation(d, 0);
                Supply.Tank tank = Supply.tank(model);
                VehicleEntity v = Convoys.spawnUnit(level, d.nation, d.home, model, at[0], at[1], d.facing, cargo, tank == null ? -1 : tank.cans());
                if (v != null) {
                    Freight f = Convoys.freight(level.getServer(), v.freightId());
                    if (f != null) f.shown = true;
                    out.add(new Live(v, v.freightId(), 0, share, false, load));
                }
            }
        }
    }

    // ------------------------------------------------------------------ landing craft (see war/navy/Landings)

    public static String LCVP = "ship_longboat", LCT = "ship_flatboat";     // the landing boat, the horse and gun flatboat
    /** blocks apart the craft go in, abreast */
    public static double LANE = 14;
    /** craft that have landed their division and are pulling off: discarded at the given game time */
    private static final Map<VehicleEntity, Long> RETIRING = new HashMap<>();

    /**
     * a division going ashore: its men in LCVPs (36 a boat) abreast in the first wave, its armour aboard LCTs in the
     * second, all from where the division is now (the water off the beach)
     */
    private static void unpackAfloat(ServerLevel level, Division d, String culture, List<String> kinds, int show, double share, List<Live> out) {
        if (!VehicleSizes.has(LCVP)) return;
        double bx = d.landing[0], bz = d.landing[1];
        double dx = bx - d.x, dz = bz - d.z, len = Math.max(1, Math.hypot(dx, dz));
        double ux = dx / len, uz = dz / len;                         // toward the beach
        float yaw = (float) Math.toDegrees(Math.atan2(uz, ux)) - 90;
        // they set off from open water: back from where the division has got to until there is sea under them
        for (int k = 0; k < 40 && !sea(level, d.x - ux * 6, d.z - uz * 6); k++) { d.x -= ux * 3; d.z -= uz * 3; }
        d.x -= ux * 6;
        d.z -= uz * 6;
        int men = Soldiers.count(d);
        int seats = VehicleSizes.get(LCVP).seats().length;
        int boats = Math.max(1, Math.min(MAX_TRANSPORTS, (men + seats - 1) / seats));
        for (int t = 0; t < boats; t++) {
            double across = (t - (boats - 1) / 2.0) * LANE;
            VehicleEntity v = Convoys.spawnUnit(level, d.nation, d.home, LCVP, d.x - uz * across, d.z + ux * across, yaw, new LinkedHashMap<>(), -1);
            if (v == null) continue;
            Freight f = Convoys.freight(level.getServer(), v.freightId());
            if (f != null) f.shown = true;
            out.add(new Live(v, v.freightId(), t, 0, true));
        }
        // flatboats 30 blocks astern of the boats: two guns to each, then the horse, ten to each (and a mounted general)
        int gunBoats = VehicleSizes.has(LCT) ? (show + 1) / 2 : 0;
        int horses = Soldiers.armCount(d.id, Drill.Arm.HORSE) + Commanders.ridingWith(level.getServer(), d.id);
        int horseBoats = VehicleSizes.has(LCT) ? (horses + HORSES - 1) / HORSES : 0;
        int lcts = gunBoats + horseBoats;
        for (int c = 0; c < lcts; c++) {
            double across = (c - (lcts - 1) / 2.0) * LANE * 1.6;
            double cx = d.x - ux * 30 - uz * across, cz = d.z - uz * 30 + ux * across;
            VehicleEntity craft = Convoys.spawnUnit(level, d.nation, d.home, LCT, cx, cz, yaw, new LinkedHashMap<>(), -1);
            if (craft == null) continue;
            Freight f = Convoys.freight(level.getServer(), craft.freightId());
            if (f != null) f.shown = true;
            out.add(new Live(craft, craft.freightId(), boats + c, 0, c >= gunBoats));
            if (c >= gunBoats) continue;
            double room = craft.size().length() / 2 - 1.5;           // the deck ends short of her bow and stern
            for (int k = 0; k < 2 && c * 2 + k < show; k++) {
                int i = c * 2 + k;
                String model = Supply.modelFor(Supply.VEHICLE_ITEMS.get(kinds.get(i)), culture);
                if (model == null || !VehicleSizes.has(model)) continue;
                // forward of the wheelhouse, one behind the other, each wholly on her deck (a flatboat is 17 m: a gun
                // set further forward than her bow went into the sea)
                double half = VehicleSizes.get(model).length() / 2;
                double along = k == 0 ? Math.min(10, room - half) : Math.max(-(room - half), Math.min(1, room - half - half * 2 - 1.5));
                Supply.Tank tank = Supply.tank(model);
                VehicleEntity v = Convoys.spawnUnit(level, d.nation, d.home, model, cx + ux * along, cz + uz * along, yaw,
                        new LinkedHashMap<>(Gunnery.issue(model)), tank == null ? -1 : tank.cans());
                if (v == null) continue;
                v.lashedTo = craft;
                v.lashedAt = along;
                v.moveTo(cx + ux * along, craft.deckY(along), cz + uz * along, yaw, 0);
                Freight vf = Convoys.freight(level.getServer(), v.freightId());
                if (vf != null) vf.shown = true;
                out.add(new Live(v, v.freightId(), i, share, false));
            }
        }
    }

    private static boolean sea(ServerLevel level, double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz) - 1;
        return level.getFluidState(new net.minecraft.core.BlockPos(bx, y, bz)).is(net.minecraft.tags.FluidTags.WATER);
    }

    /** the craft's way in: steer each for its stretch of the beach; the armour drives off an LCT once she is aground */
    private static void craftStation(Division d, Live x, List<Live> all) {
        VehicleEntity v = x.v;
        double bx = d.landing[0], bz = d.landing[1];
        double ux = bx - d.x, uz = bz - d.z, len = Math.hypot(ux, uz);
        float yaw = (float) Math.toRadians(d.facing);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);               // the way in (the division faces the beach)
        if (len > 1) { fx = ux / len; fz = uz / len; }
        if (v.beachCraft()) {
            if (v.beached()) return;
            int boats = 0, lcts = 0, mine = 0;
            for (Live o : all) {
                if (!o.v.beachCraft()) continue;
                boolean lct = o.v.model().equals(LCT);
                if (o == x) mine = lct ? lcts : boats;
                if (lct) lcts++; else boats++;
            }
            boolean lct = v.model().equals(LCT);
            int n = lct ? lcts : boats;
            double across = (mine - (n - 1) / 2.0) * LANE * (lct ? 1.6 : 1);
            // a point well up the beach: she runs on until her forefoot takes the sand
            v.ai().goal(bx - fz * across + fx * 30, bz + fx * across + fz * 30, 0.26);
            return;
        }
        // a vehicle aboard an LCT: it sits still until she is aground, then drives off up the beach
        if (lashed(v)) return;
        VehicleEntity ship = v.shipUnder();
        if (ship != null && !ship.beached()) {                         // still afloat: any old way up the beach is forgotten
            v.getPersistentData().remove("oc_up_x");
            v.getPersistentData().remove("oc_up_z");
            v.ai().release();
            return;
        }
        double up = 14 + x.slot % 2 * 8;
        if (VehicleSizes.emplaced(v.model()) && v.level() instanceof ServerLevel level) {
            // a gun: run down the ramp and dragged up the beach by its crew, over the ground as it is
            Vec3 goal = v.getPersistentData().contains("oc_up_x")
                    ? new Vec3(v.getPersistentData().getDouble("oc_up_x"), 0, v.getPersistentData().getDouble("oc_up_z"))
                    : new Vec3(v.getX() + fx * up, 0, v.getZ() + fz * up);
            v.getPersistentData().putDouble("oc_up_x", goal.x);
            v.getPersistentData().putDouble("oc_up_z", goal.z);
            double dx = goal.x - v.getX(), dz = goal.z - v.getZ(), dist = Math.hypot(dx, dz);
            if (dist < 1) return;
            double step = Math.min(dist, HAND_SPEED / 20);
            double nx = v.getX() + dx / dist * step, nz = v.getZ() + dz / dist * step;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(nx), (int) Math.floor(nz));
            if (y - standing(level, v) > MAX_STEP) return;               // a sea wall or a cliff: it stays below
            double ny = ship != null ? Math.max(y, v.getY()) : y;        // along her deck to the ramp, not through it
            v.moveTo(nx, ny, nz, v.getYRot(), 0);
            return;
        }
        v.ai().goal(v.getX() + fx * up, v.getZ() + fz * up, STATION_SPEED / 20);
    }

    /** horsemen to a flatboat */
    private static final int HORSES = 10;

    /**
     * a gun in a landing craft: held fast to its place on her deck, however she moves, until her ramp is down; then
     * run forward along the deck, over the bow and onto the ground beyond. False once it is off her.
     */
    private static boolean lashed(VehicleEntity v) {
        VehicleEntity craft = v.lashedTo;
        if (craft == null) return false;
        if (craft.isRemoved() || craft.wrecked()) { v.lashedTo = null; return false; }
        double[] f = craft.forward();
        double bow = craft.size().length() / 2, half = v.size().length() / 2;
        if (craft.beached()) v.lashedAt += HAND_SPEED / 20;
        double x = craft.getX() + f[0] * v.lashedAt, z = craft.getZ() + f[1] * v.lashedAt, y = craft.deckY(v.lashedAt);
        if (v.lashedAt > bow) {                                          // over the ramp: down (or up) to the ground
            int g = v.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
            double t = Math.min(1, (v.lashedAt - bow) / half);
            y = y + (g - y) * t;
        }
        v.moveTo(x, y, z, craft.getYRot(), 0);
        v.setDeltaMovement(0, 0, 0);
        if (v.lashedAt > bow + half + 0.5) {
            v.lashedTo = null;
            v.getPersistentData().remove("oc_up_x");
            v.getPersistentData().remove("oc_up_z");
        }
        return true;
    }

    /**
     * where a landing division is: the craft's centre while they are all afloat, the beach once the first is aground;
     * [2] is 1 when every LCVP is aground and empty (the landing is done), else 0. Null with no craft.
     */
    public static double[] landingProgress(Division d) {
        List<Live> l = LIVE.get(d.id);
        if (l == null) return null;
        double sx = 0, sz = 0;
        int n = 0, done = 0;
        boolean aground = false;
        for (Live x : l) {
            if (!x.v.beachCraft() || x.v.isRemoved()) continue;
            sx += x.v.getX(); sz += x.v.getZ(); n++;
            if (x.v.beached()) aground = true;
            // unloaded: aground with nobody in her well and no vehicle left on her deck (or knocked out)
            boolean cargo = false;
            for (Live o : l) if (!o.v.beachCraft() && !o.v.isRemoved() && o.v.shipUnder() == x.v) cargo = true;
            if (x.v.wrecked() || x.v.beached() && x.v.getPassengers().isEmpty() && !cargo || heldUp(x.v)) done++;
        }
        if (n == 0) return null;
        if (aground || done == n) return new double[] {d.landing[0], d.landing[1], done == n ? 1 : 0};
        return new double[] {sx / n, sz / n, 0};
    }

    /** where each landing craft was and since when (game time): one that hasn't moved for a while is held up */
    private static final Map<Integer, double[]> STALL = new HashMap<>();
    /** seconds a craft may lie stopped off a shore she can't beach on (a cliff, a sea wall) before the landing goes ahead */
    public static int HELD_UP_SECONDS = 15;

    /** a craft stopped, not aground, for HELD_UP_SECONDS: the shore there won't take her (called once a second) */
    private static boolean heldUp(VehicleEntity v) {
        if (v.beached()) { STALL.remove(v.getId()); return false; }
        long now = v.level().getGameTime();
        double[] s = STALL.get(v.getId());
        if (s == null || Math.hypot(v.getX() - s[0], v.getZ() - s[1]) > 1.0) {
            STALL.put(v.getId(), new double[] {v.getX(), v.getZ(), now});
            return false;
        }
        return now - (long) s[2] >= HELD_UP_SECONDS * 20L;
    }

    /** the division is ashore: its craft back off the beach and go (the armour they brought stays with it) */
    public static void landed(MinecraftServer server, Division d) {
        List<Live> l = LIVE.get(d.id);
        if (l == null) return;
        long now = server.overworld().getGameTime();
        WorldSnapshot w = OctoWorldData.get(server).state;
        // vehicles still on the deck of a craft that never beached (a cliff, rocks) can't climb ashore: they stay aboard
        // and go back with the fleet; the division keeps them on its books and shows them again later
        for (Iterator<Live> it = l.iterator(); it.hasNext(); ) {
            Live x = it.next();
            VehicleEntity deck = x.v.shipUnder();
            if (x.v.beachCraft() || x.v.isRemoved() || x.v.wrecked() || deck == null || !deck.beachCraft() || deck.beached()) continue;
            it.remove();
            TARGET.remove(x.v.getId());
            settle(server, d, x, false);
            x.v.ejectPassengers();
            x.v.discard();
            w.freight.removeIf(f -> f.id.equals(x.freight));
        }
        // a gun still on the deck of a craft that is aground when the time is up: straight down her ramp
        for (Live x : l) {
            VehicleEntity craft = x.v.lashedTo;
            if (craft == null) continue;
            if (x.v.level() instanceof ServerLevel level && craft.beached()) {
                double[] f = craft.forward();
                double off = craft.size().length() / 2 + x.v.size().length() + x.slot % 2 * 4;
                double gx = craft.getX() + f[0] * off, gz = craft.getZ() + f[1] * off;
                x.v.moveTo(gx, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(gx), (int) Math.floor(gz)), gz, craft.getYRot(), 0);
            }
            x.v.lashedTo = null;
        }
        // the limbers and teams come ashore with their guns
        if (server.overworld() instanceof ServerLevel level) {
            Nation n = w.nations.get(d.nation);
            for (Live x : new ArrayList<>(l))
                if (!x.v.beachCraft() && !x.v.isRemoved() && Emplacements.towed(x.v.model()) && l.stream().noneMatch(o -> o.tows == x.v))
                    tractor(level, d, n == null ? "german" : n.culture, x.v, x.slot, l);
        }
        for (Iterator<Live> it = l.iterator(); it.hasNext(); ) {
            Live x = it.next();
            if (!x.v.beachCraft()) continue;
            it.remove();
            if (x.v.isRemoved() || x.v.wrecked()) continue;
            if (!x.v.beached() && x.v.level() instanceof ServerLevel level) {
                // the craft never found a beach (a cliff, rocks): the men climb up the shore with ropes and ladders
                // rather than being left in the sea; they come up at their places, a little scattered
                for (var e : new ArrayList<>(x.v.getPassengers())) {
                    if (!(e instanceof SoldierEntity se)) continue;
                    se.stopRiding();
                    double[] at = Soldiers.placeOf(d, se.slot, Soldiers.count(d.id));
                    int y = Soldiers.standY(level, (int) Math.floor(at[0]), (int) Math.floor(at[1]));
                    se.teleportTo(at[0], y, at[1]);
                }
            }
            x.v.ejectPassengers();
            x.v.setBeached(false);
            double yaw = Math.toRadians(x.v.getYRot());
            x.v.ai().goal(x.v.getX() + Math.sin(yaw) * 80, x.v.getZ() - Math.cos(yaw) * 80, 0.2);   // astern, back out to sea
            RETIRING.put(x.v, now + 20 * 25);
            STALL.remove(x.v.getId());
        }
    }

    /** retiring craft go astern off the beach, turn and are gone */
    private static void retire(long now) {
        for (var it = RETIRING.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            VehicleEntity v = e.getKey();
            if (v.isRemoved()) { it.remove(); continue; }
            if (now >= e.getValue()) {
                v.ejectPassengers();
                v.discard();
                UUID fid = v.freightId();
                if (fid != null && v.getServer() != null) OctoWorldData.get(v.getServer()).state.freight.removeIf(f -> f.id.equals(fid));
                it.remove();
            }
        }
    }

    /** a towed gun's limber and team (its prime mover): parked behind the gun, or hitched to it already on the march */
    private static void tractor(ServerLevel level, Division d, String culture, VehicleEntity gun, int slot, List<Live> out) {
        String model = VehicleSizes.has("horse_wagon_limber") ? "horse_wagon_limber" : "horse_wagon";   // the limber and its team
        if (!VehicleSizes.has(model)) return;
        double yaw = Math.toRadians(d.facing), fx = -Math.sin(yaw), fz = Math.cos(yaw);
        double ahead = d.mounted ? VehicleSizes.get(model).length() / 2 + gun.size().length() + 0.3 : -12;
        Supply.Tank tank = Supply.tank(model);
        VehicleEntity v = Convoys.spawnUnit(level, d.nation, d.home, model, gun.getX() + fx * ahead, gun.getZ() + fz * ahead, d.facing,
                new LinkedHashMap<>(), tank == null ? -1 : tank.cans());
        if (v == null) return;
        Freight f = Convoys.freight(level.getServer(), v.freightId());
        if (f != null) f.shown = true;
        if (d.mounted) gun.towedBy = v.getUUID();                      // limbered up for the march
        out.add(new Live(v, v.freightId(), slot, 0, false, 0, gun));
    }

    /**
     * a gun's lorry: when its gun has to go further than the crew can manhandle it, it drives up, hitches the gun and
     * tows it to its new place (the gun trailing behind, Emplacements.tow), unhitches near it and parks behind
     */
    private static void tractorStation(ServerLevel level, Division d, Live x, List<Live> all) {
        VehicleEntity v = x.v, gun = x.tows;
        double yaw = Math.toRadians(d.facing), fx = -Math.sin(yaw), fz = Math.cos(yaw);
        int n = 0;
        for (Live o : all) if (!o.transport && !o.tractor() && !o.hub()) n++;
        double[] gs = station(d, x.slot, Math.max(n, x.slot + 1));
        boolean hitched = gun != null && v.getUUID().equals(gun.towedBy);
        if (gun == null || gun.isRemoved() || gun.wrecked()) {         // nothing to tow: it waits well back
            if (hitched) gun.towedBy = null;
            drive(v, gs[0] - fx * 30, gs[1] - fz * 30, d);
            return;
        }
        double gd = Math.hypot(gs[0] - gun.getX(), gs[1] - gun.getZ());
        boolean march = d.status == Division.Status.MOVING || d.status == Division.Status.RETREATING;
        // the drill (war.Drill): limbered guns stay hooked to their teams; unlimbered ones are unhooked and served
        boolean limbered = d.guns == Drill.Form.LIMBERED && Drill.mix(d).has(Drill.Arm.GUNS);
        // the team drives on past the mark by its own length, so that the gun behind it lands on it
        double lead = v.size().length() / 2 + gun.size().length() / 2 + 0.3, lx = gs[0] + fx * lead, lz = gs[1] + fz * lead;
        if (hitched && limbered && gd <= 60) { if (gd > 3) drive(v, lx, lz, d); else v.ai().halt(); return; }
        if (limbered && !march) {
            double hd = Math.hypot(gun.getX() - v.getX(), gun.getZ() - v.getZ());
            if (hd < v.size().length() / 2 + gun.size().length() + 3) { gun.towedBy = v.getUUID(); v.ai().halt(); }
            else drive(v, gun.getX(), gun.getZ(), d);
            return;
        }
        if (hitched && d.guns == Drill.Form.UNLIMBERED && !march) { gun.towedBy = null; v.ai().halt(); return; }
        if (gd > 60 && (hitched || Math.hypot(gun.getX() - v.getX(), gun.getZ() - v.getZ()) > 60)) {
            // fallen far behind: gun and team catch up together, out of sight, limbered up; only onto ground a team
            // could have reached from where the gun stands (never up a cliff), else they come on the slow way
            double ahead = v.size().length() / 2 + gun.size().length() / 2 + 0.3;
            double[] spot = catchUpSpot(level, gun, gs[0], gs[1]);
            if (spot != null) {
                int ty = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(spot[0] + fx * ahead), (int) Math.floor(spot[1] + fz * ahead));
                if (Math.abs(ty - spot[2]) > 1) ty = (int) spot[2];
                gun.moveTo(spot[0], spot[2], spot[1], d.facing, 0);
                v.moveTo(spot[0] + fx * ahead, ty, spot[1] + fz * ahead, d.facing, 0);
                v.ai().release();
                gun.towedBy = v.getUUID();
                return;
            }
        }
        if (hitched) {
            if (gd < MANHANDLE * 0.6 && !march) {                         // halted near its place: unhitch, the crew does the rest
                gun.towedBy = null;
                v.ai().halt();
            } else drive(v, lx, lz, d);
            return;
        }
        if (gd > MANHANDLE || march && gd > 8) {                          // the gun must move: go and hitch it
            double hd = Math.hypot(gun.getX() - v.getX(), gun.getZ() - v.getZ());
            if (hd < v.size().length() / 2 + gun.size().length() + 3) {
                gun.towedBy = v.getUUID();
                v.ai().halt();
            } else drive(v, gun.getX(), gun.getZ(), d);
            return;
        }
        drive(v, gun.getX() - fx * 12, gun.getZ() - fz * 12, d);         // parked behind its gun
    }

    /** blocks a vehicle or a hauled gun climbs in one step (a slab or a block; a cliff is more) */
    public static double MAX_STEP = 1.01;
    /** blocks it may drop in one step (a bank; not off a cliff) */
    public static double MAX_DROP = 3;

    /**
     * the height a vehicle's climb is measured from: where it stands, or the water's surface when it is in the sea or a
     * river (a gun that went over the side sinks to the bottom, but its crew wades it out at the surface: measured from
     * the sea bed, a shelving beach would have been a 3-block wall and the gun stayed in the sea for good)
     */
    static double standing(ServerLevel level, VehicleEntity v) {
        net.minecraft.core.BlockPos col = net.minecraft.core.BlockPos.containing(v.getX(), 0, v.getZ());
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, col.getX(), col.getZ());
        if (top > v.getY() && !level.getFluidState(col.atY(top - 1)).isEmpty()) return top;
        return v.getY();
    }

    /**
     * where a vehicle that has fallen far behind may reappear near (x, z): dry ground it could have got to over the
     * ground from where it is, a step at a time (never up a cliff, never off a ship's deck); null if there is none
     * (it then comes on the slow way). Looked for at most once a second for each vehicle.
     */
    static double[] catchUpSpot(ServerLevel level, VehicleEntity v, double x, double z) {
        if (v.shipUnder() != null) return null;                         // aboard a craft: it goes where she goes
        if ((level.getGameTime() + v.getId()) % 20 != 0) return null;
        for (int r = 0; r <= 20; r += 4) {
            int n = r == 0 ? 1 : 8;
            for (int k = 0; k < n; k++) {
                double a = Math.PI * 2 * k / n;
                double cx = x + Math.cos(a) * r, cz = z + Math.sin(a) * r;
                net.minecraft.core.BlockPos col = net.minecraft.core.BlockPos.containing(cx, 0, cz);
                if (!level.hasChunkAt(col)) continue;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, col.getX(), col.getZ());
                if (!level.getFluidState(col.atY(y - 1)).isEmpty()) continue;   // not into the water
                if (walkable(level, v.getX(), standing(level, v), v.getZ(), cx, cz)) return new double[] {cx, cz, y};
            }
        }
        return null;
    }

    /** can it get from (x0, y0, z0) to (x1, z1) over the ground in steps of at most MAX_STEP up and MAX_DROP down? */
    static boolean walkable(ServerLevel level, double x0, double y0, double z0, double x1, double z1) {
        double len = Math.hypot(x1 - x0, z1 - z0);
        int steps = (int) Math.ceil(len);
        double prev = y0;
        for (int i = 1; i <= steps; i++) {
            double t = i / (double) steps;
            net.minecraft.core.BlockPos col = net.minecraft.core.BlockPos.containing(x0 + (x1 - x0) * t, 0, z0 + (z1 - z0) * t);
            if (!level.hasChunkAt(col)) return false;
            int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, col.getX(), col.getZ());
            if (h - prev > MAX_STEP || prev - h > MAX_DROP) return false;
            prev = h;
        }
        return true;
    }

    private static void drive(VehicleEntity v, double x, double z, Division d) {
        double dist = Math.hypot(x - v.getX(), z - v.getZ());
        boolean moving = v.getPersistentData().getBoolean("oc_moving");
        boolean there = dist < (moving ? 3 : 5);
        v.getPersistentData().putBoolean("oc_moving", !there);
        double speed = d.mounted ? Math.max(STATION_SPEED, Field.speed(d, Field.Terrain.PLAINS) * 1.4) : STATION_SPEED;
        if (there) v.ai().halt();
        else v.ai().goal(x, z, speed / 20);
    }

    private static boolean has(Division d, String unit) {
        for (String slot : d.slots) if ((slot.startsWith("+") ? slot.substring(1) : slot).equals(unit)) return true;
        return false;
    }

    /** the supply lorry's place: at the tail of the column on the march, well back behind the line otherwise */
    private static double[] hubStation(Division d, int lorries) {
        double yaw = Math.toRadians(d.facing);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);
        double back = d.mounted ? 8 + lorries * COLUMN_GAP : 44;
        return new double[] {d.x - fx * back, d.z - fz * back};
    }

    /** fuel, ammunition and shells handed out from the hub lorry come off the division's supply (its full load is 1) */
    private static void settle(MinecraftServer server, Division d, Live x, boolean lost) {
        if (!x.hub()) return;
        Freight f = Convoys.freight(server, x.freight);
        int left = 0;
        if (f != null && !lost) for (String k : HUB_ITEMS) left += f.cargo.getOrDefault(k, 0);
        int full = Logistics.fullLoad(d).values().stream().mapToInt(Integer::intValue).sum();
        d.supply = Math.max(0, d.supply - (x.load - left) / (double) Math.max(1, full));
    }

    /** the men a transport carries: a squad, or fewer if it hasn't the seats */
    private static int capacity(VehicleEntity v) {
        if (v.beachCraft()) return v.size().seats().length;       // a landing craft: a platoon in her well
        return Math.min(Soldiers.SQUAD, v.size().seats().length);
    }

    /**
     * the transport soldier {@code slot} rides in while his division is mounted, or null (on foot, or no room): the
     * squads fill the transports in turn
     */
    public static VehicleEntity rideFor(UUID division, int slot) { return rideFor(division, slot, -1); }

    /** the same; {@code horse}: his number among the horsemen, who cross in flatboats with their mounts (-1: a man on foot) */
    public static VehicleEntity rideFor(UUID division, int slot, int horse) {
        List<Live> l = LIVE.get(division);
        if (l == null) return null;
        if (horse >= 0) {
            int k = horse / HORSES;
            for (Live x : l)
                if (x.transport && x.v.model().equals(LCT) && k-- == 0)
                    return x.v.isRemoved() || x.v.wrecked() || x.v.beached() ? null : x.v;
            return null;
        }
        int from = 0;
        for (Live x : l) {
            if (!x.transport || x.v.isRemoved() || x.v.wrecked() || x.v.getControllingPassenger() instanceof ServerPlayer) continue;
            if (x.v.model().equals(LCT)) continue;                       // the horse's
            int cap = capacity(x.v);
            if (slot >= from && slot < from + cap) return x.v.beachCraft() && x.v.beached() ? null : x.v;   // aground: down the ramp
            from += cap;
        }
        return null;
    }

    /** a transport's place: in column behind the division's point on the march, parked behind the line otherwise */
    private static double[] transportStation(Division d, int t, int n) {
        double yaw = Math.toRadians(d.facing);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw), rx = -Math.cos(yaw), rz = -Math.sin(yaw);
        double across, back;
        if (d.mounted) { across = 0; back = 8 + t * COLUMN_GAP; }
        else { across = (t - (n - 1) / 2.0) * 8; back = 30; }
        return new double[] {d.x + rx * across - fx * back, d.z + rz * across - fz * back};
    }

    static void pack(MinecraftServer server, UUID division) {
        List<Live> l = LIVE.remove(division);
        BATTERIES.remove(division);
        if (l == null) return;
        WorldSnapshot w = OctoWorldData.get(server).state;
        Division d = null;
        for (Division o : w.divisions) if (o.id.equals(division)) d = o;
        for (Live x : l) {
            TARGET.remove(x.v.getId());
            if (d != null) settle(server, d, x, false);
            if (x.v.wrecked()) continue;                            // the wreck stays where it burned
            x.v.ejectPassengers();
            x.v.discard();
            w.freight.removeIf(f -> f.id.equals(x.freight));
        }
    }

    /** blocks between guns in battery */
    public static double GUN_GAP = 8;

    /**
     * gun i of n's place: in battery, a straight line of guns wheel to wheel at {@link #GUN_GAP} on the division's
     * front (beside the foot, on the right wing, or the horse when there is no foot); in column behind one another
     * while they march limbered; ahead of the soldiers' column when the division rides
     */
    private static double[] station(Division d, int i, int n) {
        double yaw = Math.toRadians(d.facing);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw), rx = -Math.cos(yaw), rz = -Math.sin(yaw);
        int foot = Soldiers.armCount(d.id, Drill.Arm.FOOT), horse = Soldiers.armCount(d.id, Drill.Arm.HORSE);
        double wing = foot > 0 ? Drill.halfWidth(d, Drill.Arm.FOOT, foot) : horse > 0 ? Drill.halfWidth(d, Drill.Arm.HORSE, horse) : 0;
        double across, back;
        if (d.mounted) { across = 0; back = -12 - i * COLUMN_GAP; }
        else if (marching(d) && d.guns == Drill.Form.LIMBERED) {
            across = wing > 0 ? wing + Drill.WING : 0;
            back = i * COLUMN_GAP;
        } else {
            across = (i - (n - 1) / 2.0) * GUN_GAP + (wing > 0 ? wing + Drill.WING + (n - 1) / 2.0 * GUN_GAP : 0);
            back = 0;
        }
        return new double[] {d.x + rx * across - fx * back, d.z + rz * across - fz * back};
    }

    private static boolean marching(Division d) {
        return d.status == Division.Status.MOVING || d.status == Division.Status.RETREATING;
    }

    // ------------------------------------------------------------------ the gun crews and the battery's fire

    /** men to a gun's full crew; below MIN_CREW at the piece it can't be served; each man short costs SHORT_HAND ticks a round */
    public static int CREW = 5, MIN_CREW = 2, SHORT_HAND = 25;
    /** ticks between the guns of a volley (the ripple down the line), and the longest the ready guns wait for a slow one */
    public static int RIPPLE = 3, VOLLEY_WAIT = 60, VOLLEY_SOON = 90;

    /** how many guns a division shows (Soldiers.roster gives each its crew) */
    static int guns(Division d) {
        int k = 0;
        for (String slot : d.slots) {
            UnitType u = UnitType.get(slot.startsWith("+") ? slot.substring(1) : slot);
            if (u != null) k += u.equipment().getOrDefault("octocraft:field_gun", u.equipment().getOrDefault("field_gun", 0));
        }
        return Math.min(MAX_VEHICLES, (int) Math.round(k * Math.max(0, d.equipment)));
    }

    /**
     * a gunner's place at his gun. role: 0 rammer, 1 loader (either side of the muzzle), 2 the gunner laying it at the
     * trail, 3 the man on the lanyard, 4 the ammunition number; more men stand by behind. act: what he is doing
     */
    record CrewPost(double x, double z, float face, int role, int act) {}

    /** what a gunner is doing (synced to the client for his pose): not serving, standing to, ramming, laying, at the lanyard */
    public static final int ACT_NONE = 0, ACT_STAND = 1, ACT_RAM = 2, ACT_LAY = 3, ACT_LANYARD = 4;

    /** forward and right of the gun's middle, blocks */
    private static final double[][] POSTS = {{1.5, 1.45}, {1.1, -1.45}, {-2.5, 0.0}, {-1.5, 1.5}, {-4.2, -1.3}};

    private static List<VehicleEntity> battery(UUID division) {
        List<Live> l = LIVE.get(division);
        if (l == null) return List.of();
        List<VehicleEntity> out = new ArrayList<>();
        for (Live x : l)
            if (!x.transport && !x.tractor() && !x.hub() && !x.v.isRemoved() && !x.v.wrecked() && VehicleSizes.emplaced(x.v.model())) out.add(x.v);
        return out;
    }

    /** where the division's gunner number i serves, or null with no gun for him */
    static CrewPost crewPost(UUID division, int i) {
        List<VehicleEntity> guns = battery(division);
        if (guns.isEmpty()) return null;
        VehicleEntity v = guns.get(i % guns.size());
        if (v.getControllingPassenger() instanceof ServerPlayer || v.shipUnder() != null) return null;
        int role = i / guns.size();
        double[] f = v.forward();
        double fwd, right;
        int act = ACT_STAND;
        if (v.towedBy != null) {                                        // on the march: in file either side of the piece
            fwd = 1.2 - role / 2 * 1.5;
            right = role % 2 == 0 ? 1.7 : -1.7;
            f = new double[] {-f[0], -f[1]};                            // limbered up the muzzle trails: the way it goes
        } else if (role < POSTS.length) {
            fwd = POSTS[role][0];
            right = POSTS[role][1];
            long left = v.readyAt - v.level().getGameTime();
            act = role == 0 ? (left > 25 ? ACT_RAM : ACT_STAND) : role == 2 ? ACT_LAY : role == 3 && left <= 25 ? ACT_LANYARD : ACT_STAND;
        } else {                                                        // spare hands, behind the piece
            fwd = -5.5 - (role - POSTS.length) / 3 * 1.5;
            right = ((role - POSTS.length) % 3 - 1) * 1.6;
        }
        double face = Math.atan2(f[1], f[0]);
        if (v.towedBy == null && role == 0) face -= Math.toRadians(60);      // side on to the muzzle, his staff at the bore
        if (v.towedBy == null && role == 1) face += Math.toRadians(60);
        return new CrewPost(v.getX() + f[0] * fwd - f[1] * right, v.getZ() + f[1] * fwd + f[0] * right,
                (float) Math.toDegrees(face) - 90, Math.min(role, 5), act);
    }

    /** the men at gun number g of the battery now */
    private static int crewAt(UUID division, int g, int guns, VehicleEntity v) {
        int n = 0;
        for (SoldierEntity s : Soldiers.of(division))
            if (s.isAlive() && s.arm == Drill.Arm.GUNS && s.armIndex % guns == g && s.armIndex / guns < CREW
                    && s.distanceToSqr(v) < 6.5 * 6.5) n++;
        return n;
    }

    /** a battery's fire: what it shoots at, and the volley it is making ready */
    private static final class Battery {
        Entity target;
        /** laid by the map (Field): fire support or a fire mission at a spot it can't see */
        double ax, az, spread;
        long aimUntil;
        /** since when some gun has stood ready, and when the next gun of the volley going off fires */
        long readySince = -1, volleyAt = -1, targetAt;
        final List<Integer> toFire = new ArrayList<>();
        /** volleys and rounds fired (devtests) */
        int volleys, rounds, whole;
        String debug = "";
    }

    private static final Map<UUID, Battery> BATTERIES = new HashMap<>();

    /** Field: the division's guns fire on (x, z), whether they can see it or not, for the next second or two */
    static void aim(Division d, double x, double z, double spread, long now) {
        if (!LIVE.containsKey(d.id)) return;
        Battery b = BATTERIES.computeIfAbsent(d.id, k -> new Battery());
        b.ax = x;
        b.az = z;
        b.spread = spread;
        b.aimUntil = now + 40;
    }

    /** the division's guns stand unlimbered in the world with their crews: their own shells do the harm, not the maths */
    static boolean serving(UUID division) {
        List<VehicleEntity> guns = battery(division);
        for (int g = 0; g < guns.size(); g++)
            if (guns.get(g).towedBy == null && crewAt(division, g, guns.size(), guns.get(g)) >= MIN_CREW) return true;
        return false;
    }

    /** devtests: {volleys, rounds fired, volleys by every gun} by the division's battery */
    public static int[] fired(UUID division) {
        Battery b = BATTERIES.get(division);
        return b == null ? new int[3] : new int[] {b.volleys, b.rounds, b.whole};
    }

    public static String batteryState(UUID division) { Battery b = BATTERIES.get(division); return b == null ? "none" : b.debug; }

    /** devtests: why a gun fires or doesn't */
    public static String gunState(VehicleEntity v) {
        return "loaded in " + (v.readyAt - v.level().getGameTime()) + " ticks, shell " + v.shell() + ", towed " + v.towedBy + ", moving "
                + v.getPersistentData().getBoolean("oc_moving");
    }

    /** devtests: the division's guns and the men at each */
    public static List<Object[]> served(UUID division) {
        List<Object[]> out = new ArrayList<>();
        List<VehicleEntity> guns = battery(division);
        for (int g = 0; g < guns.size(); g++) out.add(new Object[] {guns.get(g), crewAt(division, g, guns.size(), guns.get(g))});
        return out;
    }

    /**
     * the battery at its work, every tick: one target for all its guns; each crew swings its piece onto it; firing by
     * rank the guns wait for one another and go off together in a ripple down the line, at will each as it is loaded
     */
    private static void battery(ServerLevel level, WorldSnapshot w, Division d, long now) {
        List<VehicleEntity> guns = battery(d.id);
        if (guns.isEmpty() || d.afloat()) return;
        Battery b = BATTERIES.computeIfAbsent(d.id, k -> new Battery());
        List<Integer> able = new ArrayList<>();
        int[] crew = new int[guns.size()];
        for (int g = 0; g < guns.size(); g++) {
            VehicleEntity v = guns.get(g);
            if (v.towedBy != null || v.getControllingPassenger() instanceof ServerPlayer || v.shipUnder() != null) continue;
            if (v.getPersistentData().getBoolean("oc_moving")) continue;
            crew[g] = crewAt(d.id, g, guns.size(), v);
            if (crew[g] >= MIN_CREW) able.add(g);
        }
        if (able.isEmpty() || d.routing) { b.toFire.clear(); b.volleyAt = b.readySince = -1; return; }
        boolean hold = d.roe == Doctrine.Roe.HOLD_FIRE;
        if (now % 10 == 3) {
            VehicleEntity mid = guns.get(able.get(able.size() / 2));
            Entity best = hold ? null : target(level, w, d, mid);
            // he stays on the man he is laid on unless another is a good deal nearer: the trails aren't swung for every step
            boolean keep = best != null && b.target != null && b.target.isAlive() && now - b.targetAt < 200
                    && b.target.distanceTo(mid) < best.distanceTo(mid) * 1.35;
            if (!keep) { if (best != b.target) b.targetAt = now; b.target = best; }
        }
        Entity t = b.target != null && b.target.isAlive() && !hold ? b.target : null;
        boolean spot = t == null && now < b.aimUntil;
        if (t == null && !spot) {                                        // nothing to shoot at: in line, muzzles to the front
            for (int g : able) swing(guns.get(g), d.facing, 1.5f);
            b.toFire.clear();
            b.volleyAt = b.readySince = -1;
            return;
        }
        List<Integer> ready = new ArrayList<>();
        for (int g : able) {
            VehicleEntity v = guns.get(g);
            double tx = t != null ? t.getX() : b.ax, tz = t != null ? t.getZ() : b.az;
            boolean on = swing(v, (float) Math.toDegrees(Math.atan2(tz - v.getZ(), tx - v.getX())) - 90, 3);
            if (on && now >= v.readyAt && (t == null || clearOfOurs(d, v, t))) ready.add(g);
        }
        b.debug = "able " + able + " ready " + ready + " to fire " + b.toFire + " at " + (t == null ? "a spot" : t.blockPosition().toShortString());
        if (d.fire == Drill.Fire.AT_WILL) {
            for (int g : ready) fire(level, b, guns.get(g), crew[g], t);
            return;
        }
        if (!b.toFire.isEmpty()) {                                       // the volley is going off, gun after gun
            if (now >= b.volleyAt) {
                // a gun whose front is blocked at its turn (a man crossing) lets the next one go first and fires when it is clear
                Integer g = null;
                for (Integer q : b.toFire) if (ready.contains(q)) { g = q; break; }
                if (g != null) {
                    b.toFire.remove(g);
                    b.volleyAt = now + RIPPLE;
                    fire(level, b, guns.get(g), crew[g], t);
                } else if (now - b.volleyAt > VOLLEY_WAIT) b.toFire.clear();
            }
            return;
        }
        if (ready.isEmpty()) { b.readySince = -1; return; }
        if (b.readySince < 0) b.readySince = now;
        boolean soon = false;                                           // a gun nearly loaded is waited for, so the battery falls into step again
        for (int g : able) { long left = guns.get(g).readyAt - now; if (left > 0 && left <= VOLLEY_SOON) soon = true; }
        if (ready.size() == able.size() || !soon && now - b.readySince >= VOLLEY_WAIT) {
            b.toFire.addAll(ready);
            b.volleyAt = now;
            b.readySince = -1;
            b.volleys++;
            if (ready.size() == able.size() && able.size() == guns.size()) b.whole++;
        }
    }

    /** the crew swings the trail: at most {@code rate} degrees a tick; true once it bears */
    private static boolean swing(VehicleEntity v, float yaw, float rate) {
        float off = Mth.wrapDegrees(yaw - v.getYRot());
        if (Math.abs(off) > 0.05f) v.setYRot(v.getYRot() + Mth.clamp(off, -rate, rate));
        return Math.abs(off) < 4;
    }

    /** none of our own men stands in front of the muzzle on the line to the target */
    private static boolean clearOfOurs(Division d, VehicleEntity v, Entity t) {
        double dx = t.getX() - v.getX(), dz = t.getZ() - v.getZ(), len = Math.max(1, Math.hypot(dx, dz));
        for (SoldierEntity s : Soldiers.of(d.id)) {
            double along = ((s.getX() - v.getX()) * dx + (s.getZ() - v.getZ()) * dz) / len;
            if (along < 3 || along > len - 3) continue;
            if (Math.abs((s.getX() - v.getX()) * dz - (s.getZ() - v.getZ()) * dx) / len < 1.2) return false;
        }
        return true;
    }

    private static void fire(ServerLevel level, Battery b, VehicleEntity v, int crew, Entity t) {
        boolean shot;
        if (t != null) {
            boolean armour = t instanceof VehicleEntity;
            if (v.shell() != (armour ? 0 : 1)) v.setShell(armour ? 0 : 1);
            v.charge = -1;                                               // laid by eye, over open sights
            Vec3 to = t.getBoundingBox().getCenter();
            double ticks = to.distanceTo(v.position())
                    / Math.max(1, dev.octocraft.vehicle.Ballistics.speed(dev.octocraft.vehicle.Armour.gun(v.model()), !armour));
            shot = Gunnery.fire(level, v, null, to.add(0, 0.5 * dev.octocraft.vehicle.Ballistics.GRAVITY * ticks * ticks, 0));
        } else {
            double a = level.random.nextDouble() * Math.PI * 2, r = Math.sqrt(level.random.nextDouble()) * Math.max(4, b.spread);
            shot = dev.octocraft.vehicle.GunCrews.lob(level, v, b.ax + Math.cos(a) * r, b.az + Math.sin(a) * r);
        }
        if (!shot) return;
        b.rounds++;
        v.readyAt += (long) Math.max(0, CREW - crew) * SHORT_HAND;
    }

    public static void tick(MinecraftServer server) {
        if (!RETIRING.isEmpty()) retire(server.overworld().getGameTime());
        if (LIVE.isEmpty()) return;
        ServerLevel level = server.overworld();
        long now = level.getGameTime();
        WorldSnapshot w = OctoWorldData.get(server).state;
        Map<UUID, Division> byId = new HashMap<>();
        for (Division d : w.divisions) byId.put(d.id, d);
        for (var e : LIVE.entrySet()) {
            Division d = byId.get(e.getKey());
            if (d == null) continue;
            battery(level, w, d, now);
            for (Iterator<Live> it = e.getValue().iterator(); it.hasNext(); ) {
                Live x = it.next();
                VehicleEntity v = x.v;
                if (v.isRemoved() && (v.getRemovalReason() == null || !v.getRemovalReason().shouldDestroy())) {   // unloaded with its chunk
                    settle(server, d, x, false);
                    w.freight.removeIf(f -> f.id.equals(x.freight));       // it discards itself if it is ever loaded again
                    TARGET.remove(v.getId());
                    it.remove();
                    continue;
                }
                if (v.isRemoved() || v.wrecked()) {                    // knocked out: the division loses what it stood for
                    d.equipment = Math.max(0, d.equipment - x.share);
                    d.org = Math.max(0, d.org - 2);
                    settle(server, d, x, true);                        // its load is lost with it (looters may have it)
                    TARGET.remove(v.getId());
                    it.remove();
                    continue;
                }
                if (v.getControllingPassenger() instanceof ServerPlayer) continue;      // a player has her
                if (d.afloat()) { craftStation(d, x, e.getValue()); continue; }         // going ashore
                if (v.beachCraft()) continue;
                keepStation(level, d, x, e.getValue());
                if (Gunnery.weapon(v.model()) == null) continue;                        // a lorry: no gun
                if (VehicleSizes.emplaced(v.model())) continue;                          // a gun: the battery serves it
                if (now % 10 == 3) TARGET.put(v.getId(), target(level, w, d, v));
                Entity t = TARGET.get(v.getId());
                if (t == null || !t.isAlive() || d.roe == Doctrine.Roe.HOLD_FIRE) continue;
                if (!VehicleSizes.turreted(v.model())) v.ai().halt();   // the hull is the gun's traverse: it stops to lay it
                engage(level, v, t);
            }
        }
    }

    private static void keepStation(ServerLevel level, Division d, Live x, List<Live> all) {
        VehicleEntity v = x.v;
        if (x.tractor()) { tractorStation(level, d, x, all); return; }
        int n = 0;
        for (Live o : all) if (o.transport == x.transport && !o.tractor() && (x.transport || !o.hub())) n++;
        int lorries = 0;
        for (Live o : all) if (o.transport) lorries++;
        double[] at = x.hub() ? hubStation(d, lorries)
                : x.transport ? transportStation(d, x.slot, Math.max(n, x.slot + 1)) : station(d, x.slot, Math.max(n, x.slot + 1));
        double dx = at[0] - v.getX(), dz = at[1] - v.getZ(), dist = Math.hypot(dx, dz);
        Freight hf = x.hub() ? Convoys.freight(level.getServer(), x.freight) : null;
        // on the march they keep up with the division (its road speed, with some in hand to close up)
        double speed = d.mounted ? Math.max(STATION_SPEED, Field.speed(d, Field.Terrain.PLAINS) * 1.4) : STATION_SPEED;
        boolean lorry = false;                                        // a towed gun's lorry is alive: it goes with it
        for (Live o : all) if (o.tows == v && !o.v.isRemoved() && !o.v.wrecked()) lorry = true;
        if (dist > 60 && !lorry) {                                    // fallen far behind: it catches up out of sight
            double[] spot = catchUpSpot(level, v, at[0], at[1]);       // on ground it could have got to: not a cliff top
            if (spot != null) {
                v.moveTo(spot[0], spot[2], spot[1], v.getYRot(), 0);
                v.ai().release();
                return;
            }
        }
        boolean gun = VehicleSizes.emplaced(v.model());                // guns dress their line closely
        boolean there = dist < (v.getPersistentData().getBoolean("oc_moving") ? gun ? 0.3 : 2.5 : gun ? 1.2 : 4);   // a little slack, so it doesn't creep
        if (hf != null) Supply.setHub(v, hf, there && !d.mounted && !hf.cargo.isEmpty());   // halted: the hub is set up
        if (VehicleSizes.emplaced(v.model())) {                       // a gun: towed by its lorry, or manhandled into place
            if (v.towedBy != null) return;                              // limbered up: the lorry has it (Emplacements.tow)
            if (there) { v.getPersistentData().putBoolean("oc_moving", false); return; }
            boolean march = d.status == Division.Status.MOVING || d.status == Division.Status.RETREATING;
            if (lorry && (dist > MANHANDLE || march)) return;          // too far to push, or marching: it waits for its team to limber up
            v.getPersistentData().putBoolean("oc_moving", true);
            double step = Math.min(dist, HAND_SPEED / 20);
            double nx = v.getX() + dx / dist * step, nz = v.getZ() + dz / dist * step;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(nx), (int) Math.floor(nz));
            if (y - standing(level, v) > MAX_STEP) return;               // a wall or a cliff: the crew can't haul it up
            v.moveTo(nx, y, nz, v.getYRot(), 0);
            return;
        }
        // everything else is driven there by its crew, over the ground as it is
        v.getPersistentData().putBoolean("oc_moving", !there);
        if (there) v.ai().halt();
        else v.ai().goal(at[0], at[1], speed / 20);
    }

    /** the nearest enemy (soldier, player or vehicle of a nation at war) the crew can see */
    private static Entity target(ServerLevel level, WorldSnapshot w, Division d, VehicleEntity v) {
        if (d.roe == Doctrine.Roe.RETURN_FIRE && d.status != Division.Status.ATTACKING && d.status != Division.Status.DEFENDING) return null;
        Entity best = null;
        double bd = RANGE * RANGE;
        Vec3 eye = v.position().add(0, Math.max(1.5, v.size().height() * 0.8), 0);
        for (Entity e : level.getEntities(v, v.getBoundingBox().inflate(RANGE), x -> x.isAlive())) {
            UUID other;
            if (e instanceof SoldierEntity s) other = s.nation();
            else if (e instanceof ServerPlayer p && !p.isCreative() && !p.isSpectator()) {
                Nation n = w.nationOf(p.getUUID());
                other = n == null ? null : n.id;
            } else if (e instanceof VehicleEntity o && !o.wrecked() && o.driven()) {
                Freight f = Convoys.freight(level.getServer(), o.freightId());
                other = f == null ? null : f.nation;
            } else continue;
            if (other == null || w.relation(d.nation, other) != Relation.WAR) continue;
            double dd = e.distanceToSqr(v);
            if (dd >= bd) continue;
            Vec3 to = e.getBoundingBox().getCenter();
            if (level.clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, v)).getType() != HitResult.Type.MISS) continue;
            bd = dd;
            best = e;
        }
        return best;
    }

    private static void engage(ServerLevel level, VehicleEntity v, Entity t) {
        Vec3 from = v.position().add(0, Math.max(1.5, v.size().height() * 0.7), 0);
        Vec3 to = t.getBoundingBox().getCenter();
        double dx = to.x - from.x, dz = to.z - from.z, flat = Math.hypot(dx, dz);
        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90;
        float pitch = (float) Math.toDegrees(Math.atan2(to.y - from.y, flat));
        boolean armour = t instanceof VehicleEntity;
        if (v.shell() != (armour ? 0 : 1)) v.setShell(armour ? 0 : 1);
        boolean on;
        if (VehicleSizes.turreted(v.model())) on = v.crewLay(yaw, pitch);
        else {                                                        // a gun without a turret: the crew swings the trail
            float d = Mth.wrapDegrees(yaw - v.getYRot());
            v.setYRot(v.getYRot() + Mth.clamp(d, -3f, 3f));
            on = Math.abs(d) < 4;
        }
        if (!on) return;
        Gunnery.fire(level, v, null, to);
    }

    public static boolean live(UUID division) { return LIVE.containsKey(division); }

    public static int count() { return LIVE.values().stream().mapToInt(List::size).sum(); }

    /** server start/stop: forget the shown vehicles (their records go; the entities discard themselves) */
    public static void clear(MinecraftServer server) {
        LIVE.clear();
        TARGET.clear();
        BATTERIES.clear();
        if (server == null) return;
        WorldSnapshot w = OctoWorldData.get(server).state;
        w.freight.removeIf(f -> f.shown);
        for (Division d : w.divisions) d.deployed = false;            // nothing is unpacked at start
    }
}
