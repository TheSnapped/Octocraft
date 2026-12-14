package dev.octocraft.world.diplo;

import dev.octocraft.logistics.LogisticsService;
import dev.octocraft.town.Defs;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownState;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.SupplyLine;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Tribute from subjects (C30). The overlord sets the term on the SUBJECT agreement ({@link Tribute}); the goods move
 * physically: a locked supply line, owned by the subject, from its best town (one with a depot, station or port, the
 * most people) to the overlord's town nearest it, run by the logistics system with the subject's own carriers. It is
 * made when the term is set, follows the towns if they change, and goes when the agreement does (independence,
 * release). Each day the line's due and sent amounts are settled: a shortfall is recorded, the subject's desire for
 * independence rises and both sides are told.
 */
public final class TributeService {
    private TributeService() {}

    /** the overlord sets (or with share 0 and no goods, clears) the tribute of its subject; null if done, else why not */
    @Nullable
    public static Component set(MinecraftServer server, WorldSnapshot s, Nation overlord, UUID subjectId, int share, String goodsSpec) {
        Agreement g = s.agreement(AgreementType.SUBJECT, overlord.id, subjectId);
        Nation subject = s.nations.get(subjectId);
        if (g == null || subject == null) return msg("not_your_subject");
        goodsSpec = goodsSpec == null ? "" : goodsSpec.strip();
        Tribute old = g.tribute();
        if (share <= 0 && goodsSpec.isEmpty()) {                       // no tribute
            replace(s, g, null);
            removeLines(s, g.id());
            DiplomacyService.broadcast(server, msg("tribute_cleared", overlord.name, subject.name));
            return null;
        }
        Tribute t = new Tribute();
        if (old != null) {                                             // the record carries on
            t.shortDays = old.shortDays;
            t.shortTotal = old.shortTotal;
            t.paidTotal = old.paidTotal;
            t.desire = old.desire;
        }
        if (share > 0) {
            if (share < Tribute.MIN_SHARE || share > Tribute.MAX_SHARE) return msg("tribute_share_bounds", Tribute.MIN_SHARE, Tribute.MAX_SHARE);
            t.share = share;
        } else {
            int max = Tribute.maxFixed(towns(server, subjectId).size());
            for (String part : goodsSpec.split(",")) {
                String[] kv = part.split("=", 2);
                ResourceLocation item = ResourceLocation.tryParse(kv[0].trim());
                if (item == null || !BuiltInRegistries.ITEM.containsKey(item) || item.getPath().equals("air")) return msg("tribute_bad_item", kv[0].trim());
                int n;
                try { n = kv.length > 1 ? Integer.parseInt(kv[1].trim()) : 0; } catch (NumberFormatException e) { return msg("tribute_bad_amount"); }
                if (n < 1) return msg("tribute_bad_amount");
                t.goods.merge(item.toString(), n, Integer::sum);
            }
            if (t.goods.size() > Tribute.MAX_KINDS) return msg("tribute_kinds", Tribute.MAX_KINDS);
            if (t.perDay() > max) return msg("tribute_fixed_bounds", max, subject.name);
        }
        Agreement now = replace(s, g, t);
        if (t.isShare()) shareDue(server, now.b(), t);
        ensureLine(server, s, now);
        DiplomacyService.broadcast(server, msg("tribute_set", overlord.name, subject.name, t.describe()));
        return null;
    }


    private static Agreement replace(WorldSnapshot s, Agreement g, @Nullable Tribute t) {
        Agreement n = g.withTribute(t);
        int i = s.agreements.indexOf(g);
        if (i >= 0) s.agreements.set(i, n);
        return n;
    }

    // ---- the line ----------------------------------------------------------------------------------------

    private static List<TownRecord> towns(MinecraftServer server, UUID nation) {
        List<TownRecord> out = new ArrayList<>();
        for (TownRecord t : OctoWorld.get(server).towns()) if (nation.equals(t.nation())) out.add(t);
        return out;
    }

