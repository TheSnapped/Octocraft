package dev.octocraft.war;

import dev.octocraft.registry.ModEntities;
import dev.octocraft.registry.ModItems;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The level of detail of the army: a division within {@link #UNPACK} blocks of a player is unpacked into real
 * soldiers ({@link SoldierEntity}), one for every {@link #MEN_PER_SOLDIER} of its men (at most {@link #MAX_SOLDIERS}),
 * armed from its composition and standing in its formation round its position; when no player is within
 * {@link #PACK} blocks they are packed away again and the division goes on by the field maths alone. The division's
 * position, orders and fights are always the field model's; the soldiers keep to it, and each one killed takes his
 * share of the division's men and equipment with him.
 */
public final class Soldiers {
    private Soldiers() {}

    public static double UNPACK = 160, PACK = 220;
    public static int MEN_PER_SOLDIER = 4, MAX_SOLDIERS = 32;

    private static final Map<UUID, List<SoldierEntity>> LIVE = new HashMap<>();
    public static final int SQUAD = 8;

    /** blocks: a squad's own position lapses once its division has moved this far from where it was ordered */
    public static double SQUAD_ORDER_LAPSE = 150;

    /**
     * a player's order to some of a division's squads: at a point to hold (in cover) or assault; at null back into
     * the division's formation (squads null: all of them, rules of engagement included)
     */
    public static void orderSquads(Division d, List<Integer> squads, double[] at, boolean assault) {
        if (squads == null) { d.squads.clear(); return; }
        for (int s : squads) {
            Division.SquadOrder o = d.squads.get(s);
            Doctrine.Roe roe = o == null ? null : o.roe();
            if (at == null && roe == null) d.squads.remove(s);
            else d.squads.put(s, new Division.SquadOrder(at == null ? Double.NaN : at[0], at == null ? Double.NaN : at[1], assault, roe, d.x, d.z));
        }
    }

    /** a squad's own rules of engagement (null: back to the division's) */
    public static void squadRoe(Division d, List<Integer> squads, Doctrine.Roe roe) {
        for (int s : squads) {
            Division.SquadOrder o = d.squads.get(s);
            if (o == null && roe == null) continue;
            Division.SquadOrder n = o == null ? new Division.SquadOrder(Double.NaN, Double.NaN, false, roe, d.x, d.z)
                    : new Division.SquadOrder(o.x(), o.z(), o.assault(), roe, o.ox(), o.oz());
            if (!n.placed() && roe == null) d.squads.remove(s); else d.squads.put(s, n);
        }
    }

    /** a squad's own standing order to a point, or null (lapsed once the division has moved on) */
    static Division.SquadOrder squadOrder(Division d, int squad) {
        Division.SquadOrder o = d.squads.get(squad);
        if (o == null || !o.placed()) return null;
        if (Math.hypot(d.x - o.ox(), d.z - o.oz()) > SQUAD_ORDER_LAPSE) {
            if (o.roe() == null) d.squads.remove(squad);
            else d.squads.put(squad, new Division.SquadOrder(Double.NaN, Double.NaN, false, o.roe(), o.ox(), o.oz()));
            return null;
        }
        return o;
    }

    /** soldier i's place, with his squad's own orders taken into account */
    static double[] placeOf(Division d, int i, int n) {
        Division.SquadOrder o = squadOrder(d, i / SQUAD);
        if (o == null) return place(d, i, n);
        double[] at = {o.x(), o.z()};
        int k = i % SQUAD;                                        // a squad's own little line, 2 m apart, facing the division's way
        double yaw = Math.toRadians(d.facing), rx = -Math.cos(yaw), rz = -Math.sin(yaw);
        double across = (k % 4 - 1.5) * 2.0, back = (k / 4) * 2.0;
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);
        return new double[] {at[0] + rx * across - fx * back, at[1] + rz * across - fz * back};
    }

    public static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        if (level.getGameTime() % 20 == 15 && !LIVE.isEmpty()) {          // the chain of command plans once a second
            WorldSnapshot w = OctoWorldData.get(server).state;
            for (var e : LIVE.entrySet()) {
                Division d = null;
                for (Division x : w.divisions) if (x.id.equals(e.getKey())) { d = x; break; }
                if (d != null) Tactics.plan(level, d, e.getValue());
            }
        }
        if (level.getGameTime() % 20 != 5) return;
        WorldSnapshot w = OctoWorldData.get(server).state;
        List<ServerPlayer> players = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (p.level() == level && !p.isSpectator()) players.add(p);
        Map<UUID, Division> byId = new HashMap<>();
        for (Division d : w.divisions) byId.put(d.id, d);
        // pack the ones no player is near, and those gone, embarked or broken up
        for (Iterator<Map.Entry<UUID, List<SoldierEntity>>> it = LIVE.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Division d = byId.get(e.getKey());
            e.getValue().removeIf(s -> !s.isAlive() || s.isRemoved());
            if (d == null || !d.embarked.isEmpty() || d.training() || nearest(players, d) > PACK || e.getValue().isEmpty()) {
                for (SoldierEntity s : e.getValue()) s.discard();
                DivisionVehicles.pack(server, e.getKey());
                if (d != null) d.deployed = false;
                Tactics.forget(e.getKey());
                it.remove();
            }
        }
        // unpack the ones a player has come near
        for (Division d : w.divisions) {
            if (LIVE.containsKey(d.id) || !d.placed || d.training() || !d.embarked.isEmpty() || d.men <= 0) continue;
            if (nearest(players, d) > UNPACK) continue;
            if (!level.isLoaded(BlockPos.containing(d.x, 64, d.z))) continue;
            unpack(level, w, d);
        }
    }

    private static double nearest(List<ServerPlayer> players, Division d) {
        double best = Double.MAX_VALUE;
        for (ServerPlayer p : players) best = Math.min(best, Math.hypot(p.getX() - d.x, p.getZ() - d.z));
        return best;
    }

    /**
     * where a man stands at x, z: the ground, or the floor under a roof rather than the roof itself (a building's roof
     * is a thin skin with air under it; natural ground is solid for a few blocks down)
     */
    public static int standY(net.minecraft.server.level.ServerLevel level, int x, int z) {
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        net.minecraft.core.BlockPos.MutableBlockPos p = new net.minecraft.core.BlockPos.MutableBlockPos(x, top - 2, z);
        if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) return top;      // solid under the surface: ground
        for (int y = top - 2; y > top - 14; y--) {                                           // down through the room to its floor
            p.setY(y - 1);
            if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) {
                p.setY(y + 1);
                return level.getBlockState(p).getCollisionShape(level, p).isEmpty() ? y : top;
            }
        }
        return top;
    }

    /** seconds after an airdrop in which a division shown near a player is still coming down under its canopies */
    public static int DROP_SECONDS = 20;
    private static final java.util.Random RND = new java.util.Random();

    static void unpack(ServerLevel level, WorldSnapshot w, Division d) {
        int n = count(d);
        Nation nation = w.nations.get(d.nation);
        String culture = nation == null ? "central_european" : nation.culture;
        List<GunItem.Spec> arms = arms(d, n);
        List<SoldierEntity> out = new ArrayList<>();
        LIVE.put(d.id, out);
        for (int i = 0; i < n; i++) {
            SoldierEntity s = ModEntities.SOLDIER.get().create(level);
            if (s == null) continue;
            GunItem.Spec spec = arms.get(i);
            ItemStack gun = new ItemStack(switch (spec) {
                case SMG -> ModItems.SUBMACHINE_GUN.get();
                case LMG -> ModItems.MACHINE_GUN.get();
                case MARKSMAN -> ModItems.MARKSMAN_RIFLE.get();
                case FLAME -> ModItems.FLAMETHROWER.get();
                default -> ModItems.RIFLE.get();
            });
            s.setup(d.id, d.nation, i, culture, spec == GunItem.Spec.FLAME ? GunItem.Spec.SMG : spec, gun);
            double[] at = place(d, i, n);
            int y = standY(level, (int) Math.floor(at[0]), (int) Math.floor(at[1]));
            boolean jumping = d.droppedAt > 0 && level.getGameTime() - d.droppedAt < DROP_SECONDS * 20L;
            if (jumping) {                                        // just jumped: a stick of men coming down over the zone
                at[0] += (RND.nextDouble() - 0.5) * 24;
                at[1] += (RND.nextDouble() - 0.5) * 24;
                y = standY(level, (int) Math.floor(at[0]), (int) Math.floor(at[1])) + 38 + (i % 8) * 4 + RND.nextInt(3);
                s.setChute(true);
            }
            s.moveTo(at[0], y, at[1], d.facing, 0);
            s.setCustomName(null);
            level.addFreshEntity(s);
            out.add(s);
        }
        DivisionVehicles.unpack(level, w, d);
        d.deployed = true;
        Tactics.forget(d.id);
        Tactics.plan(level, d, out);
    }

    /** how many soldiers the division shows */
    static int count(Division d) {
        return Math.max(1, Math.min(MAX_SOLDIERS, (int) Math.round(d.men * Math.max(0.1, d.equipment) / MEN_PER_SOLDIER)));
    }

    static int count(UUID division) {
        List<SoldierEntity> l = LIVE.get(division);
        return l == null || l.isEmpty() ? 1 : Math.max(l.size(), maxSlot(l) + 1);
    }

    private static int maxSlot(List<SoldierEntity> l) {
        int m = 0;
        for (SoldierEntity s : l) m = Math.max(m, s.slot);
        return m;
    }

    /**
     * the weapons, squad by squad: every eight men are five riflemen, a sub-machine gunner, a machine gunner and a
     * marksman, as a rifle squad is issued them; machine-gun teams in the division add a second machine gun to the
     * squads, assault and mechanised infantry a second sub-machine gun
     */
    static List<GunItem.Spec> arms(Division d, int n) {
        int lines = 0, mg = 0, smg = 0;
        for (String slot : d.slots) {
            UnitType u = UnitType.ALL.get(slot);
            if (u == null || u.support()) continue;
            lines++;
            if (u.tags().contains(UnitType.Tag.MG)) mg++;
            if (u.equipment().getOrDefault("octocraft:submachine_gun", 0) > 1) smg++;
        }
        List<GunItem.Spec> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            GunItem.Spec s = switch (i % 8) {
                case 1 -> GunItem.Spec.SMG;
                case 3 -> GunItem.Spec.LMG;
                case 6 -> GunItem.Spec.MARKSMAN;
                case 5 -> lines > 0 && mg * 3 >= lines ? GunItem.Spec.LMG : GunItem.Spec.RIFLE;
                case 7 -> lines > 0 && smg * 3 >= lines ? GunItem.Spec.SMG : GunItem.Spec.RIFLE;
                default -> GunItem.Spec.RIFLE;
            };
            out.add(s);
        }
        return out;
    }

    /**
     * soldier i's place: the division's formation round its position, facing its way; a line is two ranks across
     * the front, a column files behind, a wedge forms a V
     */
    public static double[] place(Division d, int i, int n) {
        double yaw = Math.toRadians(d.facing);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);              // forward
        double rx = -fz, rz = fx;                                     // right
        double across, back;
        switch (d.formation) {
            case COLUMN -> { across = (i % 2 - 0.5) * 2.5; back = (i / 2) * 2.5 - n * 0.6; }
            case WEDGE -> {
                int side = i % 2 == 0 ? 1 : -1, k = (i + 1) / 2;
                across = side * k * 2.2;
                back = k * 1.8 - n * 0.4;
            }
            default -> {
                int perRank = Math.max(1, (n + 1) / 2);
                across = (i % perRank - (perRank - 1) / 2.0) * 3.0;
                back = (i / perRank) * 3.0;
            }
        }
        return new double[] {d.x + rx * across - fx * back, d.z + rz * across - fz * back};
    }

    static Division division(MinecraftServer server, UUID id) {
        for (Division d : OctoWorldData.get(server).state.divisions) if (d.id.equals(id)) return d;
        return null;
    }

    /** a soldier killed: his share of the division's men and equipment is lost */
    static void casualty(ServerLevel level, SoldierEntity s) {
        Division d = division(level.getServer(), s.division);
        if (d == null) return;
        int men = Math.min(d.men, MEN_PER_SOLDIER);
        if (d.men > 0) d.equipment = Math.max(0.05, d.equipment - d.equipment * men / (double) d.men * 0.5);
        d.men -= men;
        if (d.org >= 0) d.org = Math.max(0, d.org - d.orgMax() * 0.01);
        OctoWorldData.get(level.getServer()).setDirty();
    }

    /** the soldiers of a division standing in the world now (devtest, the squad view) */
    public static List<SoldierEntity> of(UUID division) {
        List<SoldierEntity> l = LIVE.get(division);
        return l == null ? List.of() : List.copyOf(l);
    }

    /** a server stop or a world change: forget everything (the entities aren't saved) */
    public static void clear() { LIVE.clear(); Tactics.clear(); dev.octocraft.vehicle.Wrecks.clear(); dev.octocraft.vehicle.Garrisons.clear(); DivisionVehicles.clear(null); dev.octocraft.war.air.WingVisuals.clear(); }
}
