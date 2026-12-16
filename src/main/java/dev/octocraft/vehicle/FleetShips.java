package dev.octocraft.vehicle;

import dev.octocraft.registry.ModEntities;
import dev.octocraft.registry.ModItems;
import dev.octocraft.war.Division;
import dev.octocraft.war.GunItem;
import dev.octocraft.war.SoldierEntity;
import dev.octocraft.war.navy.Fleet;
import dev.octocraft.war.navy.NavalBattle;
import dev.octocraft.war.navy.NavalBattles;
import dev.octocraft.war.navy.NavalOps;
import dev.octocraft.world.Freight;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The ships of the nations' fleets in the world: while a player is near, every ship of a fleet ({@link Fleet}) is
 * there, in the fleet's formation round the leading one ({@link dev.octocraft.war.navy.Formation}; in a naval battle each where the battle has her), with marines and men of
 * the divisions aboard on her deck. Anyone of her nation may take the helm: then the fleet goes where she is sailed,
 * the others following. Harm done to her in the world is harm to the fleet's ship, and a ship sunk is lost for good.
 */
public final class FleetShips {
    private FleetShips() {}

    /** seen from this far off, and gone again beyond the second */
    public static double NEAR = 240, FAR = 290;
    private static final int SINKING_TICKS = 600, MARINES = 6, TROOPS = 12;

    private static final class Hand {
        SoldierEntity man;
        UUID division;                 // a man of a division aboard (null: one of the ship's marines)
        double along, side;
        boolean lost;
    }

    private static final class Ship {
        UUID fleet, freight;
        VehicleEntity v;
        double tx, tz;                 // where she should lie
        float tyaw;
        boolean berthed;
        int left;                      // ticks to get there
        long sunkAt = -1, warned = -10000, nextBerth;
        double fx = Double.NaN, fz;    // the place her berth was looked for
        final List<Hand> hands = new ArrayList<>();
        Set<UUID> aboard = new HashSet<>();
    }

    private static final Map<UUID, Ship> SHIPS = new HashMap<>();
    private static final Map<UUID, UUID> BY_FREIGHT = new HashMap<>();
    /** the ship at the head of each fleet's line: the one last steered by a player */
    private static final Map<UUID, UUID> LEAD = new HashMap<>();
    /** the way each fleet's formation faces: it wheels round to the fleet's heading, so the wing ships can keep up */
    private static final Map<UUID, Double> FACING = new HashMap<>();
    /** ships seen with no hull left: they go down when their fleet drops them */
    private static final Set<UUID> LOST = new HashSet<>();