    /** does a carrier leave from this town (a finished depot, station or port)? */
    private static boolean hasTerminal(TownRecord t, TownState st) {
        for (Defs.Carrier c : Defs.CARRIERS.server().values()) if (!LogisticsService.terminals(t, st, c.terminal()).isEmpty()) return true;
        return false;
    }

    /** the subject's town the tribute leaves from: one with a terminal first, then the most people, then the capital */
    @Nullable
    public static TownRecord source(MinecraftServer server, WorldSnapshot s, UUID subject) {
        TownData td = TownData.get(server);
        Nation n = s.nations.get(subject);
        return towns(server, subject).stream().max(Comparator
                .comparing((TownRecord t) -> hasTerminal(t, td.state(t.id())))
                .thenComparingInt(t -> td.state(t.id()).population)
                .thenComparing(t -> n != null && t.id().equals(n.capital))).orElse(null);
    }

    /** the overlord's town the tribute goes to: one with a terminal first, then the nearest to the source */
    @Nullable
    public static TownRecord destination(MinecraftServer server, UUID overlord, TownRecord from) {
        TownData td = TownData.get(server);
        return towns(server, overlord).stream().min(Comparator
                .comparing((TownRecord t) -> !hasTerminal(t, td.state(t.id())))
                .thenComparingDouble(t -> t.centre().distSqr(from.centre()))).orElse(null);
    }

    /** the tribute line for this agreement, or null */
    @Nullable
    public static SupplyLine line(WorldSnapshot s, UUID agreement) {
        for (SupplyLine l : s.supplyLines) if (agreement.equals(l.tribute)) return l;
        return null;
    }

    private static void removeLines(WorldSnapshot s, UUID agreement) {
        s.supplyLines.removeIf(l -> agreement.equals(l.tribute));
        LogisticsService.changed();
    }

    /** makes (or moves) the locked line that carries the agreement's tribute; records why not if it can't */
    public static void ensureLine(MinecraftServer server, WorldSnapshot s, Agreement g) {
        Tribute t = g.tribute();
        if (t == null) { removeLines(s, g.id()); return; }
        TownRecord from = source(server, s, g.b());
        TownRecord to = from == null ? null : destination(server, g.a(), from);
        SupplyLine l = line(s, g.id());
        if (from == null || to == null) {
            t.problem = from == null ? "The subject has no town" : "The overlord has no town";
            t.line = 0;
            if (l != null) removeLines(s, g.id());
            return;
        }
        t.problem = "";
        if (l != null && l.from.equals(from.id()) && l.to.equals(to.id()) && l.nation.equals(g.b())) {
            if (!l.items.equals(t.goods)) { l.items.clear(); l.items.putAll(t.goods); }
            t.line = l.id;
            return;
        }
        if (l != null) s.supplyLines.remove(l);
        int id = 1;
        for (SupplyLine x : s.supplyLines) id = Math.max(id, x.id + 1);
        SupplyLine n = new SupplyLine(id, g.b(), from.id(), to.id(), t.goods, false, "auto", SupplyLine.ANY);
        n.tribute = g.id();
        n.status = "Tribute: starting";
        if (l != null) { n.day = l.day; n.sentToday.putAll(l.sentToday); }      // a moved line keeps today's count
        s.supplyLines.add(n);
        t.line = n.id;
        LogisticsService.changed();
    }

    /** a share: what yesterday's production of the subject's towns makes due today (the biggest {@link Tribute#MAX_KINDS} goods) */
    static void shareDue(MinecraftServer server, UUID subject, Tribute t) {
        Map<String, Integer> made = new HashMap<>();
        TownData td = TownData.get(server);
        for (TownRecord town : towns(server, subject)) {
            TownState st = td.state(town.id());
            var y = st.ledger.lowerEntry(st.day);                      // the last day before today
            if (y == null) continue;
            y.getValue().forEach((k, v) -> { if (v[0] > 0) made.merge(k, v[0], Integer::sum); });
        }
        t.goods.clear();
        var w = dev.octocraft.world.OctoWorldData.get(server).state;               // an overlord's landmark asks a little more
        double more = 1 + dev.octocraft.world.Landmarks.value(w, w.overlordOf(subject), dev.octocraft.world.Landmarks.TRIBUTE);
        made.entrySet().stream()
                .map(e -> Map.entry(e.getKey(), (int) (e.getValue() * t.share * more / 100)))
                .filter(e -> e.getValue() > 0)
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(Tribute.MAX_KINDS)
                .forEach(e -> t.goods.put(e.getKey(), e.getValue()));
    }

