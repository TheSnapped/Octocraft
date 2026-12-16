package dev.octocraft.war;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.world.Nation;
import dev.octocraft.world.Relation;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.UUID;

/**
 * The counters each player's map shows, once a second: their own nation's divisions (with orders) and their
 * allies', and enemy divisions only where they can be seen (fog of war): near one of their own or allied
 * divisions (further with recon), or on their own or allied land.
 */
public final class Live {
    private Live() {}

    public static void send(MinecraftServer server, WorldSnapshot w, List<Division> field) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Nation n = w.nationOf(p.getUUID());
            CompoundTag t = new CompoundTag();
            ListTag list = new ListTag();
            for (Division d : field) {
                boolean own = n != null && d.nation.equals(n.id);
                boolean friend = own || n != null && w.relation(n.id, d.nation) == Relation.ALLIANCE;
                if (!friend && !(n != null && seen(w, n.id, d, field)) && !p.isCreative() && !p.isSpectator()) continue;
                list.add(Field.live(d, own || (p.isCreative() && n == null)));
            }
            t.put("divisions", list);
            ListTag battles = new ListTag();
            for (Field.Contact c : Field.CONTACTS) {
                CompoundTag b = new CompoundTag();
                b.putUUID("a", c.attacker().id);
                b.putUUID("d", c.defender().id);
                b.putBoolean("s", c.skirmish());
                battles.add(b);
            }
            t.put("battles", battles);
            t.put("generals", Commanders.live(w, n == null ? null : n.id, field, p.isCreative() && n == null));
            t.put("navy", dev.octocraft.war.navy.Fleets.live(server, w, n == null ? null : n.id));
            t.put("forts", Forts.live(server, w, n == null ? null : n.id));
            t.put("mines", dev.octocraft.war.navy.Mines.live(w, n == null ? null : n.id));
            t.put("air", dev.octocraft.war.air.AirWar.live(server, w, n == null ? null : n.id));
            t.put("regions", Fronts.live(w, n == null ? null : n.id));
            PacketDistributor.sendToPlayer(p, new OctoNetwork.ArmyLive(t));
        }
    }

    /** can the nation see division d? */
    static boolean seen(WorldSnapshot w, UUID nation, Division d, List<Division> field) {
        Nation owner = w.owner(ChunkPos.asLong((int) Math.floor(d.x) >> 4, (int) Math.floor(d.z) >> 4));
        if (owner != null && (owner.id.equals(nation) || w.relation(owner.id, nation) == Relation.ALLIANCE)) return true;
        for (Division f : field) {
            if (!f.nation.equals(nation) && w.relation(f.nation, nation) != Relation.ALLIANCE) continue;
            double r = 160 + f.stats().recon * 24;
            if (Field.dist(f, d) < r) return true;
        }
        return dev.octocraft.war.air.AirWar.spotted(nation, d);             // seen from the air
    }

    /** a town's own reach of sight is its claims, covered above */
    static boolean near(TownRecord t, Division d, double r) {
        return Math.hypot(t.centre().getX() - d.x, t.centre().getZ() - d.z) < r;
    }
}
