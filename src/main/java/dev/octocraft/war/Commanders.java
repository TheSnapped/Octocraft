package dev.octocraft.war;

import dev.octocraft.registry.ModEntities;
import dev.octocraft.registry.ModItems;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Relation;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Generals in the field: a general at the head of a division is there himself, on horseback. He rides with his army of
 * his own accord, a little behind its middle, and can be sent somewhere else (the commander's map or the battle view:
 * click him, right-click the ground); he holds that place until he is told to rejoin the army, or it has marched
 * {@link #LEFT_BEHIND} blocks away from him. The men near him stand firmer ({@link Drill#steadiness}, measured from
 * where he is), so he is worth taking where the line is shaking, and worth keeping out of the enemy's way: he can be
 * wounded, killed or ridden down and taken.
 *
 * <p>His place is kept as numbers once a second; near a player he is a real rider ({@link SoldierEntity}, dress "general").
 */
public final class Commanders {
    private Commanders() {}

    /** blocks behind the army's middle he keeps, and a second's ride at a canter and at the gallop */
    public static double BEHIND = 16, CANTER = 5, GALLOP = 9;
    /** the army this far from where he was told to stand: he goes after it */
    public static double LEFT_BEHIND = 220;
    /** a wounded general is out of the field this many ticks */
    public static int WOUND_TICKS = 20 * 240;
    /** an enemy division this near with none of his own within {@link #GUARDED}: they ride him down */
    public static double TAKEN = 14, GUARDED = 40;

    /** the riders in the world, by general */
    private static final Map<UUID, SoldierEntity> RIDERS = new HashMap<>();

    public static void clear() { RIDERS.clear(); }

    public static SoldierEntity rider(UUID general) { return RIDERS.get(general); }

    /** can he be in the field now: at the head of a division that is out there, whole and not at school */
    public static boolean inField(WorldSnapshot w, General g, long now) {
        if (g.division == null || g.atSchool() || now < g.woundedUntil) return false;
        Division d = own(w, g);
        return d != null && d.placed && !d.training() && !d.stationed() && d.embarked.isEmpty() && d.railTo == null && d.men > 0;
    }

    /** the generals who cross with this division when it goes ashore */
    static int ridingWith(MinecraftServer server, UUID division) {
        WorldSnapshot w = OctoWorldData.get(server).state;
        int n = 0;
        for (General g : w.generals) if (division.equals(g.division) && inField(w, g, server.overworld().getGameTime())) n++;
        return n;
    }

    private static Division own(WorldSnapshot w, General g) {
        for (Division d : w.divisions) if (d.id.equals(g.division)) return d;
        return null;
    }

    /** where he keeps when left to himself: behind the middle of the part of his army that is together with his division */
    static double[] withArmy(WorldSnapshot w, General g, Division own) {
        double x = own.x, z = own.z;
        int n = 1;
        for (Division d : w.divisions)
            if (d != own && g.attached.contains(d.id) && d.placed && !d.stationed() && d.embarked.isEmpty() && Field.dist(d, own) < 200) { x += d.x; z += d.z; n++; }
        double yaw = Math.toRadians(own.facing);
        return new double[] {x / n + Math.sin(yaw) * BEHIND, z / n - Math.cos(yaw) * BEHIND};
    }

