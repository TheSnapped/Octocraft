package dev.octocraft.war;

import dev.octocraft.world.WorldSnapshot;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Smaller units of command: a division splits into detachments (by arm: all its foot, horse or guns; by unit: one
 * company, squadron or battery; or in two) that rejoin it when they are near. A detachment is a {@link Division} with
 * a {@link Division#parent}: it has its own counter, orders, drill, soldiers and supplies, and everything that works
 * on divisions (battle, supply, generals, saving, sync) works on it unchanged.
 *
 * <p>Fair shares: the men go in proportion to the units' strength as raised, and so do the grenades; organisation
 * (as a share of each part's own maximum), equipment in service, ammunition, rations, fodder, experience and fatigue
 * are fractions and both parts keep the same; on rejoining they are averaged by the men. The staff and the trains
 * (staff, commissariat, ambulance, telegraph, pontoons, provost, signallers) always stay with the parent, and the parent
 * keeps at least one fighting unit; split in two, the parent keeps the larger half. At most
 * {@link Drill#MAX_DETACHMENTS} detachments a division; a detachment split again is a detachment of the same division.
 * A detachment of a general's division (or of one attached to his army) stays in his army, released if its parent is.
 */
public final class Detachments {
    private Detachments() {}

    public record Result(Division made, String error) {}

    /** the division a detachment belongs to (itself for a division) */
    public static UUID root(Division d) { return d.parent != null ? d.parent : d.id; }

    public static Division byId(WorldSnapshot w, UUID id) {
        if (id == null) return null;
        for (Division d : w.divisions) if (d.id.equals(id)) return d;
        return null;
    }

    public static List<Division> detachments(WorldSnapshot w, UUID root) {
        List<Division> out = new ArrayList<>();
        for (Division d : w.divisions) if (root.equals(d.parent)) out.add(d);
        return out;
    }

    /** the slot indexes "how" picks: "ARM:FOOT|HORSE|GUNS", "UNIT:<slot>" or "HALF" */
    static List<Integer> pick(Division p, String how) {
        List<Integer> out = new ArrayList<>(), fighting = new ArrayList<>();
        for (int i = 0; i < p.slots.size(); i++) {
            UnitType u = UnitType.get(p.slots.get(i));
            if (u != null && Drill.fighting(u)) fighting.add(i);
        }
        if (how.startsWith("ARM:")) {
            Drill.Arm a = Doctrine.parse(Drill.Arm.class, how.substring(4), null);
            if (a == null) return out;
            for (int i : fighting) if (Drill.arm(UnitType.get(p.slots.get(i))) == a) out.add(i);
        } else if (how.startsWith("UNIT:")) {
            try {
                int i = Integer.parseInt(how.substring(5).strip());
                if (fighting.contains(i)) out.add(i);
            } catch (NumberFormatException ignored) {}
        } else if (how.equals("HALF")) {
            int n = fighting.size() / 2;                                  // the parent keeps the larger half
            out.addAll(fighting.subList(fighting.size() - n, fighting.size()));
        }
        return out;
    }

    /** a short name for what "how" takes */
    static String label(Division p, String how, List<Integer> idx) {
        if (how.startsWith("ARM:")) return switch (how.substring(4)) { case "HORSE" -> "horse"; case "GUNS" -> "guns"; default -> "foot"; };
        if (how.startsWith("UNIT:") && idx.size() == 1) {
            UnitType u = UnitType.get(p.slots.get(idx.getFirst()));
            int same = 0;
            for (int i = 0; i <= idx.getFirst(); i++) if (p.slots.get(i).equals(u.id())) same++;
            return ArmyService.ordinal(same) + " " + u.name().replace(" company", " coy").replace(" squadron", " sqn");
        }
        return "detachment";
    }

    private static int menOf(List<String> slots, List<Integer> idx) {
        int m = 0;
        for (int i : idx) { UnitType u = UnitType.get(slots.get(i)); if (u != null) m += u.men(); }
        return m;
    }

    private static int menOf(List<String> slots) {
        int m = 0;
        for (String s : slots) { UnitType u = UnitType.get(s); if (u != null) m += u.men(); }
        return m;
    }

    /** splits division {@code p} as {@code how} says; the new detachment stands beside it, holding, ready for orders */
    public static Result split(MinecraftServer server, WorldSnapshot w, Division p, String how, long now) {
        if (p.training()) return new Result(null, p.name + " is still training.");
        if (!p.embarked.isEmpty() || p.afloat()) return new Result(null, p.name + " is at sea.");
        if (p.stationed()) return new Result(null, p.name + " is in barracks: muster it first.");
        if (p.routing || p.shattered) return new Result(null, p.name + " is routing: rally it first.");
        UUID root = root(p);
        if (detachments(w, root).size() >= Drill.MAX_DETACHMENTS)
            return new Result(null, "A division can have at most " + Drill.MAX_DETACHMENTS + " detachments: rejoin one first.");
        List<Integer> idx = pick(p, how);
        if (idx.isEmpty()) return new Result(null, p.name + " has no " + (how.startsWith("ARM:") ? how.substring(4).toLowerCase() + " to detach." : "such unit to detach."));
        int fighting = 0;
        for (String s : p.slots) { UnitType u = UnitType.get(s); if (u != null && Drill.fighting(u)) fighting++; }
        if (fighting - idx.size() < 1) return new Result(null, "The staff can't stand alone: " + p.name + " keeps at least one fighting unit.");
        int total = Math.max(1, menOf(p.slots)), moved = menOf(p.slots, idx);
        double share = moved / (double) total;
        int men = Math.max(1, Math.min(p.men - 1, (int) Math.round(p.men * share)));
        if (p.men <= 1) return new Result(null, p.name + " has too few men left to split.");
        int raised = Math.max(men, (int) Math.round(p.menRaised * share));
        List<String> slots = new ArrayList<>(Collections.nCopies(p.slots.size(), ""));
        for (int i : idx) { slots.set(i, p.slots.get(i)); }
        String label = label(p, how, idx);
        Division root0 = byId(w, root);
        String base = root0 != null ? root0.name : p.name;
        Division d = new Division(UUID.randomUUID(), p.nation, p.home, p.template, base + " (" + label + ")", slots, men, 0);
        double orgShare = p.orgShare();
        for (int i : idx) p.slots.set(i, "");
        p.restat();
        p.men -= men;
        p.menRaised = Math.max(p.men, p.menRaised - raised);
        d.menRaised = raised;
        d.parent = root;
        d.placed = true;
        d.xp = p.xp; d.equipment = p.equipment; d.supply = p.supply; d.food = p.food; d.fodder = p.fodder; d.entrench = p.entrench;
        d.quality = p.quality; d.magazine = p.magazine; d.meant = p.meant; d.rifled = p.rifled;
        d.restat();
        d.fatigue = p.fatigue;
        d.manual = p.manual; d.manualDrill = p.manualDrill;
        d.grenades = (int) Math.round(p.grenades * share);
        p.grenades -= d.grenades;
        d.facing = p.facing; d.faceHeld = p.faceHeld;
        d.stance = p.stance; d.attackTactic = p.attackTactic; d.defenceTactic = p.defenceTactic; d.roe = p.roe; d.formation = p.formation;
        d.group = p.group;
        d.foot = p.foot; d.horse = p.horse; d.guns = p.guns;
        System.arraycopy(p.forming, 0, d.forming, 0, 3);
        d.fire = p.fire; d.ammo = p.ammo; d.guard = p.guard; d.loose = p.loose;
        d.lawOrg = p.lawOrg; d.lawQuality = p.lawQuality; d.lawSupply = p.lawSupply; d.lawUpkeep = p.lawUpkeep;
        d.org = orgShare * d.orgMax();
        p.org = orgShare * p.orgMax();
        d.status = Division.Status.IDLE;
        // beside the parent: the guns behind it, the horse on one flank, the rest on the other
        Drill.Arm arm = how.startsWith("ARM:") ? Doctrine.parse(Drill.Arm.class, how.substring(4), Drill.Arm.FOOT)
                : Drill.arm(UnitType.get(slots.get(idx.getFirst())));
        double yaw = Math.toRadians(p.facing), fx = -Math.sin(yaw), fz = Math.cos(yaw), rx = -fz, rz = fx;
        double across = arm == Drill.Arm.GUNS ? 0 : arm == Drill.Arm.HORSE ? 26 : -26, back = arm == Drill.Arm.GUNS ? 16 : 0;
        int already = detachments(w, root).size();
        across *= 1 + 0.4 * already;
        d.x = p.x + rx * across - fx * back;
        d.z = p.z + rz * across - fz * back;
        d.order = Order.hold();
        w.divisions.add(w.divisions.indexOf(p) + 1, d);
        // a general's division: the detachment stays in his army (released with its parent)
        General g = Operations.commander(w, p.id);
        if (g == null && root0 != null) g = Operations.commander(w, root0.id);
        if (g != null) {
            g.attached.add(d.id);
            if (g.released.contains(p.id)) g.released.add(d.id);
        }
        if (server != null && p.deployed) Soldiers.repack(server, p.id);
        return new Result(d, null);
    }

    /** detachment {@code d} rejoins its division; it must be within {@link Drill#REJOIN_RANGE} blocks */
    public static String merge(MinecraftServer server, WorldSnapshot w, Division d) {
        if (d.parent == null) return d.name + " is not a detachment.";
        Division p = byId(w, d.parent);
        if (p == null) return d.name + "'s division is gone: it fights on its own.";
        if (Field.dist(d, p) > Drill.REJOIN_RANGE)
            return d.name + " is " + Math.round(Field.dist(d, p)) + " blocks from " + p.name + ": it must be within " + Math.round(Drill.REJOIN_RANGE) + " to rejoin.";
        if (d.routing || p.routing) return "A routing unit can't rejoin.";
        int menP = Math.max(0, p.men), menD = Math.max(0, d.men), tot = Math.max(1, menP + menD);
        double wp = menP / (double) tot, wd = menD / (double) tot;
        double orgShare = p.orgShare() * wp + d.orgShare() * wd;
        for (int i = 0; i < d.slots.size(); i++) {
            String s = d.slots.get(i);
            if (s.isEmpty()) continue;
            int at = i < p.slots.size() && p.slots.get(i).isEmpty() ? i : free(p, i < DivisionTemplate.LINE);
            if (at < 0) return p.name + " has no room for " + s + ".";
            p.slots.set(at, s);
        }
        int raisedP = Math.max(1, p.menRaised), raisedD = Math.max(1, d.menRaised);
        double rp = raisedP / (double) (raisedP + raisedD), rd = 1 - rp;
        p.equipment = p.equipment * rp + d.equipment * rd;
        p.magazine = p.magazine * rp + d.magazine * rd;
        if (p.meant != null && d.meant == null) { d.rifled = 1; }
        p.rifled = p.meant == null ? 0 : p.rifled * rp + d.rifled * rd;
        p.supply = p.supply * wp + d.supply * wd;
        p.food = p.food * wp + d.food * wd;
        p.fodder = p.fodder * wp + d.fodder * wd;
        p.xp = p.xp * wp + d.xp * wd;
        p.fatigue = p.fatigue * wp + d.fatigue * wd;
        p.entrench = Math.min(p.entrench, d.entrench);
        p.men += d.men;
        p.menRaised += d.menRaised;
        p.grenades += d.grenades;
        p.captives += d.captives;
        d.loot.forEach((k, v) -> p.loot.merge(k, v, Integer::sum));
        p.restat();
        p.org = orgShare * p.orgMax();
        // the arm that came back keeps the formation it was in
        Drill.Mix m = Drill.mix(d);
        if (m.has(Drill.Arm.GUNS)) { p.guns = d.guns; p.forming[2] = d.forming[2]; }
        if (m.has(Drill.Arm.HORSE) && !Drill.mix(p).has(Drill.Arm.HORSE)) p.horse = d.horse;
        w.divisions.remove(d);
        for (General g : w.generals) {
            g.attached.remove(d.id);
            g.released.remove(d.id);
            g.refitting.remove(d.id);
            if (d.id.equals(g.division)) g.division = null;
        }
        if (server != null) {
            if (d.deployed) Soldiers.repack(server, d.id);
            if (p.deployed) Soldiers.repack(server, p.id);
        }
        return null;
    }

    private static int free(Division p, boolean line) {
        int from = line ? 0 : DivisionTemplate.LINE, to = line ? DivisionTemplate.LINE : p.slots.size();
        for (int i = from; i < to; i++) if (p.slots.get(i).isEmpty()) return i;
        return -1;
    }
}
