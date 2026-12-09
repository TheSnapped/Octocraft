package dev.octocraft.vehicle;

import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.ItemReq;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownState;
import dev.octocraft.world.Freight;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Relation;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import dev.octocraft.logistics.LogisticsService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Fuel and resupply for the vehicles players drive.
 * <ul>
 *   <li>Every engine burns fuel: lorries, cars, armour by the distance driven, aircraft by the time the engine runs,
 *   ships (steamers) coal by the distance sailed. The tank is kept with the vehicle's record ({@link Freight#fuel},
 *   in jerry cans, the item octocraft:fuel). Run dry, the engine gives nothing: it coasts, glides, drifts.</li>
 *   <li>Standing at one of the nation's sites it fills up from that town's stockpile, a little every second:
 *   supply depots serve everything on the ground, airfields aircraft (and repair them), ports ships. Ammunition is
 *   topped up to the full combat load the same way.</li>
 *   <li>A lorry with fuel and ammunition aboard can be set up as a forward supply hub: anything of the nation, its
 *   allies or its faction stopped near it fills up from the lorry's load. Driving off packs it up.</li>
 *   <li>Jerry cans and ammunition carried by hand go in with a right click.</li>
 *   <li>Aircraft are taken out of (and put back into) an airfield's hangar, armour and lorries a supply depot's
 *   vehicle park: the equipment item in the town's stockpile is the vehicle.</li>
 * </ul>
 * Convoys driven by the towns' own crews pay their fuel per trip ({@link LogisticsService}), not here.
 */
public final class Supply {
    /** a tank: what it burns, how much it holds (cans / coal), per 1000 blocks travelled, per minute running (aircraft) */
    public record Tank(ItemReq fuel, double cans, double per1000, double perMinute) {}

    public static final String FUEL = "octocraft:fuel";
    /** how far a supply hub reaches, blocks */
    public static final double HUB_RANGE = 24;
    private static final int FUEL_PER_SECOND = 4, AMMO_PER_SECOND = 8;

    private static ItemReq cans, coal;

    private Supply() {}

    private static ItemReq cans() {
        if (cans == null) cans = ItemReq.parse(FUEL).getOrThrow();
        return cans;
    }

    private static ItemReq coal() {
        if (coal == null) coal = ItemReq.parse("#minecraft:coals").getOrThrow();
        return coal;
    }

    /** the vehicle's tank, or null when it burns nothing here (horse wagons; trains keep their own coal) */
    public static Tank tank(String model) {
        return switch (VehicleSizes.type(model)) {
            case "moto" -> new Tank(cans(), 2, 1.2, 0);
            case "jeep" -> new Tank(cans(), 4, 2.5, 0);
            case "ltank" -> new Tank(cans(), 14, 9, 0);
            case "htank" -> new Tank(cans(), 32, 24, 0);
            case "td" -> new Tank(cans(), 20, 13, 0);
            case "spaa" -> VehicleSizes.armoured(model) ? new Tank(cans(), 20, 14, 0) : new Tank(cans(), 8, 6, 0);
            case "truck" -> new Tank(cans(), 8, 6, 0);
            case "apc" -> new Tank(cans(), 10, 8, 0);
            case "tank" -> new Tank(cans(), 22, 14, 0);
            case "fighter" -> new Tank(cans(), 20, 0, 2.5);           // ~8 minutes at full power
            case "cas", "recon" -> new Tank(cans(), 25, 0, 2.2);
            case "bomber" -> new Tank(cans(), 80, 0, 6);
            case "transport" -> new Tank(cans(), 60, 0, 4.5);
            case "ship" -> new Tank(coal(), 400, 50, 0);
            default -> null;
        };
    }

    // ---------------------------------------------------------------- burning and filling (every vehicle, every tick)