    /** once a second, after the divisions have moved */
    static void second(MinecraftServer server, WorldSnapshot w, long now) {
        ServerLevel level = server.overworld();
        List<double[]> eyes = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.level() != level) continue;
            if (!p.isSpectator()) eyes.add(new double[] {p.getX(), p.getZ()});
            var eye = dev.octocraft.world.EagleView.centre(p);
            if (eye != null) eyes.add(new double[] {eye.getMiddleBlockX(), eye.getMiddleBlockZ()});
        }
        for (General g : new ArrayList<>(w.generals)) {
            if (!inField(w, g, now)) {
                g.placed = false;
                if (g.division == null) g.held = false;
                pack(g.id);
                continue;
            }
            Division own = own(w, g);
            if (own.afloat()) {                                                // in the flatboats with his division's horses
                g.x = own.x; g.z = own.z; g.facing = own.facing; g.placed = true; g.held = false;
                rider(level, w, g, own, eyes);
                continue;
            }
            double[] home = withArmy(w, g, own);
            if (!g.placed) { g.x = home[0]; g.z = home[1]; g.placed = true; g.held = false; }
            if (g.held && Math.hypot(own.x - g.hx, own.z - g.hz) > LEFT_BEHIND) {
                g.held = false;
                g.note("Rode after the army: it had left me behind.", now);
            }
            double[] to = g.held ? new double[] {g.hx, g.hz} : home;
            double dx = to[0] - g.x, dz = to[1] - g.z, far = Math.hypot(dx, dz);
            boolean moving = far > (g.held ? 1.5 : 7);                         // with the army he doesn't fidget about after every step
            if (moving) {
                double step = Math.min(far, far > 40 || g.held && far > 12 ? GALLOP : CANTER);
                if (far > 600) step = far;                                        // the army went by train or ship: he is with it
                g.x += dx / far * step;
                g.z += dz / far * step;
                g.facing = Field.yaw(dx, dz);
            } else {
                Division e = enemyNear(w, g.nation, g.x, g.z, 260);
                g.facing = e != null ? Field.yaw(e.x - g.x, e.z - g.z) : own.facing;
            }
            rider(level, w, g, own, eyes);
            if (caught(server, w, g, now)) OctoWorldData.get(server).setDirty();
        }
        for (Iterator<Map.Entry<UUID, SoldierEntity>> it = RIDERS.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (w.generals.stream().noneMatch(g -> g.id.equals(e.getKey()))) { e.getValue().discard(); it.remove(); }
        }
    }

    private static Division enemyNear(WorldSnapshot w, UUID nation, double x, double z, double r) {
        Division best = null;
        double bd = r;
        for (Division d : w.divisions) {
            if (!d.placed || d.stationed() || !d.embarked.isEmpty() || w.relation(nation, d.nation) != Relation.WAR) continue;
            double q = Math.hypot(d.x - x, d.z - z);
            if (q < bd) { bd = q; best = d; }
        }
        return best;
    }

    /** an enemy force is upon him and nobody of his own is by: taken, unless he gets clear */
    private static boolean caught(MinecraftServer server, WorldSnapshot w, General g, long now) {
        Division e = enemyNear(w, g.nation, g.x, g.z, TAKEN);
        if (e == null || e.routing || e.shattered) return false;
        for (Division d : w.divisions)
            if (d.nation.equals(g.nation) && d.placed && !d.routing && Math.hypot(d.x - g.x, d.z - g.z) < GUARDED) return false;
        if (General.ROLL.getAsDouble() < 0.25) {
            fate(server, w, g, "captured", " by " + e.name + ", riding alone.");
            return true;
        }
        g.held = false;                                                         // he spurs for his own lines
        return false;
    }

    private static void fate(MinecraftServer server, WorldSnapshot w, General g, String how, String tail) {
        w.generals.remove(g);
        pack(g.id);
        Operations.LAST_FATE = how;
        Nation n = w.nations.get(g.nation);
        if (n != null) Operations.tell(server, n, "§4" + g.title() + " was " + how + tail);
    }

    /** his horse went down under fire: killed, or wounded and carried off the field */
    static void fallen(ServerLevel level, SoldierEntity s) {
        OctoWorldData data = OctoWorldData.get(level.getServer());
        WorldSnapshot w = data.state;
        RIDERS.remove(s.general);
        for (General g : new ArrayList<>(w.generals)) {
            if (!g.id.equals(s.general)) continue;
            long now = level.getGameTime();
            // the men who saw it
            for (Division d : w.divisions)
                if (d.nation.equals(g.nation) && d.placed && Math.hypot(d.x - g.x, d.z - g.z) <= Drill.GENERAL_AURA && d.org >= 0)
                    d.org = Math.max(0, d.org - d.orgMax() * 0.08);
            if (General.ROLL.getAsDouble() < 0.35) fate(level.getServer(), w, g, "killed", " in the field.");
            else {
                g.woundedUntil = now + WOUND_TICKS;
                g.placed = false;
                g.held = false;
                g.note("Wounded and carried from the field.", now);
                Nation n = w.nations.get(g.nation);
                if (n != null) Operations.tell(level.getServer(), n, "§c" + g.title() + " is wounded: he will be back with his army in "
                        + WOUND_TICKS / 1200 + " minutes.");
            }
            data.setDirty();
        }
    }

    private static void pack(UUID id) {
        SoldierEntity s = RIDERS.remove(id);
        if (s != null) s.discard();
    }

    private static void rider(ServerLevel level, WorldSnapshot w, General g, Division own, List<double[]> eyes) {
        double near = Double.MAX_VALUE;
        for (double[] e : eyes) near = Math.min(near, Math.hypot(e[0] - g.x, e[1] - g.z));
        SoldierEntity s = RIDERS.get(g.id);
        if (s != null && (s.isRemoved() || !s.isAlive())) { RIDERS.remove(g.id); s = null; }
        int bx = Mth.floor(g.x), bz = Mth.floor(g.z);
        if (near > (s == null ? Soldiers.UNPACK : Soldiers.PACK) || !level.hasChunk(bx >> 4, bz >> 4)) { pack(g.id); return; }
        if (s != null) return;
        s = ModEntities.SOLDIER.get().create(level);
        if (s == null) return;
        Nation n = w.nations.get(g.nation);
        s.setup(own.id, g.nation, 0, n == null ? "german" : n.culture, GunItem.Spec.RIFLE, new ItemStack(ModItems.RIFLE.get()));
        s.asGeneral(g.id);
        s.moveTo(g.x, Soldiers.standY(level, bx, bz), g.z, g.facing, 0);
        s.setCustomName(net.minecraft.network.chat.Component.literal(g.title()));
        level.addFreshEntity(s);
        RIDERS.put(g.id, s);
    }

    /** the rider in the world keeps up with where the general is */
    static void ride(ServerLevel level, SoldierEntity s, long now) {
        General g = null;
        for (General o : OctoWorldData.get(level.getServer()).state.generals) if (o.id.equals(s.general)) { g = o; break; }
        if (g == null || RIDERS.get(g.id) != s) { s.discard(); return; }
        Division own = own(OctoWorldData.get(level.getServer()).state, g);
        if (own != null && own.afloat()) {                                    // he has the last horse's place aboard
            var boat = DivisionVehicles.rideFor(own.id, 0, Soldiers.armCount(own.id, Drill.Arm.HORSE));
            if (boat != null) {
                if (s.getVehicle() != boat) { s.stopRiding(); s.teleportTo(boat.getX(), boat.getY(), boat.getZ()); s.startRiding(boat, true); }
                return;
            }
        }
        if (s.isPassenger()) s.stopRiding();
        double dx = g.x - s.getX(), dz = g.z - s.getZ(), dist = Math.hypot(dx, dz);
        if (dist > 40) {
            s.teleportTo(g.x, Soldiers.standY(level, Mth.floor(g.x), Mth.floor(g.z)), g.z);
        } else if (dist > 2.5) {
            if (now % 5 == 0) s.getNavigation().moveTo(g.x, Soldiers.standY(level, Mth.floor(g.x), Mth.floor(g.z)), g.z, dist > 12 ? 1.5 : 1.0);
        } else {
            s.getNavigation().stop();
            float look = g.facing + (float) Math.sin(now * 0.02) * 25;              // looking over the field
            s.setYRot(g.facing);
            s.yBodyRot = g.facing;
            s.yHeadRot = look;
        }
    }

    /** the player's order: {@code arg} "x|z" to ride there and stay, "ARMY" to ride with the army again */
    public static String order(MinecraftServer server, WorldSnapshot w, Nation n, String id, String arg) {
        General g = Operations.general(w, n.id, id);
        if (g == null) return "No such general.";
        long now = server.overworld().getGameTime();
        if (!inField(w, g, now)) return now < g.woundedUntil ? g.name + " is wounded." : g.name + " isn't in the field.";
        if (arg.equals("ARMY")) { g.held = false; return null; }
        String[] a = arg.split("\\|");
        try {
            double x = Double.parseDouble(a[0]), z = Double.parseDouble(a[1]);
            Division own = own(w, g);
            if (!Double.isFinite(x) || !Double.isFinite(z)) return "That isn't a place.";
            if (own != null && Math.hypot(own.x - x, own.z - z) > LEFT_BEHIND) return g.name + " won't leave his army that far behind (" + (int) LEFT_BEHIND + " blocks at most).";
            g.hx = x;
            g.hz = z;
            g.held = true;
        } catch (RuntimeException e) {
            return "That isn't a place.";
        }
        return null;
    }

    /** every general in the field this nation may see (Live): its own and its allies', an enemy's where his men could be seen */
    static ListTag live(WorldSnapshot w, UUID nation, List<Division> field, boolean all) {
        ListTag out = new ListTag();
        for (General g : w.generals) {
            if (!g.placed) continue;
            boolean own = g.nation.equals(nation);
            if (!own && !all && (nation == null || w.relation(nation, g.nation) != Relation.ALLIANCE)) {
                boolean seen = false;
                for (Division f : field)
                    if (f.nation.equals(nation) && Math.hypot(f.x - g.x, f.z - g.z) < 140) { seen = true; break; }
                if (!seen) continue;
            }
            CompoundTag t = new CompoundTag();
            t.putUUID("id", g.id);
            t.putUUID("nation", g.nation);
            t.putString("name", g.title());
            t.putFloat("x", (float) g.x);
            t.putFloat("z", (float) g.z);
            t.putBoolean("own", own);
            t.putBoolean("held", g.held);
            out.add(t);
        }
        return out;
    }
}
