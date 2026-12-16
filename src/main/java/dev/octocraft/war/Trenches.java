package dev.octocraft.war;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Relation;
import dev.octocraft.world.RouteService;
import dev.octocraft.world.WorldSnapshot;
import dev.octocraft.world.tech.TechService;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Trench lines (docs/TECH_TREE.md, "Trench lines and great forts"): planned on the world map with the road tool, on the
 * nation's own land, unclaimed land, an ally's and an enemy's; dug by the soldiers who stand there, engineers twice as
 * fast, and only while nobody is at their throats. Regiments told to dig walk from stretch to stretch until the line is
 * done. Whoever stands in a finished trench is sheltered by it, its diggers or the men who took it from them.
 */
public final class Trenches {
    /** blocks of trench a nation may have on the map: this many, and this many for each of its people */
    public static int BASE_LENGTH = 600, PER_HEAD = 12;
    public static final int MAX_LENGTH = 12_000;
    /** how near a regiment must stand to work on a stretch; how near to shelter in one */
    public static final double REACH = 40, SHELTER = 24;

    /** the road tool's packet, when it is about trenches */
    public static void handle(ServerPlayer p, RouteService.Op op, String type, List<Long> points, int id) {
        Component msg = switch (op) {
            case BUILD -> plan(p, Trench.Kind.byId(type), points);
            case REMOVE -> remove(p, id);
        };
        if (msg != null) OctoNetwork.feedback(p, msg);
    }

    public static double limit(Nation n) { return BASE_LENGTH + PER_HEAD * (double) n.population; }

    private static Component plan(ServerPlayer p, Trench.Kind kind, List<Long> points) {
        MinecraftServer server = p.server;
        OctoWorldData data = OctoWorldData.get(server);
        WorldSnapshot w = data.state;
        Nation n = w.nationOf(p.getUUID());
        if (n == null) return Component.literal("Found or join a nation first.");
        if (!n.may(p.getUUID(), dev.octocraft.world.Council.Power.ARMY)) return Component.literal("You don't command your nation's army.");
        if (kind == null) return Component.literal("No such trench.");
        String tech = TechService.refusal(w, n, kind.tech, kind.title);
        if (tech != null) return Component.literal(tech);
        if (points.size() < 2) return Component.literal("Click at least two points.");
        if (points.size() > RouteService.MAX_POINTS) return Component.literal("Too many points (max " + RouteService.MAX_POINTS + ").");
        int id = 1;
        double have = 0;
        for (Trench t : w.trenches) { id = Math.max(id, t.id + 1); if (t.nation.equals(n.id)) have += t.length(); }
        Trench t = new Trench(id, n.id, kind, points.stream().mapToLong(Long::longValue).toArray());
        if (t.stretches.isEmpty()) return Component.literal("The points are too close together.");
        if (t.length() > MAX_LENGTH) return Component.literal("Too long (" + Math.round(t.length()) + " blocks; at most " + MAX_LENGTH + " a line). Draw it in parts.");
        if (have + t.length() > limit(n))
            return Component.literal("Your people can keep " + Math.round(limit(n)) + " blocks of trenches; you have " + Math.round(have) + " and this is "
                    + Math.round(t.length()) + " more. Shift-right-click a line on the map to fill it in.");
        for (Trench.Stretch s : t.stretches) {
            UUID bad = barred(w, n.id, (int) Math.floor((s.ax() + s.bx()) / 2), (int) Math.floor((s.az() + s.bz()) / 2));
            if (bad == null) continue;
            Nation o = w.nations.get(bad);
            return Component.literal("It crosses " + (o == null ? "another nation" : o.name) + "'s land near " + Math.round(s.ax()) + ", " + Math.round(s.az())
                    + ": trenches are dug on your own, unclaimed, an ally's or an enemy's land.");
        }
        w.trenches.add(t);
        data.setDirty();
        OctoNetwork.syncAll(server);
        return Component.literal(kind.title + " planned, " + Math.round(t.length()) + " blocks, the enemy on its toothed side. "
                + "Regiments standing on it dig; select others on the map and press Dig to send them.");
    }

