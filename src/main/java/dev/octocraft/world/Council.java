package dev.octocraft.world;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.TownData;
import dev.octocraft.war.Division;
import dev.octocraft.war.Formations;
import dev.octocraft.world.diplo.DiplomacyService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Several players in one nation, for those who want it; a nation of one player never sees any of it. The leader invites
 * players (or admits those who ask), who may bring their own nation in with them, and gives them offices
 * ({@link Office}) with a part of the leader's powers ({@link Power}). With two or more members the nation can hold
 * elections: every so many days if it has a term, or at once when half its members call one. And it can split: a member
 * raises a rebellion, part of the towns and troops go over, the others choose sides, and it is fought out like any war;
 * the side that holds the whole of the other ({@link Occupation}) may reunite the nation.
 */
public final class Council {
    public enum Power { ARMY, TOWNS, DIPLOMACY, LAWS }

    public enum Office {
        CITIZEN("Citizen", "Builds and runs the towns, like every member; gives no orders for the nation"),
        GENERAL("Minister of war", "Commands the army and the navy, occupied towns too", Power.ARMY),
        STEWARD("Steward", "Claims land, sends settlers, moves the capital", Power.TOWNS),
        DIPLOMAT("Foreign minister", "Treaties, war and peace, subject states", Power.DIPLOMACY),
        DEPUTY("Deputy", "All the leader's powers but the council's own", Power.ARMY, Power.TOWNS, Power.DIPLOMACY, Power.LAWS);

        public final String title, what;
        public final Set<Power> powers;
        Office(String title, String what, Power... powers) { this.title = title; this.what = what; this.powers = Set.of(powers); }
    }

    /** days the polls stay open; the shares of towns that join a rebellion; days between two rebellions or called elections */
    public static double POLL_DAYS = 1;
    public static double REBEL_BASE = 0.2, REBEL_PER_HEAD = 0.5;
    public static int QUIET_DAYS = 3;
    public static final int[] TERMS = {0, 7, 14, 30, 60};
    private static final long DAY = 24000;

    /** the co-op side of a nation, kept with it ({@link Nation#council}) */
    public static final class State {
        public final Map<UUID, Office> offices = new HashMap<>();
        /** players' names, for when they are away */
        public final Map<UUID, String> names = new LinkedHashMap<>();
        public final Set<UUID> invited = new LinkedHashSet<>(), asking = new LinkedHashSet<>(), petition = new LinkedHashSet<>();
        /** days between elections, 0 for none; game time of the next one; when the open polls close (0: closed) */
        public int term;
        public long next, closes;
        public final Map<UUID, UUID> votes = new HashMap<>();
        public final Set<UUID> candidates = new LinkedHashSet<>();
        /** no rebellion or called election before this game time */
        public long quiet;
        /** the nation this one broke away from, for as long as that war lasts (and the other way round) */
        @Nullable public UUID brother;

        public CompoundTag toTag() {
            CompoundTag t = new CompoundTag();
            CompoundTag o = new CompoundTag(), n = new CompoundTag(), v = new CompoundTag();
            offices.forEach((k, x) -> o.putString(k.toString(), x.name()));
            names.forEach((k, x) -> n.putString(k.toString(), x));
            votes.forEach((k, x) -> v.putString(k.toString(), x.toString()));
            t.put("offices", o);
            t.put("names", n);
            t.put("votes", v);
            t.putString("invited", join(invited));
            t.putString("asking", join(asking));
            t.putString("petition", join(petition));
            t.putString("candidates", join(candidates));
            t.putInt("term", term);
            t.putLong("next", next);
            t.putLong("closes", closes);
            t.putLong("quiet", quiet);
            if (brother != null) t.putUUID("brother", brother);
            return t;
        }

        public void read(CompoundTag t) {
            CompoundTag o = t.getCompound("offices"), n = t.getCompound("names"), v = t.getCompound("votes");
            for (String k : o.getAllKeys()) try { offices.put(UUID.fromString(k), Office.valueOf(o.getString(k))); } catch (IllegalArgumentException ignored) {}
            for (String k : n.getAllKeys()) try { names.put(UUID.fromString(k), n.getString(k)); } catch (IllegalArgumentException ignored) {}
            for (String k : v.getAllKeys()) try { votes.put(UUID.fromString(k), UUID.fromString(v.getString(k))); } catch (IllegalArgumentException ignored) {}
            split(t.getString("invited"), invited);
            split(t.getString("asking"), asking);
            split(t.getString("petition"), petition);
            split(t.getString("candidates"), candidates);
            term = t.getInt("term");
            next = t.getLong("next");
            closes = t.getLong("closes");
            quiet = t.getLong("quiet");
            if (t.hasUUID("brother")) brother = t.getUUID("brother");
        }

