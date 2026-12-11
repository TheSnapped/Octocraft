package dev.octocraft.world;

import dev.octocraft.network.OctoNetwork;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Factions: found one, invite allies, accept an invitation, leave. Leaders of nations act for their nation. */
public final class FactionService {
    public enum Action { CREATE, INVITE, JOIN, LEAVE }

    private FactionService() {}

    public static void handle(ServerPlayer p, Action a, String arg) {
        OctoWorldData data = OctoWorldData.get(p.server);
        WorldSnapshot s = data.state;
        Nation n = s.nationOf(p.getUUID());
        if (n == null) {
            reply(p, Component.translatable("msg.octocraft.no_nation"));
            return;
        }
        if (!n.isLeader(p.getUUID())) {
            reply(p, Component.translatable("msg.octocraft.leader_only"));
            return;
        }
        Faction mine = s.factionOf(n.id);
        switch (a) {
            case CREATE -> {
                String name = arg.strip().replaceAll("\\s+", " ");
                if (mine != null) { reply(p, Component.translatable("msg.octocraft.already_in_faction")); return; }
                if (name.length() < TerritoryService.NAME_MIN || name.length() > TerritoryService.NAME_MAX
                        || !name.matches("[\\p{L}\\p{N} '\\-.]+")) {
                    reply(p, Component.translatable("msg.octocraft.bad_name", TerritoryService.NAME_MIN, TerritoryService.NAME_MAX));
                    return;
                }
                for (Faction f : s.factions.values()) {
                    if (f.name.equalsIgnoreCase(name)) { reply(p, Component.translatable("msg.octocraft.name_taken", name)); return; }
                }
                Faction f = new Faction(UUID.randomUUID(), name, n.id);
                s.factions.put(f.id, f);
                broadcast(p, Component.translatable("msg.octocraft.faction_founded", n.name, name));
            }
            case INVITE -> {
                // arg = "<nation id>|<membership days, 0 = open-ended>"
                String[] parts = arg.split("\\|");
                int days = 0;
                try { if (parts.length > 1) days = Math.max(0, Math.min(Integer.parseInt(parts[1]), 120)); } catch (NumberFormatException ignored) { }
                Nation t = nation(s, parts[0]);
                if (t == null || mine == null) return;
                if (!mine.leader.equals(n.id)) { reply(p, Component.translatable("msg.octocraft.faction_leader_only")); return; }
                if (s.factionOf(t.id) != null) { reply(p, Component.translatable("msg.octocraft.target_in_faction", t.name)); return; }
                if (s.relation(n.id, t.id) != Relation.ALLIANCE) { reply(p, Component.translatable("msg.octocraft.invite_allies_only")); return; }
                mine.invites.add(t.id);
                mine.inviteTerms.put(t.id, days);
                reply(p, Component.translatable("msg.octocraft.faction_invited", t.name));
            }
            case JOIN -> {
                Faction f = faction(s, arg);
                if (f == null || mine != null || !f.invites.contains(n.id)) return;
                f.invites.remove(n.id);
                int days = f.inviteTerms.getOrDefault(n.id, 0);
                f.inviteTerms.remove(n.id);
                f.members.add(n.id);
                if (days > 0) f.memberUntil.put(n.id, p.server.overworld().getGameTime() + days * dev.octocraft.world.law.LawService.DAY);
                for (UUID m : f.members) if (!m.equals(n.id)) s.setRelation(n.id, m, Relation.ALLIANCE);
                broadcast(p, Component.translatable("msg.octocraft.faction_joined", n.name, f.name));
            }
            case LEAVE -> {
                if (mine == null) return;
                remove(s, mine, n.id);
                broadcast(p, Component.translatable("msg.octocraft.faction_left", n.name, mine.name));
            }
        }
        data.setDirty();
        OctoNetwork.syncAll(p.server);
    }

    /** takes a nation out of a faction (a disbanded nation, see Disband) */
    static void removeMember(WorldSnapshot s, Faction f, UUID nation) { remove(s, f, nation); }

    private static void remove(WorldSnapshot s, Faction f, UUID nation) {
        f.members.remove(nation);
        f.memberUntil.remove(nation);
        if (f.members.isEmpty()) {
            s.factions.remove(f.id);
        } else if (f.leader.equals(nation)) {
            f.leader = f.members.iterator().next();
            f.memberUntil.remove(f.leader);          // the leader's membership is never time-limited
            f.pending.clear();
        }
    }

    /** ends memberships whose term has run out; returns true if anything changed */
    public static boolean tick(net.minecraft.server.MinecraftServer server, WorldSnapshot s, long now) {
        boolean changed = false;
        for (Faction f : new java.util.ArrayList<>(s.factions.values())) {
            for (var e : new java.util.ArrayList<>(f.memberUntil.entrySet())) {
                if (e.getValue() > now) continue;
                Nation n = s.nations.get(e.getKey());
                remove(s, f, e.getKey());
                if (n != null) dev.octocraft.world.diplo.DiplomacyService.broadcast(server,
                        Component.translatable("msg.octocraft.faction_term_ended", n.name, f.name));
                changed = true;
            }
        }
        return changed;
    }

    private static Nation nation(WorldSnapshot s, String id) {
        try {
            return s.nations.get(UUID.fromString(id));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Faction faction(WorldSnapshot s, String id) {
        try {
            return s.factions.get(UUID.fromString(id));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static void reply(ServerPlayer p, Component msg) {
        OctoNetwork.feedback(p, msg);
    }

    private static void broadcast(ServerPlayer p, Component msg) {
        for (ServerPlayer o : p.server.getPlayerList().getPlayers()) OctoNetwork.feedback(o, msg);
    }
}