    /** the nation on whose land at (x, z) {@code mine} may not dig, or null: it may */
    static UUID barred(WorldSnapshot w, UUID mine, int x, int z) {
        UUID o = w.claims.get(ChunkPos.asLong(x >> 4, z >> 4));
        if (o == null || o.equals(mine)) return null;
        Relation r = w.relation(mine, o);
        return r == Relation.WAR && w.fights(mine, o) || r == Relation.ALLIANCE ? null : o;
    }

    private static Component remove(ServerPlayer p, int id) {
        OctoWorldData data = OctoWorldData.get(p.server);
        WorldSnapshot w = data.state;
        Trench t = w.trench(id);
        if (t == null) return Component.literal("No such trench.");
        Nation n = w.nationOf(p.getUUID());
        boolean own = n != null && n.id.equals(t.nation) && n.may(p.getUUID(), dev.octocraft.world.Council.Power.ARMY);
        if (!own && !p.hasPermissions(2)) return Component.literal("That isn't your nation's trench.");
        forget(p.server, t);
        OctoNetwork.syncAll(p.server);
        return Component.literal("The trench is given up and filled in; the ground goes back as it was.");
    }

    /** takes a line off the map and puts the ground back */
    public static void forget(MinecraftServer server, Trench t) {
        OctoWorldData data = OctoWorldData.get(server);
        data.state.trenches.remove(t);
        for (Division d : data.state.divisions) {
            if (d.digging == t.id) d.digging = 0;
            if (d.trench == t.id) { d.trench = 0; d.works = 0; }
        }
        data.setDirty();
        TrenchGround.get(server).fill(t.id);
    }

    /** the order "dig": to the nearest of the nation's lines with work left on it. Null, or why not */
    static String dig(WorldSnapshot w, Division d) {
        Trench best = null;
        double bd = Double.MAX_VALUE;
        for (Trench t : w.trenches) {
            if (!t.nation.equals(d.nation)) continue;
            for (int i = 0; i < t.dug.length; i++) {
                if (t.dug[i] >= 1) continue;
                double x = t.stretches.get(i).distance(d.x, d.z);
                if (x < bd) { bd = x; best = t; }
            }
        }
        if (best == null) return "There is no trench left to dig: draw one with the Roads & rail tool on the map.";
        d.front = null;
        d.digging = best.id;
        d.order = Order.hold();
        return null;
    }