        private static String join(Set<UUID> s) { return String.join(",", s.stream().map(UUID::toString).toList()); }

        private static void split(String s, Set<UUID> into) {
            for (String x : s.split(",")) if (!x.isEmpty()) try { into.add(UUID.fromString(x)); } catch (IllegalArgumentException ignored) {}
        }

        public String name(UUID player) { return names.getOrDefault(player, "A player"); }

        public boolean voting() { return closes > 0; }
    }

    /** may this player use that power of the nation's? */
    public static boolean may(Nation n, UUID player, Power p) {
        return n.isLeader(player) || n.members.contains(player) && n.council.offices.getOrDefault(player, Office.CITIZEN).powers.contains(p);
    }

    /** signatures that open the polls: half the members (the leader still votes in what follows) */
    public static int needed(Nation n) { return Math.max(1, (n.members.size() + 1) / 2); }

    // ------------------------------------------------------------------------------------------- orders

    public enum Op { INVITE, ASK, ADMIT, REFUSE, JOIN, BRING, LEAVE, EXPEL, OFFICE, HAND_OVER, TERM, PETITION, STAND, VOTE, REBEL, REUNITE }

    public static void handle(ServerPlayer p, int op, String target, String arg) {
        if (op < 0 || op >= Op.values().length) return;
        OctoWorldData od = OctoWorldData.get(p.server);
        WorldSnapshot s = od.state;
        String err = act(p.server, s, p.getUUID(), p.getGameProfile().getName(), Op.values()[op], target, arg);
        if (err != null) { OctoNetwork.feedback(p, Component.literal(err).withStyle(ChatFormatting.RED)); return; }
        od.setDirty();
        OctoNetwork.syncAll(p.server);
    }

    private static UUID id(String s) { try { return UUID.fromString(s); } catch (IllegalArgumentException e) { return null; } }