    public static void init() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> { SHIPS.clear(); BY_FREIGHT.clear(); LEAD.clear(); LOST.clear(); FACING.clear(); });
    }

    /** is this the record of a fleet's ship shown in the world? */
    public static boolean owns(UUID freight) { return freight != null && BY_FREIGHT.containsKey(freight); }

    /** the fleet ship in the world, or null (devtest) */
    public static VehicleEntity of(UUID ship) {
        Ship s = SHIPS.get(ship);
        return s == null ? null : s.v;
    }

    /** the men on her deck (devtest) */
    public static List<SoldierEntity> hands(UUID ship) {
        List<SoldierEntity> out = new ArrayList<>();
        Ship s = SHIPS.get(ship);
        if (s != null) for (Hand h : s.hands) if (h.man != null && h.man.isAlive()) out.add(h.man);
        return out;
    }

    private record Found(Fleet f, Fleet.Ship s) {}

    private static Found find(WorldSnapshot w, UUID ship) {
        for (Fleet f : w.fleets) { Fleet.Ship s = f.ship(ship); if (s != null) return new Found(f, s); }
        return null;
    }

    private static NavalBattle.Warship fighting(UUID ship) {
        for (NavalBattle b : NavalBattles.ACTIVE) for (var x : b.ships) if (x.id().equals(ship) && !x.sunk) return x;
        return null;
    }

    private static boolean helmed(VehicleEntity v) { return v != null && v.getControllingPassenger() instanceof Player; }

    // ---------------------------------------------------------------------------------------------- every tick

    private static void tick(MinecraftServer server) {
        WorldSnapshot w = OctoWorldData.get(server).state;
        if (w.fleets.isEmpty() && SHIPS.isEmpty()) return;
        ServerLevel level = server.overworld();
        long now = level.getGameTime();

        if (now % 10 == 3) {                                                   // who should be here
            List<double[]> eyes = new ArrayList<>();
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (p.level() != level) continue;
                eyes.add(new double[] {p.getX(), p.getZ()});
                var eye = dev.octocraft.world.EagleView.centre(p);
                if (eye != null) eyes.add(new double[] {eye.getMiddleBlockX(), eye.getMiddleBlockZ()});
            }
            Set<UUID> afloat = new HashSet<>();
            for (Fleet f : w.fleets) {
                for (Fleet.Ship x : f.ships) afloat.add(x.id);
                fleet(level, w, f, eyes, now);
            }
            for (Iterator<Map.Entry<UUID, Ship>> it = SHIPS.entrySet().iterator(); it.hasNext(); ) {
                var e = it.next();
                Ship s = e.getValue();
                if (s.sunkAt >= 0) {
                    double d = Double.MAX_VALUE;
                    for (double[] p : eyes) if (s.v != null) d = Math.min(d, Math.hypot(p[0] - s.v.getX(), p[1] - s.v.getZ()));
                    if (now - s.sunkAt > SINKING_TICKS || d > FAR) { gone(w, s); it.remove(); }
                } else if (!afloat.contains(e.getKey())) {                     // lost in battle, or laid up in port
                    if (LOST.remove(e.getKey()) && s.v != null && !s.v.isRemoved()) down(level, s, now);
                    else { gone(w, s); it.remove(); }
                }
            }
            LOST.removeIf(id -> !SHIPS.containsKey(id));
            FACING.keySet().removeIf(id -> w.fleets.stream().noneMatch(f -> f.id.equals(id)));
        }

        for (var e : SHIPS.entrySet()) {
            Ship s = e.getValue();
            if (s.v == null || s.v.isRemoved() || s.sunkAt >= 0) continue;
            Found x = find(w, e.getKey());
            if (x == null) continue;
            if (x.s.hp <= 0) { LOST.add(x.s.id); continue; }
            if (helmed(s.v)) steered(server, w, x, s);
            else sail(level, s);
            men(s);
            fuel(x, s);
            if (now % 20 == 7) {                                                // her hull, for the helmsman's display
                Freight fr = Convoys.freight(server, s.freight);
                float harm = (float) ((1 - x.s.share()) * VehicleSizes.health(x.s.cls.model));
                if (fr != null && Math.abs(fr.damage.getOrDefault(0, 0f) - harm) > 1) {
                    fr.damage.put(0, harm);
                    if (helmed(s.v)) dev.octocraft.logistics.LogisticsService.changed();
                }
            }
        }
    }

    /** the line of a fleet: which of its ships are near enough to be there, and where each should lie */
    private static void fleet(ServerLevel level, WorldSnapshot w, Fleet f, List<double[]> eyes, long now) {
        double near = Double.MAX_VALUE;
        for (double[] p : eyes) near = Math.min(near, Math.hypot(p[0] - f.x, p[1] - f.z));
        boolean any = false;
        for (Fleet.Ship x : f.ships) any |= SHIPS.containsKey(x.id);
        if (!any && near > NEAR + 40.0 * f.ships.size()) return;
        List<Fleet.Ship> line = new ArrayList<>(f.ships);
        UUID lead = LEAD.get(f.id);
        line.sort(java.util.Comparator.comparingInt(x -> x.id.equals(lead) ? 0 : 1));
        double longest = 0;
        for (Fleet.Ship x : line) longest = Math.max(longest, VehicleSizes.get(x.cls.model).length());
        double cell = longest + 10, reach = 1;
        // at a quay the ships lie as they always did, in line along the shore
        var form = f.status == Fleet.Status.IN_PORT ? dev.octocraft.war.navy.Formation.COLUMN : f.formation;
        for (int i = 0; i < line.size(); i++) { double[] at = form.place(i); reach = Math.max(reach, Math.hypot(at[0], at[1]) * cell); }
        double facing = FACING.getOrDefault(f.id, (double) f.heading);
        if (!any) facing = f.heading;
        else {
            double most = Mth.clamp(Math.toDegrees(16 / reach), 3, 30);       // every 10 ticks
            facing += Mth.clamp(Mth.wrapDegrees(f.heading - facing), -most, most);
        }
        FACING.put(f.id, facing);
        double h = Math.toRadians(facing), back = 0;
        int rank = 0;
        List<double[]> taken = new ArrayList<>();
        for (Ship o : SHIPS.values()) if (o.v != null && !f.id.equals(o.fleet)) taken.add(new double[] {o.tx, o.tz, o.v.size().length()});
        Fleet.Ship first = line.isEmpty() ? null : line.getFirst();
        for (Fleet.Ship x : line) {
            double len = VehicleSizes.get(x.cls.model).length();
            if (x != first) back += len / 2;
            double wx = f.x - Math.cos(h) * back, wz = f.z - Math.sin(h) * back;
            float yaw = (float) facing - 90;
            back += len / 2 + 10;
            if (form != dev.octocraft.war.navy.Formation.COLUMN && rank > 0) {
                double[] at = form.place(rank);
                double ax = f.x - (Math.cos(h) * at[0] + Math.sin(h) * at[1]) * cell, az = f.z - (Math.sin(h) * at[0] - Math.cos(h) * at[1]) * cell;
                // a narrow water: she falls in astern until there is room again
                if (!level.hasChunkAt(BlockPos.containing(ax, 64, az)) || floats(level, ax, az, yaw, VehicleSizes.get(x.cls.model))) { wx = ax; wz = az; }
            }
            rank++;
            NavalBattle.Warship b = fighting(x.id);
            if (b != null) { wx = b.x; wz = b.z; yaw = (float) b.heading - 90; }
            Ship s = SHIPS.get(x.id);
            if (s != null && s.sunkAt >= 0) continue;
            if (s != null && s.v != null && s.v.isRemoved()) { gone(w, s); SHIPS.remove(x.id); s = null; }
            double d = Double.MAX_VALUE;
            double px = s == null || s.v == null ? wx : s.v.getX(), pz = s == null || s.v == null ? wz : s.v.getZ();
            for (double[] p : eyes) d = Math.min(d, Math.hypot(p[0] - px, p[1] - pz));
            // the fleet has sailed on out of everyone's sight, and she has no loaded water to follow it over: she went with it
            if (s != null && Math.hypot(px - wx, pz - wz) > 60) {
                double there = Double.MAX_VALUE;
                for (double[] p : eyes) there = Math.min(there, Math.hypot(p[0] - wx, p[1] - wz));
                if (there > FAR && !helmed(s.v)) d = Double.MAX_VALUE;
            }
            if (d > (s == null ? NEAR : FAR)) {
                if (s != null) { gone(w, s); SHIPS.remove(x.id); }
                continue;
            }
            if (s == null) s = new Ship();
            s.fleet = f.id;
            if (helmed(s.v)) { taken.add(new double[] {s.v.getX(), s.v.getZ(), len}); continue; }
            boolean moved = Double.isNaN(s.fx) || Math.hypot(wx - s.fx, wz - s.fz) > 0.5 || !s.berthed;
            if (moved && now >= s.nextBerth) {
                double[] at = lies(level, s, x, wx, wz, yaw, taken, b != null);
                s.berthed = at != null;
                if (at == null) s.nextBerth = now + 60;
                else {
                    s.fx = wx; s.fz = wz;
                    s.tx = at[0]; s.tz = at[1]; s.tyaw = (float) at[2];
                    s.left = b != null ? 10 : 20;
                }
            }
            if (s.v == null) {
                if (!s.berthed || !spawn(level, f, x, s)) continue;
                SHIPS.put(x.id, s);
            }
            taken.add(new double[] {s.tx, s.tz, len});
            crew(level, w, f, x, s);
        }
    }

    // ---------------------------------------------------------------------------------------------- where she lies

    /** her whole hull over deep water, turned this way */
    private static boolean floats(ServerLevel level, double x, double z, float yaw, VehicleSizes.Size sz) {
        double r = Math.toRadians(yaw), fx = -Math.sin(r), fz = Math.cos(r), hl = sz.length() / 2, hw = Math.min(sz.width() / 2, 6);
        for (double a : new double[] {0, 1, -1, 0.5, -0.5})
            for (double b : new double[] {0, 1, -1}) {
                int bx = Mth.floor(x + fx * hl * a - fz * hw * b), bz = Mth.floor(z + fz * hl * a + fx * hw * b);
                if (!level.hasChunkAt(new BlockPos(bx, 64, bz))) return false;
                if (dev.octocraft.logistics.Harbour.water(level, bx, bz) == Integer.MIN_VALUE) return false;
            }
        return true;
    }

    /** {x, z, yaw} at (x, z) or the nearest stretch of water she fits in, or null */
    private static double[] lies(ServerLevel level, Ship s, Fleet.Ship x, double wx, double wz, float yaw, List<double[]> taken, boolean battle) {
        VehicleSizes.Size sz = VehicleSizes.get(x.cls.model);
        if (s.v != null && Math.hypot(s.v.getX() - wx, s.v.getZ() - wz) < 3) return new double[] {s.v.getX(), s.v.getZ(), s.v.getYRot()};
        if ((battle || free(taken, wx, wz, sz.length())) && floats(level, wx, wz, yaw, sz)) return new double[] {wx, wz, yaw};
        for (int r = 6; r <= 180; r += 6) {
            int n = Math.max(8, (int) (Math.PI * 2 * r / 8));
            for (int k = 0; k < n; k++) {
                double a = Math.PI * 2 * k / n, cx = wx + Math.cos(a) * r, cz = wz + Math.sin(a) * r;
                BlockPos c = BlockPos.containing(cx, 64, cz);
                if (!level.hasChunkAt(c) || dev.octocraft.logistics.Harbour.water(level, c.getX(), c.getZ()) == Integer.MIN_VALUE) continue;
                if (!free(taken, cx, cz, sz.length())) continue;
                for (int t = 0; t < 4; t++) if (floats(level, cx, cz, yaw + t * 45, sz)) return new double[] {cx, cz, yaw + t * 45};
            }
        }
        return null;
    }

    private static boolean free(List<double[]> taken, double x, double z, double len) {
        for (double[] t : taken) if (Math.hypot(t[0] - x, t[1] - z) < (t[2] + len) / 2 + 2) return false;
        return true;
    }

    /** under her own crew: to her place in the line, turning as a ship turns */
    private static void sail(ServerLevel level, Ship s) {
        VehicleEntity v = s.v;
        double dx = s.tx - v.getX(), dz = s.tz - v.getZ(), d = Math.hypot(dx, dz);
        double turn = Mth.wrapDegrees(s.tyaw - v.getYRot());
        if (d < 0.02 && Math.abs(turn) < 0.1) return;
        if (d > 120) { v.moveTo(s.tx, v.getY(), s.tz, s.tyaw, 0); return; }        // the fleet was moved by command
        double step = Math.min(d, Math.min(d / Math.max(1, s.left), 2.5));
        if (s.left > 1) s.left--;
        double x = d < 1e-6 ? v.getX() : v.getX() + dx / d * step, z = d < 1e-6 ? v.getZ() : v.getZ() + dz / d * step;
        if (!level.hasChunkAt(BlockPos.containing(x, 64, z))) return;
        v.setYRot(v.getYRot() + (float) Mth.clamp(turn, -2, 2));
        v.setXRot(0);
        v.setPos(x, Convoys.afloat(level, x, z), z);
    }

    /** a player at the helm: the fleet is where she is, and the rest keep formation on her */
    private static void steered(MinecraftServer server, WorldSnapshot w, Found x, Ship s) {
        Fleet f = x.f;
        VehicleEntity v = s.v;
        LEAD.put(f.id, x.s.id);
        float heading = Mth.wrapDegrees(v.getYRot() + 90);
        NavalBattle.Warship b = fighting(x.s.id);
        if (b != null) { b.x = v.getX(); b.z = v.getZ(); b.heading = heading; }
        else { f.x = v.getX(); f.z = v.getZ(); f.heading = heading; }
        f.mission = Fleet.Mission.HOLD;
        f.points.clear();
        f.leg = 0;
        f.resume = null;
        s.tx = v.getX(); s.tz = v.getZ(); s.tyaw = v.getYRot();
        s.fx = f.x; s.fz = f.z;
        s.berthed = true;
        if (server.overworld().getGameTime() % 100 == 0) OctoWorldData.get(server).setDirty();
    }

    /** her bunkers and the fleet's books: the same coal */
    private static void fuel(Found x, Ship s) {
        Supply.Tank t = Supply.tank(x.s.cls.model);
        Freight fr = t == null ? null : Convoys.freight(s.v.getServer(), s.freight);
        if (fr == null || x.s.cls.bunker() <= 0) return;
        if (helmed(s.v)) x.s.coal = fr.fuel / t.cans() * x.s.cls.bunker();
        else fr.fuel = Math.min(1, x.s.coal / x.s.cls.bunker()) * t.cans();
    }

    // ---------------------------------------------------------------------------------------------- there and gone

    private static boolean spawn(ServerLevel level, Fleet f, Fleet.Ship x, Ship s) {
        if (!VehicleSizes.has(x.cls.model)) return false;
        Supply.Tank t = Supply.tank(x.cls.model);
        UUID home = f.home == null ? f.id : f.home;
        VehicleEntity v = Convoys.spawnUnit(level, f.nation, home, x.cls.model, s.tx, s.tz, s.tyaw,
                new java.util.LinkedHashMap<>(Gunnery.issue(x.cls.model)), t == null ? -1 : t.cans() * x.coalShare());
        if (v == null) return false;
        v.setPos(s.tx, Convoys.afloat(level, s.tx, s.tz), s.tz);
        v.setCustomName(Component.literal(x.name));
        v.setCustomNameVisible(true);
        s.v = v;
        s.freight = v.freightId();
        BY_FREIGHT.put(s.freight, x.id);
        Freight fr = Convoys.freight(level.getServer(), s.freight);
        if (fr != null) fr.shown = true;
        return true;
    }

    /** out of sight: she and her people are only on the map again */
    private static void gone(WorldSnapshot w, Ship s) {
        for (Hand h : s.hands) if (h.man != null) h.man.discard();
        s.hands.clear();
        if (s.v != null && !s.v.isRemoved()) Convoys.remove(s.v);
        BY_FREIGHT.remove(s.freight);
        w.freight.removeIf(fr -> fr.id.equals(s.freight));
        s.v = null;
        dev.octocraft.logistics.LogisticsService.changed();
    }

    /** marines, and men of the divisions embarked, spread along her rails */
    private static void crew(ServerLevel level, WorldSnapshot w, Fleet f, Fleet.Ship x, Ship s) {
        Set<UUID> want = new HashSet<>(f.embarked);
        if (!s.hands.isEmpty() && want.equals(s.aboard)) return;
        for (Hand h : s.hands) if (h.man != null) h.man.discard();
        s.hands.clear();
        s.aboard = want;
        Nation n = w.nations.get(f.nation);
        String culture = n == null ? "german" : n.culture;
        List<UUID> men = new ArrayList<>();
        for (int i = 0; i < Math.max(2, (int) Math.round(MARINES * x.crew)); i++) men.add(null);
        int carriers = 0;
        for (Fleet.Ship o : f.ships) if (o.cls.carries > 0) carriers++;
        if (x.cls.carries > 0 && carriers > 0)
            for (UUID d : f.embarked) for (int i = 0; i < Math.max(2, TROOPS / carriers); i++) men.add(d);
        for (int i = 0; i < men.size(); i++) {
            Hand h = new Hand();
            h.division = men.get(i);
            h.along = s.v.size().length() * (-0.32 + 0.64 * i / Math.max(1, men.size() - 1));
            h.side = Math.max(0.3, half(s.v, h.along) - 0.7) * (i % 2 == 0 ? 1 : -1);
            SoldierEntity m = ModEntities.SOLDIER.get().create(level);
            if (m == null) continue;
            Vec3 at = place(s.v, h);
            m.garrison(f.nation, x.id + ":deck:" + i, at, s.v.getYRot() + (h.side > 0 ? 90 : -90), culture, GunItem.Spec.RIFLE,
                    new ItemStack(ModItems.RIFLE.get()));
            m.garrisonXp = 0.35;
            m.setDress(i == 0 ? "officer" : "");
            m.moveTo(at.x, at.y, at.z, s.v.getYRot(), 0);
            level.addFreshEntity(m);
            h.man = m;
            s.hands.add(h);
        }
    }

    private static int station(VehicleEntity v, double along, int n) { return Mth.clamp((int) ((along / v.size().length() + 0.5) * n), 0, n - 1); }

    private static double half(VehicleEntity v, double along) {
        float[][] deck = VehicleSizes.deck(v.model());
        return deck == null ? v.size().width() / 2 : deck[station(v, along, deck.length)][1];
    }

    private static Vec3 place(VehicleEntity v, Hand h) {
        double[] f = v.forward();
        float[][] deck = VehicleSizes.deck(v.model());
        double y = deck == null ? v.deckY(h.along) : v.getY() + deck[station(v, h.along, deck.length)][0];
        return new Vec3(v.getX() + f[0] * h.along - f[1] * h.side, y + 0.02, v.getZ() + f[1] * h.along + f[0] * h.side);
    }

    private static void men(Ship s) {
        for (Hand h : s.hands)
            if (h.man != null && h.man.isAlive()) h.man.post(place(s.v, h), s.v.getYRot() + (h.side > 0 ? 90 : -90));
    }

    /** a man on a deck killed: one of the ship's company, or of the division she carries */
    public static void fallen(ServerLevel level, String key) {
        UUID ship;
        try { ship = UUID.fromString(key.substring(0, 36)); } catch (RuntimeException e) { return; }
        WorldSnapshot w = OctoWorldData.get(level.getServer()).state;
        Ship s = SHIPS.get(ship);
        Found x = find(w, ship);
        if (s == null || x == null || s.sunkAt >= 0) return;
        for (Hand h : s.hands) {
            if (h.lost || h.man == null || !key.equals(h.man.garrisonKey())) continue;
            h.lost = true;
            if (h.division == null) x.s.crew = Math.max(0.1, x.s.crew - 0.04);
            else for (Division d : w.divisions) if (d.id.equals(h.division)) d.men = Math.max(1, d.men - 2);
        }
        OctoWorldData.get(level.getServer()).setDirty();
    }

    // ---------------------------------------------------------------------------------------------- harm

    /** a hit on her hull: the fleet's ship takes it */
    static boolean hurt(ServerLevel level, VehicleEntity v, DamageSource source, float amount) {
        MinecraftServer server = level.getServer();
        WorldSnapshot w = OctoWorldData.get(server).state;
        UUID id = BY_FREIGHT.get(v.freight);
        Ship s = SHIPS.get(id);
        Found x = find(w, id);
        if (s == null || x == null || s.sunkAt >= 0 || x.s.hp <= 0) return false;
        x.s.hp -= amount / VehicleSizes.health(v.model()) * x.s.cls.hp;
        long now = level.getGameTime();
        if (Convoys.attack(source) && now - s.warned > 600) {
            s.warned = now;
            Entity by = source.getEntity();
            tell(server, w, x.f.nation, "§c" + x.s.name + " (" + x.f.name + ") is under attack" + (by == null ? "" : " by " + by.getName().getString())
                    + " near " + (int) v.getX() + ", " + (int) v.getZ() + "!");
        }
        OctoWorldData.get(server).setDirty();
        if (x.s.hp > 0) return true;
        x.s.hp = 0;
        if (fighting(id) != null) { LOST.add(id); return true; }                // the battle reports her loss
        x.f.ships.remove(x.s);
        tell(server, w, x.f.nation, "§c" + x.s.name + " (" + x.s.cls.title() + ") of " + x.f.name + " was sunk near " + (int) v.getX() + ", " + (int) v.getZ() + ".");
        NavalOps.flagshipLost(server, w, x.f, x.s, now);
        if (x.f.ships.isEmpty()) {                                              // the divisions aboard go down with the last of them
            for (UUID d : x.f.embarked) w.divisions.removeIf(q -> q.id.equals(d));
            if (!x.f.embarked.isEmpty()) tell(server, w, x.f.nation, "§4The troops aboard " + x.f.name + " were lost with her.");
            x.f.embarked.clear();
        }
        down(level, s, now);
        return true;
    }

    private static void down(ServerLevel level, Ship s, long now) {
        s.sunkAt = now;
        for (Hand h : s.hands) if (h.man != null) h.man.discard();
        s.hands.clear();
        for (Entity p : new ArrayList<>(s.v.getPassengers())) p.stopRiding();
        s.v.markDestroyed(now);
        s.v.setWrecked(true);
        Wrecks.destroyed(level, s.v);
    }

    private static void tell(MinecraftServer server, WorldSnapshot w, UUID nation, String msg) {
        Nation n = w.nations.get(nation);
        if (n == null) return;
        for (UUID m : n.members) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p != null) p.sendSystemMessage(Component.literal(msg));
        }
    }

    // ---------------------------------------------------------------------------------------------- a player aboard

    /** right click: take the helm (her nation's people); sneaking: who she is */
    static InteractionResult interact(ServerLevel level, VehicleEntity v, Player player) {
        WorldSnapshot w = OctoWorldData.get(level.getServer()).state;
        UUID id = BY_FREIGHT.get(v.freight);
        Ship s = SHIPS.get(id);
        Found x = find(w, id);
        if (s == null || x == null || s.sunkAt >= 0) { say(player, "She's going down."); return InteractionResult.CONSUME; }
        Nation mine = w.nationOf(player.getUUID()), owner = w.nations.get(x.f.nation);
        boolean ours = mine != null && mine.id.equals(x.f.nation);
        if (player.isShiftKeyDown() || !ours) {
            say(player, x.s.name + ", " + x.s.cls.title() + " of " + x.f.name + (ours || owner == null ? "" : " (" + owner.name + ")")
                    + ": hull " + Math.round(x.s.share() * 100) + "%" + (ours && x.s.cls.bunker() > 0 ? ", coal " + Math.round(x.s.coalShare() * 100) + "%" : "")
                    + (ours ? "" : ". Only her own nation can sail her."));
            return InteractionResult.CONSUME;
        }
        if (!v.getPassengers().isEmpty()) {
            if (player.getVehicle() != v) say(player, v.getPassengers().getFirst().getName().getString() + " has the helm.");
            return InteractionResult.PASS;
        }
        if (player.startRiding(v)) {
            LEAD.put(x.f.id, id);
            player.sendSystemMessage(Component.literal("At the helm of " + x.s.name + ": W/S sail, A/D steer, sneak to leave."));
        }
        return InteractionResult.CONSUME;
    }

    private static void say(Player p, String msg) { p.displayClientMessage(Component.literal(msg), true); }
}
