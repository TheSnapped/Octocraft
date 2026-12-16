package dev.octocraft.world.law;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.world.Faction;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.WorldSnapshot;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Laws: what is in force, what a nation may enact, the national totals other systems read, and the daily tick
 * (political power, laws finishing). Shared by server and client (the client uses the read-only parts for the UI).
 */
public final class LawService {
    public static final long DAY = 24000;              // game ticks per in-game day (20 real minutes)
    public static final double BASE_PP_PER_DAY = 10;
    public static final double MAX_PP = 500;
    private static final int TICK_EVERY = 1200;        // update PP once a real minute (1/20 of a day)

    private LawService() {}

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, e -> tick(e.getServer()));
    }

    // ---- reading ------------------------------------------------------------------------------------
    public static LawLevel current(Map<String, String> laws, LawCategory c) {
        LawLevel l = c.level(laws.getOrDefault(c.id, c.defaultLevel));
        return l != null ? l : c.level(c.defaultLevel);
    }

    /** The national law that counts: an idea the nation may not use now rests, and the usual law stands in for it. */
    public static LawLevel inForce(WorldSnapshot s, Nation n, LawCategory c) {
        LawLevel l = current(n.laws, c);
        return l.idea && rests(s, n, l) ? c.level(c.defaultLevel) : l;
    }

    /** an idea the nation may not use: the tech tree is off or held before it, or another government rules */
    public static boolean rests(WorldSnapshot s, Nation n, LawLevel l) {
        return l.idea && (!dev.octocraft.world.tech.TechService.allowed(s, n, "law:" + l.id)
                || l.government != null && !l.government.equals(governmentId(s, n)));
    }

    /** Total of a modifier from the nation's laws and its faction's laws. */
    public static double modifier(WorldSnapshot s, Nation n, Mod m) {
        double v = 0;
        for (LawCategory c : Laws.NATIONAL) v += inForce(s, n, c).mods.getOrDefault(m, 0.0);
        Faction f = s.factionOf(n.id);
        if (f != null) for (LawCategory c : Laws.FACTION) v += current(f.laws, c).mods.getOrDefault(m, 0.0);
        v += dev.octocraft.world.Landmarks.mod(n, m);                  // the nation's standing landmark
        v += dev.octocraft.world.tech.TechService.mod(s, n, m);
        return v;
    }

    /** the political power enacting {@code l} costs this nation (a landmark can make laws cheaper) */
    public static int cost(Nation n, LawLevel l) {
        return dev.octocraft.world.Landmarks.lawCost(n, l.cost);
    }

    /** PLACEHOLDER base until events/war score exist: 25%, +30% while at war, plus law modifiers. */
    public static double warSupport(WorldSnapshot s, Nation n) {
        return Mth.clamp(0.25 + (s.atWar(n.id) ? 0.30 : 0) + modifier(s, n, Mod.WAR_SUPPORT), 0, 1);
    }

    /** PLACEHOLDER base 60% plus law modifiers; towns' happiness will feed in later. */
    public static double stability(WorldSnapshot s, Nation n) {
        return Mth.clamp(0.60 + modifier(s, n, Mod.STABILITY) - (n.unpaid ? Treasury.UNPAID_STABILITY : 0)
                - dev.octocraft.world.Occupation.unrest(s, n), 0, 1);
    }

    /** political power is made in the capital: none without one */
    public static double ppPerDay(WorldSnapshot s, Nation n) {
        if (n.capital == null) return 0;
        return Math.max(0, BASE_PP_PER_DAY * (1 + modifier(s, n, Mod.PP_GAIN))) * dev.octocraft.world.Occupation.power(s, n);
    }

    public static String governmentId(WorldSnapshot s, Nation n) {
        return inForce(s, n, Laws.GOVERNMENT).id;
    }

    /** Culture-specific levels are only shown to nations of that culture. */
    public static boolean visibleTo(Nation n, LawLevel l) {
        if (dev.octocraft.world.tech.TechService.gone("law:" + l.id)) return false;
        return l.culture == null || l.culture.equals(n.culture);
    }

    /**
     * Why `nation` (or its faction, for faction laws) cannot enact `l` right now, or null if it can.
     * Checks requirements and political power; leadership is checked by the caller.
     */
    @Nullable
    public static Component blocker(WorldSnapshot s, Nation n, LawLevel l) {
        LawCategory c = l.category();
        Faction f = c.scope == LawCategory.Scope.FACTION ? s.factionOf(n.id) : null;
        if (c.scope == LawCategory.Scope.FACTION && f == null) return Component.translatable("law.octocraft.req.no_faction");
        Map<String, String> laws = f != null ? f.laws : n.laws;
        Map<String, Nation.Pending> pending = f != null ? f.pending : n.pending;
        if (current(laws, c) == l) return Component.translatable("law.octocraft.req.in_force");
        if (pending.containsKey(c.id)) return Component.translatable("law.octocraft.req.pending");
        if (!visibleTo(n, l)) return Component.translatable("law.octocraft.req.culture");
        if (l.idea) {
            String no = dev.octocraft.world.tech.TechService.refusal(s, n, "law:" + l.id, l.title().getString());
            if (no != null) return Component.literal(no);
        }
        if (c == Laws.LABOUR && !l.id.equals("free_labour") && laws.containsKey(ABOLISHED))
            return Component.translatable("law.octocraft.req.abolished");
        if (l.government != null && !l.government.equals(governmentId(s, n))) {
            return Component.translatable("law.octocraft.req.government", Component.translatable("law.octocraft." + l.government));
        }
        boolean war = f != null ? f.members.stream().anyMatch(s::atWar) : s.atWar(n.id);
        if (l.needsWar && !war) return Component.translatable("law.octocraft.req.war");
        if (l.needsPeace && war) return Component.translatable("law.octocraft.req.peace");
        if (warSupport(s, n) + 1e-9 < l.minWarSupport) {
            return Component.translatable("law.octocraft.req.war_support", Math.round(l.minWarSupport * 100));
        }
        if (f != null && f.members.size() < l.minFactionMembers) {
            return Component.translatable("law.octocraft.req.members", l.minFactionMembers);
        }
        Nation payer = f != null ? s.nations.get(f.leader) : n;
        if (payer == null || payer.politicalPower + 1e-9 < cost(payer, l)) return Component.translatable("law.octocraft.req.pp", cost(payer, l));
        return null;
    }

    /** set in a nation's laws once it has abolished serfdom or slavery */
    public static final String ABOLISHED = "labour_abolished";

    // ---- changing -----------------------------------------------------------------------------------
    public static void enact(ServerPlayer p, String categoryId, String levelId) {
        OctoWorldData data = OctoWorldData.get(p.server);
        WorldSnapshot s = data.state;
        Nation n = s.nationOf(p.getUUID());
        LawCategory c = Laws.category(categoryId);
        LawLevel l = c == null ? null : c.level(levelId);
        if (n == null || l == null) return;
        Faction f = c.scope == LawCategory.Scope.FACTION ? s.factionOf(n.id) : null;
        // national laws: the nation's leader; faction laws: the leader of the faction's leading nation
        boolean allowed = n.may(p.getUUID(), dev.octocraft.world.Council.Power.LAWS) && (c.scope == LawCategory.Scope.NATION || (f != null && f.leader.equals(n.id)));
        if (!allowed) {
            OctoNetwork.feedback(p, Component.translatable("msg.octocraft.leader_only"));
            return;
        }
        Component why = blocker(s, n, l);
        if (why != null) {
            OctoNetwork.feedback(p, Component.translatable("msg.octocraft.law_blocked", l.title(), why));
            return;
        }
        n.politicalPower -= cost(n, l);
        long ready = p.server.overworld().getGameTime() + c.delayDays * DAY;
        (f != null ? f.pending : n.pending).put(c.id, new Nation.Pending(l.id, ready));
        data.setDirty();
        OctoNetwork.syncAll(p.server);
        OctoNetwork.feedback(p, Component.translatable("msg.octocraft.law_started", l.title(), c.delayDays));
    }

    // ---- daily tick ---------------------------------------------------------------------------------
    private static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (now % TICK_EVERY != 0) return;
        OctoWorldData data = OctoWorldData.get(server);
        WorldSnapshot s = data.state;
        if (s.nations.isEmpty() && s.offers.isEmpty()) return;
        dev.octocraft.world.TerritoryService.refreshPopulation(server, s);   // the land a nation may claim grows with it
        for (Nation n : s.nations.values()) {
            n.politicalPower = Math.min(MAX_PP, n.politicalPower + ppPerDay(s, n) * TICK_EVERY / DAY);
            Treasury.tick(server, s, n, TICK_EVERY / (double) DAY);
            finish(server, s, n.pending, n.laws, n);
        }
        dev.octocraft.world.tech.TechService.tick(server, s, TICK_EVERY / (double) DAY);
        dev.octocraft.war.Manual.tick(server, s, TICK_EVERY / (double) DAY);
        for (Faction f : s.factions.values()) finish(server, s, f.pending, f.laws, null);
        dev.octocraft.world.diplo.DiplomacyService.tick(server, s);
        data.setDirty();
        OctoNetwork.syncAll(server);
    }

    private static void finish(MinecraftServer server, WorldSnapshot s, Map<String, Nation.Pending> pending,
                               Map<String, String> laws, @Nullable Nation nation) {
        long now = server.overworld().getGameTime();
        pending.entrySet().removeIf(e -> {
            if (e.getValue().readyAt() > now) return false;
            String was = laws.get(e.getKey());
            laws.put(e.getKey(), e.getValue().level());
            LawCategory c = Laws.category(e.getKey());
            if (c == Laws.LABOUR && e.getValue().level().equals("free_labour") && was != null && !was.equals("free_labour"))
            {
                laws.put(ABOLISHED, "yes");                                 // abolition is for good
                if (nation != null) dev.octocraft.world.Bondage.free(server, nation);   // and frees every bonded worker
            }
            LawLevel l = c == null ? null : c.level(e.getValue().level());
            if (l != null && nation != null) {
                Component msg = Component.translatable("msg.octocraft.law_enacted", l.title());
                for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                    if (nation.members.contains(p.getUUID())) OctoNetwork.feedback(p, msg);
                }
            }
            return true;
        });
    }
}