    /** an order by a player (by id and name, so the devtests can act for several); null when done, else why not */
    @Nullable
    public static String act(MinecraftServer server, WorldSnapshot s, UUID me, String myName, Op op, String target, String arg) {
        Nation n = s.nationOf(me);
        long now = server.overworld().getGameTime();
        UUID who = id(target);
        if (n != null) n.council.names.put(me, myName);
        switch (op) {
            case ASK, JOIN, BRING -> {
                Nation to = who == null ? null : s.nations.get(who);
                if (to == null || to.charter != null || Tribes.isTribe(to)) return "There is no such nation to join.";
                if (n != null && op != Op.BRING) return "You belong to " + n.name + ": leave it first, or bring it in with you.";
                to.council.names.put(me, myName);
                if (op == Op.ASK) {
                    if (to.council.invited.contains(me)) return join(server, to, me);
                    if (!to.council.asking.add(me)) return "You have asked already: the leader has yet to answer.";
                    tell(server, to, myName + " asks to join " + to.name + " (Nation, Council).");
                    return null;
                }
                if (!to.council.invited.contains(me)) return to.name + " hasn't invited you.";
                if (op == Op.JOIN) return join(server, to, me);
                // a nation comes in whole: its towns, troops, land and treasury
                if (n == null || n.id.equals(to.id)) return "You have no nation to bring in.";
                if (!n.isLeader(me)) return "Only its leader can bring " + n.name + " into another nation.";
                if (s.atWar(n.id)) return n.name + " is at war: make peace first.";
                if (s.overlordOf(n.id) != null) return "A subject can't give itself away.";
                Set<UUID> all = new LinkedHashSet<>(n.members);
                n.council.names.forEach(to.council.names::putIfAbsent);
                StateAi.absorb(server, s, n, to);
                for (UUID m : all) join(server, to, m);
                DiplomacyService.broadcast(server, Component.literal("§6" + n.name + " has joined " + to.name + ": one nation from now on."));
                return null;
            }
            default -> { }
        }
        if (n == null) return "You belong to no nation.";
        boolean leader = n.isLeader(me);
        State c = n.council;
        switch (op) {
            case INVITE -> {
                if (!leader) return "Only the leader invites players.";
                ServerPlayer p = server.getPlayerList().getPlayerByName(target);
                UUID u = p != null ? p.getUUID() : who;
                if (u == null) return "No player called " + target + " is on the server.";
                if (n.members.contains(u)) return "They are in the nation already.";
                if (p != null) c.names.put(u, p.getGameProfile().getName());
                c.invited.add(u);
                if (p != null) p.sendSystemMessage(Component.literal("§6" + n.name + " invites you to join it and run it together. Open the strategic map (M), Join a nation, to answer."));
                return null;
            }
            case ADMIT -> {
                if (!leader) return "Only the leader admits players.";
                if (who == null || !c.asking.contains(who)) return "They haven't asked to join.";
                if (s.nationOf(who) != null) { c.asking.remove(who); c.invited.add(who); return c.name(who) + " has a nation now; they are invited instead."; }
                return join(server, n, who);
            }
            case REFUSE -> { if (!leader) return "Only the leader decides that."; c.asking.remove(who); c.invited.remove(who); return null; }
            case LEAVE -> {
                if (leader && n.members.size() > 1) return "Hand the lead to another member first.";
                if (leader) return "You are its only member. Disband the nation instead (Towns).";
                part(n, me);
                tell(server, n, c.name(me) + " has left " + n.name + ".");
                return null;
            }
            case EXPEL -> {
                if (!leader) return "Only the leader can expel a member.";
                if (who == null || who.equals(me) || !n.members.contains(who)) return "They are no member of yours.";
                if (c.voting()) return "Not while the polls are open.";
                part(n, who);
                tell(server, n, c.name(who) + " has been expelled from " + n.name + ".");
                one(server, who, "§cYou have been expelled from " + n.name + ".");
                return null;
            }
            case OFFICE -> {
                if (!leader) return "Only the leader gives offices.";
                if (who == null || who.equals(me) || !n.members.contains(who)) return "They are no member of yours.";
                Office o;
                try { o = Office.valueOf(arg); } catch (IllegalArgumentException e) { return "No such office."; }
                c.offices.put(who, o);
                tell(server, n, c.name(who) + " is " + n.name + "'s " + o.title.toLowerCase() + ".");
                return null;
            }
            case HAND_OVER -> {
                if (!leader) return "Only the leader can hand over the lead.";
                if (who == null || who.equals(me) || !n.members.contains(who)) return "They are no member of yours.";
                lead(server, n, who, "takes over the lead of " + n.name + " from " + c.name(me));
                return null;
            }
            case TERM -> {
                if (!leader) return "Only the leader sets the term.";
                int d;
                try { d = Integer.parseInt(arg); } catch (NumberFormatException e) { return "No such term."; }
                c.term = Math.max(0, Math.min(365, d));
                c.next = c.term == 0 ? 0 : now + c.term * DAY;
                tell(server, n, c.term == 0 ? n.name + " holds no regular elections." : n.name + " elects its leader every " + c.term + " days.");
                return null;
            }
            case PETITION -> {
                if (n.members.size() < 2) return "There is no one to vote for but you.";
                if (c.voting()) return "The polls are open already.";
                if (now < c.quiet) return "The last one is too recent: " + days(c.quiet - now) + " more.";
                if (!c.petition.add(me)) { c.petition.remove(me); return null; }
                int need = needed(n);
                tell(server, n, c.name(me) + " calls for an election: " + c.petition.size() + " of " + need + " signatures.");
                if (c.petition.size() >= need) { open(server, n, now); c.quiet = now + QUIET_DAYS * DAY; }
                return null;
            }
            case STAND -> {
                if (!c.voting()) return "There is no election on.";
                if (!c.candidates.add(me)) { if (leader) return "The leader always stands."; c.candidates.remove(me); c.votes.values().removeIf(me::equals); }
                return null;
            }
            case VOTE -> {
                if (!c.voting()) return "There is no election on.";
                if (who == null || !c.candidates.contains(who)) return "They are not standing.";
                c.votes.put(me, who);
                if (c.votes.keySet().containsAll(n.members)) count(server, n, now);   // everyone has voted
                return null;
            }
            case REBEL -> { return rebel(server, s, n, me, arg, now); }
            case REUNITE -> {
                if (!leader) return "Only the leader can do that.";
                Nation b = c.brother == null ? null : s.nations.get(c.brother);
                if (b == null || s.relation(n.id, b.id) != Relation.WAR) return "There is no civil war.";
                if (!n.id.equals(Occupation.wholly(server, s, b.id))) return "Every town of " + b.name + " must be in your hands first.";
                reunite(server, s, n, b);
                return null;
            }
            default -> { return "Nothing to do."; }
        }
    }

