package dev.octocraft.world;

import dev.octocraft.citizen.CitizenEntity;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.TownData;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

/**
 * Disbanding: a leader dissolves one of the nation's towns, or the whole nation, to start over. The town's records,
 * land, citizens and everything that ran to or from it go; the buildings stay standing as ordinary blocks (the town
 * hall's registry desk can be taken over again). A nation takes all its towns, territory, armies, fleets, roads,
 * freight, diplomacy and faction seat with it.
 */
public final class Disband {
    private Disband() {}

    /** the leader disbands one town of their nation (a player without a nation: a town they own personally) */
    public static void town(ServerPlayer p, String townId) {
        MinecraftServer server = p.server;
        WorldSnapshot s = OctoWorldData.get(server).state;
        TownRecord t = parseTown(server, townId);
        if (t == null) return;
        Nation n = s.nationOf(p.getUUID());
        if (t.nation() == null && n != null && emptyOn(s, t, n)) {           // a conquered village standing empty on our land
            if (!n.isLeader(p.getUUID())) { OctoNetwork.feedback(p, Component.translatable("msg.octocraft.leader_only")); return; }
            removeTown(server, s, t);
            changed(server);
            tell(server, n, p, Component.literal(t.name() + " is no more. The land stays yours."));
            return;
        }
        boolean mine = n != null ? n.id.equals(t.nation()) && n.isLeader(p.getUUID()) : p.getUUID().equals(t.nation());
        if (!mine) { OctoNetwork.feedback(p, Component.translatable("msg.octocraft.leader_only")); return; }
        removeTown(server, s, t);
        changed(server);
        tell(server, n, p, Component.translatable("msg.octocraft.town.disbanded", t.name()));
    }

    /** a town that belongs to nobody (a village taken from its people) on this nation's land */
    public static boolean emptyOn(WorldSnapshot s, TownRecord t, Nation n) {
        return t.nation() == null && n.id.equals(s.claims.get(new ChunkPos(t.centre()).toLong()));
    }

    /** the leader dissolves their nation */
    public static void nation(ServerPlayer p) {
        MinecraftServer server = p.server;
        WorldSnapshot s = OctoWorldData.get(server).state;
        Nation n = s.nationOf(p.getUUID());
        if (n == null) { OctoNetwork.feedback(p, Component.translatable("msg.octocraft.no_nation")); return; }
        if (!n.isLeader(p.getUUID())) { OctoNetwork.feedback(p, Component.translatable("msg.octocraft.leader_only")); return; }
        removeNation(server, s, n);
        changed(server);
        dev.octocraft.world.diplo.DiplomacyService.broadcast(server, Component.translatable("msg.octocraft.nation.disbanded", n.name));
    }

    static void removeNation(MinecraftServer server, WorldSnapshot s, Nation n) {
        UUID id = n.id;
        for (TownRecord t : new ArrayList<>(OctoWorld.get(server).towns())) if (id.equals(t.nation())) removeTown(server, s, t);
        s.claims.long2ObjectEntrySet().removeIf(e -> id.equals(e.getValue()));
        String key = id.toString();
        s.relations.keySet().removeIf(k -> k.contains(key));
        for (Faction f : new ArrayList<>(s.factions.values())) {
            f.invites.remove(id);
            f.inviteTerms.remove(id);
            if (f.members.contains(id)) FactionService.removeMember(s, f, id);
        }
        s.agreements.removeIf(a -> a.involves(id));
        s.offers.removeIf(o -> id.equals(o.from()) || id.equals(o.to()) || id.equals(o.subject()));
        s.convoys.removeIf(v -> id.equals(v.nation()));
        s.routes.removeIf(r -> id.equals(r.nation()));
        s.freight.removeIf(f -> id.equals(f.nation));
        s.supplyLines.removeIf(l -> id.equals(l.nation));
        Market.leave(s, id, null);
        s.templates.removeIf(t -> id.equals(t.nation));
        s.fleetTemplates.removeIf(t -> id.equals(t.nation));
        s.divisions.removeIf(d -> id.equals(d.nation));      // their soldiers leave the field when their division is gone
        s.fleets.removeIf(f -> id.equals(f.nation));
        s.generals.removeIf(g -> id.equals(g.nation));
        s.admirals.removeIf(a -> id.equals(a.nation));
        s.occupations.values().removeIf(o -> id.equals(o.by) || id.equals(o.owner));
        s.regions.removeIf(r -> id.equals(r.nation));
        for (Nation o : s.nations.values()) o.allianceOffers.remove(id);
        s.nations.remove(id);
    }

    static void removeTown(MinecraftServer server, WorldSnapshot s, TownRecord t) {
        UUID id = t.id();
        UUID nation = t.nation();
        if (nation != null) for (ChunkPos c : t.claims()) s.claims.remove(c.toLong(), nation);
        s.convoys.removeIf(v -> id.equals(v.sourceTown()) && !v.bonded());     // bonded people already on the way go on
        s.freight.removeIf(f -> id.equals(f.from) || id.equals(f.to));
        s.supplyLines.removeIf(l -> id.equals(l.from) || id.equals(l.to));
        s.divisions.removeIf(d -> id.equals(d.home));
        for (var f : s.fleets) if (id.equals(f.home)) f.home = null;
        Nation n = nation == null ? null : s.nations.get(nation);
        if (n != null) {
            if (id.equals(n.capital)) n.capital = null;
            if (n.capitalMove != null && id.equals(n.capitalMove.town())) n.capitalMove = null;
        }
        for (ServerLevel level : server.getAllLevels())
            for (var e : level.getAllEntities())
                if (e instanceof CitizenEntity c && id.equals(c.town())) c.discard();
        s.occupations.remove(id);
        dev.octocraft.town.Fabric.ruined(server.getLevel(t.dimension()), TownData.get(server).state(id));   // its buildings stay, but aren't a quarry
        TownData.get(server).remove(id);
        OctoWorld.get(server).removeTown(server, id);
    }

    private static TownRecord parseTown(MinecraftServer server, String id) {
        try {
            return OctoWorld.get(server).town(UUID.fromString(id)).orElse(null);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static void changed(MinecraftServer server) {
        OctoWorldData.get(server).setDirty();
        OctoNetwork.syncAll(server);
    }

    private static void tell(MinecraftServer server, Nation n, ServerPlayer p, Component msg) {
        for (ServerPlayer o : server.getPlayerList().getPlayers())
            if (o == p || n != null && n.members.contains(o.getUUID())) {
                OctoNetwork.feedback(o, msg);
                o.sendSystemMessage(msg);
            }
    }
}