    /** server, each tick of a player-driven vehicle: burns what it used, once a second fills up where it stands */
    static void tick(ServerLevel level, VehicleEntity v, double horizontal, double moved) {
        if (!v.driven() || v.freight == null) return;
        Freight f = Convoys.freight(level.getServer(), v.freight);
        if (f == null) return;
        Tank t = tank(v.model());
        if (t == null) { v.setFuel(-1); return; }
        if (f.fuel < 0) f.fuel = t.cans;                               // from before fuel: a full tank
        boolean crewed = v.getControllingPassenger() != null && !v.wrecked();
        if (crewed && f.fuel > 0) {
            double burn = t.perMinute > 0 ? t.perMinute / 1200.0 * (moved > 0.05 ? 1 : 0.15)   // idling burns a little
                    : t.per1000 * Math.min(horizontal, 3) / 1000.0;
            f.fuel = Math.max(0, f.fuel - burn);
            if (f.fuel == 0 && v.getControllingPassenger() instanceof Player p)
                p.displayClientMessage(Component.literal(t.fuel == coal() ? "The bunkers are empty: no steam." : "Out of fuel."), true);
        }
        if ((v.tickCount + v.getId()) % 20 != 0) return;              // the rest once a second
        if (f.hub && horizontal > 0.05) {                              // driven off: packed up
            f.hub = false;
            hubName(v, false);
        }
        if (horizontal < 0.05 && !v.wrecked()) resupply(level, v, f, t);
        v.setFuel((float) (f.fuel / t.cans));
        v.setHub(f.hub);
    }

    private interface Stock { int take(ItemReq what, int n); }

    private static Stock of(TownState st) { return st::take; }

    private static Stock of(Map<String, Integer> load) {
        return (what, n) -> {
            int left = n;
            for (var it = load.entrySet().iterator(); it.hasNext() && left > 0; ) {
                var e = it.next();
                if (!what.matches(TownState.item(e.getKey()))) continue;
                int t = Math.min(left, e.getValue());
                left -= t;
                if (t == e.getValue()) it.remove(); else e.setValue(e.getValue() - t);
            }
            return n - left;
        };
    }

    private static void resupply(ServerLevel level, VehicleEntity v, Freight f, Tank t) {
        MinecraftServer server = level.getServer();
        WorldSnapshot w = OctoWorldData.get(server).state;
        List<String> did = new ArrayList<>();
        Site site = siteFor(server, f.nation, v);
        if (site != null) {
            TownState st = TownData.get(server).state(site.town);
            fill(v, f, t, site.remote != null ? of(site.remote.store) : of(st), did);
            if (site.kind == Kind.AIRFIELD) repair(v, f, did);
            if (!did.isEmpty()) syncTown(server, site.town, st);
        } else {
            if (f.cargo.containsKey(FUEL) && f.fuel < t.cans - 1 && t.fuel == cans()) {   // a lorry's own load of cans
                int got = of(f.cargo).take(cans(), (int) Math.min(FUEL_PER_SECOND, Math.floor(t.cans - f.fuel)));
                if (got > 0) { f.fuel += got; did.add("refuelling from the load"); }
            }
            for (VehicleEntity h : level.getEntitiesOfClass(VehicleEntity.class, v.getBoundingBox().inflate(HUB_RANGE), e -> e != v && e.hub())) {
                Freight hf = Convoys.freight(server, h.freight);
                if (hf == null || !hf.hub || !friendly(w, hf.nation, f.nation)) continue;
                fill(v, f, t, of(hf.cargo), did);
                if (!did.isEmpty()) break;
            }
        }
        if (did.isEmpty()) return;
        LogisticsService.changed();
        if (v.getControllingPassenger() instanceof Player p)
            p.displayClientMessage(Component.literal(capital(String.join(", ", did)) + "  (fuel " + (int) Math.floor(f.fuel) + "/" + (int) t.cans + ")"), true);
    }

    /** tops the tank and the combat load up from a stock, a second's worth */
    private static void fill(VehicleEntity v, Freight f, Tank t, Stock from, List<String> did) {
        int want = (int) Math.min(FUEL_PER_SECOND, Math.floor(t.cans - f.fuel));
        if (want > 0) {
            int got = from.take(t.fuel, want);
            if (got > 0) { f.fuel = Math.min(t.cans, f.fuel + got); did.add(t.fuel == coal() ? "coaling" : "refuelling"); }
        }
        boolean armed = false;
        for (var e : Gunnery.issue(v.model()).entrySet()) {
            int need = Math.min(AMMO_PER_SECOND, e.getValue() - f.cargo.getOrDefault(e.getKey(), 0));
            Bombs bk = Bombs.of(e.getKey());
            if (bk != null) need = Math.min(need, Bombs.room(v.model(), f, bk));   // what other bombs aboard leave room for
            if (need <= 0) continue;
            var req = ItemReq.parse(e.getKey()).result().orElse(null);
            int got = req == null ? 0 : from.take(req, need);
            if (got > 0) { f.cargo.merge(e.getKey(), got, Integer::sum); armed = true; }
        }
        if (armed) { v.refreshAmmo(f); did.add("rearming"); }
    }