    private static String days(long ticks) { return ticks >= DAY * 3 / 2 ? Math.round(ticks / (double) DAY) + " days" : ticks >= DAY ? "a day" : Math.max(1, ticks / 1200) + " minutes"; }

    private static String join(MinecraftServer server, Nation n, UUID who) {
        n.members.add(who);
        n.council.invited.remove(who);
        n.council.asking.remove(who);
        for (Nation o : OctoWorldData.get(server).state.nations.values()) if (o != n) { o.council.invited.remove(who); o.council.asking.remove(who); }
        tell(server, n, "§a" + n.council.name(who) + " has joined " + n.name + ".");
        return null;
    }

    private static void part(Nation n, UUID who) {
        n.members.remove(who);
        n.council.offices.remove(who);
        n.council.petition.remove(who);
        n.council.candidates.remove(who);
        n.council.votes.remove(who);
        n.council.votes.values().removeIf(who::equals);
    }

    private static void lead(MinecraftServer server, Nation n, UUID who, String how) {
        UUID was = n.leader;
        n.leader = who;
        n.council.offices.remove(who);
        n.council.offices.put(was, Office.DEPUTY);
        n.council.petition.clear();
        DiplomacyService.broadcast(server, Component.literal("§6" + n.council.name(who) + " " + how + "."));
    }

    // ------------------------------------------------------------------------------------------- elections

    private static void open(MinecraftServer server, Nation n, long now) {
        State c = n.council;
        c.petition.clear();
        c.votes.clear();
        c.candidates.clear();
        c.candidates.add(n.leader);
        c.closes = now + Math.round(POLL_DAYS * DAY);
        tell(server, n, "§6" + n.name + " elects its leader. Stand or vote within " + days(c.closes - now) + " (strategic map, Council).");
    }

    /** the most votes lead; with even votes the leader stays, or else the candidate who stood first */
    static void count(MinecraftServer server, Nation n, long now) {
        State c = n.council;
        Map<UUID, Integer> k = new HashMap<>();
        c.votes.forEach((m, v) -> { if (n.members.contains(m) && n.members.contains(v)) k.merge(v, 1, Integer::sum); });
        UUID best = n.leader;
        int most = k.getOrDefault(best, 0);
        for (UUID u : c.candidates) if (n.members.contains(u) && k.getOrDefault(u, 0) > most) { best = u; most = k.get(u); }
        c.closes = 0;
        c.next = c.term == 0 ? 0 : now + c.term * DAY;
        c.votes.clear();
        c.candidates.clear();
        String votes = most + (most == 1 ? " vote" : " votes");
        if (best.equals(n.leader)) DiplomacyService.broadcast(server, Component.literal("§6" + c.name(best) + " is confirmed as leader of " + n.name + " with " + votes + "."));
        else lead(server, n, best, "is elected leader of " + n.name + " with " + votes);
    }