    // ---- the work ---------------------------------------------------------------------------------------------
    /** once a second */
    public static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (now % 20 != 11) return;
        OctoWorldData data = OctoWorldData.get(server);
        WorldSnapshot w = data.state;
        TrenchGround ground = TrenchGround.get(server);
        world = w;
        if (w.trenches.isEmpty()) {
            for (Division d : w.divisions) { d.works = 0; d.trench = 0; d.digging = 0; }
            ground.tick(server, w);                                   // (there may be filling in to finish)
            return;
        }
        for (Trench t : List.copyOf(w.trenches)) if (!w.nations.containsKey(t.nation)) forget(server, t);
        boolean finished = false, changed = false;
        Set<Long> taken = new HashSet<>();
        for (Division d : w.divisions) {
            if (!d.placed || d.training() || d.men <= 0 || d.stationed() || !d.embarked.isEmpty()) { d.works = 0; d.trench = 0; continue; }
            boolean busy = switch (d.status) { case ATTACKING, DEFENDING, RETREATING, ROUTED -> true; default -> d.routing; };
            if (d.digging != 0 && !busy) changed |= walk(w, d, taken);
            boolean still = !d.order.type.moves() || d.order.next() == null;
            if (still && !busy) {
                int done = work(server, w, d);
                changed |= done >= 0;
                finished |= done == 1;
            }
            shelter(w, d, still);
        }
        ground.tick(server, w);
        if (changed) data.setDirty();
        if (finished || changed && now % 200 == 11) OctoNetwork.syncAll(server);
    }

    private static long key(Trench t, int i) { return (long) t.id << 32 | i; }

    /** a regiment told to dig marches to the nearest stretch nobody else is at; true if its order changed */
    private static boolean walk(WorldSnapshot w, Division d, Set<Long> taken) {
        Trench t = w.trench(d.digging);
        boolean mine = d.order.type == Order.Type.HOLD || d.order.type == Order.Type.MOVE && "dig".equals(d.order.arg);
        if (t == null || !mine) { d.digging = 0; return false; }              // (its commander wants it elsewhere)
        int best = -1;
        double bd = Double.MAX_VALUE;
        for (int i = 0; i < t.dug.length; i++) {
            if (t.dug[i] >= 1 || taken.contains(key(t, i))) continue;
            double x = t.stretches.get(i).distance(d.x, d.z);
            if (x < bd) { bd = x; best = i; }
        }
        if (best < 0) {
            if (t.done()) d.digging = 0;
            return false;
        }
        taken.add(key(t, best));
        Trench.Stretch s = t.stretches.get(best);
        double mx = (s.ax() + s.bx()) / 2, mz = (s.az() + s.bz()) / 2;
        if (Math.hypot(d.x - mx, d.z - mz) < 6) {
            if (d.order.type != Order.Type.HOLD) d.order = Order.hold();
            d.facing = s.facing();
            return false;
        }
        double[] last = d.order.last();
        if (d.order.type == Order.Type.MOVE && last != null && Math.hypot(last[0] - mx, last[1] - mz) < 2) return false;
        Order o = new Order(Order.Type.MOVE);
        o.points.add(new double[] {mx, mz});
        o.face = s.facing();
        o.arg = "dig";
        d.order = o;
        return true;
    }

    /** a second's digging: -1 none, 0 some, 1 a stretch finished */
    private static int work(MinecraftServer server, WorldSnapshot w, Division d) {
        Trench line = null;
        int at = -1;
        double bd = REACH;
        for (Trench t : w.trenches) {
            if (!t.nation.equals(d.nation) && w.relation(t.nation, d.nation) != Relation.ALLIANCE) continue;
            for (int i = 0; i < t.dug.length; i++) {
                if (t.dug[i] >= 1) continue;
                double x = t.stretches.get(i).distance(d.x, d.z);
                if (x < bd) { bd = x; line = t; at = i; }
            }
        }
        if (line == null) return -1;
        Trench.Stretch s = line.stretches.get(at);
        if (line.dug[at] == 0 && !materials(server, w, d, line.kind.materials(s.length()))) return -1;
        boolean engineers = d.slots.contains("engineers") || d.slots.contains("engineer_company");
        double men = d.men * (0.4 + 0.6 * d.orgShare()) * (engineers ? 2 : 1) * (d.food > 0 ? 1 : 0.4);
        line.dug[at] = (float) Math.min(1, line.dug[at] + men / (line.kind.work * Math.max(1, s.length()) / Trench.STRETCH));
        if (line.dug[at] < 1) return 0;
        if (line.done()) Field.report(server, w, d, "§a" + d.name + " has dug the last of a " + line.kind.title.toLowerCase(Locale.ROOT) + ", "
                + Math.round(line.length()) + " blocks long.");
        return 1;
    }

    /** what a stretch is built of, from the town that supplies the regiment */
    private static boolean materials(MinecraftServer server, WorldSnapshot w, Division d, java.util.Map<String, Integer> need) {
        if (need.isEmpty()) return true;
        var t = Logistics.source(server, d, List.copyOf(OctoWorld.get(server).towns()));
        var st = t == null ? null : dev.octocraft.town.TownData.get(server).state(t.id());
        for (var e : need.entrySet()) {
            if (st != null && st.stockpile.getOrDefault(e.getKey(), 0) >= e.getValue()) continue;
            String item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(e.getKey())).getDescription().getString();
            long now = server.overworld().getGameTime();
            if (now - d.trenchAsked > 1200 || d.trenchAsked == 0)
                Field.report(server, w, d, "§e" + d.name + " can't go on with its trench: each stretch takes " + e.getValue() + " " + item + " from the "
                        + (t == null ? "town that supplies it." : "stores of " + t.name() + "."));
            if (now - d.trenchAsked > 1200 || d.trenchAsked == 0) d.trenchAsked = now;
            return false;
        }
        need.forEach((k, n) -> st.take(dev.octocraft.town.TownState.item(k), n));
        dev.octocraft.town.TownService.sync(server, t, st);
        return true;
    }

    /** the finished trench {@code d} stands in, and how much of its front it covers */
    private static void shelter(WorldSnapshot w, Division d, boolean still) {
        d.works = 0;
        d.trench = 0;
        if (!still || d.routing) return;
        double bd = SHELTER;
        Trench in = null;
        for (Trench t : w.trenches)
            for (int i = 0; i < t.dug.length; i++) {
                if (t.dug[i] < 1) continue;
                Trench.Stretch s = t.stretches.get(i);
                double x = s.distance(d.x, d.z);
                if (x < bd) { bd = x; in = t; d.trenchAt = s.u() + s.along(d.x, d.z) * s.length(); }
            }
        if (in == null) return;
        d.trench = in.id;
        d.trenchKind = in.kind;
        int n = 0, dug = 0;                                   // along its front, and where that is dug
        for (int o = -16; o <= 16; o += 8) {
            double u = d.trenchAt + o;
            if (u < 0 || u > in.length()) continue;
            n++;
            if (in.dug[in.stretchAt(u)] >= 1) dug++;
        }
        d.works = n == 0 ? 0 : dug / (double) n * (Brigades.role(d) == Brigades.Role.HORSE ? 0.3 : 1);
    }

    /** what is left of its shelter when men with grenades, storm troops or tanks come at it: 1 all of it */
    static double held(Division a) {
        double k = 1;
        if (a.grenades > a.men / 8) k *= 0.8;
        if (a.slots.contains("storm_company")) k *= 0.65;
        if (a.slots.stream().anyMatch(s -> { UnitType u = UnitType.get(s); return u != null && u.has(UnitType.Tag.TANK); })) k *= 0.5;
        return k;
    }

    /** what is left of rifle fire, and of shelling, for a division in a trench (1: it stands in the open) */
    static double fireLeft(Division d) { return d.works <= 0 || d.trenchKind == null ? 1 : 1 - d.trenchKind.cover * d.works; }

    static double shellsLeft(Division d) { return d.works <= 0 || d.trenchKind == null ? 1 : 1 - d.trenchKind.shelter * d.works; }

    // ---- the men's places -------------------------------------------------------------------------------------
    private static WorldSnapshot world;

    /** where man {@code i} of {@code n} stands in his regiment's trench, on the fire step: {x, z, facing}; null: it isn't in one */
    public static double[] post(Division d, int i, int n) {
        if (d.works < 0.5 || d.trench == 0 || world == null) return null;
        Trench t = world.trench(d.trench);
        if (t == null) return null;
        double len = t.length(), gap = Math.max(1.3, Math.min(2.4, 44.0 / Math.max(1, n))), u = d.trenchAt + (i - (n - 1) / 2.0) * gap;
        if (u < 0.5) u = 1 - u;                              // past the end: back along the line, between the others
        if (u > len - 0.5) u = 2 * len - 1 - u;
        u = Math.max(0.5, Math.min(Math.max(0.5, len - 0.5), u));
        int k = t.stretchAt(u);
        if (t.dug[k] < 1) return null;
        Trench.Stretch s = t.stretches.get(k);
        double l = Math.max(1e-6, s.length()), f = Math.min(1, (u - s.u()) / l), side = TrenchGround.jog(t.kind, u);
        double rx = -(s.bz() - s.az()) / l, rz = (s.bx() - s.ax()) / l;                  // to the rear: right of the line
        return new double[] {s.ax() + (s.bx() - s.ax()) * f + rx * side, s.az() + (s.bz() - s.az()) * f + rz * side, s.facing()};
    }

    static void reset() { world = null; }

    private Trenches() {}
}
