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
    public static int MEN_PER_SOLDIER = 2, MAX_SOLDIERS = 36;

    private static final Map<UUID, List<SoldierEntity>> LIVE = new HashMap<>();
    /** how many soldiers of each arm (Drill.Arm) an unpacked division shows now */
    private static final Map<UUID, int[]> ARMS = new HashMap<>();

    /** the division's soldiers of one arm standing now */
    static int armCount(UUID division, Drill.Arm a) {
        int[] c = ARMS.get(division);
        return c == null ? 0 : c[a.ordinal()];
    }

    /**
     * the ranks close up: each man keeps his place in his arm's formation while there is one, and the men at the tail
     * step into the places of those who fell
     */
    private static void closeUp(UUID id, List<SoldierEntity> men) {
        int[] n = new int[3];
        for (SoldierEntity s : men) if (s.isAlive()) n[s.arm.ordinal()]++;
        boolean[][] held = new boolean[3][];
        for (int a = 0; a < 3; a++) held[a] = new boolean[n[a]];
        List<SoldierEntity> spare = new ArrayList<>();
        for (SoldierEntity s : men) {
            if (!s.isAlive()) continue;
            boolean[] h = held[s.arm.ordinal()];
            if (s.armIndex >= 0 && s.armIndex < h.length && !h[s.armIndex]) h[s.armIndex] = true; else spare.add(s);
        }
        for (SoldierEntity s : spare) {
            boolean[] h = held[s.arm.ordinal()];
            for (int i = 0; i < h.length; i++) if (!h[i]) { h[i] = true; s.armIndex = i; break; }
        }
        ARMS.put(id, n);
    }

    /**
     * which arm each of the n soldiers shown belongs to, and his unit: the fighting units share them out by slots, but
     * every gun shown gets a crew ({@link DivisionVehicles#CREW} men, as far as half the force goes) and a squadron at
     * least two horsemen. The first man is the officer and goes with the main arm.
     */
    static List<UnitType> roster(Division d, int n) {
        Map<Drill.Arm, List<UnitType>> units = new java.util.EnumMap<>(Drill.Arm.class);
        int slots = 0;
        for (String slot : d.slots) {
            UnitType u = UnitType.get(slot.startsWith("+") ? slot.substring(1) : slot);
            if (u == null || !Drill.fighting(u)) continue;
            units.computeIfAbsent(Drill.arm(u), k -> new ArrayList<>()).add(u);
            slots++;
        }
        List<UnitType> out = new ArrayList<>();
        if (slots == 0) { for (int i = 0; i < n; i++) out.add(null); return out; }
        Map<Drill.Arm, Integer> want = new java.util.EnumMap<>(Drill.Arm.class);
        for (var e : units.entrySet()) want.put(e.getKey(), (int) Math.round(n * e.getValue().size() / (double) slots));
        if (units.size() > 1) {
            if (units.containsKey(Drill.Arm.GUNS))
                want.merge(Drill.Arm.GUNS, Math.min(n * 2 / 3, DivisionVehicles.guns(d) * SHOWN_CREW), Math::max);
            if (units.containsKey(Drill.Arm.HORSE)) want.merge(Drill.Arm.HORSE, 2, Math::max);
        }
        Drill.Arm main = units.containsKey(Drill.Arm.FOOT) ? Drill.Arm.FOOT : units.containsKey(Drill.Arm.HORSE) ? Drill.Arm.HORSE : Drill.Arm.GUNS;
        int rest = n;
        for (var e : want.entrySet()) if (e.getKey() != main) { e.setValue(Math.max(0, Math.min(rest - 1, e.getValue()))); rest -= e.getValue(); }
        want.put(main, Math.max(1, rest));
        List<Drill.Arm> order = new ArrayList<>(List.of(main));
        for (Drill.Arm a : Drill.Arm.values()) if (a != main && want.containsKey(a)) order.add(a);
        for (Drill.Arm a : order) {
            List<UnitType> us = units.get(a);
            int k = want.get(a);
            for (int i = 0; i < k && out.size() < n; i++) out.add(us.get(Math.min(us.size() - 1, i * us.size() / Math.max(1, k))));
        }
        while (out.size() < n) out.add(units.get(main).getLast());
        return out;
    }
    /** gunners shown at each gun (of DivisionVehicles.CREW posts) */
    static final int SHOWN_CREW = 4;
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
        double[] mg = DivisionVehicles.mgPost(d, i);
        if (mg != null) return mg;
        Division.SquadOrder o = squadOrder(d, i / SQUAD);
        if (o == null) return place(d, i, n);
        double[] at = {o.x(), o.z()};
        int k = i % SQUAD;                                        // a squad's own little line, 2 m apart, facing the division's way
        double yaw = Math.toRadians(d.facing), rx = -Math.cos(yaw), rz = -Math.sin(yaw);
        double across = (k % 4 - 1.5) * 2.0, back = (k / 4) * 2.0;
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);
        return new double[] {at[0] + rx * across - fx * back, at[1] + rz * across - fz * back};
    }

    /** blocks a man looks round his place in the line for dry ground when it lies in water */
    private static final int DRY_SEARCH = 16;

    private static boolean wet(ServerLevel level, int x, int z) {
        return !level.getFluidState(new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z)).isEmpty();
    }

    /** his place, or the nearest dry ground to it while the line stands by the water (a beach, a river bank) */
    static double[] dry(ServerLevel level, double[] at) {
        int x = (int) Math.floor(at[0]), z = (int) Math.floor(at[1]);
        if (!wet(level, x, z)) return at;
        for (int r = 2; r <= DRY_SEARCH; r += 2)
            for (int k = 0; k < 12; k++) {
                double a = Math.PI * 2 * k / 12;
                int bx = (int) Math.floor(at[0] + Math.cos(a) * r), bz = (int) Math.floor(at[1] + Math.sin(a) * r);
                if (!wet(level, bx, bz)) return new double[] {bx + 0.5, bz + 0.5};
            }
        return at;
    }

    public static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        if (level.getGameTime() % 20 == 15 && !LIVE.isEmpty()) {          // the chain of command plans once a second
            WorldSnapshot w = OctoWorldData.get(server).state;
            for (var e : LIVE.entrySet()) {
                Division d = null;
                for (Division x : w.divisions) if (x.id.equals(e.getKey())) { d = x; break; }
                closeUp(e.getKey(), e.getValue());
                if (d != null) Tactics.plan(level, d, e.getValue());
            }
        }
        if (level.getGameTime() % 20 != 5) return;
        WorldSnapshot w = OctoWorldData.get(server).state;
        List<double[]> players = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.level() != level) continue;
            if (!p.isSpectator()) players.add(new double[] {p.getX(), p.getZ()});
            var eye = dev.octocraft.world.EagleView.centre(p);              // a commander's camera out over the field sees men, not counters
            if (eye != null) players.add(new double[] {eye.getMiddleBlockX(), eye.getMiddleBlockZ()});
        }
        Map<UUID, Division> byId = new HashMap<>();
        for (Division d : w.divisions) byId.put(d.id, d);
        // pack the ones no player is near, and those gone, embarked or broken up
        for (Iterator<Map.Entry<UUID, List<SoldierEntity>>> it = LIVE.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Division d = byId.get(e.getKey());
            e.getValue().removeIf(s -> !s.isAlive() || s.isRemoved());
            if (d == null || !d.embarked.isEmpty() || d.training() || d.stationed() || nearest(players, d) > PACK || e.getValue().isEmpty()) {
                for (SoldierEntity s : e.getValue()) s.discard();
                DivisionVehicles.pack(server, e.getKey());
                if (d != null) d.deployed = false;
                Tactics.forget(e.getKey());
                ARMS.remove(e.getKey());
                it.remove();
            }
        }
        // unpack the ones a player has come near
        for (Division d : w.divisions) {
            if (LIVE.containsKey(d.id) || !d.placed || d.stationed() || d.training() || !d.embarked.isEmpty() || d.men <= 0) continue;
            if (nearest(players, d) > UNPACK) continue;
            if (!level.isLoaded(BlockPos.containing(d.x, 64, d.z))) continue;
            unpack(level, w, d);
        }
    }

    private static double nearest(List<double[]> players, Division d) {
        double best = Double.MAX_VALUE;
        for (double[] p : players) best = Math.min(best, Math.hypot(p[0] - d.x, p[1] - d.z));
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


    /** whether any soldier of the division has an enemy in his sights */
    static boolean sighted(UUID division) {
        for (SoldierEntity s : LIVE.getOrDefault(division, List.of())) if (s.isAlive() && s.aiming()) return true;
        return false;
    }

    static void unpack(ServerLevel level, WorldSnapshot w, Division d) {
        int n = count(d);
        Nation nation = w.nations.get(d.nation);
        String culture = nation == null ? "german" : nation.culture;
        List<GunItem.Spec> arms = arms(d, n);
        List<SoldierEntity> out = new ArrayList<>();
        LIVE.put(d.id, out);
        List<UnitType> roster = roster(d, n);
        int[] arm = new int[3];
        for (UnitType u : roster) arm[(u == null ? Drill.Arm.FOOT : Drill.arm(u)).ordinal()]++;
        ARMS.put(d.id, arm);
        int[] next = new int[3];
        for (int i = 0; i < n; i++) {
            SoldierEntity s = ModEntities.SOLDIER.get().create(level);
            if (s == null) continue;
            GunItem.Spec spec = arms.get(i);
            ItemStack gun = new ItemStack(switch (spec) {
                case MUSKET -> ModItems.MUSKET.get();
                case MAGAZINE -> ModItems.MAGAZINE_RIFLE.get();
                default -> ModItems.RIFLE.get();
            });
            s.setup(d.id, d.nation, i, culture, spec, gun);
            UnitType unit = roster.get(i);
            s.setDress(i == 0 && n > 1 ? "officer" : unit == null ? "" : unit.id());
            s.arm = unit == null ? Drill.Arm.FOOT : Drill.arm(unit);
            s.armIndex = next[s.arm.ordinal()]++;
            s.setMounted(s.arm == Drill.Arm.HORSE);
            double[] at = Drill.formed(d) || s.arm != Drill.Arm.FOOT ? Drill.place(d, s.arm, s.armIndex, arm[s.arm.ordinal()], arm[0]) : place(d, i, n);
            int y = standY(level, (int) Math.floor(at[0]), (int) Math.floor(at[1]));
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

    /** a division split or rejoined: its soldiers and vehicles are packed away, to be unpacked afresh next second */
    public static void repack(MinecraftServer server, UUID id) {
        List<SoldierEntity> l = LIVE.remove(id);
        ARMS.remove(id);
        if (l != null) for (SoldierEntity s : l) s.discard();
        DivisionVehicles.pack(server, id);
        Tactics.forget(id);
        Division d = division(server, id);
        if (d != null) d.deployed = false;
    }

    /** its arms have changed (war.Rearm): the men standing in the field get theirs */
    static void reissue(MinecraftServer server, Division d) {
        List<SoldierEntity> l = LIVE.get(d.id);
        if (l == null || l.isEmpty()) return;
        List<GunItem.Spec> arms = arms(d, count(d.id));
        for (SoldierEntity s : l) if (s.isAlive() && s.slot < arms.size()) s.reissue(arms.get(s.slot));
    }

    /** how many soldiers the division shows */
    static int count(Division d) {
        int n = Math.max(1, Math.min(MAX_SOLDIERS, (int) Math.round(d.men * Math.max(0.1, d.equipment) / MEN_PER_SOLDIER)));
        int guns = DivisionVehicles.guns(d);
        if (guns == 0) return n;
        // a gun always shows a crew that can serve it, however few men the battery counts (each then stands for fewer)
        int slots = 0, batteries = 0;
        for (String slot : d.slots) {
            UnitType u = UnitType.get(slot.startsWith("+") ? slot.substring(1) : slot);
            if (u == null || !Drill.fighting(u)) continue;
            slots++;
            if (Drill.arm(u) == Drill.Arm.GUNS) batteries++;
        }
        int others = slots == 0 ? 0 : n * (slots - batteries) / slots;
        double left = Math.min(1, d.men / (double) Math.max(1, d.stats().men));      // a battery shot to pieces shows it
        return Math.max(n, others + (int) Math.ceil(guns * SHOWN_CREW * left));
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
        // the force's line companies' arms, in proportion: breech-loaders and rifle-muskets
        double rifle = 0, musket = 0, carbine = 0, marks = 0;
        for (String slot : d.slots) {
            UnitType u = UnitType.ALL.get(slot);
            if (u == null || u.support()) continue;
            rifle += u.equipment().getOrDefault("octocraft:rifle", 0);
            musket += u.equipment().getOrDefault("octocraft:musket", 0);
        }
        double tot = rifle + musket + carbine + marks;
        List<GunItem.Spec> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (tot <= 0) { out.add(GunItem.Spec.RIFLE); continue; }
            double f = ((i * 5 + 2) % n + 0.5) / n * tot;            // spread through the ranks, not in blocks
            out.add(f < rifle * d.stats().magazine ? GunItem.Spec.MAGAZINE : f < rifle ? GunItem.Spec.RIFLE : GunItem.Spec.MUSKET);
        }
        return out;
    }

    /**
     * soldier i's place: the division's formation round its position, facing its way; a line is two ranks across
     * the front, a column files behind, a wedge forms a V
     */
    public static double[] place(Division d, int i, int n) {
        double[] in = Trenches.post(d, i, n);
        if (in != null) return in;
        if (Drill.formed(d)) { double[] p = Drill.place(d, i, n); return new double[] {p[0], p[1]}; }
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
        int shown = 1;
        for (SoldierEntity o : LIVE.getOrDefault(d.id, List.of())) if (o != s && o.isAlive()) shown++;
        int men = Math.min(d.men, Math.max(1, (int) Math.round(d.men / (double) shown)));
        if (d.men > 0) d.equipment = Math.max(0.05, d.equipment - d.equipment * men / (double) d.men * 0.5);
        d.men -= men;
        d.shotAt = level.getGameTime();
        // and the rest see him fall: they break after losing about a third, as a unit does that fights on the map alone
        if (d.org >= 0) d.org = Math.max(0, d.org - d.orgMax() * Drill.LOSS_MORALE * men / Math.max(1.0, d.menRaised)
                * Drill.steadiness(d, OctoWorldData.get(level.getServer()).state.divisions, dev.octocraft.war.Field.Terrain.PLAINS));
        OctoWorldData.get(level.getServer()).setDirty();
    }

    /** the soldiers of a division standing in the world now (devtest, the squad view) */
    public static List<SoldierEntity> of(UUID division) {
        List<SoldierEntity> l = LIVE.get(division);
        return l == null ? List.of() : List.copyOf(l);
    }

    /** a server stop or a world change: forget everything (the entities aren't saved) */
    public static void clear() { LIVE.clear(); ARMS.clear(); Tactics.clear(); Brigades.clear(); dev.octocraft.vehicle.Wrecks.clear(); dev.octocraft.vehicle.Garrisons.clear(); DivisionVehicles.clear(null); dev.octocraft.war.air.WingVisuals.clear(); }
}