    public static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (now % 100 != 33) return;
        OctoWorldData od = OctoWorldData.get(server);
        boolean changed = false;
        for (Nation n : new ArrayList<>(od.state.nations.values())) {
            State c = n.council;
            if (c.brother != null && od.state.relation(n.id, c.brother) != Relation.WAR) { c.brother = null; changed = true; }   // peace: two nations
            if (c.voting() && now >= c.closes) { count(server, n, now); changed = true; }
            else if (!c.voting() && c.term > 0 && n.members.size() > 1 && now >= c.next) { open(server, n, now); changed = true; }
        }
        if (changed) { od.setDirty(); OctoNetwork.syncAll(server); }
    }

    // ------------------------------------------------------------------------------------------- civil war

    /** the towns that would go over to a rebel: the least happy and the furthest from the capital, never the capital */
    public static List<TownRecord> rising(MinecraftServer server, Nation n, int rebels) {
        TownData td = TownData.get(server);
        List<TownRecord> towns = new ArrayList<>(SettlementService.townsOfNation(server, n.id));
        TownRecord cap = towns.stream().filter(t -> t.id().equals(n.capital)).findFirst().orElse(null);
        int k = (int) Math.max(1, Math.round(towns.size() * Math.min(0.6, REBEL_BASE + REBEL_PER_HEAD * rebels / Math.max(1, n.members.size()))));
        towns.remove(cap);
        towns.sort(Comparator.comparingDouble((TownRecord t) -> {
            var st = td.state(t.id());
            double far = cap == null ? 0 : Math.sqrt(cap.centre().distSqr(t.centre())) / 200;
            return (st.stats == null ? 60 : st.stats.happiness) - Math.min(30, far);
        }));
        return towns.subList(0, Math.min(k, towns.size()));
    }

    /** a member breaks with the leader: a new nation of part of the towns and the troops based there, at war with the old */
    private static String rebel(MinecraftServer server, WorldSnapshot s, Nation n, UUID me, String rawName, long now) {
        State c = n.council;
        if (n.isLeader(me)) return "You lead the nation: there is no one to rise against.";
        if (now < c.quiet) return "The country is too tired for another upheaval: " + days(c.quiet - now) + " more.";
        if (c.brother != null) return "There is a civil war already.";
        if (s.overlordOf(n.id) != null) return "Not while the nation has an overlord.";
        List<TownRecord> towns = new ArrayList<>(rising(server, n, 1));
        if (towns.isEmpty()) return n.name + " has no town but its capital: there is nothing to rise with.";
        String name = rawName.strip();
        if (name.length() < TerritoryService.NAME_MIN || name.length() > TerritoryService.NAME_MAX || !name.matches("[\\p{L}\\p{N} '\\-.]+")) name = "Free " + n.name;
        if (name.length() > TerritoryService.NAME_MAX) name = name.substring(0, TerritoryService.NAME_MAX).strip();
        for (Nation o : s.nations.values()) if (o.name.equalsIgnoreCase(name)) return "There is already a nation called " + name + ".";
        part(n, me);
        Nation r = new Nation(UUID.randomUUID(), name, n.colour ^ 0x404040, me);
        r.culture = n.culture;
        r.laws.putAll(n.laws);
        double share = towns.size() / (double) Math.max(1, SettlementService.townsOfNation(server, n.id).size());
        r.politicalPower = n.politicalPower * share;
        n.politicalPower -= r.politicalPower;
        r.treasury = n.treasury * share;
        n.treasury -= r.treasury;
        r.council.names.putAll(c.names);
        r.council.invited.addAll(n.members);                          // everyone may choose a side
        r.council.invited.remove(n.leader);
        r.council.brother = n.id;
        c.brother = r.id;
        c.quiet = r.council.quiet = now + QUIET_DAYS * DAY;
        c.closes = 0;
        s.nations.put(r.id, r);
        Set<UUID> ids = new LinkedHashSet<>();
        for (TownRecord t : towns) ids.add(t.id());
        // the troops raised in those towns go over with them
        for (int i = 0; i < s.divisions.size(); i++) {
            Division d = s.divisions.get(i);
            if (!n.id.equals(d.nation) || !ids.contains(d.home)) continue;
            s.divisions.set(i, StateAi.recolour(d, r.id));
            for (var g : s.generals) if (n.id.equals(g.nation)) { g.attached.remove(d.id); if (d.id.equals(g.division)) g.division = null; }
        }
        for (TownRecord t : towns) Handover.town(server, s, t, r);
        r.capital = towns.getFirst().id();
        Formations.ensure(s);
        TerritoryService.refreshPopulation(server, s);
        s.setRelation(n.id, r.id, Relation.WAR);
        DiplomacyService.broadcast(server, Component.literal("§cCivil war in " + n.name + ": " + c.names.getOrDefault(me, "a member") + " rises and proclaims " + name + " with "
                + towns.size() + (towns.size() == 1 ? " town." : " towns.")));
        for (UUID m : n.members) if (!m.equals(n.leader)) one(server, m, "§6You may join the rising: strategic map, Council. Otherwise you stay with " + n.name + ".");
        return null;
    }

    /** the civil war is won: the beaten half comes back, its members too */
    private static void reunite(MinecraftServer server, WorldSnapshot s, Nation n, Nation beaten) {
        Set<UUID> back = new LinkedHashSet<>(beaten.members);
        s.occupations.values().removeIf(o -> o.owner.equals(beaten.id) || o.by.equals(beaten.id));
        s.setRelation(n.id, beaten.id, Relation.NEUTRAL);
        StateAi.absorb(server, s, beaten, n);
        n.council.brother = null;
        for (UUID m : back) join(server, n, m);
        DiplomacyService.broadcast(server, Component.literal("§6The civil war is over: " + n.name + " is one nation again under " + n.council.name(n.leader) + "."));
    }

    private static void one(MinecraftServer server, UUID who, String msg) {
        ServerPlayer p = server.getPlayerList().getPlayer(who);
        if (p != null) p.sendSystemMessage(Component.literal(msg));
    }

    private static void tell(MinecraftServer server, Nation n, String msg) { for (UUID m : n.members) one(server, m, msg); }
}
