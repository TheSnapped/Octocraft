package dev.octocraft.war;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.war.navy.Fleet;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Relation;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * The commanders' drawn lines and areas (war.Region) and the formations given to them.
 * <ul>
 * <li>A front line is shared out among its divisions in equal stretches, nearest division to nearest stretch;
 * each defends the middle of its own. When one is lost or another joins, the line is shared out afresh.</li>
 * <li>An objective line: each division attacks toward its stretch and, once there, digs in on it.</li>
 * <li>An air zone: its wings fly their mission over the best target inside it (the fight going worst for
 * the nation, the enemy town, the enemy fleet), or over the middle of it if there is none.</li>
 * <li>A sea area: its fleets patrol round its corners, or strike, raid, escort and bombard inside it.</li>
 * </ul>
 * Formations' priority (1 high - 3 low) orders who is fuelled, armed and sent first.
 */
public final class Fronts {
    private Fronts() {}

    /** network ops (ArmyCommand 400+) */
    public enum Op { CREATE, DELETE, ASSIGN, RELEASE, PRIORITY, RENAME }

    public static final int OP = 400;

    /** how far a division may be from its stretch and still count as on it (blocks) */
    static final double ON_LINE = 24;

    // ---------------------------------------------------------------------------------------------- commands

    /**
     * CREATE: arg "KIND|name", pts the line or outline. DELETE / RENAME: ids[0] the region. ASSIGN: ids[0] the
     * region, the rest divisions, wings or fleets; arg the wing or fleet mission. RELEASE: ids the formations.
     * PRIORITY: ids the formations, arg 1-3.
     */
    public static void command(ServerPlayer p, int op, List<String> ids, List<Double> pts, String arg) {
        if (op < 0 || op >= Op.values().length) return;
        MinecraftServer server = p.server;
        WorldSnapshot w = OctoWorldData.get(server).state;
        Nation n = w.nationOf(p.getUUID());
        if (n == null || !n.isLeader(p.getUUID()) && !n.members.contains(p.getUUID())) return;
        String msg = switch (Op.values()[op]) {
            case CREATE -> {
                String[] a = arg.split("\\|", 2);
                Region.Kind k;
                try { k = Region.Kind.valueOf(a[0]); } catch (IllegalArgumentException e) { yield "Unknown kind."; }
                List<double[]> points = new ArrayList<>();
                for (int i = 0; i + 1 < pts.size(); i += 2) points.add(new double[] {pts.get(i), pts.get(i + 1)});
                if (points.size() < (k.line() ? 2 : 3)) yield k.line() ? "A line needs two points or more." : "An area needs three points or more.";
                if (points.size() > 64) yield "Too many points (64 at most).";
                long same = w.regions.stream().filter(r -> r.nation.equals(n.id) && r.kind == k).count();
                String name = a.length > 1 && !a[1].isBlank() ? a[1].strip() : k.label + " " + (same + 1);
                Region r = new Region(UUID.randomUUID(), n.id, k, name.length() > 32 ? name.substring(0, 32) : name);
                r.points.addAll(points);
                w.regions.add(r);
                yield null;
            }
            case DELETE -> {
                Region r = own(w, n, ids.isEmpty() ? "" : ids.getFirst());
                if (r == null) yield "No such line or area.";
                w.regions.remove(r);
                release(w, r.id);
                yield r.name + " removed: its formations hold where they are.";
            }
            case RENAME -> {
                Region r = own(w, n, ids.isEmpty() ? "" : ids.getFirst());
                String name = arg.strip();
                if (r == null || name.isEmpty()) yield null;
                r.name = name.length() > 32 ? name.substring(0, 32) : name;
                yield null;
            }
            case ASSIGN -> {
                Region r = own(w, n, ids.isEmpty() ? "" : ids.getFirst());
                if (r == null) yield "No such line or area.";
                yield assign(server, w, n, r, ids.subList(1, ids.size()), arg);
            }
            case RELEASE -> {
                for (Fleet f : w.fleets) if (f.nation.equals(n.id) && ids.contains(f.id.toString())) f.region = null;
                yield null;
            }
            case PRIORITY -> {
                int pr;
                try { pr = Math.max(1, Math.min(3, Integer.parseInt(arg.strip()))); } catch (NumberFormatException e) { yield null; }
                for (Fleet f : w.fleets) if (f.nation.equals(n.id) && ids.contains(f.id.toString())) f.priority = pr;
                yield null;
            }
        };
        if (msg != null) OctoNetwork.feedback(p, Component.literal(msg));
        OctoWorldData.get(server).setDirty();
        plan(server, w);
    }