    // ---- the day's reckoning -------------------------------------------------------------------------------

    /**
     * a new day on a tribute line (LogisticsService#runLine, before it sends anything): settles the day before (due vs
     * sent: a shortfall is recorded and raises the subject's desire for independence; a day paid lowers it), then sets
     * today's due (a share follows yesterday's production)
     */
    public static void settle(MinecraftServer server, WorldSnapshot s, SupplyLine l, long day) {
        Agreement g = null;
        for (Agreement x : s.agreements) if (x.id().equals(l.tribute)) g = x;
        Tribute t = g == null ? null : g.tribute();
        if (t != null && l.day >= 0) {
            int due = 0, sent = 0;
            for (var e : l.items.entrySet()) {
                due += e.getValue();
                sent += Math.min(e.getValue(), l.sentToday.getOrDefault(e.getKey(), 0));
            }
            t.lastDue = due;
            t.lastSent = sent;
            t.paidTotal += sent;
            int shortBy = due - sent;
            Nation lord = s.nations.get(g.a()), sub = s.nations.get(g.b());
            if (shortBy > 0) {
                t.shortDays++;
                t.shortTotal += shortBy;
                t.desire = Math.min(Tribute.DESIRE_MAX, t.desire + Math.max(1, (int) Math.round(Tribute.DESIRE_PER_SHORT_DAY * shortBy
                        / (double) Math.max(1, due) * Math.max(0, 1 - dev.octocraft.world.Landmarks.value(lord, dev.octocraft.world.Landmarks.LOYALTY)))));
                if (lord != null && sub != null) {
                    Component c = msg("tribute_short", sub.name, sent, due, lord.name, t.desire);
                    tell(server, lord, c);
                    tell(server, sub, c);
                }
            } else if (due > 0) t.desire = Math.max(0, t.desire - (int) Math.round(Tribute.DESIRE_PAID_DAY
                    * (1 + dev.octocraft.world.Landmarks.value(lord, dev.octocraft.world.Landmarks.LOYALTY))));
        }
        l.day = day;
        l.sentToday.clear();
        if (t != null && t.isShare()) {
            shareDue(server, g.b(), t);
            l.items.clear();
            l.items.putAll(t.goods);
        }
    }

    /** once a minute (DiplomacyService#tick): every tribute has its line where it should be; lines of agreements gone go */
    public static boolean tick(MinecraftServer server, WorldSnapshot s) {
        boolean changed = false;
        java.util.Set<UUID> live = new java.util.HashSet<>();
        for (Agreement g : new ArrayList<>(s.agreements)) {
            if (g.type() != AgreementType.SUBJECT || g.tribute() == null) continue;
            live.add(g.id());
            int before = g.tribute().line;
            ensureLine(server, s, g);
            changed |= before != g.tribute().line;
        }
        changed |= s.supplyLines.removeIf(l -> l.tribute != null && !live.contains(l.tribute));
        return changed;
    }

    /** the agreement ended (independence, release): its line goes */
    public static void ended(WorldSnapshot s, Agreement g) {
        if (g.type() == AgreementType.SUBJECT) removeLines(s, g.id());
    }

    private static void tell(MinecraftServer server, Nation n, Component c) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (n.members.contains(p.getUUID())) p.sendSystemMessage(c);
    }

    private static Component msg(String key, Object... args) {
        return Component.translatable("msg.octocraft.diplo." + key, args);
    }

}
