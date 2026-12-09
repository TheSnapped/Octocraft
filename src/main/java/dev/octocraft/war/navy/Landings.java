package dev.octocraft.war.navy;

import dev.octocraft.war.Division;
import dev.octocraft.war.DivisionVehicles;
import dev.octocraft.war.Order;
import dev.octocraft.world.Nation;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Going ashore: a division put over the side by its fleet rides landing craft to the beach. Near a player this is
 * physical (DivisionVehicles spawns the craft: LCVPs for the men, LCTs for the armour; they run up the sand, drop their
 * ramps, the men climb down and the tanks drive off); elsewhere the division crosses the water at the craft's speed.
 * Either way it lands disorganised (marines less so) and takes orders again once ashore.
 */
public final class Landings {
    /** blocks a second the craft make good (about 10 knots) */
    public static double CRAFT_SPEED = 5;
    /** seconds after which a landing is called done even if a craft is still out (stuck on a sandbar, sunk...) */
    public static int MAX_SECONDS = 150;

    private Landings() {}

    /** the division leaves its fleet at (fx, fz) in the craft, bound for the beach at (bx, bz) */
    public static void start(Division d, double fx, double fz, double bx, double bz, long now) {
        d.embarked = "";
        d.placed = true;
        d.x = fx;
        d.z = fz;
        d.facing = (float) Math.toDegrees(Math.atan2(bz - fz, bx - fx)) - 90;
        d.landing = new double[] {bx, bz, now};
        d.order = Order.hold();
        d.status = Division.Status.MOVING;
        d.mounted = true;
    }

    /** once a second, from Field: where the division is on its way in, and whether it is ashore */
    public static void step(MinecraftServer server, WorldSnapshot w, Division d, long now) {
        double bx = d.landing[0], bz = d.landing[1];
        d.status = Division.Status.MOVING;
        d.mounted = true;
        boolean done;
        if (DivisionVehicles.live(d.id)) {                          // the craft are there to be seen: they set the pace
            double[] at = DivisionVehicles.landingProgress(d);
            if (at != null) {
                d.x = at[0];
                d.z = at[1];
            }
            done = at != null && at[2] > 0.5 || now - d.landing[2] > MAX_SECONDS * 20L;
        } else {                                                     // out of sight: straight in at the craft's speed
            double dx = bx - d.x, dz = bz - d.z, dist = Math.hypot(dx, dz);
            if (dist <= CRAFT_SPEED + 1) { d.x = bx; d.z = bz; done = true; }
            else { d.x += dx / dist * CRAFT_SPEED; d.z += dz / dist * CRAFT_SPEED; done = false; }
            done |= now - d.landing[2] > MAX_SECONDS * 20L;
        }
        if (done) ashore(server, w, d);
    }

    /** on the beach: the division takes up its place there, scattered by the landing; the craft pull off */
    static void ashore(MinecraftServer server, WorldSnapshot w, Division d) {
        double bx = d.landing[0], bz = d.landing[1];
        d.landing = null;
        d.x = bx;
        d.z = bz;
        d.mounted = false;
        d.org = d.orgMax() * (0.35 + 0.5 * Fleets.marineShare(d));   // a landing scatters a division; marines are trained for it
        d.order = Order.hold();
        d.status = Division.Status.IDLE;
        DivisionVehicles.landed(server, d);
        Nation n = w.nations.get(d.nation);
        if (n == null) return;
        Component msg = Component.literal("§6" + d.name + "§r is ashore at " + (int) bx + ", " + (int) bz + ".");
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (n.members.contains(p.getUUID())) p.sendSystemMessage(msg);
    }
}