    private static Region own(WorldSnapshot w, Nation n, String id) {
        for (Region r : w.regions) if (r.nation.equals(n.id) && r.id.toString().equals(id)) return r;
        return null;
    }

    /** a deleted line or area: everything given to it goes back under direct orders */
    static void release(WorldSnapshot w, UUID region) {
        for (Fleet f : w.fleets) if (region.equals(f.region)) f.region = null;
    }

    private static String assign(MinecraftServer server, WorldSnapshot w, Nation n, Region r, List<String> ids, String arg) {
        StringBuilder out = new StringBuilder();
        switch (r.kind) {
            case SEA -> {
                Fleet.Mission m;
                try { m = Fleet.Mission.valueOf(arg); } catch (IllegalArgumentException e) { return "Pick the fleet's task in the area."; }
                if (m == Fleet.Mission.INVASION || m == Fleet.Mission.RETURN || m == Fleet.Mission.HOLD || m == Fleet.Mission.MOVE)
                    return "That isn't a task for a sea area.";
                for (Fleet f : w.fleets) {
                    if (!f.nation.equals(n.id) || !ids.contains(f.id.toString())) continue;
                    f.mission = m;
                    f.resume = null;
                    f.region = r.id;
                    f.points.clear();
                    f.points.addAll(r.points.stream().map(double[]::clone).toList());
                    f.leg = 0;
                }
            }
        }
        return out.isEmpty() ? null : out.toString().strip();
    }

    // ---------------------------------------------------------------------------------------------- planning

    /** every few seconds: the formations on lines and in areas get their orders */
    public static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (now % 100 != 37) return;
        plan(server, OctoWorldData.get(server).state);
    }

    static void plan(MinecraftServer server, WorldSnapshot w) {
        if (w.regions.isEmpty()) return;
        for (Region r : new ArrayList<>(w.regions)) {
            if (w.nations.get(r.nation) == null) { w.regions.remove(r); release(w, r.id); continue; }
            switch (r.kind) {
                case SEA -> sea(w, r);
            }
        }
    }

    private static void sea(WorldSnapshot w, Region r) {
        for (Fleet f : w.fleets) {
            if (!r.id.equals(f.region)) continue;
            if (f.mission == Fleet.Mission.RETURN || f.mission == Fleet.Mission.HOLD || f.mission == Fleet.Mission.INVASION) { f.region = null; continue; }
            List<double[]> want = null;
            switch (f.mission) {
                case STRIKE -> {
                    // the strongest enemy fleet inside the area; else round the area
                    Fleet best = null;
                    for (Fleet o : w.fleets)
                        if (w.relation(o.nation, f.nation) == Relation.WAR && r.contains(o.x, o.z) && (best == null || o.strength() > best.strength())) best = o;
                    if (best != null) want = List.of(new double[] {best.x, best.z});
                }
                case BOMBARD -> {
                    // the corner of the area nearest the land battle the nation is losing worst
                    double worst = Double.MAX_VALUE;
                    double[] battle = null;
                    for (Field.Contact c : Field.CONTACTS) {
                        Division own = c.attacker().nation.equals(f.nation) ? c.attacker() : c.defender().nation.equals(f.nation) ? c.defender() : null;
                        if (own == null) continue;
                        if (own.orgShare() < worst) { worst = own.orgShare(); battle = new double[] {own.x, own.z}; }
                    }
                    if (battle != null) {
                        final double[] b = battle;
                        double[] corner = r.points.stream().min(Comparator.comparingDouble(q -> Math.hypot(q[0] - b[0], q[1] - b[1]))).orElse(null);
                        if (corner != null) want = List.of(corner.clone());
                    }
                }
                default -> { }
            }
            if (want == null) want = r.points.stream().map(double[]::clone).toList();
            if (!same(f.points, want)) {
                f.points.clear();
                f.points.addAll(want);
                f.leg = 0;
            }
        }
    }

    private static boolean same(List<double[]> a, List<double[]> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (Math.hypot(a.get(i)[0] - b.get(i)[0], a.get(i)[1] - b.get(i)[1]) > 24) return false;
        return true;
    }

    // ---------------------------------------------------------------------------------------------- the map

    /** the lines and areas a nation's map shows: its own and its allies' */
    public static ListTag live(WorldSnapshot w, UUID nation) {
        ListTag out = new ListTag();
        if (nation == null) return out;
        for (Region r : w.regions) {
            boolean own = r.nation.equals(nation);
            if (!own && w.relation(r.nation, nation) != Relation.ALLIANCE) continue;
            CompoundTag t = r.toTag();
            t.putBoolean("own", own);
            int k = 0;
            for (Fleet f : w.fleets) if (r.id.equals(f.region)) k++;
            t.putInt("assigned", k);
            out.add(t);
        }
        return out;
    }
}