    private static void repair(VehicleEntity v, Freight f, List<String> did) {
        Float d = f.damage.get(v.unit);
        if (d != null && d > 0) {
            float left = d - VehicleSizes.health(v.model()) * 0.05f;
            if (left <= 0) f.damage.remove(v.unit); else f.damage.put(v.unit, left);
            did.add("repairing");
        }
        if (v.repairModules()) did.add("repairing");
    }

    // town stockpiles are synced to the clients that watch them
    public static void syncTown(MinecraftServer server, UUID town, TownState st) {
        OctoWorld.get(server).town(town).ifPresent(t -> dev.octocraft.town.TownService.sync(server, t, st));
    }

    private static String capital(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    /** the same nation, an ally or a faction mate (a personal vehicle's owner counts as its own nation) */
    static boolean friendly(WorldSnapshot w, UUID a, UUID b) {
        if (a.equals(b)) return true;
        if (!w.nations.containsKey(a) || !w.nations.containsKey(b)) return false;
        if (w.relation(a, b) == Relation.ALLIANCE) return true;
        var fa = w.factionOf(a);
        return fa != null && fa.members.contains(b);
    }

    // ---------------------------------------------------------------- the nation's sites (depots, airfields, ports)

    enum Kind { DEPOT, AIRFIELD, PORT }

    /** remote: an airfield or depot out from its town that keeps its own store (null: the town's stockpile serves) */
    record Site(Kind kind, UUID town, AABB box, PlacedBuilding remote) {}

    private static final Map<UUID, List<Site>> SITES = new HashMap<>();
    private static long sitesAt = -1;                       // game time of the last survey (-1: never)

    static List<Site> sites(MinecraftServer server, UUID nation) {
        long now = server.overworld().getGameTime();
        if (sitesAt < 0 || now - sitesAt > 100 || now < sitesAt) {
            SITES.clear();
            sitesAt = now;
            for (TownRecord t : OctoWorld.get(server).towns()) {
                if (t.nation() == null) continue;
                TownState st = TownData.get(server).state(t.id());
                for (PlacedBuilding b : st.buildings) {
                    boolean far = dev.octocraft.logistics.Sites.remote(t, b);
                    if (!b.complete) continue;
                    Kind k = switch (b.type.getPath()) {
                        case "supply_depot" -> Kind.DEPOT;
                        case "airfield" -> Kind.AIRFIELD;
                        case "port" -> Kind.PORT;
                        default -> null;
                    };
                    if (k == null) continue;
                    var e = BuildingTypes.get(b.type);
                    if (e.isEmpty()) continue;
                    AABB box = AABB.of(b.template(e.get()).box(b.origin, b.rotation));
                    double grow = k == Kind.PORT ? 48 : k == Kind.AIRFIELD ? 24 : 14;
                    SITES.computeIfAbsent(t.nation(), x -> new ArrayList<>()).add(new Site(k, t.id(), box.inflate(grow, 16, grow), far ? b : null));
                }
            }
        }
        return SITES.getOrDefault(nation, List.of());
    }

    static Kind serves(String model) {
        if (VehicleSizes.aircraft(model)) return Kind.AIRFIELD;
        if (model.startsWith("ship_")) return Kind.PORT;
        return Kind.DEPOT;
    }

    /** the site of the vehicle's own nation it stands at that serves its kind, or null */
    static Site siteFor(MinecraftServer server, UUID nation, VehicleEntity v) {
        Kind want = serves(v.model());
        for (Site s : sites(server, nation)) if (s.kind == want && s.box.contains(v.position())) return s;
        return null;
    }

    // ---------------------------------------------------------------- by hand: jerry cans and ammunition

    /** right click with jerry cans (or coal for a ship, or ammunition it uses): in they go; true if any did */
    public static boolean pour(ServerPlayer p, VehicleEntity v, Freight f, ItemStack held) {
        if (held.isEmpty()) return false;
        Tank t = tank(v.model());
        Item item = held.getItem();
        String key = BuiltInRegistries.ITEM.getKey(item).toString();
        int used = 0;
        String what = null;
        if (t != null && t.fuel.matches(item)) {
            if (f.fuel < 0) f.fuel = t.cans;
            used = (int) Math.min(held.getCount(), Math.floor(t.cans - f.fuel));
            if (used <= 0) { p.displayClientMessage(Component.literal("The tank is full."), true); return true; }
            f.fuel += used;
            what = "fuel " + (int) Math.floor(f.fuel) + "/" + (int) t.cans;
        } else if (Bombs.of(key) != null && Bombs.capacity(v.model()) > 0) {      // bombs: as many as the racks lift
            Bombs bk = Bombs.of(key);
            used = Math.min(held.getCount(), Bombs.room(v.model(), f, bk));
            if (used <= 0) {
                p.displayClientMessage(Component.literal("No room for a " + bk.label + " bomb: " + Bombs.loaded(f) + "/" + Bombs.capacity(v.model()) + " kg aboard."), true);
                return true;
            }
            f.cargo.merge(key, used, Integer::sum);
            v.refreshAmmo(f);
            what = Bombs.describe(f.cargo) + " (" + Bombs.loaded(f) + "/" + Bombs.capacity(v.model()) + " kg)";
        } else {
            Integer full = Gunnery.issue(v.model()).get(key);
            if (full == null) return false;
            used = Math.min(held.getCount(), full - f.cargo.getOrDefault(key, 0));
            if (used <= 0) { p.displayClientMessage(Component.literal("Full of " + held.getHoverName().getString() + "."), true); return true; }
            f.cargo.merge(key, used, Integer::sum);
            v.refreshAmmo(f);
            what = f.cargo.get(key) + "/" + full + " " + held.getHoverName().getString();
        }
        if (!p.getAbilities().instabuild) held.shrink(used);
        if (t != null) v.setFuel((float) (Math.max(0, f.fuel) / t.cans));
        LogisticsService.changed();
        p.displayClientMessage(Component.literal("Loaded " + used + ": " + what), true);
        return true;
    }

    // ---------------------------------------------------------------- supply hubs

    /** a lorry, stopped: set up as a forward supply hub, or packed up again */
    public static Component toggleHub(ServerPlayer p, VehicleEntity v, Freight f) {
        if (!v.model().startsWith("truck_")) return Component.literal("Only lorries can be set up as supply hubs.");
        if (v.wrecked()) return Component.literal("It's wrecked.");
        if (!f.hub && v.motion.horizontalDistance() > 0.05) return Component.literal("Stop first.");
        if (!f.hub && !f.cargo.containsKey(FUEL) && Gunnery.Ammo.values().length > 0
                && java.util.Arrays.stream(Gunnery.Ammo.values()).noneMatch(a -> f.cargo.containsKey(a.item)))
            return Component.literal("Load fuel or ammunition first: a hub hands out what the lorry carries.");
        f.hub = !f.hub;
        v.setHub(f.hub);
        hubName(v, f.hub);
        LogisticsService.changed();
        return Component.literal(f.hub ? "Supply hub set up: anything of yours stopped within " + (int) HUB_RANGE
                + " blocks fills up from the load. Drive off to pack it up." : "Supply hub packed up.");
    }

    /** a division's supply lorry set up or packed up by its crew (no checks: they know their load) */
    public static void setHub(VehicleEntity v, Freight f, boolean on) {
        if (f.hub == on) return;
        f.hub = on;
        v.setHub(on);
        hubName(v, on);
        LogisticsService.changed();
    }

    private static void hubName(VehicleEntity v, boolean on) {
        v.setCustomName(on ? Component.literal("Supply hub") : null);
        v.setCustomNameVisible(on);
    }

    // ---------------------------------------------------------------- cargo ships: vehicles hoisted aboard and ashore

    /**
     * a ground vehicle beside a stopped ship of the nation (or a friend's) goes up onto her deck; one on a deck goes
     * down onto dry land beside her. The ship's derricks do it: nobody may be in it.
     */
    public static Component hoist(ServerPlayer p, VehicleEntity v) {
        String m = v.model();
        if (v.ship() || v.rail() || VehicleSizes.aircraft(m) || m.startsWith("horse_wagon")) return Component.literal("Only lorries, cars and armour go aboard.");
        if (!v.getPassengers().isEmpty()) return Component.literal("Everyone out first.");
        if (v.wrecked()) return Component.literal("It's a wreck.");
        ServerLevel level = p.serverLevel();
        VehicleEntity ship = v.shipUnder();
        if (ship != null) {
            if (ship.motion.horizontalDistance() > 0.02) return Component.literal("Wait until she has stopped.");
            Vec3 land = shore(level, ship, v);
            if (land == null) return Component.literal("No dry land alongside: bring her in to the shore or a quay.");
            v.moveTo(land.x, land.y, land.z, ship.getYRot(), 0);
            v.setDeltaMovement(Vec3.ZERO);
            return Component.literal("Hoisted ashore.");
        }
        WorldSnapshot w = OctoWorldData.get(level.getServer()).state;
        Freight mine = Convoys.freight(level.getServer(), v.freight);
        VehicleEntity best = null;
        for (VehicleEntity s : level.getEntitiesOfClass(VehicleEntity.class, v.getBoundingBox().inflate(40, 12, 40), VehicleEntity::ship)) {
            Freight sf = Convoys.freight(level.getServer(), s.freight);
            if (sf == null || mine == null || !friendly(w, sf.nation, mine.nation) || s.wrecked()) continue;
            if (nearestHull(s, v.position()) > 10) continue;
            if (best == null || s.distanceToSqr(v) < best.distanceToSqr(v)) best = s;
        }
        if (best == null) return Component.literal("No ship of yours alongside (within 10 blocks of her side).");
        if (best.motion.horizontalDistance() > 0.02) return Component.literal("Wait until she has stopped.");
        Vec3 at = best.deckSlot(v);
        if (at == null) return Component.literal("No room left on her deck.");
        v.moveTo(at.x, at.y, at.z, best.getYRot(), 0);
        v.setDeltaMovement(Vec3.ZERO);
        return Component.literal("Hoisted aboard and lashed down. It sails with her.");
    }

    private static double nearestHull(VehicleEntity ship, Vec3 p) {
        double best = Double.MAX_VALUE;
        for (Entity e : ship.getParts()) best = Math.min(best, Math.sqrt(e.getBoundingBox().distanceToSqr(p)));
        return best;
    }

    /** dry ground beside the ship level with the vehicle, nearest first, either side */
    private static Vec3 shore(ServerLevel level, VehicleEntity ship, VehicleEntity v) {
        double[] f = ship.forward();
        double sx = -f[1], sz = f[0];                                   // to the right of her heading
        double half = ship.size().width() / 2;
        for (double d = half + 3; d <= half + 18; d += 1.5)
            for (int side : new int[] {1, -1}) {
                int x = (int) Math.floor(v.getX() + sx * d * side), z = (int) Math.floor(v.getZ() + sz * d * side);
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                BlockPos below = new BlockPos(x, y - 1, z);
                if (!level.getFluidState(below).isEmpty() || !level.getFluidState(below.above()).isEmpty()) continue;
                if (!level.getBlockState(below).isFaceSturdy(level, below, net.minecraft.core.Direction.UP)) continue;
                return new Vec3(x + 0.5, y, z + 0.5);
            }
        return null;
    }

    // ---------------------------------------------------------------- taking vehicles out of the stockpile, storing them

    /** the equipment items that are vehicles a player can take out: item path -> model kind */
    public static final Map<String, String> VEHICLE_ITEMS = new LinkedHashMap<>();
    static {
        VEHICLE_ITEMS.put("fighter", "fighter");
        VEHICLE_ITEMS.put("attack_aircraft", "cas");
        VEHICLE_ITEMS.put("recon_aircraft", "recon");
        VEHICLE_ITEMS.put("bomber", "bomber");
        VEHICLE_ITEMS.put("transport_aircraft", "transport");
        VEHICLE_ITEMS.put("tank", "tank");
        VEHICLE_ITEMS.put("light_tank", "ltank");
        VEHICLE_ITEMS.put("heavy_tank", "htank");
        VEHICLE_ITEMS.put("tank_destroyer", "td");
        VEHICLE_ITEMS.put("spaa", "spaa");
        VEHICLE_ITEMS.put("armoured_car", "apc");
        VEHICLE_ITEMS.put("motorcycle", "moto");
        VEHICLE_ITEMS.put("truck", "truck");
        VEHICLE_ITEMS.put("anti_tank_gun", "atgun");
        VEHICLE_ITEMS.put("field_gun", "fgun");
        VEHICLE_ITEMS.put("aa_gun", "aagun");
        VEHICLE_ITEMS.put("machine_gun", "mg");
        VEHICLE_ITEMS.put("mortar", "mortar");
        for (String s : new String[] {"submarine", "destroyer", "cruiser", "battleship", "carrier"}) VEHICLE_ITEMS.put(s, "ship_" + s);
        VEHICLE_ITEMS.put("landing_ship", "ship_landing");
    }

    /** where vehicles of this equipment item are kept: an airfield's hangar or a supply depot's park */
    public static String keptAt(String item) {
        String kind = VEHICLE_ITEMS.get(item);
        if (kind != null && kind.startsWith("ship_")) return "port";                  // warships: launched from a port
        return kind != null && VehicleSizes.aircraftType(kind) ? "airfield" : "supply_depot";
    }

    public static String modelFor(String kind, String culture) {
        if (kind.startsWith("ship_") && VehicleSizes.has(kind)) return kind;           // one design per warship class
        String m = kind + "_" + culture;
        if (VehicleSizes.has(m)) return m;
        for (String c : new String[] {"central_european", "anglo_american", "eastern_european"}) if (VehicleSizes.has(kind + "_" + c)) return kind + "_" + c;
        return null;
    }

    /** Drive screen: take a vehicle of the town's stock out at its airfield or supply depot, fuelled and armed from the stock */
    public static void deploy(ServerPlayer player, Nation mine, UUID townId, String item) {
        ServerLevel level = player.serverLevel();
        MinecraftServer server = level.getServer();
        String kind = VEHICLE_ITEMS.get(item);
        var town = OctoWorld.get(server).town(townId);
        if (kind == null || town.isEmpty() || !mine.id.equals(town.get().nation())) return;
        TownState st = TownData.get(server).state(townId);
        ResourceLocation at = dev.octocraft.Octocraft.id(keptAt(item));
        // a remote airfield or depot of the town the player stands at serves from its own store
        PlacedBuilding far = null;
        BlockPos stand = null;
        for (PlacedBuilding b : st.buildings) {
            if (!b.type.equals(at) || !dev.octocraft.logistics.Sites.remote(town.get(), b)) continue;
            BlockPos tp = LogisticsService.terminal(st, b);
            if (Math.hypot(tp.getX() - player.getX(), tp.getZ() - player.getZ()) <= 64) { far = b; stand = tp; break; }
        }
        if (stand == null) stand = LogisticsService.terminal(st, at);
        Stock from = far != null ? of(far.store) : of(st);
        String place = keptAt(item).equals("airfield") ? "airfield" : keptAt(item).equals("port") ? "port" : "supply depot";
        if (stand == null) { player.displayClientMessage(Component.literal(town.get().name() + " has no " + place), true); return; }
        if (Math.hypot(stand.getX() - player.getX(), stand.getZ() - player.getZ()) > 64) {
            player.displayClientMessage(Component.literal("Go to the " + place + " of " + town.get().name() + " first"), true);
            return;
        }
        Item it = TownState.item("octocraft:" + item);
        String model = modelFor(kind, mine.culture);
        if (model == null) return;
        if (from.take(ItemReq.parse("octocraft:" + item).getOrThrow(), 1) < 1) { player.displayClientMessage(Component.literal("No " + it.getDescription().getString().toLowerCase() + " in stock"), true); return; }
        Tank t = tank(model);
        double fuel = t == null ? -1 : from.take(t.fuel, (int) t.cans);
        Map<String, Integer> load = new LinkedHashMap<>();
        for (var e : Gunnery.issue(model).entrySet()) {
            var req = ItemReq.parse(e.getKey()).result().orElse(null);
            int got = req == null ? 0 : from.take(req, e.getValue());
            if (got > 0) load.put(e.getKey(), got);
        }
        VehicleEntity v = Convoys.spawnUnit(level, mine.id, townId, model, stand.getX() + 0.5, stand.getZ() + 0.5, player.getYRot() + 90, load, fuel);
        syncTown(server, townId, st);
        String short_ = t != null && fuel < t.cans ? " Only " + (int) fuel + "/" + (int) t.cans + " fuel in stock." : "";
        player.displayClientMessage(Component.literal(v == null ? "It wouldn't start." : "Your " + it.getDescription().getString().toLowerCase()
                + " is ready." + short_ + (load.isEmpty() && !Gunnery.issue(model).isEmpty() ? " No ammunition in stock." : "")), false);
    }

    /** puts a unit back into the stockpile of the airfield or depot it stands at: the vehicle, its load and its fuel */
    public static Component store(ServerPlayer player, VehicleEntity v, Freight f) {
        MinecraftServer server = player.server;
        if (!f.carrier.startsWith(Convoys.UNIT)) return Component.literal("Town vehicles are parked at their terminal.");
        if (v.wrecked()) return Component.literal("It's a wreck.");
        if (!v.getPassengers().isEmpty()) return Component.literal("Everyone out first.");
        String kind = v.model().startsWith("ship_") && VEHICLE_ITEMS.containsValue(v.model()) ? v.model() : VehicleSizes.type(v.model());
        String item = VEHICLE_ITEMS.entrySet().stream().filter(e -> e.getValue().equals(kind)).map(Map.Entry::getKey).findFirst().orElse(null);
        if (item == null) return Component.literal("This can't be stored.");
        Site s = siteFor(server, f.nation, v);
        if (s == null) return Component.literal(VehicleSizes.aircraftType(kind)
                ? "Taxi to one of your airfields to put it in the hangar." : kind.startsWith("ship_") ? "Bring her into one of your ports to lay her up."
                : "Drive to one of your supply depots to put it in the park.");
        TownState st = TownData.get(server).state(s.town);
        Tank t = tank(v.model());
        // the vehicle, what it carries and its fuel all go into the town's storage (a remote site's own): refuse rather than lose any of it
        int fuelBack = t != null && f.fuel >= 1 && t.fuel == cans() ? (int) Math.floor(f.fuel) : 0;
        int need = 1 + f.cargo.values().stream().mapToInt(Integer::intValue).sum() + fuelBack;
        PlacedBuilding far = s.remote;
        int room = far != null ? dev.octocraft.logistics.Sites.CAPACITY - dev.octocraft.logistics.Sites.total(far) : st.freeSpace();
        if (room < need)
            return Component.literal((far != null ? "The store here" : "The town's storage") + " is full: room for " + room + " of the " + need + " items (vehicle, load, fuel).");
        if (far != null) {
            dev.octocraft.logistics.Sites.add(far, "octocraft:" + item, 1);
            f.cargo.forEach((k, n) -> dev.octocraft.logistics.Sites.add(far, k, n));
            if (fuelBack > 0) dev.octocraft.logistics.Sites.add(far, FUEL, fuelBack);
        } else {
            st.add(TownState.item("octocraft:" + item), 1);
            f.cargo.forEach((k, n) -> st.add(TownState.item(k), n));
            if (fuelBack > 0) st.add(TownState.item(FUEL), fuelBack);
        }
        OctoWorldData.get(server).state.freight.remove(f);
        v.discard();
        syncTown(server, s.town, st);
        LogisticsService.changed();
        return Component.literal(VehicleSizes.aircraftType(kind) ? "In the hangar." : "In the vehicle park.");
    }
}
