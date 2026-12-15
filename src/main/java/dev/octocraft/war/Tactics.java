package dev.octocraft.war;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The unseen chain of command of an unpacked division's soldiers, so they fight like an army and not a crowd.
 *
 * <pre>
 *   battalion  (the division: its field order says attack, advance, hold or fall back)
 *     company    (lays out the platoons: in an attack one is the base of fire, the others go round a flank)
 *       platoon    (two squads under an officer: one moves while the other covers it, by bounds)
 *         squad      (eight men under an NCO, a real soldier: where they lie, when they move, when they shoot)
 *           private    (finds cover near his spot, fires at what he sees, goes to ground under fire)
 * </pre>
 *
 * Men pass on what they see (the contact picture is shared up the chain), near misses pin them down
 * ({@link SoldierEntity#suppress}), and when an NCO is hit his squad falters until the next man takes over. How
 * well all this is done comes from the division's experience ({@link Division#xp}): green men bunch up, shoot
 * wide and freeze under fire; veterans spread out, use the ground, keep moving and shoot straight.
 */
public final class Tactics {
    private Tactics() {}

    /** what the battalion is doing */
    public enum Mode { REST, ADVANCE, ATTACK, DEFEND, WITHDRAW }

    /** what a squad is doing */
    public enum Act {
        /** moving in a loose wedge with the battalion */
        MOVE(1.0, false, false),
        /** rushing to the next bound while the other squad covers */
        BOUND(1.4, false, false),
        /** down in cover, firing to keep the enemy's heads down */
        FIRE(1.15, true, true),
        /** holding a position, in cover, firing at what shows */
        HOLD(1.1, true, true),
        /** closing the last stretch, firing on the move */
        ASSAULT(1.45, true, false),
        /** getting back to the next position */
        FALL_BACK(1.4, false, false),
        /** at rest: standing easy round the position, watching outward */
        REST(0.9, true, false);

        public final double speed;
        public final boolean fires, cover;

        Act(double speed, boolean fires, boolean cover) {
            this.speed = speed;
            this.fires = fires;
            this.cover = cover;
        }
    }

    /** where one man should be and how he should behave */
    public record Post(double x, double z, double speed, boolean fire, boolean cover, float face, Act act) {}

    /** blocks between squads in the company's line, and how far a bound goes (more for experienced men) */
    public static double SQUAD_GAP = 13, BOUND = 12;
    /** how long a squad is lost after its NCO is hit, ticks (halved by experience) */
    public static int LEADER_LOSS = 90;
    /** how long a sighting is good for, ticks */
    public static int CONTACT_TTL = 300;

    static final class Squad {
        final int index;
        double ax = Double.NaN, az;                 // where it is (its anchor), the next bound's end
        double tx, tz;
        float face;
        Act act = Act.MOVE;
        long since, confusedUntil;
        int leader = -1, men, raised;
        boolean flanking, arrived;

        Squad(int index) { this.index = index; }
    }

    static final class Battalion {
        Mode mode = Mode.REST;
        final List<Squad> squads = new ArrayList<>();
        final Map<Integer, double[]> contacts = new HashMap<>();   // entity id -> x, z, time seen
        double ex, ez;
        boolean contact;
        int flankSide = 1;
        long modeSince;
    }

    private static final Map<UUID, Battalion> BN = new HashMap<>();

    public static void forget(UUID division) { BN.remove(division); }

    public static void clear() { BN.clear(); }

    /** a man saw an enemy: it goes up the chain */
    static void report(UUID division, LivingEntity enemy, long now) {
        Battalion b = BN.get(division);
        if (b != null) b.contacts.put(enemy.getId(), new double[] {enemy.getX(), enemy.getZ(), now});
    }

    /** the shared picture of the enemy, for a man with no target of his own to look at */
    static Vec3 enemyNear(UUID division) {
        Battalion b = BN.get(division);
        return b == null || !b.contact ? null : new Vec3(b.ex, 0, b.ez);
    }

    public static Mode mode(UUID division) {
        Battalion b = BN.get(division);
        return b == null ? null : b.mode;
    }

    public static Act act(UUID division, int squad) {
        Battalion b = BN.get(division);
        return b == null || squad >= b.squads.size() ? null : b.squads.get(squad).act;
    }

    // ---------------------------------------------------------------------------------------------- the plan

    /** once a second for each unpacked division: the battalion reads its orders and the contacts, and lays out its squads */
    static void plan(ServerLevel level, Division d, List<SoldierEntity> men) {
        long now = level.getGameTime();
        Battalion b = BN.computeIfAbsent(d.id, k -> new Battalion());
        int n = Math.max(1, Soldiers.count(d.id));
        int nSquads = (n + Soldiers.SQUAD - 1) / Soldiers.SQUAD;
        while (b.squads.size() < nSquads) b.squads.add(new Squad(b.squads.size()));
        // the contact picture
        b.contacts.values().removeIf(c -> now - c[2] > CONTACT_TTL);
        if (!b.contacts.isEmpty()) {
            // the centre of the nearest group of enemies
            double[] near = null;
            double nd = Double.MAX_VALUE;
            for (double[] c : b.contacts.values()) {
                double dd = Math.hypot(c[0] - d.x, c[1] - d.z);
                if (dd < nd) { nd = dd; near = c; }
            }
            double sx = 0, sz = 0;
            int k = 0;
            for (double[] c : b.contacts.values())
                if (Math.hypot(c[0] - near[0], c[1] - near[1]) < 30) { sx += c[0]; sz += c[1]; k++; }
            b.ex = sx / k;
            b.ez = sz / k;
            b.contact = true;
        } else {
            // nobody sees them, but the battle is on: the enemy division's place is known from reports
            b.contact = false;
            for (Field.Contact c : Field.CONTACTS) {
                Division e = c.attacker() == d ? c.defender() : c.defender() == d ? c.attacker() : null;
                if (e == null) continue;
                b.ex = e.x;
                b.ez = e.z;
                b.contact = true;
                break;
            }
        }
        // each squad: who is left, and who leads it
        for (Squad s : b.squads) { s.men = 0; }
        Map<Integer, List<SoldierEntity>> bySquad = new HashMap<>();
        for (SoldierEntity m : men) if (m.isAlive()) bySquad.computeIfAbsent(m.slot / Soldiers.SQUAD, k -> new ArrayList<>()).add(m);
        for (Squad s : b.squads) {
            List<SoldierEntity> l = bySquad.getOrDefault(s.index, List.of());
            s.men = l.size();
            if (s.raised < s.men) s.raised = s.men;
            int lead = -1;
            for (SoldierEntity m : l) if (lead < 0 || m.slot < lead) lead = m.slot;
            if (s.leader >= 0 && lead != s.leader && s.men > 0) {
                // the NCO is down: the squad goes to ground until someone takes charge; an officer's loss shakes the platoon
                long lost = now + (long) (LEADER_LOSS * (1 - 0.5 * d.xp));
                s.confusedUntil = lost;
                if (s.index % 2 == 0 && s.index + 1 < b.squads.size()) b.squads.get(s.index + 1).confusedUntil = Math.max(b.squads.get(s.index + 1).confusedUntil, now + (lost - now) / 2);
            }
            s.leader = lead;
        }
        Mode mode = decide(d, b);
        if (mode != b.mode) {
            b.mode = mode;
            b.modeSince = now;
            for (Squad s : b.squads) { s.flanking = false; s.arrived = false; s.ax = Double.NaN; }
            b.flankSide = (d.id.hashCode() & 1) == 0 ? 1 : -1;
        }
        // the frame: facing the enemy if there is one, else the division's way
        float face = b.contact ? Field.yaw(b.ex - d.x, b.ez - d.z) : d.facing;
        double yaw = Math.toRadians(face);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw), rx = -fz, rz = fx;
        double gap = SQUAD_GAP * (0.8 + 0.5 * d.xp);
        for (Squad s : b.squads) {
            if (s.men <= 0) continue;
            double across = (s.index - (b.squads.size() - 1) / 2.0) * gap, back;
            switch (d.formation) {
                case COLUMN -> { across *= 0.2; back = s.index * gap * 0.9; }
                case WEDGE -> back = Math.abs(s.index - (b.squads.size() - 1) / 2.0) * gap * 0.6;
                default -> back = 0;
            }
            double hx = d.x + rx * across - fx * back, hz = d.z + rz * across - fz * back;    // its place in the company's layout
            if (Double.isNaN(s.ax)) { s.ax = hx; s.az = hz; s.tx = hx; s.tz = hz; s.since = now; }
            Division.SquadOrder ordered = Soldiers.squadOrder(d, s.index);
            if (ordered != null) {                              // a player's own order to this squad comes first
                set(s, ordered.x(), ordered.z(), face, ordered.assault() ? Act.ASSAULT : Act.HOLD, now);
                continue;
            }
            switch (b.mode) {
                case REST -> {
                    // standing easy round the position, each squad watching its own side
                    float out = Field.yaw(hx - d.x, hz - d.z);
                    set(s, hx, hz, Math.abs(across) < 2 && back < 2 ? face : out, Act.REST, now);
                }
                case ADVANCE -> {
                    // the lead squad a bound ahead of the rest as the point
                    double lead = s.index == 0 ? BOUND : 0;
                    set(s, hx + fx * lead, hz + fz * lead, face, Act.MOVE, now);
                }
                case DEFEND -> {
                    boolean reserve = b.squads.size() >= 4 && s.index == b.squads.size() - 1;
                    double bx = reserve ? d.x - fx * 16 : hx, bz = reserve ? d.z - fz * 16 : hz;
                    // a squad cut to pieces falls back to a second position
                    if (s.raised > 0 && s.men < s.raised * 0.45) { bx -= fx * 15; bz -= fz * 15; }
                    set(s, bx, bz, face, reserve ? Act.HOLD : Act.FIRE, now);
                }
                case WITHDRAW -> withdraw(b, s, d, fx, fz, face, now);
                case ATTACK -> attack(b, s, d, hx, hz, fx, fz, rx, rz, face, now, men);
            }
            if (now < s.confusedUntil && s.act != Act.FALL_BACK) s.act = Act.HOLD;   // leaderless: down and firing, going nowhere
        }
    }

    private static Mode decide(Division d, Battalion b) {
        if (d.status == Division.Status.ROUTED || d.status == Division.Status.RETREATING || d.order.type == Order.Type.FALL_BACK) return Mode.WITHDRAW;
        boolean attacking = Field.attacking(d) && d.order.type == Order.Type.ATTACK || d.status == Division.Status.ATTACKING;
        if (attacking) return b.contact ? Mode.ATTACK : Mode.ADVANCE;
        if (d.status == Division.Status.MOVING) return b.contact && Math.hypot(b.ex - d.x, b.ez - d.z) < 60 ? Mode.DEFEND : Mode.ADVANCE;
        return b.contact ? Mode.DEFEND : Mode.REST;
    }

    private static void set(Squad s, double x, double z, float face, Act act, long now) {
        if (act != s.act) s.since = now;
        s.ax = x;
        s.az = z;
        s.face = face;
        s.act = act;
    }

    /** fire and movement onto the enemy: a base of fire pins them while the rest bound round a flank and assault */
    private static void attack(Battalion b, Squad s, Division d, double hx, double hz, double fx, double fz, double rx, double rz,
                               float face, long now, List<SoldierEntity> men) {
        int n = b.squads.size();
        double ex = b.ex, ez = b.ez;
        double range = 45 + 15 * d.xp;                          // where the base of fire goes to ground
        boolean baseOfFire = n >= 3 ? s.index < 2 && s.index < n - 1 : n == 2 ? s.index == 0 : false;
        double dist = Math.hypot(ex - s.ax, ez - s.az);
        double suppressed = suppression(men, s.index);
        Squad partner = b.squads.get((s.index ^ 1) < n ? s.index ^ 1 : s.index);
        if (baseOfFire) {
            // close to firing range by bounds, then lie down and fire
            if (dist > range) bound(s, partner, ex, ez, range, face, now, suppressed, d.xp);
            else set(s, s.ax, s.az, face, Act.FIRE, now);
            return;
        }
        // the manoeuvre element: round the flank, then in
        if (!s.flanking) {
            s.flanking = true;
            s.tx = ex + rx * b.flankSide * 28 - fx * 14;
            s.tz = ez + rz * b.flankSide * 28 - fz * 14;
        }
        double toFlank = Math.hypot(s.tx - s.ax, s.tz - s.az);
        if (!s.arrived && toFlank > 5) {
            bound(s, partner, s.tx, s.tz, 0, face, now, suppressed, d.xp);            // still one at a time with its partner
            if (Math.hypot(s.tx - s.ax, s.tz - s.az) <= 5) s.arrived = true;
            return;
        }
        s.arrived = true;
        // the last rush: only once the enemy is pinned or near enough, and never by men who are themselves pinned
        if (dist < 30 || suppressed < 0.35 || d.xp > 0.6) set(s, ex, ez, Field.yaw(ex - s.ax, ez - s.az), Act.ASSAULT, now);
        else set(s, s.ax, s.az, Field.yaw(ex - s.ax, ez - s.az), Act.FIRE, now);
    }

    /**
     * one move of a bound towards (tx, tz), stopping {@code stopAt} short: the squad dashes {@link #BOUND} blocks
     * and goes to ground; it only goes again when its partner has gone to ground in turn (and isn't pinned)
     */
    private static void bound(Squad s, Squad partner, double tx, double tz, double stopAt, float face, long now, double suppressed, double xp) {
        double dx = tx - s.ax, dz = tz - s.az, dist = Math.hypot(dx, dz);
        long settle = (long) (60 - 30 * xp);                     // ticks down before the next rush
        if (s.act == Act.BOUND) {
            if (now - s.since > 80 + 40 * (1 - xp)) set(s, s.ax, s.az, face, Act.FIRE, now);    // it's there: down and covering
            return;
        }
        boolean partnerMoving = partner != s && partner.act == Act.BOUND && partner.men > 0;
        boolean pinned = suppressed > 0.55 - 0.3 * xp;
        if (dist <= stopAt + 2 || partnerMoving || pinned || now - s.since < settle) {
            set(s, s.ax, s.az, face, Act.FIRE, now);
            return;
        }
        double step = Math.min(BOUND * (0.8 + 0.6 * xp), dist - stopAt);
        set(s, s.ax + dx / dist * step, s.az + dz / dist * step, face, Act.BOUND, now);
    }

    /** back by bounds: one squad covers while the other runs back past it */
    private static void withdraw(Battalion b, Squad s, Division d, double fx, double fz, float face, long now) {
        Squad partner = b.squads.get((s.index ^ 1) < b.squads.size() ? s.index ^ 1 : s.index);
        // the ground to make for is round the division's own place, which the field model is pulling back
        double gx = d.x - fx * 6, gz = d.z - fz * 6;
        boolean behind = (s.ax - gx) * fx + (s.az - gz) * fz < 0;
        if (s.act == Act.FALL_BACK) {
            if (now - s.since > 90) set(s, s.ax, s.az, face, Act.FIRE, now);
            return;
        }
        if (behind || partner != s && partner.act == Act.FALL_BACK || now - s.since < 40) {
            set(s, s.ax, s.az, face, Act.FIRE, now);
            return;
        }
        set(s, s.ax - fx * 18, s.az - fz * 18, face, Act.FALL_BACK, now);
    }

    private static double suppression(List<SoldierEntity> men, int squad) {
        double sum = 0;
        int k = 0;
        for (SoldierEntity m : men) if (m.slot / Soldiers.SQUAD == squad && m.isAlive()) { sum += m.suppression; k++; }
        return k == 0 ? 0 : sum / k;
    }

    // ---------------------------------------------------------------------------------------------- one man

    /** where man {@code slot} of the division should be now, from his squad's orders; null if no plan yet */
    static Post post(Division d, SoldierEntity man) {
        int slot = man.slot;
        Battalion b = BN.get(d.id);
        int si = slot / Soldiers.SQUAD;
        if (b == null || si >= b.squads.size()) return null;
        Squad s = b.squads.get(si);
        if (Double.isNaN(s.ax)) return null;
        // formed troops (line, column, square, horse) stand in their drill formation, shoulder to shoulder, no cover:
        // the squads' fire and movement is the skirmishers' way (war.Drill)
        // (the horse and the guns of a force whose foot skirmishes keep their own formation)
        if ((Drill.formed(d) || man.arm != Drill.Arm.FOOT) && Soldiers.squadOrder(d, si) == null && b.mode != Mode.WITHDRAW) {
            double[] p = Drill.place(d, man.arm, man.armIndex, Math.max(1, Soldiers.armCount(d.id, man.arm)), Soldiers.armCount(d.id, Drill.Arm.FOOT));
            boolean fight = b.contact && (b.mode == Mode.DEFEND || b.mode == Mode.ATTACK);
            boolean charge = d.order.type == Order.Type.CHARGE;
            Act act = charge ? Act.ASSAULT : fight ? Act.FIRE : Act.MOVE;
            double speed = d.order.run || charge ? 1.45 : 1.0;
            return new Post(p[0], p[1], speed, fight || charge, false, (float) p[2], act);
        }
        int k = slot % Soldiers.SQUAD;
        double yaw = Math.toRadians(s.face);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw), rx = -fz, rz = fx;
        double sp = 2.4 + 2.2 * d.xp;                            // green men bunch, veterans keep their distance
        boolean leader = slot == s.leader;
        double across, back;
        switch (s.act) {
            case MOVE, BOUND, FALL_BACK -> {                    // a loose wedge, the NCO second from the front
                int r = (k + 1) / 2, side = k % 2 == 0 ? 1 : -1;
                across = side * r * sp * 0.8;
                back = r * sp * 0.75;
                if (leader) { across = 0; back = sp * 0.6; }
            }
            case REST -> {                                      // a loose ring round the anchor
                double a = k / (double) Soldiers.SQUAD * Math.PI * 2;
                across = Math.cos(a) * sp * 1.1;
                back = Math.sin(a) * sp * 1.1;
            }
            default -> {                                        // a ragged firing line, the NCO just behind it
                across = (k - (Soldiers.SQUAD - 1) / 2.0) * sp;
                back = (k % 2) * 1.6;
                if (leader) { across = 0; back = 3.5; }
            }
        }
        // nobody stands on a grid: each man's own small offset
        long h = (d.id.getLeastSignificantBits() * 31 + slot * 0x9E3779B97F4A7C15L);
        across += ((h & 0xff) / 255.0 - 0.5) * 2.0;
        back += (((h >> 8) & 0xff) / 255.0 - 0.5) * 2.0;
        double x = s.ax + rx * across - fx * back, z = s.az + rz * across - fz * back;
        boolean fire = s.act.fires || s.act == Act.MOVE;
        return new Post(x, z, s.act.speed, fire, s.act.cover, s.face, s.act);
    }

    /** a near miss or a shell burst close by: everyone of {@code nation}'s enemies near the line or point flinches */
    public static void shotPast(ServerLevel level, Vec3 from, Vec3 to, LivingEntity shooter) {
        net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(from, to).inflate(4);
        UUID own = shooter instanceof SoldierEntity se ? se.nation() : null;
        Vec3 d = to.subtract(from);
        double len2 = d.lengthSqr();
        if (len2 < 1e-6) return;
        for (SoldierEntity s : level.getEntitiesOfClass(SoldierEntity.class, box, x -> x != shooter && x.isAlive())) {
            if (own != null && own.equals(s.nation())) continue;
            Vec3 p = s.position().add(0, 1, 0);
            double t = Math.max(0, Math.min(1, p.subtract(from).dot(d) / len2));
            double miss = p.distanceTo(from.add(d.scale(t)));
            if (miss < 4) s.suppress(0.22 * (1 - miss / 4.5));          // a crack within a few metres keeps heads down
        }
    }

    public static void blast(ServerLevel level, Vec3 at, double radius) {
        for (SoldierEntity s : level.getEntitiesOfClass(SoldierEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(radius * 2.5), LivingEntity::isAlive))
            s.suppress(0.6 * Math.max(0, 1 - s.position().distanceTo(at) / (radius * 2.5)));
    }
}
